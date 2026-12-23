/**
 * onPollCreated (Hiền, H-06; DAC_TA_V7 Mục 5.6): khi trips/{tripId}/polls/{pollId} được tạo, gửi FCM
 * "Có bình chọn mới" tới thành viên của chuyến (trips.memberIds), trừ người tạo. Token chết bị gỡ (push.ts).
 * Cần gói Blaze để triển khai (Spark không chạy Cloud Functions). Vùng theo setGlobalOptions trong index.ts.
 */
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { onDocumentCreated } from "firebase-functions/v2/firestore";
import { firestoreTokenStore, sendToUsers, type PushSender, type TokenStore } from "./push.js";

export const NOTIFICATION_TITLE = "Có bình chọn mới";
const MAX_BODY = 120;

/** Hàm thuần: memberIds (bỏ trùng, bỏ rỗng, bỏ giá trị không phải chuỗi), trừ người tạo. */
export function pickRecipients(memberIds: unknown, createdBy: unknown): string[] {
  if (!Array.isArray(memberIds)) return [];
  const creator = typeof createdBy === "string" ? createdBy : "";
  return [...new Set(memberIds.filter((u): u is string => typeof u === "string" && u !== "" && u !== creator))];
}

/** Câu hỏi làm nội dung thông báo; quá dài thì cắt và thêm "…". */
export function buildBody(poll: Record<string, unknown> | undefined): string {
  const q = typeof poll?.question === "string" ? poll.question.trim().replace(/\s+/g, " ") : "";
  if (q === "") return "Nhóm vừa tạo một bình chọn, vào bỏ phiếu nhé";
  return q.length > MAX_BODY ? q.slice(0, MAX_BODY - 1) + "…" : q;
}

export interface NotifyResult {
  recipients: number;
  sent: number;
  removedTokens: number;
}

export async function notifyPollCreated(
  store: TokenStore,
  sender: PushSender,
  tripId: string,
  pollId: string,
  memberIds: unknown,
  poll: Record<string, unknown> | undefined,
): Promise<NotifyResult> {
  const recipients = pickRecipients(memberIds, poll?.createdBy);
  const result = await sendToUsers(
    store,
    sender,
    recipients,
    { title: NOTIFICATION_TITLE, body: buildBody(poll) },
    { type: "POLL_CREATED", tripId, pollId },
  );
  return { recipients: recipients.length, ...result };
}

export const onPollCreated = onDocumentCreated("trips/{tripId}/polls/{pollId}", async (event) => {
  const db = getFirestore();
  const trip = await db.collection("trips").doc(event.params.tripId).get();
  await notifyPollCreated(
    firestoreTokenStore(db),
    getMessaging(),
    event.params.tripId,
    event.params.pollId,
    trip.get("memberIds"),
    event.data?.data(),
  );
});
