// Web admin bản 3: báo cáo vi phạm, đánh giá bị ẩn và khiếu nại, cấu hình chung.
import { after, before, beforeEach, describe, test } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { addDoc, collection, doc, getDoc, getDocs, serverTimestamp, setDoc, Timestamp, updateDoc } from 'firebase/firestore';
import { as, createEnv, seed, MEMBER, STRANGER } from './helpers.mjs';

let env;
before(async () => { env = await createEnv(); });
beforeEach(async () => { await env.clearFirestore(); await seed(env); });
after(async () => { await env?.cleanup(); });

const adminWrite = (path, data) =>
  env.withSecurityRulesDisabled((ctx) => setDoc(doc(ctx.firestore(), path), data, { merge: true }));
const review = { rating: 4, highlightTags: [], comment: 'Đẹp', authorName: 'A', createdAt: Timestamp.now() };
const report = (uid, extra = {}) => ({
  reporterUid: uid, targetType: 'REVIEW', targetId: `p1/${MEMBER}`, reason: 'Spam', status: 'OPEN',
  createdAt: serverTimestamp(), ...extra,
});

describe('Báo cáo vi phạm', () => {
  test('Người đăng nhập tạo được báo cáo của chính mình, không đọc, sửa, xóa được', async () => {
    const { db } = as(env, STRANGER);
    const ref = await assertSucceeds(addDoc(collection(db, 'reports'), report(STRANGER)));
    await assertFails(getDoc(doc(db, `reports/${ref.id}`)));
    await assertFails(getDocs(collection(db, 'reports')));
    await assertFails(updateDoc(doc(db, `reports/${ref.id}`), { status: 'DONE' }));
  });

  test('Báo cáo giả mạo người gửi, trạng thái khác OPEN, lý do rỗng hoặc thừa khóa bị từ chối', async () => {
    const { db } = as(env, STRANGER);
    await assertFails(addDoc(collection(db, 'reports'), report(MEMBER)));
    await assertFails(addDoc(collection(db, 'reports'), report(STRANGER, { status: 'DONE' })));
    await assertFails(addDoc(collection(db, 'reports'), report(STRANGER, { reason: '' })));
    await assertFails(addDoc(collection(db, 'reports'), report(STRANGER, { handledBy: 'x' })));
    await assertFails(addDoc(collection(db, 'reports'), report(STRANGER, { targetType: 'OTHER' })));
  });

  test('Tài khoản bị khóa không gửi được báo cáo', async () => {
    await adminWrite(`users/${STRANGER}`, { disabled: true });
    await assertFails(addDoc(collection(as(env, STRANGER).db, 'reports'), report(STRANGER)));
  });
});

describe('Đánh giá bị ẩn', () => {
  test('Chủ đánh giá không tự ẩn hoặc gỡ ẩn đánh giá của mình', async () => {
    const { db } = as(env, MEMBER);
    await assertSucceeds(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review));
    await assertFails(updateDoc(doc(db, `places/p1/reviews/${MEMBER}`), { hidden: true }));
    await adminWrite(`places/p1/reviews/${MEMBER}`, { hidden: true, hiddenReason: 'Vi phạm' });
    // ghi đè bằng set không có cờ hidden = gỡ ẩn trái phép
    await assertFails(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review));
    await assertFails(updateDoc(doc(db, `places/p1/reviews/${MEMBER}`), { hidden: false }));
  });

  test('Đánh giá bị ẩn: chủ chỉ gửi được khiếu nại (appeal), người khác thì không', async () => {
    await adminWrite(`places/p1/reviews/${MEMBER}`, { ...review, hidden: true, hiddenReason: 'Vi phạm' });
    const own = as(env, MEMBER).db;
    await assertSucceeds(updateDoc(doc(own, `places/p1/reviews/${MEMBER}`), { appeal: 'Tôi nghĩ nhầm lẫn' }));
    await assertFails(updateDoc(doc(own, `places/p1/reviews/${MEMBER}`), { appeal: 'x'.repeat(501) }));
    await assertFails(updateDoc(doc(own, `places/p1/reviews/${MEMBER}`), { comment: 'sửa' }));
    await assertFails(updateDoc(doc(as(env, STRANGER).db, `places/p1/reviews/${MEMBER}`), { appeal: 'x' }));
  });

  test('Đánh giá bình thường vẫn sửa được; không tự thêm appeal khi chưa bị ẩn', async () => {
    const { db } = as(env, MEMBER);
    await setDoc(doc(db, `places/p1/reviews/${MEMBER}`), review);
    await assertSucceeds(setDoc(doc(db, `places/p1/reviews/${MEMBER}`), { ...review, rating: 5 }));
    await assertFails(updateDoc(doc(db, `places/p1/reviews/${MEMBER}`), { appeal: 'x' }));
  });
});

describe('Cấu hình chung', () => {
  test('Người đăng nhập đọc được config/app, không ghi được; khách chưa đăng nhập không đọc được', async () => {
    await adminWrite('config/app', { joinCodeMaxTries: 5 });
    await assertSucceeds(getDoc(doc(as(env, STRANGER).db, 'config/app')));
    await assertFails(setDoc(doc(as(env, STRANGER).db, 'config/app'), { joinCodeMaxTries: 999 }));
    await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), 'config/app')));
  });
});
