/**
 * Gửi FCM tới danh sách uid và dọn token chết (Hiền, H-09; DAC_TA_V7 Mục 12.8: Function gửi FCM xóa các token trả lỗi
 * registration-token-not-registered). Dùng chung cho onExpenseCreated, joinTripByCode, reviewJoinRequest.
 */
import { FieldValue, type Firestore } from "firebase-admin/firestore";
import type { BatchResponse, MulticastMessage } from "firebase-admin/messaging";

const MAX_TOKENS_PER_CALL = 500; // giới hạn của sendEachForMulticast
const DEAD_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

/** Gửi FCM (getMessaging() khi chạy thật; bản giả trong test). */
export interface PushSender {
  sendEachForMulticast(message: MulticastMessage): Promise<BatchResponse>;
}

/** Đọc và dọn token theo uid (Firestore khi chạy thật; bản giả trong test). */
export interface TokenStore {
  getTokens(uids: string[]): Promise<Map<string, string[]>>;
  removeTokens(uid: string, tokens: string[]): Promise<void>;
}

export interface PushResult {
  sent: number;
  removedTokens: number;
}

export function firestoreTokenStore(db: Firestore): TokenStore {
  return {
    async getTokens(uids) {
      const result = new Map<string, string[]>();
      if (uids.length === 0) return result;
      const snaps = await db.getAll(...uids.map((uid) => db.collection("users").doc(uid)));
      for (const snap of snaps) {
        const raw = snap.get("fcmTokens");
        const tokens = Array.isArray(raw) ? raw.filter((t): t is string => typeof t === "string" && t !== "") : [];
        result.set(snap.id, tokens);
      }
      return result;
    },
    async removeTokens(uid, tokens) {
      if (tokens.length === 0) return;
      await db.collection("users").doc(uid).update({ fcmTokens: FieldValue.arrayRemove(...tokens) });
    },
  };
}

/** Mỗi token gửi đúng một lần; token chết bị gỡ khỏi đúng chủ sở hữu. */
export async function sendToUsers(
  store: TokenStore,
  sender: PushSender,
  uids: string[],
  notification: { title: string; body: string },
  data: Record<string, string>,
): Promise<PushResult> {
  const byUser = await store.getTokens([...new Set(uids)]);
  const owner = new Map<string, string>();
  for (const [uid, tokens] of byUser) for (const t of tokens) if (!owner.has(t)) owner.set(t, uid);
  const tokens = [...owner.keys()];

  let sent = 0;
  const dead = new Map<string, string[]>();
  for (let i = 0; i < tokens.length; i += MAX_TOKENS_PER_CALL) {
    const chunk = tokens.slice(i, i + MAX_TOKENS_PER_CALL);
    const response = await sender.sendEachForMulticast({ tokens: chunk, notification, data, android: { priority: "high" } });
    sent += response.successCount;
    response.responses.forEach((r, idx) => {
      const code = r.error?.code;
      if (!r.success && code !== undefined && DEAD_TOKEN_CODES.has(code)) {
        const token = chunk[idx];
        const uid = owner.get(token);
        if (uid !== undefined) dead.set(uid, [...(dead.get(uid) ?? []), token]);
      }
    });
  }

  let removedTokens = 0;
  for (const [uid, list] of dead) {
    await store.removeTokens(uid, list);
    removedTokens += list.length;
  }
  return { sent, removedTokens };
}

/** Thông báo là phụ: lỗi gửi FCM không được làm hỏng thao tác chính (tham gia, duyệt). */
export async function sendQuietly(
  store: TokenStore,
  sender: PushSender,
  uids: string[],
  notification: { title: string; body: string },
  data: Record<string, string>,
): Promise<void> {
  try {
    await sendToUsers(store, sender, uids, notification, data);
  } catch (e) {
    console.error("Gửi FCM thất bại", e);
  }
}
