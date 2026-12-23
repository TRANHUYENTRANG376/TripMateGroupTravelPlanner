// Bộ test Security Rules R-01 đến R-16 (DAC_TA_V7 Mục 7.5 và 12.9).
// Chạy: npm run test:emulator (cần Firebase CLI và Java cho Emulator).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, doc, getDoc, getDocs, query, setDoc, updateDoc, where, arrayUnion, Timestamp,
} from 'firebase/firestore';
import { deleteObject, ref } from 'firebase/storage';
import {
  as, createEnv, seed, tripData,
  LEADER, MEMBER, OTHER_MEMBER, PENDING, STRANGER, TRIP,
} from './helpers.mjs';

let env;
const tripPath = `trips/${TRIP}`;

before(async () => { env = await createEnv(); });
after(async () => { await env.cleanup(); });
beforeEach(async () => {
  await env.clearFirestore();
  await env.clearStorage();
  await seed(env);
});

describe('R-01 đến R-11 (Mục 7.5)', () => {
  test('R-01: người chưa đăng nhập đọc trips bị từ chối', async () => {
    const { db } = as(env, null);
    await assertFails(getDoc(doc(db, tripPath)));
  });

  test('R-02: người lạ (không có trong memberIds) đọc trips/{id} bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    await assertFails(getDoc(doc(db, tripPath)));
  });

  test('R-03: thành viên đã duyệt đọc trips/{id} và activities được phép', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(getDoc(doc(db, tripPath)));
    await assertSucceeds(getDoc(doc(db, `${tripPath}/activities/a1`)));
  });

  test('R-04: PENDING đọc members/{uid} của mình được; đọc trips bị từ chối', async () => {
    const { db } = as(env, PENDING);
    await assertSucceeds(getDoc(doc(db, `${tripPath}/members/${PENDING}`)));
    await assertFails(getDoc(doc(db, tripPath)));
  });

  test('R-05: thành viên sửa trips bị từ chối; Trưởng nhóm được nhưng không đổi memberIds, createdBy', async () => {
    await assertFails(updateDoc(doc(as(env, MEMBER).db, tripPath), { title: 'Đổi tên' }));
    const leaderDb = as(env, LEADER).db;
    await assertSucceeds(updateDoc(doc(leaderDb, tripPath), { title: 'Đổi tên' }));
    await assertFails(updateDoc(doc(leaderDb, tripPath), { memberIds: arrayUnion(STRANGER) }));
    await assertFails(updateDoc(doc(leaderDb, tripPath), { createdBy: MEMBER }));
  });

  test('R-06: thành viên tự đổi joinStatus hoặc role bị từ chối; đổi nickname được', async () => {
    const { db } = as(env, MEMBER);
    const me = doc(db, `${tripPath}/members/${MEMBER}`);
    await assertFails(updateDoc(me, { role: 'LEADER' }));
    await assertFails(updateDoc(me, { joinStatus: 'PENDING' })); // giá trị khác hiện tại để diff thật sự có joinStatus
    await assertFails(updateDoc(doc(as(env, PENDING).db, `${tripPath}/members/${PENDING}`), { joinStatus: 'APPROVED' }));
    await assertSucceeds(updateDoc(me, { nickname: 'Khuyên Ka', bankCode: 'VCB' }));
  });

  test('R-07: tạo phoneIndex đã tồn tại bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, 'phoneIndex/0901234567'), { uid: STRANGER }));
    await assertSucceeds(setDoc(doc(db, 'phoneIndex/0987654321'), { uid: STRANGER }));
  });

  // CHẾ ĐỘ SPARK (S1): V7 cấm đọc tripCodes; nay người đăng nhập được get đúng một mã, vẫn cấm list và khách.
  test('R-08 (Spark): get tripCodes được khi đăng nhập; list, khách đọc và tạo mã cho chuyến người khác bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(getDoc(doc(db, 'tripCodes/TRIP-AB12')));
    await assertFails(getDocs(collection(db, 'tripCodes')));
    await assertFails(getDoc(doc(as(env, null).db, 'tripCodes/TRIP-AB12')));
    await assertFails(setDoc(doc(db, 'tripCodes/TRIP-ZZ99'), { tripId: TRIP }));
  });

  test('R-09: tạo expense với amount <= 0 hoặc createdBy giả mạo bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    const base = { payerId: MEMBER, title: 'Taxi', createdBy: MEMBER, splits: {} };
    await assertFails(setDoc(doc(db, `${tripPath}/expenses/x0`), { ...base, amount: 0 }));
    await assertFails(setDoc(doc(db, `${tripPath}/expenses/x1`), { ...base, amount: -1000 }));
    await assertFails(setDoc(doc(db, `${tripPath}/expenses/x2`), { ...base, amount: 50000, createdBy: LEADER }));
    await assertSucceeds(setDoc(doc(db, `${tripPath}/expenses/x3`), { ...base, amount: 50000 }));
  });

  test('R-10: ghi votes khi poll CLOSED, quá deadlineAt hoặc dưới uid người khác bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    const vote = { optionId: 'o1' };
    await assertFails(setDoc(doc(db, `${tripPath}/polls/closed/votes/${MEMBER}`), vote));
    await assertFails(setDoc(doc(db, `${tripPath}/polls/expired/votes/${MEMBER}`), vote));
    await assertFails(setDoc(doc(db, `${tripPath}/polls/open/votes/${OTHER_MEMBER}`), vote));
    await assertSucceeds(setDoc(doc(db, `${tripPath}/polls/open/votes/${MEMBER}`), vote));
  });

  test('R-11: review rating 0 hoặc 6 và ghi trực tiếp vào places bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    const review = (rating) => ({ rating, comment: 'Đẹp', highlightTags: [] });
    await assertFails(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review(0)));
    await assertFails(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review(6)));
    await assertFails(updateDoc(doc(db, 'places/p1'), { ratingAvg: 5 }));
    await assertSucceeds(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review(5)));
  });
});

describe('R-12 đến R-16 (Mục 12.9)', () => {
  test('R-12: truy vấn trips có memberIds array-contains uid được; không có điều kiện bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(getDocs(query(collection(db, 'trips'), where('memberIds', 'array-contains', MEMBER))));
    await assertFails(getDocs(collection(db, 'trips')));
  });

  test('R-13: tạo alarms sai userId hoặc sai ID bị từ chối; đúng {uid}_{dayIndex} được', async () => {
    const { db } = as(env, MEMBER);
    const alarm = (userId, dayIndex) => ({ userId, dayIndex, wakeUpTimeMin: 348, isManual: false, isEnabled: true });
    await assertFails(setDoc(doc(db, `${tripPath}/alarms/${MEMBER}_1`), alarm(OTHER_MEMBER, 1)));
    await assertFails(setDoc(doc(db, `${tripPath}/alarms/${MEMBER}-1`), alarm(MEMBER, 1)));
    await assertFails(setDoc(doc(db, `${tripPath}/alarms/${MEMBER}_2`), alarm(MEMBER, 1)));
    await assertSucceeds(setDoc(doc(db, `${tripPath}/alarms/${MEMBER}_1`), alarm(MEMBER, 1)));
  });

  test('R-14: tạo hoặc xóa settlements bởi người không phải bên trả, bên nhận, Trưởng nhóm bị từ chối', async () => {
    const outsider = as(env, OTHER_MEMBER).db;
    await assertFails(setDoc(doc(outsider, `${tripPath}/settlements/s2`), { fromId: MEMBER, toId: LEADER, amount: 1000 }));
    await assertFails(deleteDoc(doc(outsider, `${tripPath}/settlements/s1`)));
    await assertSucceeds(deleteDoc(doc(as(env, MEMBER).db, `${tripPath}/settlements/s1`)));
  });

  test('R-15: thành viên thường chỉ sửa options khi poll OPEN và trước deadlineAt', async () => {
    const { db } = as(env, MEMBER);
    const option = { id: 'o2', title: 'Hải sản', addedBy: MEMBER };
    await assertSucceeds(updateDoc(doc(db, `${tripPath}/polls/open`), { options: [option] }));
    await assertFails(updateDoc(doc(db, `${tripPath}/polls/open`), { status: 'CLOSED' }));
    await assertFails(updateDoc(doc(db, `${tripPath}/polls/open`), { question: 'Sửa câu hỏi' }));
    await assertFails(updateDoc(doc(db, `${tripPath}/polls/closed`), { options: [option] }));
    await assertFails(updateDoc(doc(db, `${tripPath}/polls/expired`), { options: [option] }));
  });

  test('R-16: đổi createdBy expenses bị từ chối; xóa activities và xóa ảnh Storage được', async () => {
    const { db, storage } = as(env, MEMBER);
    await assertFails(updateDoc(doc(db, `${tripPath}/expenses/e1`), { createdBy: LEADER }));
    await assertSucceeds(deleteDoc(doc(db, `${tripPath}/activities/a1`)));
    await assertSucceeds(deleteObject(ref(storage, `trips/${TRIP}/receipts/r1.jpg`)));
  });
});

describe('Luồng client của Core (P2) khớp Rules', () => {
  test('Tạo chuyến: trips + tripCodes + members/{uid} LEADER trong một lần ghi', async () => {
    await env.clearFirestore();
    const { db } = as(env, STRANGER);
    const { writeBatch } = await import('firebase/firestore');
    const batch = writeBatch(db);
    batch.set(doc(db, 'trips/newTrip'), tripData({ createdBy: STRANGER, memberIds: [STRANGER], tripCode: 'TRIP-NEW1' }));
    batch.set(doc(db, 'tripCodes/TRIP-NEW1'), { tripId: 'newTrip' });
    batch.set(doc(db, `trips/newTrip/members/${STRANGER}`), { nickname: 'A', role: 'LEADER', joinStatus: 'APPROVED', isActive: true });
    await assertSucceeds(batch.commit());
  });

  test('Tạo chuyến với endDate trước startDate bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    const bad = tripData({
      createdBy: STRANGER,
      memberIds: [STRANGER],
      startDate: Timestamp.fromMillis(Date.UTC(2026, 11, 25)),
      endDate: Timestamp.fromMillis(Date.UTC(2026, 11, 20)),
    });
    await assertFails(setDoc(doc(db, 'trips/badTrip'), bad));
  });
});
