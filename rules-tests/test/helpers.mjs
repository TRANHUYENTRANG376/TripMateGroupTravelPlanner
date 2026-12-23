// Môi trường test dùng chung: đọc Rules ở thư mục gốc dự án và nạp dữ liệu mẫu bằng quyền quản trị.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, setDoc, Timestamp } from 'firebase/firestore';
import { ref, uploadBytes } from 'firebase/storage';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..', '..');

export const PROJECT_ID = 'demo-tripmate';
export const TRIP = 'trip1';
export const LEADER = 'leader';
export const MEMBER = 'member';
export const OTHER_MEMBER = 'member2';
export const PENDING = 'pending';
export const STRANGER = 'stranger';

const HOUR = 60 * 60 * 1000;
export const future = () => Timestamp.fromMillis(Date.now() + 24 * HOUR);
export const past = () => Timestamp.fromMillis(Date.now() - 24 * HOUR);

export async function createEnv() {
  return initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules: readFileSync(resolve(root, 'firestore.rules'), 'utf8') },
    storage: { rules: readFileSync(resolve(root, 'storage.rules'), 'utf8') },
  });
}

export function tripData(overrides = {}) {
  return {
    tripCode: 'TRIP-AB12',
    title: 'Đà Nẵng 5 ngày',
    destination: 'Đà Nẵng',
    startDate: Timestamp.fromMillis(Date.UTC(2026, 11, 20)),
    endDate: Timestamp.fromMillis(Date.UTC(2026, 11, 24)),
    status: 'PLANNING',
    createdBy: LEADER,
    memberIds: [LEADER, MEMBER, OTHER_MEMBER],
    ...overrides,
  };
}

/** Dữ liệu mẫu: 1 chuyến, 3 thành viên đã duyệt, 1 người PENDING, các tài liệu con. */
export async function seed(env) {
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const t = (path) => doc(db, `trips/${TRIP}/${path}`);
    await setDoc(doc(db, `trips/${TRIP}`), tripData());
    await setDoc(t(`members/${LEADER}`), { nickname: 'Trang', role: 'LEADER', joinStatus: 'APPROVED', isActive: true });
    await setDoc(t(`members/${MEMBER}`), { nickname: 'Khuyên', role: 'MEMBER', joinStatus: 'APPROVED', isActive: true });
    await setDoc(t(`members/${OTHER_MEMBER}`), { nickname: 'Hiền', role: 'MEMBER', joinStatus: 'APPROVED', isActive: true });
    await setDoc(t(`members/${PENDING}`), { nickname: 'Duy', role: 'MEMBER', joinStatus: 'PENDING', isActive: false });
    await setDoc(t('activities/a1'), { dayIndex: 1, orderIndex: 1, title: 'Sơn Trà', startTimeMin: 450 });
    await setDoc(t('expenses/e1'), { payerId: MEMBER, title: 'Ăn sáng', amount: 300000, createdBy: MEMBER, splits: {} });
    await setDoc(t('settlements/s1'), { fromId: MEMBER, toId: LEADER, amount: 570000, paymentMethod: 'CASH' });
    await setDoc(t('polls/open'), { question: 'Ăn tối ở đâu?', status: 'OPEN', createdBy: LEADER, deadlineAt: future(), options: [] });
    await setDoc(t('polls/closed'), { question: 'Đi đâu?', status: 'CLOSED', createdBy: LEADER, deadlineAt: future(), options: [] });
    await setDoc(t('polls/expired'), { question: 'Mấy giờ?', status: 'OPEN', createdBy: LEADER, deadlineAt: past(), options: [] });
    await setDoc(doc(db, 'phoneIndex/0901234567'), { uid: LEADER });
    await setDoc(doc(db, 'tripCodes/TRIP-AB12'), { tripId: TRIP });
    await setDoc(doc(db, 'places/p1'), { name: 'Sơn Trà', searchKey: 'son tra', destination: 'Đà Nẵng' });

    const storage = ctx.storage();
    await uploadBytes(ref(storage, `trips/${TRIP}/receipts/r1.jpg`), new Uint8Array([1, 2, 3]), { contentType: 'image/jpeg' });
  });
}

/** Firestore và Storage của người dùng đã đăng nhập (uid) hoặc khách (uid = null). */
export function as(env, uid) {
  const ctx = uid ? env.authenticatedContext(uid) : env.unauthenticatedContext();
  return { db: ctx.firestore(), storage: ctx.storage() };
}
