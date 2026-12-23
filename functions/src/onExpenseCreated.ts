/**
 * onExpenseCreated (Hiền, H-01; DAC_TA_V7 Mục 5.6, 12.8): khi trips/{tripId}/expenses/{expenseId} được tạo,
 * gửi FCM "Có khoản chi mới" tới các thành viên có trong splits, trừ người tạo. Token chết bị gỡ (push.ts).
 * Cần gói Blaze để triển khai (Spark không chạy Cloud Functions). Vùng theo setGlobalOptions trong index.ts.
 */
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { firestoreTokenStore, sendToUsers, type PushSender, type TokenStore } from "./push.js";

export const NOTIFICATION_TITLE = "Có khoản chi mới";

/** Hàm thuần: uid trong splits (bỏ trùng, bỏ khóa rỗng), trừ người tạo. */
export function pickRecipients(expense: Record<string, unknown> | undefined): string[] {
  const splits = expense?.splits;
  if (splits === null || typeof splits !== "object") return [];
  const createdBy = typeof expense?.createdBy === "string" ? expense.createdBy : "";
  return [...new Set(Object.keys(splits as Record<string, unknown>))].filter((uid) => uid !== "" && uid !== createdBy);
}

/** Hàm thuần: 1620000 -> "1.620.000đ" (không phụ thuộc ICU của Node). */
export function formatVnd(amount: unknown): string {
  const n = typeof amount === "number" && Number.isFinite(amount) ? Math.trunc(amount) : 0;
  return String(n).replace(/\B(?=(\d{3})+(?!\d))/g, ".") + "đ";
}

export function buildBody(expense: Record<string, unknown> | undefined): string {
  const title = typeof expense?.title === "string" && expense.title.trim() !== "" ? expense.title.trim() : NOTIFICATION_TITLE;
  return `${title}: ${formatVnd(expense?.amount)}`;
}

export interface NotifyResult {
  recipients: number;
  sent: number;
  removedTokens: number;
}

export async function notifyExpenseCreated(
  store: TokenStore,
  sender: PushSender,
  tripId: string,
  expenseId: string,
  expense: Record<string, unknown> | undefined,
): Promise<NotifyResult> {
  const recipients = pickRecipients(expense);
  const result = await sendToUsers(
    store,
    sender,
    recipients,
    { title: NOTIFICATION_TITLE, body: buildBody(expense) },
    { type: "EXPENSE_CREATED", tripId, expenseId },
  );
  return { recipients: recipients.length, ...result };
}

export const onExpenseCreated = onDocumentCreated("trips/{tripId}/expenses/{expenseId}", async (event) => {
  await notifyExpenseCreated(
    firestoreTokenStore(getFirestore()),
    getMessaging(),
    event.params.tripId,
    event.params.expenseId,
    event.data?.data(),
  );
});
