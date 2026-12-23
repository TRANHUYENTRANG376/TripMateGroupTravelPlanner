'use strict';

/**
 * Hàm thuần: dữ liệu tài liệu Firestore -> giá trị cột SQL. Không đụng SQL hay Firebase.
 * Giá trị được ép cho vừa ràng buộc CHECK / độ dài của TripMate.sql.
 */

const PACE = ['RELAXED', 'BALANCED', 'EXPLORE'];
const BUDGET = ['ECONOMY', 'MODERATE', 'LUXURY'];
const PLACE_CATEGORY = ['SIGHTSEEING', 'FOOD', 'BEACH', 'CAFE', 'HOTEL', 'NIGHT_MARKET'];
const EXPENSE_CATEGORY = ['LODGING', 'FOOD', 'TRANSPORT', 'TICKET', 'SHOPPING', 'OTHER'];
const ACTIVITY_STATUS = ['PENDING', 'IN_PROGRESS', 'COMPLETED', 'SKIPPED'];
const PAYMENT_METHOD = ['VIETQR', 'BANK_TRANSFER', 'CASH'];
const SPEED_MODE = ['FAST', 'NORMAL', 'SLOW'];

const text = (value, max, fallback = '') => {
  const result = typeof value === 'string' && value.trim() !== '' ? value : fallback;
  return result.length > max ? result.slice(0, max) : result;
};
const optional = (value, max) => (typeof value === 'string' && value.trim() !== '' ? value.slice(0, max) : null);
const oneOf = (value, allowed, fallback) => (allowed.includes(value) ? value : fallback);
const number = (value, fallback = 0) => (Number.isFinite(Number(value)) && value !== null && value !== '' ? Number(value) : fallback);
const integer = (value, fallback = 0) => Math.trunc(number(value, fallback));
const clamp = (value, min, max) => Math.min(Math.max(value, min), max);
const list = (value) => (Array.isArray(value) ? value.filter((item) => typeof item === 'string') : []);

/** Timestamp của Firestore / Date / số -> epoch mili giây. */
function millis(value, fallback = 0) {
  if (value === null || value === undefined) return fallback;
  if (typeof value === 'number') return value;
  if (typeof value.toMillis === 'function') return value.toMillis();
  if (value instanceof Date) return value.getTime();
  if (typeof value.seconds === 'number') return value.seconds * 1000 + Math.trunc((value.nanoseconds || 0) / 1e6);
  return fallback;
}

function user(uid, d, hasAvatarDoc = false) {
  const email = text(d.email, 255, `${uid}@firebase.local`).trim().toLowerCase();
  return {
    email,
    full_name: text(d.fullName, 150, email.slice(0, 150)),
    phone_number: optional(d.phoneNumber, 20),
    avatar_path: optional(d.avatarUrl, 500) ?? (hasAvatarDoc ? `firestore:avatars/${uid}` : null),
    bank_code: optional(d.bankCode, 20),
    bank_account_no: optional(d.bankAccountNo, 50),
    bank_account_name: optional(d.bankAccountName, 150),
    created_at: millis(d.createdAt),
    updated_at: millis(d.updatedAt),
  };
}

function trip(id, d) {
  const start = millis(d.startDate);
  return {
    trip_code: text(d.tripCode, 20, `ID-${id}`),
    title: text(d.title, 200, '(Không tên)'),
    destination: text(d.destination, 255, '-'),
    lodging_name: optional(d.lodgingName, 255),
    lodging_lat: number(d.lodgingLat),
    lodging_lng: number(d.lodgingLng),
    expected_member_count: Math.max(integer(d.expectedMemberCount, 1), 1),
    total_budget: Math.max(integer(d.totalBudget), 0),
    start_date: start,
    end_date: Math.max(millis(d.endDate, start), start),
    pace_level: oneOf(d.paceLevel, PACE, 'BALANCED'),
    budget_tier: oneOf(d.budgetTier, BUDGET, 'MODERATE'),
    preferred_topics: list(d.preferredTopics).join(',').slice(0, 500),
    cover_image_path: optional(d.coverImageUrl, 500),
    status: d.status === 'CANCELLED' ? 'CANCELLED' : 'PLANNING',
    created_at: millis(d.createdAt),
    updated_at: millis(d.updatedAt),
  };
}

function member(d, fallbackName) {
  return {
    nickname: text(d.nickname, 150, text(fallbackName, 150, 'Thành viên')),
    role: d.role === 'LEADER' ? 'LEADER' : 'MEMBER',
    sub_role: optional(d.subRole, 100),
    join_status: oneOf(d.joinStatus, ['PENDING', 'APPROVED', 'REJECTED'], 'PENDING'),
    is_active: d.isActive === true,
    joined_at: millis(d.joinedAt),
    left_at: d.leftAt ? millis(d.leftAt) : null,
  };
}

function place(d) {
  return {
    name: text(d.name, 255, '(Không tên)'),
    address: text(d.address, 500, '-'),
    category: oneOf(d.category, PLACE_CATEGORY, 'SIGHTSEEING'),
    latitude: number(d.latitude),
    longitude: number(d.longitude),
    open_hours: text(d.openHours, 100, '-'),
    suggested_duration_min: Math.max(integer(d.suggestedDurationMin, 120), 0),
    ticket_price: Math.max(integer(d.ticketPrice), 0),
    rating_avg: number(d.ratingAvg),
    review_count: Math.max(integer(d.reviewCount), 0),
    highlights_note: typeof d.highlightsNote === 'string' ? d.highlightsNote : '',
  };
}

function activity(d) {
  const start = clamp(integer(d.startTimeMin), 0, 1439);
  return {
    day_index: Math.max(integer(d.dayIndex, 1), 1),
    order_index: integer(d.orderIndex, 1),
    title: text(d.title, 255, '(Không tên)'),
    category: text(d.category, 100, '-'),
    location: text(d.location, 500, '-'),
    start_time_min: start,
    end_time_min: Math.max(integer(d.endTimeMin, start), start),
    transport_mode: optional(d.transportMode, 100),
    travel_from_prev_min: Math.max(integer(d.travelFromPrevMin), 0),
    distance_from_prev_km: Math.max(number(d.distanceFromPrevKm), 0),
    cost_estimate: Math.max(integer(d.costEstimate), 0),
    note: typeof d.note === 'string' && d.note !== '' ? d.note : null,
    status: oneOf(d.status, ACTIVITY_STATUS, 'PENDING'),
    updated_at: millis(d.updatedAt),
  };
}

/** Trả null nếu khoản chi không ghi được (amount <= 0). splits: [[uid, tiền]]. */
function expense(d) {
  const amount = integer(d.amount);
  if (amount <= 0 || !d.payerId) return null;
  return {
    row: {
      title: text(d.title, 255, '(Không tên)'),
      amount,
      receipt_image_path: optional(d.receiptUrl, 500),
      expense_date: millis(d.expenseDate),
      split_type: 'EQUAL',
      created_at: millis(d.createdAt),
      updated_at: millis(d.updatedAt),
    },
    payer: d.payerId,
    category: oneOf(d.categoryId, EXPENSE_CATEGORY, 'OTHER'),
    splits: Object.entries(d.splits || {})
      .map(([uid, value]) => [uid, integer(value)])
      .filter(([, value]) => value >= 0),
  };
}

function settlement(d) {
  const amount = integer(d.amount);
  if (amount <= 0 || !d.fromId || !d.toId) return null;
  return {
    row: {
      amount,
      payment_method: oneOf(d.paymentMethod, PAYMENT_METHOD, 'VIETQR'),
      qr_payload: optional(d.qrPayload, 1000),
      status: 'COMPLETED',
      settled_at: millis(d.settledAt),
    },
    from: d.fromId,
    to: d.toId,
  };
}

function poll(d) {
  return {
    row: {
      question: text(d.question, 500, '(Không có câu hỏi)'),
      deadline_at: millis(d.deadlineAt),
      status: d.status === 'CLOSED' ? 'CLOSED' : 'OPEN',
      created_at: millis(d.createdAt),
    },
    createdBy: d.createdBy,
    options: (Array.isArray(d.options) ? d.options : [])
      .filter((o) => o && o.id)
      .map((o) => ({
        id: String(o.id),
        addedBy: o.addedBy || d.createdBy,
        row: { title: text(o.title, 255, '-'), subtitle: optional(o.subtitle, 255) },
      })),
  };
}

function review(d) {
  const rating = integer(d.rating);
  if (rating < 1 || rating > 5) return null;
  return {
    rating,
    highlight_tags: list(d.highlightTags).join(',').slice(0, 500),
    comment: typeof d.comment === 'string' ? d.comment : '',
    created_at: millis(d.createdAt),
  };
}

function prepConfig(d) {
  const minutes = (value, fallback) => Math.max(integer(value, fallback), 0);
  return {
    speed_mode: oneOf(d.speedMode, SPEED_MODE, 'NORMAL'),
    hygiene_min: minutes(d.hygieneMin, 25),
    outfit_min: minutes(d.outfitMin, 20),
    breakfast_min: minutes(d.breakfastMin, 30),
    buffer_min: minutes(d.bufferMin, 15),
    auto_alarm_enabled: d.autoAlarmEnabled !== false,
    updated_at: millis(d.updatedAt),
  };
}

function alarm(d) {
  if (!d.userId || integer(d.dayIndex) < 1) return null;
  return {
    row: {
      day_index: integer(d.dayIndex),
      alarm_date: millis(d.alarmDate),
      wake_up_time_min: clamp(integer(d.wakeUpTimeMin), 0, 1439),
      depart_time_min: clamp(integer(d.departTimeMin), 0, 1439),
      first_activity_title: text(d.firstActivityTitle, 255, '-'),
      is_manual: d.isManual === true,
      is_enabled: d.isEnabled !== false,
    },
    userId: d.userId,
  };
}

module.exports = { millis, user, trip, member, place, activity, expense, settlement, poll, review, prepConfig, alarm, list };
