'use strict';

/**
 * Mirror một chiều Firestore -> SQL Server.
 *
 * Mọi thay đổi đi qua một hàng đợi tuần tự nên không có hai lệnh ghi chạy đè nhau. Sự kiện có thể tới
 * không đúng thứ tự (thành viên trước chuyến đi), vì vậy các hàm ensure* tự đọc tài liệu cha còn thiếu.
 * firebase_id_map giữ ánh xạ khóa Firestore -> id SQL nên chạy lại nhiều lần cho cùng kết quả.
 *
 * Khóa trong firebase_id_map = các id trong đường dẫn: trips/T/members/U -> "T/U".
 */
const map = require('./mappers');

/** Thứ tự nạp: tài liệu cha trước. group = subcollection (collectionGroup). */
const KINDS = [
  { name: 'users', group: false, table: 'users', idColumn: 'user_id' },
  { name: 'places', group: false, table: 'places', idColumn: 'place_id' },
  { name: 'trips', group: false, table: 'trips', idColumn: 'trip_id' },
  { name: 'members', group: true, table: 'trip_members', idColumn: 'trip_member_id' },
  { name: 'activities', group: true, table: 'trip_activities', idColumn: 'activity_id' },
  { name: 'expenses', group: true, table: 'expenses', idColumn: 'expense_id' },
  { name: 'settlements', group: true, table: 'settlement_transactions', idColumn: 'settlement_id' },
  { name: 'polls', group: true, table: 'polls', idColumn: 'poll_id' },
  { name: 'votes', group: true, table: 'poll_votes', idColumn: 'vote_id' },
  { name: 'prepConfigs', group: true, table: 'prep_configs', idColumn: 'prep_config_id' },
  { name: 'alarms', group: true, table: 'trip_alarms', idColumn: 'alarm_id' },
  { name: 'favorites', group: true, table: 'favorite_places', idColumn: 'favorite_id' },
  { name: 'reviews', group: true, table: 'place_reviews', idColumn: 'review_id' },
];

/** Tài liệu biến mất khỏi Firestore thì dòng SQL bị xóa thật. Các loại khác được giữ làm lưu trữ. */
const DELETABLE = new Set(['activities', 'expenses', 'settlements', 'polls', 'votes', 'prepConfigs', 'alarms', 'favorites', 'reviews']);

const idsOf = (path) => path.split('/').filter((_, index) => index % 2 === 1);
const keyOf = (path) => idsOf(path).join('/');
const kindOf = (name) => KINDS.find((kind) => kind.name === name);

class Mirror {
  constructor(db, source, logger = console) {
    this.db = db;
    this.source = source;
    this.logger = logger;
    this.chain = Promise.resolve();
    this.avatarDocs = new Set();
  }

  /** Xếp một việc vào hàng đợi; lỗi được ghi log, không bao giờ làm sập server. */
  enqueue(label, firebaseId, task) {
    this.chain = this.chain.then(task).catch((error) => this.logError(label, firebaseId, error));
    return this.chain;
  }

  async logError(source, firebaseId, error) {
    const message = String(error?.message || error).slice(0, 2000);
    this.logger.error(`[sync] ${source} ${firebaseId || ''}: ${message}`);
    try {
      await this.db.procedure('dbo.sp_LogSyncError', { source, firebase_id: firebaseId || null, message });
    } catch {
      /* SQL đang lỗi: đã ghi ra console */
    }
  }

  /** Nạp toàn bộ, rồi xóa các dòng mà tài liệu nguồn không còn. */
  async backfill() {
    await this.enqueue('avatars', null, async () => {
      this.avatarDocs = new Set((await this.source.list('avatars', false)).map((doc) => keyOf(doc.path)));
    });
    const seen = new Map();
    for (const kind of KINDS) {
      let docs;
      try {
        docs = await this.source.list(kind.name, kind.group);
      } catch (error) {
        await this.logError(`list:${kind.name}`, null, error);
        continue;
      }
      seen.set(kind.name, new Set(docs.map((doc) => keyOf(doc.path))));
      for (const doc of docs) this.upsert(kind.name, doc);
      await this.chain;
      this.logger.log(`[sync] ${kind.name}: ${docs.length}`);
    }
    // Không thấy người dùng nào thì nhiều khả năng trỏ nhầm project: không xóa gì.
    if (!seen.get('users')?.size) return;
    for (const kind of KINDS) {
      const keys = seen.get(kind.name);
      if (!keys || (!DELETABLE.has(kind.name) && kind.name !== 'trips' && kind.name !== 'members')) continue;
      this.enqueue(`reconcile:${kind.name}`, null, async () => {
        const rows = await this.db.query('SELECT firebase_id FROM dbo.firebase_id_map WHERE table_name = @table', { table: kind.table });
        for (const row of rows) {
          if (!keys.has(row.firebase_id)) await this.removeByKey(kind.name, row.firebase_id);
        }
      });
    }
    await this.chain;
  }

  /** Lắng nghe thời gian thực. */
  watch() {
    for (const kind of KINDS) {
      this.source.watch(
        kind.name,
        kind.group,
        (type, doc) => (type === 'removed' ? this.remove(kind.name, doc.path) : this.upsert(kind.name, doc)),
        (error) => this.logError(`watch:${kind.name}`, null, error),
      );
    }
    this.source.watch(
      'avatars',
      false,
      (type, doc) => {
        const uid = keyOf(doc.path);
        if (type === 'removed') this.avatarDocs.delete(uid);
        else this.avatarDocs.add(uid);
        this.enqueue('avatars', uid, async () => {
          const user = await this.source.get(`users/${uid}`);
          if (user) await this.syncUser(uid, user.data);
        });
      },
      (error) => this.logError('watch:avatars', null, error),
    );
  }

  upsert(kindName, doc) {
    const ids = idsOf(doc.path);
    const d = doc.data || {};
    const handlers = {
      users: () => this.syncUser(ids[0], d),
      places: () => this.syncPlace(ids[0], d),
      trips: () => this.syncTrip(ids[0], d),
      members: () => this.syncMember(ids[0], ids[1], d),
      activities: () => this.syncActivity(ids[0], ids[1], d),
      expenses: () => this.syncExpense(ids[0], ids[1], d),
      settlements: () => this.syncSettlement(ids[0], ids[1], d),
      polls: () => this.syncPoll(ids[0], ids[1], d),
      votes: () => this.syncVote(ids[0], ids[1], ids[2], d),
      prepConfigs: () => this.syncPrepConfig(ids[0], ids[1], d),
      alarms: () => this.syncAlarm(ids[0], ids[1], d),
      favorites: () => this.syncFavorite(ids[0], ids[1], d),
      reviews: () => this.syncReview(ids[0], ids[1], d),
    };
    return this.enqueue(kindName, keyOf(doc.path), handlers[kindName]);
  }

  remove(kindName, path) {
    const key = keyOf(path);
    return this.enqueue(`remove:${kindName}`, key, () => this.removeByKey(kindName, key));
  }

  async removeByKey(kindName, key) {
    const kind = kindOf(kindName);
    const id = await this.mapped(kind.table, key);
    if (!id) return;
    if (kindName === 'trips') {
      await this.db.query("UPDATE dbo.trips SET status = 'CANCELLED' WHERE trip_id = @id", { id });
    } else if (kindName === 'members') {
      await this.db.query('UPDATE dbo.trip_members SET is_active = 0 WHERE trip_member_id = @id', { id });
    } else if (DELETABLE.has(kindName)) {
      await this.db.transaction(async (tx) => {
        if (kindName === 'polls') await tx.query('DELETE FROM dbo.poll_votes WHERE poll_id = @id', { id });
        await tx.query(`DELETE FROM dbo.${kind.table} WHERE ${kind.idColumn} = @id`, { id });
        await tx.query('DELETE FROM dbo.firebase_id_map WHERE table_name = @table AND firebase_id = @key', { table: kind.table, key });
      });
    }
  }

  // ---- hạ tầng ghi. Tên bảng và cột chỉ lấy từ hằng số trong mã; giá trị luôn là tham số. ----

  async mapped(table, key, ex = this.db) {
    const rows = await ex.query('SELECT sql_id FROM dbo.firebase_id_map WHERE table_name = @table AND firebase_id = @key', { table, key });
    return rows.length ? Number(rows[0].sql_id) : null;
  }

  async remember(table, key, id, ex = this.db) {
    await ex.query(
      `UPDATE dbo.firebase_id_map SET sql_id = @id, synced_at = SYSUTCDATETIME() WHERE table_name = @table AND firebase_id = @key;
       IF @@ROWCOUNT = 0 INSERT INTO dbo.firebase_id_map (table_name, firebase_id, sql_id) VALUES (@table, @key, @id);`,
      { table, key, id },
    );
  }

  /** natural: cột khóa duy nhất trong SQL, để nhận lại dòng đã có khi bảng ánh xạ chưa ghi. */
  async save(ex, table, idColumn, key, row, natural) {
    let id = await this.mapped(table, key, ex);
    if (id) {
      const found = await ex.query(`SELECT 1 AS found FROM dbo.${table} WHERE ${idColumn} = @id`, { id });
      if (!found.length) id = null;
    }
    if (!id && natural) {
      const where = natural.map((column) => `${column} = @${column}`).join(' AND ');
      const params = Object.fromEntries(natural.map((column) => [column, row[column]]));
      const found = await ex.query(`SELECT ${idColumn} AS id FROM dbo.${table} WHERE ${where}`, params);
      if (found.length) id = Number(found[0].id);
    }
    const columns = Object.keys(row);
    if (id) {
      const assignments = columns.map((column) => `${column} = @${column}`).join(', ');
      await ex.query(`UPDATE dbo.${table} SET ${assignments} WHERE ${idColumn} = @row_id`, { ...row, row_id: id });
    } else {
      const inserted = await ex.query(
        `INSERT INTO dbo.${table} (${columns.join(', ')}) OUTPUT INSERTED.${idColumn} AS id VALUES (${columns.map((c) => `@${c}`).join(', ')})`,
        row,
      );
      id = Number(inserted[0].id);
    }
    await this.remember(table, key, id, ex);
    return id;
  }

  // ---- đảm bảo tài liệu cha đã có ----

  async ensureUser(uid) {
    const id = await this.mapped('users', uid);
    if (id) return id;
    const doc = await this.source.get(`users/${uid}`);
    return this.syncUser(uid, doc?.data || {});
  }

  async ensurePlace(placeId) {
    if (!placeId) return null;
    const id = await this.mapped('places', placeId);
    if (id) return id;
    const doc = await this.source.get(`places/${placeId}`);
    return doc ? this.syncPlace(placeId, doc.data) : null;
  }

  async ensureTrip(tripId) {
    const id = await this.mapped('trips', tripId);
    if (id) return id;
    const doc = await this.source.get(`trips/${tripId}`);
    if (!doc) throw new Error(`Không thấy chuyến ${tripId}`);
    return this.syncTrip(tripId, doc.data);
  }

  async ensureMember(tripId, uid) {
    const id = await this.mapped('trip_members', `${tripId}/${uid}`);
    if (id) return id;
    const doc = await this.source.get(`trips/${tripId}/members/${uid}`);
    return this.syncMember(tripId, uid, doc?.data || { joinStatus: 'APPROVED', isActive: false });
  }

  // ---- từng loại tài liệu ----

  async syncUser(uid, d) {
    const row = map.user(uid, d, this.avatarDocs.has(uid));
    const existing = await this.mapped('users', uid);
    const sets = await this.db.procedure('dbo.sp_UpsertUserByEmail', { ...row, user_id: existing });
    const id = Number(sets[0][0].user_id);
    await this.remember('users', uid, id);
    return id;
  }

  async syncPlace(placeId, d) {
    const images = map.list(d.imageUrls);
    return this.db.transaction(async (tx) => {
      const id = await this.save(tx, 'places', 'place_id', placeId, map.place(d));
      await tx.query('DELETE FROM dbo.place_images WHERE place_id = @id', { id });
      for (const [order, url] of images.entries()) {
        await tx.query('INSERT INTO dbo.place_images (place_id, image_res_or_path, sort_order) VALUES (@id, @url, @order)', {
          id,
          url: url.slice(0, 500),
          order,
        });
      }
      return id;
    });
  }

  async syncTrip(tripId, d) {
    // Web admin xóa mềm chuyến (isDeleted): trong SQL coi như đã xóa (status CANCELLED, giống khi tài liệu bị xóa).
    if (d.isDeleted === true) return this.removeByKey('trips', tripId);
    const row = map.trip(tripId, d);
    row.created_by_id = await this.ensureUser(d.createdBy || `unknown-${tripId}`);
    const id = await this.mapped('trips', tripId);
    const clash = await this.db.query('SELECT trip_id FROM dbo.trips WHERE trip_code = @code AND trip_id <> @id', {
      code: row.trip_code,
      id: id || 0,
    });
    if (clash.length) row.trip_code = `${row.trip_code.slice(0, 13)}-${tripId.slice(0, 6)}`;
    return this.save(this.db, 'trips', 'trip_id', tripId, row);
  }

  async syncMember(tripId, uid, d) {
    const tripSqlId = await this.ensureTrip(tripId);
    const userId = await this.ensureUser(uid);
    const users = await this.db.query('SELECT full_name FROM dbo.users WHERE user_id = @userId', { userId });
    const row = { trip_id: tripSqlId, user_id: userId, ...map.member(d, users[0]?.full_name) };
    return this.save(this.db, 'trip_members', 'trip_member_id', `${tripId}/${uid}`, row, ['trip_id', 'user_id']);
  }

  async syncActivity(tripId, activityId, d) {
    const row = {
      trip_id: await this.ensureTrip(tripId),
      place_id: await this.ensurePlace(d.placeId),
      ...map.activity(d),
    };
    return this.save(this.db, 'trip_activities', 'activity_id', `${tripId}/${activityId}`, row);
  }

  async syncExpense(tripId, expenseId, d) {
    const key = `${tripId}/${expenseId}`;
    const data = map.expense(d);
    if (!data) return this.removeByKey('expenses', key);
    const tripSqlId = await this.ensureTrip(tripId);
    const payer = await this.ensureMember(tripId, data.payer);
    const splits = [];
    for (const [uid, amount] of data.splits) splits.push([await this.ensureMember(tripId, uid), amount]);
    const categories = await this.db.query('SELECT category_id FROM dbo.categories WHERE name = @name', { name: data.category });
    if (!categories.length) throw new Error('Thiếu danh mục: hãy chạy 03_sync_procs_seed.sql');

    return this.db.transaction(async (tx) => {
      const row = { trip_id: tripSqlId, payer_member_id: payer, category_id: Number(categories[0].category_id), ...data.row };
      const id = await this.save(tx, 'expenses', 'expense_id', key, row);
      await tx.query('DELETE FROM dbo.expense_splits WHERE expense_id = @id', { id });
      for (const [memberId, amount] of splits) {
        await tx.query('INSERT INTO dbo.expense_splits (expense_id, member_id, split_amount) VALUES (@id, @memberId, @amount)', {
          id,
          memberId,
          amount,
        });
      }
      return id;
    });
  }

  async syncSettlement(tripId, settlementId, d) {
    const key = `${tripId}/${settlementId}`;
    const data = map.settlement(d);
    if (!data) return this.removeByKey('settlements', key);
    const row = {
      trip_id: await this.ensureTrip(tripId),
      from_member_id: await this.ensureMember(tripId, data.from),
      to_member_id: await this.ensureMember(tripId, data.to),
      ...data.row,
    };
    return this.save(this.db, 'settlement_transactions', 'settlement_id', key, row);
  }

  async syncPoll(tripId, pollId, d) {
    const key = `${tripId}/${pollId}`;
    const data = map.poll(d);
    const tripSqlId = await this.ensureTrip(tripId);
    const createdBy = await this.ensureMember(tripId, data.createdBy);
    const options = [];
    for (const option of data.options) options.push({ ...option, memberId: await this.ensureMember(tripId, option.addedBy) });

    return this.db.transaction(async (tx) => {
      const id = await this.save(tx, 'polls', 'poll_id', key, { trip_id: tripSqlId, created_by_member_id: createdBy, ...data.row });
      const kept = [];
      for (const option of options) {
        const row = { poll_id: id, added_by_member_id: option.memberId, ...option.row };
        kept.push(await this.save(tx, 'poll_options', 'option_id', `${key}/${option.id}`, row));
      }
      const current = await tx.query('SELECT option_id FROM dbo.poll_options WHERE poll_id = @id', { id });
      for (const { option_id: optionId } of current) {
        if (!kept.includes(Number(optionId))) await tx.query('DELETE FROM dbo.poll_options WHERE option_id = @optionId', { optionId });
      }
      return id;
    });
  }

  async syncVote(tripId, pollId, uid, d) {
    const pollKey = `${tripId}/${pollId}`;
    let pollSqlId = await this.mapped('polls', pollKey);
    let optionId = await this.mapped('poll_options', `${pollKey}/${d.optionId}`);
    if (!pollSqlId || !optionId) {
      const doc = await this.source.get(`trips/${tripId}/polls/${pollId}`);
      if (!doc) throw new Error(`Không thấy bình chọn ${pollKey}`);
      pollSqlId = await this.syncPoll(tripId, pollId, doc.data);
      optionId = await this.mapped('poll_options', `${pollKey}/${d.optionId}`);
    }
    if (!optionId) throw new Error(`Phiếu trỏ tới lựa chọn không còn: ${d.optionId}`);
    const row = { poll_id: pollSqlId, option_id: optionId, member_id: await this.ensureMember(tripId, uid), voted_at: map.millis(d.votedAt) };
    return this.save(this.db, 'poll_votes', 'vote_id', `${pollKey}/${uid}`, row, ['poll_id', 'member_id']);
  }

  async syncPrepConfig(tripId, uid, d) {
    const row = { trip_id: await this.ensureTrip(tripId), user_id: await this.ensureUser(uid), ...map.prepConfig(d) };
    return this.save(this.db, 'prep_configs', 'prep_config_id', `${tripId}/${uid}`, row, ['trip_id', 'user_id']);
  }

  async syncAlarm(tripId, alarmId, d) {
    const key = `${tripId}/${alarmId}`;
    const data = map.alarm(d);
    if (!data) return this.removeByKey('alarms', key);
    const row = { trip_id: await this.ensureTrip(tripId), user_id: await this.ensureUser(data.userId), ...data.row };
    return this.save(this.db, 'trip_alarms', 'alarm_id', key, row, ['trip_id', 'user_id', 'day_index']);
  }

  async syncFavorite(uid, placeId, d) {
    const placeSqlId = await this.ensurePlace(placeId);
    if (!placeSqlId) return null;
    const row = { user_id: await this.ensureUser(uid), place_id: placeSqlId, saved_at: map.millis(d.savedAt) };
    return this.save(this.db, 'favorite_places', 'favorite_id', `${uid}/${placeId}`, row, ['user_id', 'place_id']);
  }

  async syncReview(placeId, uid, d) {
    const key = `${placeId}/${uid}`;
    const review = map.review(d);
    if (!review) return this.removeByKey('reviews', key);
    const placeSqlId = await this.ensurePlace(placeId);
    if (!placeSqlId) return null;
    const row = { place_id: placeSqlId, user_id: await this.ensureUser(uid), ...review };
    return this.save(this.db, 'place_reviews', 'review_id', key, row);
  }
}

module.exports = { Mirror, KINDS, keyOf };
