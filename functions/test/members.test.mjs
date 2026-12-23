// Test thuần cho joinTripByCode/reviewJoinRequest/leaveTrip (Hiền, H-05, H-09) và TC-20 phía server.
// Không cần Emulator. Chạy: npm run build && node --test test/members.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import m from "../lib/members.js";
import b from "../lib/balance.js";

const fixture = JSON.parse(readFileSync(new URL("../../test-fixtures/debt_cases.json", import.meta.url), "utf8"));

test("normalizeTripCode: chuẩn hóa và từ chối sai mẫu", () => {
  assert.equal(m.normalizeTripCode(" trip-ab12 "), "TRIP-AB12");
  assert.equal(m.normalizeTripCode("TRIP-4821"), "TRIP-4821");
  for (const bad of ["TRIP-12", "TRIP-ABCDE", "TRAP-AB12", "", 1234, null, undefined, "TRIP-AB1/"]) {
    assert.equal(m.normalizeTripCode(bad), null, String(bad));
  }
});

test("nextRateLimit: 10 lần mỗi 10 phút, lần 11 bị chặn, sang cửa sổ mới thì mở lại", () => {
  const t0 = 1_000_000;
  let w = m.nextRateLimit(undefined, t0);
  assert.deepEqual(w, { windowStartMs: t0, count: 1 });
  for (let i = 2; i <= 10; i++) w = m.nextRateLimit(w, t0 + i);
  assert.equal(w.count, 10);
  assert.equal(m.nextRateLimit(w, t0 + 60_000), null);
  assert.deepEqual(m.nextRateLimit(w, t0 + m.JOIN_WINDOW_MS), { windowStartMs: t0 + m.JOIN_WINDOW_MS, count: 1 });
});

test("joinAction: đã là thành viên, đang chờ, xin lại", () => {
  assert.equal(m.joinAction(undefined), "CREATE");
  assert.equal(m.joinAction({ joinStatus: "APPROVED", isActive: true }), "ALREADY_MEMBER");
  assert.equal(m.joinAction({ joinStatus: "PENDING", isActive: false }), "ALREADY_PENDING");
  assert.equal(m.joinAction({ joinStatus: "REJECTED", isActive: false }), "REQUEST_AGAIN");
  assert.equal(m.joinAction({ joinStatus: "APPROVED", isActive: false }), "REQUEST_AGAIN");
});

test("TC-20: số dư ròng server khớp test-fixtures/debt_cases.json", () => {
  const cases = fixture.cases.filter((c) => c.kind === "netBalances");
  assert.ok(cases.length >= 3);
  for (const c of cases) {
    const net = b.computeNetBalances(fixture.members, fixture.expenses, c.settlements);
    assert.deepEqual(Object.fromEntries(net), c.expectedNet, c.id);
  }
});

test("TC-20: leaveTrip chặn đúng người còn số dư (balanceOf)", () => {
  const c = fixture.cases.find((x) => x.id === "TC-03");
  const net = b.computeNetBalances(fixture.members, fixture.expenses, c.settlements);
  assert.equal(m.balanceOf(net, "uid_khuyen"), 0); // đã tất toán: được rời
  assert.equal(m.balanceOf(net, "uid_hien"), -570000); // còn nợ: bị chặn, trả balance
  assert.equal(m.balanceOf(net, "uid_la"), 0);
});

test("handler: chưa đăng nhập và đầu vào sai bị từ chối trước khi đụng Firestore", async () => {
  const noDb = new Proxy({}, { get() { throw new Error("không được đụng Firestore"); } });
  const code = async (p) => { try { await p; return "ok"; } catch (e) { return e.code; } };
  assert.equal(await code(m.handleJoinTripByCode(noDb, null, undefined, { code: "TRIP-AB12" })), "unauthenticated");
  assert.equal(await code(m.handleJoinTripByCode(noDb, null, "u", { code: "AB12" })), "invalid-argument");
  assert.equal(await code(m.handleReviewJoinRequest(noDb, null, "u", { tripId: "t", targetUid: "x", decision: "MAYBE" })), "invalid-argument");
  assert.equal(await code(m.handleReviewJoinRequest(noDb, null, "u", { tripId: "a/b", targetUid: "x", decision: "APPROVED" })), "invalid-argument");
  assert.equal(await code(m.handleLeaveTrip(noDb, "u", { tripId: "" })), "invalid-argument");
});
