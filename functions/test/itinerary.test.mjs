// Test thuần (không cần Emulator) cho phần kiểm tra đầu vào và JSON của generateItinerary (DAC_TA_V7 Mục 5.6, 12.6).
import { test } from "node:test";
import assert from "node:assert/strict";
import it from "../lib/itinerary.js";

const place = (id, extra = {}) => ({
  id, name: `Địa điểm ${id}`, category: "SIGHTSEEING", address: "Đà Nẵng", latitude: 16, longitude: 108,
  openHours: "", suggestedDurationMin: 60, ticketPrice: 50000, ...extra,
});
const places = new Map([["p1", place("p1")], ["p2", place("p2")], ["p3", place("p3")]]);
const valid = { tripId: "t1", paceLevel: "BALANCED", budgetTier: "MODERATE", preferredTopics: ["BEACH", "FOOD"] };

test("đầu vào hợp lệ được chấp nhận, chủ đề trùng bị gộp", () => {
  const r = it.parseGenerateRequest({ ...valid, preferredTopics: ["BEACH", "BEACH"] });
  assert.deepEqual(r.preferredTopics, ["BEACH"]);
});

test("đầu vào sai kiểu hoặc ngoài enum bị từ chối", () => {
  for (const bad of [null, {}, { ...valid, tripId: "a/b" }, { ...valid, tripId: "x".repeat(129) },
    { ...valid, paceLevel: "FAST" }, { ...valid, budgetTier: 1 }, { ...valid, preferredTopics: [] },
    { ...valid, preferredTopics: ["SHOPPING"] }]) {
    assert.throws(() => it.parseGenerateRequest(bad), it.InvalidInputError);
  }
});

test("giới hạn 5 lần mỗi chuyến mỗi ngày, sang ngày mới đếm lại", () => {
  assert.equal(it.nextGenerateCount(undefined, undefined, "2026-12-13"), 1);
  assert.equal(it.nextGenerateCount("2026-12-13", 4, "2026-12-13"), 5);
  assert.equal(it.nextGenerateCount("2026-12-13", 5, "2026-12-13"), null);
  assert.equal(it.nextGenerateCount("2026-12-12", 5, "2026-12-13"), 1);
});

test("ngày theo múi giờ Việt Nam", () => {
  assert.equal(it.vnDateKey(new Date("2026-12-12T17:30:00Z")), "2026-12-13");
  assert.equal(it.tripDayCount(new Date("2026-12-12T17:00:00Z"), new Date("2026-12-16T17:00:00Z")), 5);
});

test("JSON trong khối ```json được đọc", () => {
  assert.deepEqual(it.extractJson('Đây:\n```json\n{"activities":[]}\n```'), { activities: [] });
  assert.throws(() => it.extractJson("không có json"));
});

test("chỉ giữ placeId có thật, giờ hợp lệ, không chồng giờ; orderIndex theo giờ bắt đầu", () => {
  const raw = { activities: [
    { dayIndex: 1, placeId: "p2", startTimeMin: 600, endTimeMin: 660, note: "trưa" },
    { dayIndex: 1, placeId: "p1", startTimeMin: 450, endTimeMin: 540 },
    { dayIndex: 1, placeId: "p3", startTimeMin: 620, endTimeMin: 700 },      // chồng giờ p2
    { dayIndex: 1, placeId: "khong-co", startTimeMin: 800, endTimeMin: 900 }, // placeId không tồn tại
    { dayIndex: 3, placeId: "p1", startTimeMin: 450, endTimeMin: 500 },       // ngoài số ngày
    { dayIndex: 2, placeId: "p3", startTimeMin: 1500 },                       // giờ sai
    { dayIndex: 2, placeId: "p1", startTimeMin: 480, endTimeMin: 400 },       // end sai: lấy thời lượng gợi ý
  ] };
  const result = it.toActivities(raw, places, 2);
  assert.deepEqual(result.map((a) => [a.dayIndex, a.orderIndex, a.placeId, a.startTimeMin, a.endTimeMin]), [
    [1, 1, "p1", 450, 540], [1, 2, "p2", 600, 660], [2, 1, "p1", 480, 540],
  ]);
  assert.equal(result[0].title, "Địa điểm p1");
  assert.equal(result[0].costEstimate, 50000);
  assert.equal(result[1].note, "trưa");
  assert.equal(result[0].status, "PENDING");
});
