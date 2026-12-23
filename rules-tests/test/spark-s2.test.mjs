// S2: không xóa chuyến từ client và vá lỗ hổng Rules (trips, alarms, users, phoneIndex).
// Chạy: npm run test:emulator (Firebase CLI + Java 21 trở lên).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { arrayUnion, deleteDoc, doc, serverTimestamp, setDoc, Timestamp, updateDoc, writeBatch } from 'firebase/firestore';
import { as, createEnv, seed, LEADER, MEMBER, STRANGER, TRIP } from './helpers.mjs';

let env;
const tripPath = `trips/${TRIP}`;
const PHONE = '0901234567'; // seed: phoneIndex của LEADER
const NEW_PHONE = '0987654321';

const profile = (overrides = {}) => ({
  email: 'a@tripmate.test', phoneNumber: null, fullName: 'A', avatarUrl: null, bankCode: null,
  bankAccountNo: null, bankAccountName: null, fcmTokens: [], createdAt: Timestamp.now(), updatedAt: Timestamp.now(),
  ...overrides,
});

async function seedProfile(uid, data) {
  await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), `users/${uid}`), data));
}

before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

describe('S2 trips', () => {
  test('Trưởng nhóm hủy chuyến được, không xóa hẳn được, không đặt status lạ', async () => {
    const trip = doc(as(env, LEADER).db, tripPath);
    await assertFails(deleteDoc(trip));
    await assertFails(updateDoc(trip, { status: 'ONGOING' }));
    await assertSucceeds(updateDoc(trip, { status: 'CANCELLED', updatedAt: serverTimestamp() }));
  });

  test('Trưởng nhóm không sửa được tripCode, aiGenerateDate, aiGenerateCount', async () => {
    const trip = doc(as(env, LEADER).db, tripPath);
    await assertFails(updateDoc(trip, { tripCode: 'TRIP-ZZ99' }));
    await assertFails(updateDoc(trip, { aiGenerateDate: '2026-12-13' }));
    await assertFails(updateDoc(trip, { aiGenerateCount: 0 }));
    await assertSucceeds(updateDoc(trip, { title: 'Tên mới', preferredTopics: ['BEACH'] }));
  });
});

describe('S2 alarms', () => {
  const alarmId = `${MEMBER}_1`;
  const alarm = (overrides = {}) => ({ userId: MEMBER, dayIndex: 1, wakeUpTimeMin: 348, ...overrides });

  test('dayIndex phải là số nguyên >= 1 và không đổi được khi sửa', async () => {
    const { db } = as(env, MEMBER);
    const path = `${tripPath}/alarms`;
    await assertFails(setDoc(doc(db, `${path}/${MEMBER}_0`), alarm({ dayIndex: 0 })));
    await assertFails(setDoc(doc(db, `${path}/${alarmId}`), alarm({ dayIndex: '1' })));
    await assertSucceeds(setDoc(doc(db, `${path}/${alarmId}`), alarm()));
    await assertSucceeds(setDoc(doc(db, `${path}/${alarmId}`), alarm({ wakeUpTimeMin: 360 })));
    await assertFails(updateDoc(doc(db, `${path}/${alarmId}`), { dayIndex: 2 }));
  });
});

describe('S2 users và phoneIndex', () => {
  test('Tạo hồ sơ hợp lệ được; trường lạ hoặc sai kiểu bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    const me = doc(db, `users/${STRANGER}`);
    await assertFails(setDoc(me, profile({ role: 'ADMIN' })));
    await assertFails(setDoc(me, profile({ fullName: 1 })));
    await assertFails(setDoc(me, profile({ fcmTokens: 'x' })));
    await assertSucceeds(setDoc(me, profile()));
  });

  test('Ghi token bằng merge khi chưa có hồ sơ được, sau đó tạo hồ sơ đầy đủ được', async () => {
    const me = doc(as(env, STRANGER).db, `users/${STRANGER}`);
    await assertSucceeds(setDoc(me, { fcmTokens: arrayUnion('t1') }, { merge: true }));
    await assertSucceeds(setDoc(me, profile()));
  });

  test('Không đổi được email, createdAt; không xóa hồ sơ', async () => {
    await seedProfile(MEMBER, profile());
    const me = doc(as(env, MEMBER).db, `users/${MEMBER}`);
    await assertFails(updateDoc(me, { email: 'b@tripmate.test' }));
    await assertFails(updateDoc(me, { createdAt: Timestamp.fromMillis(0) }));
    await assertFails(deleteDoc(me));
    await assertSucceeds(updateDoc(me, { fullName: 'B', updatedAt: serverTimestamp() }));
  });

  test('Đăng ký: hồ sơ + phoneIndex trong một batch được; thiếu phoneIndex bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, `users/${STRANGER}`), profile({ phoneNumber: NEW_PHONE })));
    const batch = writeBatch(db);
    batch.set(doc(db, `users/${STRANGER}`), profile({ phoneNumber: NEW_PHONE }));
    batch.set(doc(db, `phoneIndex/${NEW_PHONE}`), { uid: STRANGER });
    await assertSucceeds(batch.commit());
  });

  test('Đổi SĐT: cập nhật hồ sơ, tạo chỉ mục mới, xóa chỉ mục cũ trong một batch', async () => {
    await seedProfile(LEADER, profile({ phoneNumber: PHONE }));
    const { db } = as(env, LEADER);
    const batch = writeBatch(db);
    batch.update(doc(db, `users/${LEADER}`), { phoneNumber: NEW_PHONE, updatedAt: serverTimestamp() });
    batch.set(doc(db, `phoneIndex/${NEW_PHONE}`), { uid: LEADER });
    batch.delete(doc(db, `phoneIndex/${PHONE}`));
    await assertSucceeds(batch.commit());
  });

  test('Đổi sang số người khác giữ, xóa chỉ mục người khác hoặc chỉ mục đang dùng bị từ chối', async () => {
    await seedProfile(MEMBER, profile());
    await seedProfile(LEADER, profile({ phoneNumber: PHONE }));
    const member = as(env, MEMBER).db;
    await assertFails(updateDoc(doc(member, `users/${MEMBER}`), { phoneNumber: PHONE }));
    await assertFails(deleteDoc(doc(member, `phoneIndex/${PHONE}`)));
    await assertFails(deleteDoc(doc(as(env, LEADER).db, `phoneIndex/${PHONE}`)));
  });
});
