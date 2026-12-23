// Test joinTripByCode, reviewJoinRequest, leaveTrip trên Firestore Emulator (Hiền, H-05, H-09; Mục 5.6, 12.6).
// Chạy bằng: npm test (firebase emulators:exec). FCM dùng bản giả, không gửi thật.
import { test, before, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import m from "../lib/members.js";

const PROJECT = "demo-tripmate";
let db;
const sent = [];
const push = {
  store: { async getTokens(uids) { return new Map(uids.map((u) => [u, ["tok_" + u]])); }, async removeTokens() {} },
  sender: {
    async sendEachForMulticast(msg) {
      sent.push(msg);
      return { responses: msg.tokens.map(() => ({ success: true })), successCount: msg.tokens.length, failureCount: 0 };
    },
  },
};
const code = async (p) => { try { await p; return "ok"; } catch (e) { return e.code; } };

before(() => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, "Phải chạy trong firebase emulators:exec");
  if (getApps().length === 0) initializeApp({ projectId: PROJECT });
  db = getFirestore();
});

beforeEach(async () => {
  sent.length = 0;
  await fetch(`http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await db.doc("trips/t1").set({ tripCode: "TRIP-AB12", createdBy: "leader", memberIds: ["leader", "b"], status: "PLANNING" });
  await db.doc("tripCodes/TRIP-AB12").set({ tripId: "t1" });
  await db.doc("trips/t1/members/leader").set({ joinStatus: "APPROVED", isActive: true, role: "LEADER" });
  await db.doc("trips/t1/members/b").set({ joinStatus: "APPROVED", isActive: true, role: "MEMBER" });
  await db.doc("users/newbie").set({ fullName: "Mai Hiền", bankCode: "970422", bankAccountNo: "0123456789", bankAccountName: "DOAN THI MAI HIEN" });
});

test("joinTripByCode: tạo PENDING, sao chép ngân hàng, báo Trưởng nhóm; gọi lại vẫn PENDING", async () => {
  assert.deepEqual(await m.handleJoinTripByCode(db, push, "newbie", { code: " trip-ab12 " }), { tripId: "t1", joinStatus: "PENDING" });
  const mem = (await db.doc("trips/t1/members/newbie").get()).data();
  assert.equal(mem.joinStatus, "PENDING");
  assert.equal(mem.isActive, false);
  assert.equal(mem.nickname, "Mai Hiền");
  assert.equal(mem.bankCode, "970422");
  assert.deepEqual(sent[0].tokens, ["tok_leader"]);
  assert.deepEqual(await m.handleJoinTripByCode(db, push, "newbie", { code: "TRIP-AB12" }), { tripId: "t1", joinStatus: "PENDING" });
});

test("joinTripByCode: mã lạ not-found, thành viên already-exists, chuyến hủy failed-precondition", async () => {
  assert.equal(await code(m.handleJoinTripByCode(db, null, "newbie", { code: "TRIP-ZZZZ" })), "not-found");
  assert.equal(await code(m.handleJoinTripByCode(db, null, "b", { code: "TRIP-AB12" })), "already-exists");
  await db.doc("trips/t1").update({ status: "CANCELLED" });
  assert.equal(await code(m.handleJoinTripByCode(db, null, "newbie", { code: "TRIP-AB12" })), "failed-precondition");
});

test("joinTripByCode: lần thứ 11 trong 10 phút bị resource-exhausted", async () => {
  const now = new Date("2026-12-13T10:00:00Z");
  for (let i = 0; i < 10; i++) await code(m.handleJoinTripByCode(db, null, "spam", { code: "TRIP-ZZZZ" }, now));
  assert.equal(await code(m.handleJoinTripByCode(db, null, "spam", { code: "TRIP-AB12" }, now)), "resource-exhausted");
  assert.equal(await code(m.handleJoinTripByCode(db, null, "spam", { code: "TRIP-AB12" }, new Date(now.getTime() + 600_000))), "ok");
});

test("reviewJoinRequest: chỉ Trưởng nhóm; duyệt thêm memberIds; không duyệt lại", async () => {
  await m.handleJoinTripByCode(db, null, "newbie", { code: "TRIP-AB12" });
  assert.equal(await code(m.handleReviewJoinRequest(db, null, "b", { tripId: "t1", targetUid: "newbie", decision: "APPROVED" })), "permission-denied");
  await m.handleReviewJoinRequest(db, push, "leader", { tripId: "t1", targetUid: "newbie", decision: "APPROVED" });
  const mem = (await db.doc("trips/t1/members/newbie").get()).data();
  assert.equal(mem.joinStatus, "APPROVED");
  assert.equal(mem.isActive, true);
  assert.ok((await db.doc("trips/t1").get()).get("memberIds").includes("newbie"));
  assert.deepEqual(sent.at(-1).tokens, ["tok_newbie"]);
  assert.equal(await code(m.handleReviewJoinRequest(db, null, "leader", { tripId: "t1", targetUid: "newbie", decision: "REJECTED" })), "failed-precondition");
});

test("leaveTrip: còn số dư thì chặn kèm balance; tất toán xong thì rời; Trưởng nhóm không được rời", async () => {
  await db.doc("trips/t1/expenses/e1").set({ payerId: "leader", amount: 100000, splits: { leader: 50000, b: 50000 } });
  let err;
  try { await m.handleLeaveTrip(db, "b", { tripId: "t1" }); } catch (e) { err = e; }
  assert.equal(err.code, "failed-precondition");
  assert.equal(err.details.balance, -50000);
  await db.doc("trips/t1/settlements/s1").set({ fromId: "b", toId: "leader", amount: 50000 });
  assert.deepEqual(await m.handleLeaveTrip(db, "b", { tripId: "t1" }), { left: true });
  const mem = (await db.doc("trips/t1/members/b").get()).data();
  assert.equal(mem.isActive, false);
  assert.ok(mem.leftAt);
  assert.ok(!(await db.doc("trips/t1").get()).get("memberIds").includes("b"));
  assert.equal(await code(m.handleLeaveTrip(db, "leader", { tripId: "t1" })), "failed-precondition");
});
