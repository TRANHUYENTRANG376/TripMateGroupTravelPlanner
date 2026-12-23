/**
 * onReviewWritten (Khuyên, K-02; BAO_CAO Mục 4.11; DAC_TA_V7 Mục 5.1): mỗi khi places/{placeId}/reviews/{uid}
 * được tạo, sửa hoặc xóa, tính lại ratingAvg (làm tròn 1 chữ số) và reviewCount của places/{placeId}.
 * Client KHÔNG ghi hai trường này. Tính lại từ toàn bộ đánh giá trong một transaction (không cộng dồn) nên chạy lại
 * bao nhiêu lần cũng cho cùng kết quả. Vùng theo setGlobalOptions trong index.ts (export đặt sau lời gọi đó).
 */
import { getFirestore, type Firestore } from "firebase-admin/firestore";
import { onDocumentWritten } from "firebase-functions/v2/firestore";

export interface PlaceRating {
  ratingAvg: number;
  reviewCount: number;
}

/** Hàm thuần: chỉ tính rating là số nguyên 1..5; không có đánh giá hợp lệ thì 0 và 0. */
export function computeRating(ratings: unknown[]): PlaceRating {
  let sum = 0;
  let count = 0;
  for (const r of ratings) {
    if (typeof r === "number" && Number.isInteger(r) && r >= 1 && r <= 5) {
      sum += r;
      count++;
    }
  }
  return { ratingAvg: count === 0 ? 0 : Math.round((sum / count) * 10) / 10, reviewCount: count };
}

/**
 * Đọc mọi đánh giá và ghi lại điểm trong cùng một transaction. Địa điểm không còn tồn tại thì bỏ qua (trả null).
 */
export async function recomputePlaceRating(db: Firestore, placeId: string): Promise<PlaceRating | null> {
  const placeRef = db.collection("places").doc(placeId);
  return db.runTransaction(async (tx) => {
    const place = await tx.get(placeRef);
    if (!place.exists) return null;
    const reviews = await tx.get(placeRef.collection("reviews"));
    const result = computeRating(reviews.docs.map((d) => d.get("rating")));
    tx.update(placeRef, { ratingAvg: result.ratingAvg, reviewCount: result.reviewCount });
    return result;
  });
}

export const onReviewWritten = onDocumentWritten("places/{placeId}/reviews/{uid}", async (event) => {
  await recomputePlaceRating(getFirestore(), event.params.placeId);
});
