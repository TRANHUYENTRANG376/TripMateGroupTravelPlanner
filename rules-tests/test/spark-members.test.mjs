// CHẾ ĐỘ SPARK (S1): tham gia, duyệt, từ chối, rời nhóm chạy trong app (không Cloud Functions).
// Chạy: npm run test:emulator (Firebase CLI + Java 21 trở lên).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  arrayRemove, arrayUnion, collection, doc, getDoc, getDocs, serverTimestamp, setDoc, Timestamp, updateDoc, writeBatch,
} from 'firebase/firestore';
import { as, createEnv, seed, LEADER, MEMBER, OTHER_MEMBER, PENDING, STRANGER, TRIP } from './helpers.mjs';

let env;
const tripPath = `trips/${TRIP}`;
const memberPath = (uid) => `${tripPath}/members/${uid}`;

/** Yêu cầu tham gia hợp lệ như app ghi (thông tin ngân hàng tự chép từ hồ sơ của chính mình). */
const joinRequest = (overrides = {}) => ({
  nickname: 'Lạ',
  role: 'MEMBER',
  subRole: null,
  joinStatus: 'PENDING',
  isActive: false,
  joinedAt: Timestamp.now(),
  leftAt: null,
  bankCode: '970422',
  bankAccountNo: '0123456789',
  bankAccountName: 'NGUOI LA',
  avatarUrl: null,
  ...overrides,
});

function approveBatch(db, uid) {
  const b = writeBatch(db);
  b.update(doc(db, memberPath(uid)), { joinStatus: 'APPROVED', isActive: true, leftAt: null });
  b.update(doc(db, tripPath), { memberIds: arrayUnion(uid), updatedAt: serverTimestamp() });
  return b;
}

function leaveBatch(db, uid) {
  const b = writeBatch(db);
  b.update(doc(db, memberPath(uid)), { isActive: false, leftAt: serverTimestamp() });
  b.update(doc(db, tripPath), { memberIds: arrayRemove(uid), updatedAt: serverTimestamp() });
  return b;
}

before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

describe('S1 tripCodes', () => {
  test('Trưởng nhóm đổi tripName được; thành viên đổi, đổi tripId hoặc xóa bị từ chối', async () => {
    const code = (uid) => doc(as(env, uid).db, 'tripCodes/TRIP-AB12');
    await assertSucceeds(updateDoc(code(LEADER), { tripName: 'Đà Nẵng mới' }));
    await assertFails(updateDoc(code(MEMBER), { tripName: 'Hack' }));
    await assertFails(updateDoc(code(LEADER), { tripId: 'other' }));
    const { deleteDoc } = await import('firebase/firestore');
    await assertFails(deleteDoc(code(LEADER)));
  });

  test('Tạo mã kèm tripName cùng lúc tạo chuyến được; thêm trường lạ bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    const trip = { title: 'Huế', createdBy: STRANGER, memberIds: [STRANGER], status: 'PLANNING',
      startDate: Timestamp.fromMillis(Date.UTC(2026, 11, 20)), endDate: Timestamp.fromMillis(Date.UTC(2026, 11, 22)) };
    const ok = writeBatch(db);
    ok.set(doc(db, 'trips/t2'), { ...trip, tripCode: 'TRIP-HUE1' });
    ok.set(doc(db, 'tripCodes/TRIP-HUE1'), { tripId: 't2', tripName: 'Huế', createdAt: Timestamp.now() });
    await assertSucceeds(ok.commit());
    const bad = writeBatch(db);
    bad.set(doc(db, 'trips/t3'), { ...trip, tripCode: 'TRIP-HUE2' });
    bad.set(doc(db, 'tripCodes/TRIP-HUE2'), { tripId: 't3', tripName: 'Huế', memberIds: [STRANGER] });
    await assertFails(bad.commit());
  });
});

describe('S1 xin tham gia', () => {
  test('Tự tạo yêu cầu PENDING cho chính mình được', async () => {
    const { db } = as(env, STRANGER);
    await assertSucceeds(setDoc(doc(db, memberPath(STRANGER)), joinRequest()));
  });

  test('Tạo cho uid khác, tự đặt APPROVED, isActive = true hoặc role LEADER bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, memberPath('someoneElse')), joinRequest()));
    await assertFails(setDoc(doc(db, memberPath(STRANGER)), joinRequest({ joinStatus: 'APPROVED' })));
    await assertFails(setDoc(doc(db, memberPath(STRANGER)), joinRequest({ isActive: true })));
    await assertFails(setDoc(doc(db, memberPath(STRANGER)), joinRequest({ role: 'LEADER' })));
    await assertFails(setDoc(doc(db, memberPath(STRANGER)), joinRequest({ extra: 1 })));
  });

  test('Xin vào chuyến đã hủy bị từ chối; khách chưa đăng nhập bị từ chối', async () => {
    await env.withSecurityRulesDisabled((ctx) => updateDoc(doc(ctx.firestore(), tripPath), { status: 'CANCELLED' }));
    await assertFails(setDoc(doc(as(env, STRANGER).db, memberPath(STRANGER)), joinRequest()));
    await assertFails(setDoc(doc(as(env, null).db, memberPath(STRANGER)), joinRequest()));
  });

  test('Thành viên đang hoạt động không tự đặt lại PENDING; PENDING không tự duyệt mình', async () => {
    await assertFails(setDoc(doc(as(env, MEMBER).db, memberPath(MEMBER)), joinRequest()));
    await assertFails(updateDoc(doc(as(env, PENDING).db, memberPath(PENDING)), { joinStatus: 'APPROVED', isActive: true }));
    await assertFails(approveBatch(as(env, PENDING).db, PENDING).commit());
  });

  test('PENDING không đọc được dữ liệu chuyến, không bỏ phiếu, không tạo khoản chi', async () => {
    const { db } = as(env, PENDING);
    await assertFails(getDoc(doc(db, tripPath)));
    await assertFails(getDocs(collection(db, `${tripPath}/activities`)));
    await assertFails(getDocs(collection(db, `${tripPath}/expenses`)));
    await assertFails(getDocs(collection(db, `${tripPath}/members`)));
    await assertFails(setDoc(doc(db, `${tripPath}/polls/open/votes/${PENDING}`), { optionId: 'o1', votedAt: Timestamp.now() }));
    await assertFails(setDoc(doc(db, `${tripPath}/expenses/xp`), {
      payerId: PENDING, title: 'x', amount: 1000, createdBy: PENDING, splits: { [PENDING]: 1000 },
    }));
  });

  test('Khoản chi không được chia cho người PENDING (không có trong memberIds)', async () => {
    const { db } = as(env, MEMBER);
    const base = { payerId: MEMBER, title: 'Taxi', amount: 200000, createdBy: MEMBER };
    await assertFails(setDoc(doc(db, `${tripPath}/expenses/x1`), { ...base, splits: { [MEMBER]: 100000, [PENDING]: 100000 } }));
    await assertSucceeds(setDoc(doc(db, `${tripPath}/expenses/x2`), { ...base, splits: { [MEMBER]: 100000, [LEADER]: 100000 } }));
  });
});

describe('S1 duyệt và từ chối', () => {
  test('Trưởng nhóm duyệt bằng một batch (member + memberIds) được; sau đó người mới đọc được chuyến', async () => {
    await assertSucceeds(approveBatch(as(env, LEADER).db, PENDING).commit());
    await assertSucceeds(getDoc(doc(as(env, PENDING).db, tripPath)));
  });

  test('Duyệt thiếu một nửa batch, thêm 2 uid hoặc do thành viên thường làm đều bị từ chối', async () => {
    const leader = as(env, LEADER).db;
    await assertFails(updateDoc(doc(leader, memberPath(PENDING)), { joinStatus: 'APPROVED', isActive: true, leftAt: null }));
    await assertFails(updateDoc(doc(leader, tripPath), { memberIds: arrayUnion(PENDING) }));
    const two = writeBatch(leader);
    two.update(doc(leader, memberPath(PENDING)), { joinStatus: 'APPROVED', isActive: true, leftAt: null });
    two.update(doc(leader, tripPath), { memberIds: arrayUnion(PENDING, STRANGER) });
    await assertFails(two.commit());
    await assertFails(approveBatch(as(env, MEMBER).db, PENDING).commit());
  });

  test('Không duyệt được người không ở trạng thái PENDING (người lạ chưa xin)', async () => {
    const leader = as(env, LEADER).db;
    const b = writeBatch(leader);
    b.set(doc(leader, memberPath(STRANGER)), joinRequest({ joinStatus: 'APPROVED', isActive: true }));
    b.update(doc(leader, tripPath), { memberIds: arrayUnion(STRANGER) });
    await assertFails(b.commit());
  });

  test('Trưởng nhóm từ chối được; thành viên thường từ chối bị từ chối', async () => {
    await assertFails(updateDoc(doc(as(env, MEMBER).db, memberPath(PENDING)), { joinStatus: 'REJECTED', isActive: false }));
    await assertSucceeds(updateDoc(doc(as(env, LEADER).db, memberPath(PENDING)), { joinStatus: 'REJECTED', isActive: false }));
  });

  test('Bị từ chối thì xin lại về PENDING được, không tự đặt APPROVED', async () => {
    await env.withSecurityRulesDisabled((ctx) =>
      updateDoc(doc(ctx.firestore(), memberPath(PENDING)), { joinStatus: 'REJECTED' }));
    const { db } = as(env, PENDING);
    await assertFails(setDoc(doc(db, memberPath(PENDING)), joinRequest({ joinStatus: 'APPROVED', isActive: true })));
    await assertSucceeds(setDoc(doc(db, memberPath(PENDING)), joinRequest({ nickname: 'Duy' })));
  });
});

describe('S1 rời nhóm', () => {
  test('Thành viên tự rời bằng một batch được; sau đó không đọc được chuyến nữa', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(leaveBatch(db, MEMBER).commit());
    await assertFails(getDoc(doc(db, tripPath)));
    await assertSucceeds(getDoc(doc(db, memberPath(MEMBER))));
  });

  test('Rời thiếu một nửa batch hoặc gỡ người khác bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    await assertFails(updateDoc(doc(db, memberPath(MEMBER)), { isActive: false, leftAt: Timestamp.now() }));
    await assertFails(updateDoc(doc(db, tripPath), { memberIds: arrayRemove(MEMBER) }));
    const other = writeBatch(db);
    other.update(doc(db, memberPath(OTHER_MEMBER)), { isActive: false, leftAt: Timestamp.now() });
    other.update(doc(db, tripPath), { memberIds: arrayRemove(OTHER_MEMBER) });
    await assertFails(other.commit());
  });

  test('Trưởng nhóm (trưởng duy nhất) không rời được', async () => {
    await assertFails(leaveBatch(as(env, LEADER).db, LEADER).commit());
  });

  test('Đã rời thì xin tham gia lại về PENDING được', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(leaveBatch(db, MEMBER).commit());
    await assertSucceeds(setDoc(doc(db, memberPath(MEMBER)), joinRequest({ nickname: 'Khuyên' })));
  });
});
