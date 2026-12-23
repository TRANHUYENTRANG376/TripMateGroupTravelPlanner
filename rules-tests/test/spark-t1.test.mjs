// T1: dayIndex của báo thức không vượt số ngày chuyến; client không ghi được aiGenerateDate/aiGenerateCount.
// Chạy: npm run test:emulator (Firebase CLI + Java 21 trở lên).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { deleteDoc, doc, setDoc, Timestamp, updateDoc, writeBatch } from 'firebase/firestore';
import { as, createEnv, seed, tripData, LEADER, MEMBER, STRANGER, TRIP } from './helpers.mjs';

let env;
const tripPath = `trips/${TRIP}`;
const alarmPath = (day) => `${tripPath}/alarms/${MEMBER}_${day}`;
const alarm = (day, overrides = {}) => ({ userId: MEMBER, dayIndex: day, wakeUpTimeMin: 348, isEnabled: true, ...overrides });
// Như app ghi: 00:00 giờ Việt Nam (UTC+7).
const vnDay = (day) => Timestamp.fromMillis(Date.UTC(2026, 11, day - 1, 17));

async function setTrip(fields) {
  await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), tripPath), fields));
}

before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

describe('T1 alarms.dayIndex theo số ngày chuyến', () => {
  test('Chuyến 5 ngày: ngày 5 tạo được, ngày 6 và 99 bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, alarmPath(5)), alarm(5)));
    await assertFails(setDoc(doc(db, alarmPath(6)), alarm(6)));
    await assertFails(setDoc(doc(db, alarmPath(99)), alarm(99)));
  });

  test('Ngày lưu dạng 00:00 giờ Việt Nam và chuyến 1 ngày tính đúng', async () => {
    await setTrip({ startDate: vnDay(20), endDate: vnDay(20) });
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, alarmPath(1)), alarm(1)));
    await assertFails(setDoc(doc(db, alarmPath(2)), alarm(2)));
  });

  test('Rút ngắn chuyến: báo thức cũ ngoài phạm vi vẫn tắt được, không tạo thêm được', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, alarmPath(5)), alarm(5)));
    await setTrip({ endDate: Timestamp.fromMillis(Date.UTC(2026, 11, 22)) });
    await assertSucceeds(updateDoc(doc(db, alarmPath(5)), { isEnabled: false }));
    await assertFails(setDoc(doc(db, alarmPath(4)), alarm(4)));
  });
});

const actPath = (id) => `${tripPath}/activities/${id}`;
const activity = (day, overrides = {}) => ({ dayIndex: day, orderIndex: 1, title: 'Biển Mỹ Khê', startTimeMin: 450, ...overrides });

describe('activities.dayIndex theo số ngày chuyến', () => {
  test('Chuyến 5 ngày: tạo ngày 5 được, ngày 6 bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, actPath('a5')), activity(5)));
    await assertFails(setDoc(doc(db, actPath('a6')), activity(6)));
  });

  test('Đổi sang ngày ngoài phạm vi bị từ chối, đổi trong phạm vi được', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, actPath('a')), activity(2)));
    await assertFails(updateDoc(doc(db, actPath('a')), { dayIndex: 6 }));
    await assertSucceeds(updateDoc(doc(db, actPath('a')), { dayIndex: 4 }));
  });

  test('Rút ngắn chuyến: hoạt động cũ ngoài phạm vi vẫn sửa giờ và xóa được', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, actPath('old')), activity(5)));
    await setTrip({ endDate: Timestamp.fromMillis(Date.UTC(2026, 11, 22)) });
    await assertSucceeds(updateDoc(doc(db, actPath('old')), { startTimeMin: 480 }));
    await assertFails(setDoc(doc(db, actPath('new')), activity(5)));
    await assertSucceeds(deleteDoc(doc(db, actPath('old'))));
  });

  test('Batch lịch trình AI: một phần tử vượt số ngày làm hỏng cả batch', async () => {
    const { db } = as(env, LEADER);
    const ok = writeBatch(db);
    [1, 2, 5].forEach((d) => ok.set(doc(db, actPath('g' + d)), activity(d)));
    await assertSucceeds(ok.commit());
    const bad = writeBatch(db);
    [1, 6].forEach((d) => bad.set(doc(db, actPath('h' + d)), activity(d)));
    await assertFails(bad.commit());
  });
});

describe('T1 bộ đếm AI', () => {
  test('Trưởng nhóm không sửa được aiGenerateDate, aiGenerateCount (kể cả tăng dần)', async () => {
    await setTrip({ aiGenerateDate: '2026-12-14', aiGenerateCount: 1 });
    const trip = doc(as(env, LEADER).db, tripPath);
    await assertFails(updateDoc(trip, { aiGenerateCount: 2 }));
    await assertFails(updateDoc(trip, { aiGenerateCount: 0 }));
    await assertFails(updateDoc(trip, { aiGenerateDate: '2026-12-15' }));
    await assertSucceeds(updateDoc(trip, { title: 'Tên mới' }));
  });

  test('Không tạo chuyến kèm sẵn bộ đếm AI', async () => {
    const { db } = as(env, STRANGER);
    const mine = (extra) => tripData({ createdBy: STRANGER, memberIds: [STRANGER], ...extra });
    await assertFails(setDoc(doc(db, 'trips/t1'), mine({ aiGenerateCount: 0 })));
    await assertFails(setDoc(doc(db, 'trips/t2'), mine({ aiGenerateDate: null })));
    const batch = writeBatch(db);
    batch.set(doc(db, 'trips/t3'), mine({}));
    batch.set(doc(db, `trips/t3/members/${STRANGER}`), { nickname: 'A', role: 'LEADER', joinStatus: 'APPROVED', isActive: true });
    await assertSucceeds(batch.commit());
  });
});
