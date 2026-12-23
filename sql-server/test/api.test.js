'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const { createApp } = require('../src/api');

const quiet = { error() {}, log() {} };

function fakeRepo(overrides = {}) {
  return {
    ping: async () => {},
    userId: async (uid) => (uid === 'uid-1' ? 1 : uid === 'uid-2' ? 2 : null),
    tripId: async (id) => (id === 'trip-a' ? 10 : null),
    isMember: async (tripId, userId) => tripId === 10 && userId === 1,
    userStats: async () => [[{ trips: '2', favorites: 3, reviews: 1 }]],
    expenseSummary: async () => [
      [{ total_budget: '1000', total_spent: '300', expense_count: 1 }],
      [{ category: 'FOOD', total_amount: '300', expense_count: 1 }],
      [{ nickname: 'An', paid: '300', share_amount: '150', balance: '150' }],
    ],
    tripReport: async () => [[{ trip_code: 'TRIP-1', title: 'Đà Lạt' }], [], [], []],
    ...overrides,
  };
}

/** Token giả: "ok:<uid>" là hợp lệ. */
const verifyIdToken = async (token) => {
  if (!token.startsWith('ok:')) throw new Error('bad token');
  return { uid: token.slice(3) };
};

async function call(repo, path, token) {
  const server = createApp({ repo, verifyIdToken, logger: quiet }).listen(0, '127.0.0.1');
  await new Promise((resolve) => server.once('listening', resolve));
  try {
    const headers = token ? { authorization: `Bearer ${token}` } : {};
    const response = await fetch(`http://127.0.0.1:${server.address().port}${path}`, { headers });
    return { status: response.status, body: await response.json() };
  } finally {
    server.closeAllConnections();
    server.close();
  }
}

test('/health không cần token; SQL lỗi thì 503', async () => {
  assert.equal((await call(fakeRepo(), '/health')).status, 200);
  const down = fakeRepo({ ping: async () => { throw new Error('down'); } });
  assert.equal((await call(down, '/health')).status, 503);
});

test('thiếu hoặc sai token -> 401', async () => {
  for (const path of ['/api/me/stats', '/api/trips/trip-a/report', '/api/trips/trip-a/expense-summary']) {
    assert.equal((await call(fakeRepo(), path)).status, 401);
    assert.equal((await call(fakeRepo(), path, 'garbage')).status, 401);
  }
});

test('stats trả số dạng number', async () => {
  const result = await call(fakeRepo(), '/api/me/stats', 'ok:uid-1');
  assert.deepEqual(result.body, { trips: 2, favorites: 3, reviews: 1 });
  assert.equal((await call(fakeRepo(), '/api/me/stats', 'ok:nobody')).status, 404);
});

test('người không phải thành viên hoặc chuyến không tồn tại -> 403', async () => {
  assert.equal((await call(fakeRepo(), '/api/trips/trip-a/report', 'ok:uid-2')).status, 403);
  assert.equal((await call(fakeRepo(), '/api/trips/other/report', 'ok:uid-1')).status, 403);
});

test('thành viên đọc được tổng quan chi tiêu và báo cáo', async () => {
  const summary = await call(fakeRepo(), '/api/trips/trip-a/expense-summary', 'ok:uid-1');
  assert.equal(summary.body.totalSpent, 300);
  assert.deepEqual(summary.body.categories, [{ category: 'FOOD', total: 300, count: 1 }]);
  assert.deepEqual(summary.body.balances, [{ name: 'An', paid: 300, share: 150, balance: 150 }]);
  const report = await call(fakeRepo(), '/api/trips/trip-a/report', 'ok:uid-1');
  assert.equal(report.body.trip.title, 'Đà Lạt');
});

test('lỗi SQL trả 500 và không lộ chi tiết', async () => {
  const broken = fakeRepo({ userStats: async () => { throw new Error('secret detail'); } });
  const result = await call(broken, '/api/me/stats', 'ok:uid-1');
  assert.equal(result.status, 500);
  assert.deepEqual(result.body, { error: 'server_error' });
});
