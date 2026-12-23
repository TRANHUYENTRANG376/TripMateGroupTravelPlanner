// Test onPollCreated (Hiền, H-06) bằng TokenStore và PushSender giả: không cần Emulator, không gửi FCM thật.
// Chạy: npm run build && node --test test/onPollCreated.test.mjs
import { test } from "node:test";
import assert from "node:assert/strict";
import f from "../lib/onPollCreated.js";

const members = ["uid_trang", "uid_hien", "uid_anhuy", "uid_khuyen"];
const poll = { question: "Tối nay ăn gì?", createdBy: "uid_hien", status: "OPEN" };

function fakeStore(tokens) {
  const removed = [];
  return {
    removed,
    async getTokens(uids) { return new Map(uids.map((u) => [u, tokens[u] ?? []])); },
    async removeTokens(uid, list) { removed.push([uid, list]); },
  };
}

function fakeSender(dead = []) {
  const calls = [];
  return {
    calls,
    async sendEachForMulticast(message) {
      calls.push(message);
      const responses = message.tokens.map((t) =>
        dead.includes(t) ? { success: false, error: { code: "messaging/registration-token-not-registered" } } : { success: true });
      const ok = responses.filter((r) => r.success).length;
      return { responses, successCount: ok, failureCount: responses.length - ok };
    },
  };
}

test("pickRecipients: bỏ người tạo, trùng, rỗng và giá trị lạ", () => {
  assert.deepEqual(f.pickRecipients([...members, "uid_trang", "", 7], "uid_hien"), ["uid_trang", "uid_anhuy", "uid_khuyen"]);
  assert.deepEqual(f.pickRecipients(undefined, "x"), []);
  assert.deepEqual(f.pickRecipients("uid_trang", "x"), []);
});

test("buildBody: câu hỏi gọn khoảng trắng, quá dài thì cắt, rỗng thì câu mặc định", () => {
  assert.equal(f.buildBody({ question: "  Tối nay   ăn gì? " }), "Tối nay ăn gì?");
  const long = f.buildBody({ question: "a".repeat(300) });
  assert.equal(long.length, 120);
  assert.ok(long.endsWith("…"));
  assert.ok(f.buildBody({}).length > 0);
});

test("notifyPollCreated: gửi tới thành viên trừ người tạo, kèm data POLL_CREATED, gỡ token chết", async () => {
  const store = fakeStore({ uid_trang: ["t1"], uid_anhuy: ["t2", "dead"], uid_hien: ["h1"] });
  const sender = fakeSender(["dead"]);
  const r = await f.notifyPollCreated(store, sender, "trip1", "poll1", members, poll);
  assert.equal(r.recipients, 3);
  assert.equal(r.sent, 2);
  assert.equal(r.removedTokens, 1);
  assert.equal(sender.calls.length, 1);
  const msg = sender.calls[0];
  assert.deepEqual([...msg.tokens].sort(), ["dead", "t1", "t2"]);
  assert.equal(msg.notification.title, f.NOTIFICATION_TITLE);
  assert.equal(msg.notification.body, "Tối nay ăn gì?");
  assert.deepEqual(msg.data, { type: "POLL_CREATED", tripId: "trip1", pollId: "poll1" });
  assert.deepEqual(store.removed, [["uid_anhuy", ["dead"]]]);
});

test("notifyPollCreated: chỉ có người tạo thì không gửi gì", async () => {
  const sender = fakeSender();
  const r = await f.notifyPollCreated(fakeStore({}), sender, "trip1", "poll1", ["uid_hien"], poll);
  assert.equal(r.recipients, 0);
  assert.equal(sender.calls.length, 0);
});
