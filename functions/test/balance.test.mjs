// Test thuần số dư ròng dùng cho deleteTrip (DAC_TA_V7 Mục 7.2, 12.6).
import { test } from "node:test";
import assert from "node:assert/strict";
import b from "../lib/balance.js";

test("khoản chi hợp lệ tạo số dư, tất toán đưa về 0", () => {
  const expenses = [{ payerId: "a", amount: 100000, splits: { a: 50000, b: 50000 } }];
  const net = b.computeNetBalances(["a", "b"], expenses, []);
  assert.equal(net.get("a"), 50000);
  assert.equal(net.get("b"), -50000);
  assert.equal(b.countUnsettled(net), 2);
  const settled = b.computeNetBalances(["a", "b"], expenses, [{ fromId: "b", toId: "a", amount: 50000 }]);
  assert.equal(b.countUnsettled(settled), 0);
});

test("khoản chi có splits lệch bị loại (giống TC-18 phía client)", () => {
  const net = b.computeNetBalances(["a", "b"], [{ payerId: "a", amount: 100000, splits: { a: 45000, b: 45000 } }], []);
  assert.equal(b.countUnsettled(net), 0);
});
