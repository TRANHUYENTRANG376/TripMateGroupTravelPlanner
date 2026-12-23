// Test onExpenseCreated (Hiền, H-01) bằng TokenStore và PushSender giả: không cần Emulator, không gửi FCM thật.
// Chạy: npm run build && node --test test/onExpenseCreated.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import f from "../lib/onExpenseCreated.js";

const expense = {
  title: "Hải sản Bé Mặn",
  amount: 1620000,
  createdBy: "uid_trang",
  payerId: "uid_trang",
  splits: { uid_trang: 405000, uid_hien: 405000, uid_anhuy: 405000, uid_khuyen: 405000 },
};

function fakeStore(tokens) {
  const removed = [];
  return {
    removed,
    async getTokens(uids) {
      return new Map(uids.map((u) => [u, tokens[u] ?? []]));
    },
    async removeTokens(uid, list) {
      removed.push([uid, list]);
    },
  };
}

function fakeSender(deadTokens = []) {
  const calls = [];
  return {
    calls,
    async sendEachForMulticast(message) {
      calls.push(message);
      const responses = message.tokens.map((t) =>
        deadTokens.includes(t)
          ? { success: false, error: { code: "messaging/registration-token-not-registered" } }
          : { success: true, messageId: "m-" + t },
      );
      const successCount = responses.filter((r) => r.success).length;
      return { responses, successCount, failureCount: responses.length - successCount };
    },
  };
}

test("pickRecipients: người trong splits, trừ người tạo", () => {
  assert.deepEqual(f.pickRecipients(expense).sort(), ["uid_anhuy", "uid_hien", "uid_khuyen"]);
  assert.deepEqual(f.pickRecipients({ createdBy: "a", splits: { a: 10 } }), []);
  assert.deepEqual(f.pickRecipients({ createdBy: "a" }), []);
  assert.deepEqual(f.pickRecipients(undefined), []);
});

test("formatVnd và nội dung thông báo", () => {
  assert.equal(f.formatVnd(1620000), "1.620.000đ");
  assert.equal(f.formatVnd(500), "500đ");
  assert.equal(f.formatVnd("x"), "0đ");
  assert.equal(f.buildBody(expense), "Hải sản Bé Mặn: 1.620.000đ");
});

test("gửi một lần cho mỗi token, không gửi cho người tạo, kèm tripId/expenseId", async () => {
  const store = fakeStore({ uid_trang: ["t_trang"], uid_hien: ["t_hien", "t_shared"], uid_khuyen: ["t_shared"] });
  const sender = fakeSender();
  const r = await f.notifyExpenseCreated(store, sender, "trip1", "exp1", expense);
  assert.equal(r.recipients, 3);
  assert.equal(sender.calls.length, 1);
  const msg = sender.calls[0];
  assert.deepEqual(msg.tokens.sort(), ["t_hien", "t_shared"]);
  assert.equal(msg.notification.title, "Có khoản chi mới");
  assert.deepEqual(msg.data, { type: "EXPENSE_CREATED", tripId: "trip1", expenseId: "exp1" });
  assert.equal(r.sent, 2);
  assert.deepEqual(store.removed, []);
});

test("token registration-token-not-registered bị gỡ khỏi đúng người", async () => {
  const store = fakeStore({ uid_hien: ["t_hien_old", "t_hien"], uid_anhuy: ["t_anhuy"] });
  const sender = fakeSender(["t_hien_old"]);
  const r = await f.notifyExpenseCreated(store, sender, "trip1", "exp1", expense);
  assert.equal(r.sent, 2);
  assert.equal(r.removedTokens, 1);
  assert.deepEqual(store.removed, [["uid_hien", ["t_hien_old"]]]);
});

test("không có token thì không gọi FCM", async () => {
  const sender = fakeSender();
  const r = await f.notifyExpenseCreated(fakeStore({}), sender, "trip1", "exp1", expense);
  assert.equal(sender.calls.length, 0);
  assert.equal(r.sent, 0);
});
