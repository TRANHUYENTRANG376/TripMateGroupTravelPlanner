// Web admin: khóa tài khoản bằng users/{uid}.disabled (chỉ Admin SDK ghi được, nên test ghi bằng quyền quản trị).
// Chạy: npm run test:emulator (Firebase CLI + Java 21 trở lên).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, Timestamp, updateDoc } from 'firebase/firestore';
import { as, createEnv, seed, tripData, LEADER, MEMBER, STRANGER } from './helpers.mjs';

let env;
const profile = { email: 'a@tripmate.test', fullName: 'Người A', createdAt: Timestamp.now(), updatedAt: Timestamp.now() };
const newTrip = (uid) => tripData({ createdBy: uid, memberIds: [uid], tripCode: 'TRIP-ZZ99' });

before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

async function adminWrite(path, data) {
  await env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), path), data, { merge: true }));
}

describe('Khóa tài khoản từ web admin', () => {
  test('Client không tự ghi hoặc gỡ cờ disabled, cũng không tự đặt quyền admin', async () => {
    await adminWrite(`users/${STRANGER}`, profile);
    const { db } = as(env, STRANGER);
    await assertFails(updateDoc(doc(db, `users/${STRANGER}`), { disabled: true }));
    await assertFails(updateDoc(doc(db, `users/${STRANGER}`), { isAdmin: true }));
    await adminWrite(`users/${STRANGER}`, { disabled: true });
    await assertFails(updateDoc(doc(db, `users/${STRANGER}`), { disabled: false }));
  });

  test('Tài khoản bị khóa vẫn đọc được hồ sơ của mình (để app biết mà đăng xuất)', async () => {
    await adminWrite(`users/${STRANGER}`, { ...profile, disabled: true });
    const { db } = as(env, STRANGER);
    const snap = await assertSucceeds(getDoc(doc(db, `users/${STRANGER}`)));
    if (snap.data().disabled !== true) throw new Error('thiếu cờ disabled');
  });

  test('Bình thường tạo chuyến được; bị khóa thì không', async () => {
    await adminWrite(`users/${STRANGER}`, profile);
    const { db } = as(env, STRANGER);
    await assertSucceeds(setDoc(doc(db, 'trips/new1'), newTrip(STRANGER)));
    await adminWrite(`users/${STRANGER}`, { disabled: true });
    await assertFails(setDoc(doc(db, 'trips/new2'), newTrip(STRANGER)));
  });

  test('Bị khóa thì không xin tham gia chuyến được', async () => {
    const join = { nickname: 'A', role: 'MEMBER', subRole: null, joinStatus: 'PENDING', isActive: false, joinedAt: Timestamp.now(), leftAt: null };
    await adminWrite(`users/${STRANGER}`, { ...profile, disabled: true });
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, `trips/trip1/members/${STRANGER}`), join));
    await adminWrite(`users/${STRANGER}`, { disabled: false });
    await assertSucceeds(setDoc(doc(db, `trips/trip1/members/${STRANGER}`), join));
  });

  test('Tài khoản chưa có hồ sơ (Google đăng nhập lần đầu) không bị coi là khóa', async () => {
    const { db } = as(env, 'newbie');
    await assertSucceeds(setDoc(doc(db, 'trips/new3'), newTrip('newbie')));
  });
});

describe('Web admin: mã mời bị vô hiệu hóa và chuyến xóa mềm', () => {
  const join = { nickname: 'A', role: 'MEMBER', subRole: null, joinStatus: 'PENDING', isActive: false, joinedAt: Timestamp.now(), leftAt: null };

  test('Mã mời bị vô hiệu hóa (joinDisabled) thì không xin tham gia được, bật lại thì được', async () => {
    await adminWrite('trips/trip1', { joinDisabled: true });
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, `trips/trip1/members/${STRANGER}`), join));
    await adminWrite('trips/trip1', { joinDisabled: false });
    await assertSucceeds(setDoc(doc(db, `trips/trip1/members/${STRANGER}`), join));
  });

  test('Chuyến xóa mềm (isDeleted) không nhận người mới', async () => {
    await adminWrite('trips/trip1', { isDeleted: true });
    const { db } = as(env, STRANGER);
    await assertFails(setDoc(doc(db, `trips/trip1/members/${STRANGER}`), join));
  });

  test('Trưởng nhóm không tự đặt joinDisabled, isDeleted, deletedAt khi sửa hoặc tạo chuyến', async () => {
    const { db } = as(env, LEADER);
    for (const f of [{ joinDisabled: true }, { isDeleted: true }, { deletedAt: Timestamp.now() }]) {
      await assertFails(updateDoc(doc(db, 'trips/trip1'), f));
    }
    const s = as(env, STRANGER).db;
    await assertFails(setDoc(doc(s, 'trips/new9'), { ...newTrip(STRANGER), isDeleted: true }));
    await assertFails(setDoc(doc(s, 'trips/new10'), { ...newTrip(STRANGER), joinDisabled: true }));
  });
});
