// Test onReviewWritten (Khuyên) trên Firestore Emulator: tính lại ratingAvg (1 chữ số) và reviewCount bằng transaction.
// Chạy bằng: npm test (firebase emulators:exec đặt FIRESTORE_EMULATOR_HOST). Không dùng khóa thật.
import { test, before, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { initializeApp, getApps } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import r from "../lib/onReviewWritten.js";

const PROJECT = "demo-tripmate";
let db;

before(() => {
  assert.ok(process.env.FIRESTORE_EMULATOR_HOST, "Phải chạy trong firebase emulators:exec");
  if (getApps().length === 0) initializeApp({ projectId: PROJECT });
  db = getFirestore();
});

beforeEach(async () => {
  await fetch(`http://${process.env.FIRESTORE_EMULATOR_HOST}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: "DELETE" });
  await db.doc("places/son-tra").set({ name: "Bán đảo Sơn Trà", destination: "Đà Nẵng", ratingAvg: 0, reviewCount: 0 });
});

test("computeRating: làm tròn 1 chữ số, bỏ rating không hợp lệ", () => {
  assert.deepEqual(r.computeRating([5, 4, 4]), { ratingAvg: 4.3, reviewCount: 3 });
  assert.deepEqual(r.computeRating([5, 0, 6, "5", 4.5, null]), { ratingAvg: 5, reviewCount: 1 });
  assert.deepEqual(r.computeRating([]), { ratingAvg: 0, reviewCount: 0 });
});

test("recomputePlaceRating: ghi ratingAvg và reviewCount từ toàn bộ đánh giá", async () => {
  await db.doc("places/son-tra/reviews/a").set({ rating: 5, comment: "" });
  await db.doc("places/son-tra/reviews/b").set({ rating: 4, comment: "" });
  await db.doc("places/son-tra/reviews/c").set({ rating: 4, comment: "" });
  assert.deepEqual(await r.recomputePlaceRating(db, "son-tra"), { ratingAvg: 4.3, reviewCount: 3 });
  const place = (await db.doc("places/son-tra").get()).data();
  assert.equal(place.ratingAvg, 4.3);
  assert.equal(place.reviewCount, 3);
});

test("recomputePlaceRating: sửa và xóa đánh giá thì tính lại, chạy lại cho cùng kết quả", async () => {
  await db.doc("places/son-tra/reviews/a").set({ rating: 5, comment: "" });
  await db.doc("places/son-tra/reviews/b").set({ rating: 2, comment: "" });
  await r.recomputePlaceRating(db, "son-tra");
  await db.doc("places/son-tra/reviews/b").set({ rating: 4, comment: "" });
  await r.recomputePlaceRating(db, "son-tra");
  assert.deepEqual(await r.recomputePlaceRating(db, "son-tra"), { ratingAvg: 4.5, reviewCount: 2 });
  await db.doc("places/son-tra/reviews/a").delete();
  await db.doc("places/son-tra/reviews/b").delete();
  assert.deepEqual(await r.recomputePlaceRating(db, "son-tra"), { ratingAvg: 0, reviewCount: 0 });
  assert.equal((await db.doc("places/son-tra").get()).get("reviewCount"), 0);
});

test("recomputePlaceRating: địa điểm không tồn tại thì bỏ qua, không tạo tài liệu", async () => {
  assert.equal(await r.recomputePlaceRating(db, "khong-co"), null);
  assert.equal((await db.doc("places/khong-co").get()).exists, false);
});
