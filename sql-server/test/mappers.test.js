'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const map = require('../src/mappers');
const { keyOf } = require('../src/sync');

const timestamp = (ms) => ({ toMillis: () => ms });

test('khóa ánh xạ lấy từ các id trong đường dẫn', () => {
  assert.equal(keyOf('users/u1'), 'u1');
  assert.equal(keyOf('trips/t1/members/u1'), 't1/u1');
  assert.equal(keyOf('trips/t1/polls/p1/votes/u1'), 't1/p1/u1');
});

test('millis nhận Timestamp, Date, số và giá trị thiếu', () => {
  assert.equal(map.millis(timestamp(5)), 5);
  assert.equal(map.millis(new Date(7)), 7);
  assert.equal(map.millis(9), 9);
  assert.equal(map.millis({ seconds: 2, nanoseconds: 500e6 }), 2500);
  assert.equal(map.millis(null, 3), 3);
});

test('user: email viết thường, thiếu email thì dùng giá trị thay thế, avatar tham chiếu', () => {
  assert.equal(map.user('u1', { email: ' A@B.com ' }).email, 'a@b.com');
  const empty = map.user('u1', {}, true);
  assert.equal(empty.email, 'u1@firebase.local');
  assert.equal(empty.full_name, 'u1@firebase.local');
  assert.equal(empty.avatar_path, 'firestore:avatars/u1');
  assert.equal(map.user('u1', { avatarUrl: 'https://x' }, true).avatar_path, 'https://x');
});

test('trip: ép giá trị vừa ràng buộc CHECK của SQL', () => {
  const row = map.trip('t1', {
    expectedMemberCount: 0,
    totalBudget: -5,
    startDate: timestamp(100),
    endDate: timestamp(50),
    paceLevel: 'FAST',
    status: 'ONGOING',
    preferredTopics: ['A', 'B'],
  });
  assert.equal(row.expected_member_count, 1);
  assert.equal(row.total_budget, 0);
  assert.equal(row.end_date, 100);
  assert.equal(row.pace_level, 'BALANCED');
  assert.equal(row.status, 'PLANNING');
  assert.equal(row.preferred_topics, 'A,B');
  assert.equal(map.trip('t1', { status: 'CANCELLED' }).status, 'CANCELLED');
});

test('activity: giờ nằm trong ngày và giờ kết thúc không trước giờ bắt đầu', () => {
  const row = map.activity({ startTimeMin: 2000, endTimeMin: 10, status: 'x', dayIndex: 0 });
  assert.equal(row.start_time_min, 1439);
  assert.equal(row.end_time_min, 1439);
  assert.equal(row.status, 'PENDING');
  assert.equal(row.day_index, 1);
});

test('expense: bỏ số tiền không hợp lệ, danh mục lạ về OTHER, giữ map splits', () => {
  assert.equal(map.expense({ amount: 0, payerId: 'u' }), null);
  const data = map.expense({ amount: 100, payerId: 'u', categoryId: 'ZZZ', splits: { u: 50, v: 50 } });
  assert.equal(data.category, 'OTHER');
  assert.deepEqual(data.splits, [['u', 50], ['v', 50]]);
});

test('member, settlement, review, alarm', () => {
  assert.equal(map.member({}, 'An').nickname, 'An');
  assert.equal(map.member({ isActive: true, joinStatus: 'APPROVED' }, '').is_active, true);
  assert.equal(map.settlement({ amount: 5, fromId: 'a' }), null);
  assert.equal(map.settlement({ amount: 5, fromId: 'a', toId: 'b' }).row.status, 'COMPLETED');
  assert.equal(map.review({ rating: 6 }), null);
  assert.equal(map.review({ rating: 4, highlightTags: ['x', 'y'] }).highlight_tags, 'x,y');
  assert.equal(map.alarm({ userId: 'u', dayIndex: 0 }), null);
});
