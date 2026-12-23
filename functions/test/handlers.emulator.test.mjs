// Test generateItinerary và deleteTrip trên Firestore + Storage Emulator với LLM giả (DAC_TA_V7 Mục 5.6, 12.6).
// Chạy bằng: npm test (firebase emulators:exec đặt FIRESTORE_EMULATOR_HOST và FIREBASE_STORAGE_EMULATOR_HOST).
import { test, before, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { getStorage } from "firebase-admin/storage";
import h from "../lib/handlers.js";
import llm from "../lib/llm.js";

const PROJECT = "demo-tripmate";
let db;
let bucket;

const fakeLlm = (answer) => ({ calls: 0, async complete() { this.calls++; return answer; } });
const goodAnswer = JSON.stringify({ activities: [
  { dayIndex: 1, placeId: "son-tra", startTimeMin: 450, endTimeMin: 540 },
  { dayIndex: 2, placeId: "hoi-an", startTimeMin: 480, endTimeMin: 600 },
] });
const code = async (promise) => { try { await promise; return "ok"; } catch (e) { return e.code; } };

before(() => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, "Phải chạy trong firebase emulators:exec");
  initializeApp({ projectId: PROJECT, storageBucket: `${PROJECT}.appspot.com` });
  db = getFirestore();
  bucket = getStorage().bucket();
});

beforeEach(async () => {
  await fetch(`http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await db.doc("trips/t1").set({
    tripCode: "TRIP-AB12", title: "Đà Nẵng", destination: "Đà Nẵng", createdBy: "leader", memberIds: ["leader", "b"],
    status: "PLANNING", startDate: Timestamp.fromDate(new Date("2026-12-14T17:00:00Z")),
    endDate: Timestamp.fromDate(new Date("2026-12-15T17:00:00Z")),
  });
  await db.doc("tripCodes/TRIP-AB12").set({ tripId: "t1" });
  await db.doc("trips/t1/members/leader").set({ joinStatus: "APPROVED", isActive: true, role: "LEADER" });
  await db.doc("trips/t1/members/b").set({ joinStatus: "APPROVED", isActive: true, role: "MEMBER" });
  await db.doc("places/son-tra").set({ name: "Bán đảo Sơn Trà", destination: "Đà Nẵng", category: "SIGHTSEEING", ticketPrice: 0, suggestedDurationMin: 90 });
  await db.doc("places/hoi-an").set({ name: "Phố cổ Hội An", destination: "Đà Nẵng", category: "SIGHTSEEING", ticketPrice: 120000, suggestedDurationMin: 120 });
  await db.doc("places/ha-noi").set({ name: "Hồ Gươm", destination: "Hà Nội", category: "SIGHTSEEING" });
});

const req = { tripId: "t1", paceLevel: "BALANCED", budgetTier: "MODERATE", preferredTopics: ["SIGHTSEEING"] };
const NOW = new Date("2026-12-13T03:00:00Z");

test("generateItinerary: chưa đăng nhập bị từ chối", async () => {
  assert.equal(await code(h.handleGenerateItinerary(db, fakeLlm(goodAnswer), undefined, req, NOW)), "unauthenticated");
});

test("generateItinerary: không phải Trưởng nhóm bị từ chối", async () => {
  assert.equal(await code(h.handleGenerateItinerary(db, fakeLlm(goodAnswer), "b", req, NOW)), "permission-denied");
});

test("generateItinerary: Trưởng nhóm nhận hoạt động hợp lệ, bộ đếm tăng", async () => {
  const result = await h.handleGenerateItinerary(db, fakeLlm(goodAnswer), "leader", req, NOW);
  assert.deepEqual(result.activities.map((a) => [a.dayIndex, a.placeId, a.title]), [
    [1, "son-tra", "Bán đảo Sơn Trà"], [2, "hoi-an", "Phố cổ Hội An"],
  ]);
  const trip = (await db.doc("trips/t1").get()).data();
  assert.equal(trip.aiGenerateCount, 1);
  assert.equal(trip.aiGenerateDate, "2026-12-13");
});

test("generateItinerary: lần thứ 6 trong ngày bị resource-exhausted, LLM không bị gọi", async () => {
  await db.doc("trips/t1").update({ aiGenerateDate: "2026-12-13", aiGenerateCount: 5 });
  const llmCalls = fakeLlm(goodAnswer);
  assert.equal(await code(h.handleGenerateItinerary(db, llmCalls, "leader", req, NOW)), "resource-exhausted");
  assert.equal(llmCalls.calls, 0);
});

test("generateItinerary: LLM trả placeId lạ hoặc chưa cấu hình thì báo lỗi", async () => {
  const bad = JSON.stringify({ activities: [{ dayIndex: 1, placeId: "ha-noi", startTimeMin: 450 }] });
  assert.equal(await code(h.handleGenerateItinerary(db, fakeLlm(bad), "leader", req, NOW)), "internal");
  assert.equal(await code(h.handleGenerateItinerary(db, llm.createLlmClient("x"), "leader", req, NOW)), "failed-precondition");
});

test("deleteTrip: không phải Trưởng nhóm bị từ chối", async () => {
  assert.equal(await code(h.handleDeleteTrip(db, bucket, "b", { tripId: "t1" })), "permission-denied");
});

test("deleteTrip: còn số dư thì failed-precondition; confirmDataLoss = true thì xóa hết", async () => {
  await db.doc("trips/t1/expenses/e1").set({ payerId: "leader", amount: 100000, splits: { leader: 50000, b: 50000 } });
  await db.doc("trips/t1/activities/a1").set({ dayIndex: 1, startTimeMin: 450 });
  await bucket.file("trips/t1/receipts/e1.jpg").save(Buffer.from("anh"));
  await bucket.file("trips/t2/giu-lai.jpg").save(Buffer.from("anh"));

  assert.equal(await code(h.handleDeleteTrip(db, bucket, "leader", { tripId: "t1" })), "failed-precondition");
  assert.ok((await db.doc("trips/t1").get()).exists);

  await h.handleDeleteTrip(db, bucket, "leader", { tripId: "t1", confirmDataLoss: true });
  assert.equal((await db.doc("trips/t1").get()).exists, false);
  assert.equal((await db.doc("trips/t1/expenses/e1").get()).exists, false);
  assert.equal((await db.doc("trips/t1/activities/a1").get()).exists, false);
  assert.equal((await db.doc("tripCodes/TRIP-AB12").get()).exists, false);
  const [left] = await bucket.getFiles({ prefix: "trips/" });
  assert.deepEqual(left.map((f) => f.name), ["trips/t2/giu-lai.jpg"]);
  await bucket.file("trips/t2/giu-lai.jpg").delete();
});

test("deleteTrip: đã tất toán thì xóa ngay không cần xác nhận lần hai", async () => {
  await db.doc("trips/t1/expenses/e1").set({ payerId: "leader", amount: 100000, splits: { leader: 50000, b: 50000 } });
  await db.doc("trips/t1/settlements/s1").set({ fromId: "b", toId: "leader", amount: 50000 });
  assert.equal(await code(h.handleDeleteTrip(db, bucket, "leader", { tripId: "t1" })), "ok");
  assert.equal((await db.doc("trips/t1").get()).exists, false);
});
