// Ảnh đại diện lưu Firestore avatars/{uid} (gói Spark): chỉ chủ tài khoản ghi, người đã đăng nhập đọc được.
// Chạy: npm run test:emulator (Firebase CLI + Java 21 trở lên).
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { deleteDoc, doc, getDoc, serverTimestamp, setDoc } from 'firebase/firestore';
import { as, createEnv, seed, LEADER, MEMBER, STRANGER } from './helpers.mjs';

let env;
const avatar = (overrides = {}) => ({ data: 'A'.repeat(1000), mime: 'image/jpeg', updatedAt: serverTimestamp(), ...overrides });

before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

describe('avatars/{uid}', () => {
  test('Chủ tài khoản ghi được ảnh hợp lệ của mình, không ghi được ảnh người khác', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, `avatars/${MEMBER}`), avatar()));
    await assertSucceeds(setDoc(doc(db, `avatars/${MEMBER}`), avatar({ data: 'B'.repeat(80000) })));
    await assertFails(setDoc(doc(db, `avatars/${LEADER}`), avatar()));
  });

  test('Sai kiểu, quá lớn, trường lạ hoặc sai định dạng bị từ chối', async () => {
    const { db } = as(env, MEMBER);
    const ref = doc(db, `avatars/${MEMBER}`);
    await assertFails(setDoc(ref, avatar({ data: 'C'.repeat(90001) })));
    await assertFails(setDoc(ref, avatar({ data: '' })));
    await assertFails(setDoc(ref, avatar({ data: 123 })));
    await assertFails(setDoc(ref, avatar({ mime: 'image/png' })));
    await assertFails(setDoc(ref, avatar({ owner: MEMBER })));
  });

  test('Người đã đăng nhập đọc được, chưa đăng nhập thì không; chỉ chủ tài khoản xóa', async () => {
    await assertSucceeds(setDoc(doc(as(env, MEMBER).db, `avatars/${MEMBER}`), avatar()));
    await assertSucceeds(getDoc(doc(as(env, STRANGER).db, `avatars/${MEMBER}`)));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), `avatars/${MEMBER}`)));
    await assertFails(deleteDoc(doc(as(env, LEADER).db, `avatars/${MEMBER}`)));
    await assertSucceeds(deleteDoc(doc(as(env, MEMBER).db, `avatars/${MEMBER}`)));
  });
});
