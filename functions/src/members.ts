/**
 * Thành viên chuyến đi (Hiền, H-05, H-09; DAC_TA_V7 Mục 5.6, 12.6): joinTripByCode, reviewJoinRequest, leaveTrip.
 * Hợp đồng dữ liệu khớp CloudFunctionsClient ở app (code; tripId + targetUid + decision; tripId).
 * Mọi thao tác nhiều tài liệu chạy trong transaction. Cần gói Blaze để triển khai.
 */
import { FieldValue, Timestamp, type DocumentData, type Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import { computeNetBalances, type ExpenseRecord, type SettlementRecord } from "./balance.js";
import { sendQuietly, type PushSender, type TokenStore } from "./push.js";

export const JOIN_LIMIT = 10;
export const JOIN_WINDOW_MS = 10 * 60 * 1000;
const TRIP_CODE = /^TRIP-[0-9A-Z]{4}$/;
const MAX_ID_LENGTH = 128;

export interface Push {
  store: TokenStore;
  sender: PushSender;
}

// ---------- Hàm thuần (test không cần Emulator)

/** " trip-ab12 " -> "TRIP-AB12"; sai mẫu thì null (khớp FormValidator và Rules tripCodes). */
export function normalizeTripCode(raw: unknown): string | null {
  if (typeof raw !== "string" || raw.length > 32) return null;
  const code = raw.trim().toUpperCase();
  return TRIP_CODE.test(code) ? code : null;
}

export interface RateWindow {
  windowStartMs: number;
  count: number;
}

/** Cửa sổ cố định 10 phút, tối đa 10 lần mỗi uid (Mục 12.6). Hết lượt thì null. */
export function nextRateLimit(prev: Partial<RateWindow> | undefined, nowMs: number): RateWindow | null {
  const start = typeof prev?.windowStartMs === "number" ? prev.windowStartMs : -Infinity;
  const count = typeof prev?.count === "number" ? prev.count : 0;
  if (nowMs - start >= JOIN_WINDOW_MS || nowMs < start) return { windowStartMs: nowMs, count: 1 };
  if (count >= JOIN_LIMIT) return null;
  return { windowStartMs: start, count: count + 1 };
}

export type JoinAction = "CREATE" | "REQUEST_AGAIN" | "ALREADY_PENDING" | "ALREADY_MEMBER";

/** Người đã duyệt và đang hoạt động thì không xin lại; đã rời hoặc bị từ chối thì được xin lại (PENDING). */
export function joinAction(member: DocumentData | undefined): JoinAction {
  if (member === undefined) return "CREATE";
  if (member.joinStatus === "APPROVED" && member.isActive === true) return "ALREADY_MEMBER";
  if (member.joinStatus === "PENDING") return "ALREADY_PENDING";
  return "REQUEST_AGAIN";
}

export function balanceOf(net: Map<string, number>, uid: string): number {
  return net.get(uid) ?? 0;
}

function requireUid(uid: string | undefined): string {
  if (!uid) throw new HttpsError("unauthenticated", "Cần đăng nhập");
  return uid;
}

function requireId(value: unknown, name: string): string {
  if (typeof value !== "string" || value.length === 0 || value.length > MAX_ID_LENGTH || value.includes("/")) {
    throw new HttpsError("invalid-argument", `${name} không hợp lệ`);
  }
  return value;
}

function asRecord(data: unknown): Record<string, unknown> {
  return (typeof data === "object" && data !== null ? data : {}) as Record<string, unknown>;
}

function str(value: unknown): string | null {
  return typeof value === "string" && value.trim() !== "" ? value : null;
}

// ---------- joinTripByCode

export async function handleJoinTripByCode(
  db: Firestore,
  push: Push | null,
  uidOrUndefined: string | undefined,
  data: unknown,
  now: Date = new Date(),
): Promise<{ tripId: string; joinStatus: string }> {
  const uid = requireUid(uidOrUndefined);
  const code = normalizeTripCode(asRecord(data).code);
  if (code === null) throw new HttpsError("invalid-argument", "Mã chuyến phải có dạng TRIP-XXXX");

  // Đếm lượt TRƯỚC khi tra mã để chặn dò mã 4 ký tự; rateLimits chỉ Function ghi (Rules không có match).
  const limitRef = db.collection("rateLimits").doc(`${uid}_joinTripByCode`);
  await db.runTransaction(async (tx) => {
    const snap = await tx.get(limitRef);
    const prevStart = snap.get("windowStart");
    const next = nextRateLimit(
      { windowStartMs: prevStart instanceof Timestamp ? prevStart.toMillis() : undefined, count: snap.get("count") },
      now.getTime(),
    );
    if (next === null) throw new HttpsError("resource-exhausted", "Bạn nhập mã quá nhiều lần, thử lại sau 10 phút");
    tx.set(limitRef, { windowStart: Timestamp.fromMillis(next.windowStartMs), count: next.count });
  });

  const codeSnap = await db.collection("tripCodes").doc(code).get();
  const tripId = codeSnap.get("tripId");
  if (!codeSnap.exists || typeof tripId !== "string" || tripId === "") {
    throw new HttpsError("not-found", "Không tìm thấy chuyến đi với mã này");
  }
  const tripRef = db.collection("trips").doc(tripId);
  const memberRef = tripRef.collection("members").doc(uid);
  const userRef = db.collection("users").doc(uid);

  const result = await db.runTransaction(async (tx) => {
    const [trip, member, user] = await Promise.all([tx.get(tripRef), tx.get(memberRef), tx.get(userRef)]);
    if (!trip.exists) throw new HttpsError("not-found", "Không tìm thấy chuyến đi với mã này");
    if (trip.get("status") === "CANCELLED") throw new HttpsError("failed-precondition", "Chuyến đi đã bị hủy");
    const action = joinAction(member.exists ? member.data() : undefined);
    if (action === "ALREADY_MEMBER") throw new HttpsError("already-exists", "Bạn đã là thành viên của chuyến này");
    if (action === "ALREADY_PENDING") return { leaderId: null as string | null, status: "PENDING" };

    // Sao chép thông tin ngân hàng từ hồ sơ để VietQR dùng được (Mục 5.6).
    const profile = {
      nickname: str(user.get("fullName")) ?? str(member.get("nickname")) ?? "Thành viên",
      bankCode: str(user.get("bankCode")),
      bankAccountNo: str(user.get("bankAccountNo")),
      bankAccountName: str(user.get("bankAccountName")),
      avatarUrl: str(user.get("avatarUrl")),
    };
    tx.set(
      memberRef,
      {
        ...profile,
        role: "MEMBER",
        subRole: action === "CREATE" ? null : (member.get("subRole") ?? null),
        joinStatus: "PENDING",
        isActive: false,
        joinedAt: Timestamp.fromDate(now),
        leftAt: null,
      },
      { merge: action === "REQUEST_AGAIN" },
    );
    return { leaderId: str(trip.get("createdBy")), status: "PENDING" };
  });

  if (push && result.leaderId) {
    await sendQuietly(push.store, push.sender, [result.leaderId],
      { title: "Có yêu cầu tham gia", body: "Một người vừa xin tham gia chuyến đi của bạn" },
      { type: "JOIN_REQUEST", tripId });
  }
  return { tripId, joinStatus: result.status };
}

// ---------- reviewJoinRequest

export async function handleReviewJoinRequest(
  db: Firestore,
  push: Push | null,
  uidOrUndefined: string | undefined,
  data: unknown,
): Promise<{ joinStatus: string }> {
  const uid = requireUid(uidOrUndefined);
  const d = asRecord(data);
  const tripId = requireId(d.tripId, "tripId");
  const targetUid = requireId(d.targetUid, "targetUid");
  const decision = d.decision;
  if (decision !== "APPROVED" && decision !== "REJECTED") {
    throw new HttpsError("invalid-argument", "decision phải là APPROVED hoặc REJECTED");
  }
  const tripRef = db.collection("trips").doc(tripId);
  const memberRef = tripRef.collection("members").doc(targetUid);

  await db.runTransaction(async (tx) => {
    const [trip, member] = await Promise.all([tx.get(tripRef), tx.get(memberRef)]);
    if (!trip.exists) throw new HttpsError("not-found", "Không tìm thấy chuyến đi");
    if (trip.get("createdBy") !== uid) throw new HttpsError("permission-denied", "Chỉ Trưởng nhóm được duyệt");
    if (!member.exists || member.get("joinStatus") !== "PENDING") {
      throw new HttpsError("failed-precondition", "Yêu cầu không còn chờ duyệt");
    }
    if (decision === "APPROVED") {
      tx.update(memberRef, { joinStatus: "APPROVED", isActive: true, leftAt: null });
      tx.update(tripRef, { memberIds: FieldValue.arrayUnion(targetUid), updatedAt: FieldValue.serverTimestamp() });
    } else {
      tx.update(memberRef, { joinStatus: "REJECTED", isActive: false });
    }
  });

  if (push) {
    const approved = decision === "APPROVED";
    await sendQuietly(push.store, push.sender, [targetUid],
      {
        title: approved ? "Đã được duyệt" : "Yêu cầu bị từ chối",
        body: approved ? "Bạn đã tham gia chuyến đi" : "Trưởng nhóm đã từ chối yêu cầu tham gia",
      },
      { type: "JOIN_REVIEWED", tripId, decision });
  }
  return { joinStatus: decision };
}

// ---------- leaveTrip

export async function handleLeaveTrip(
  db: Firestore,
  uidOrUndefined: string | undefined,
  data: unknown,
  now: Date = new Date(),
): Promise<{ left: true }> {
  const uid = requireUid(uidOrUndefined);
  const tripId = requireId(asRecord(data).tripId, "tripId");
  const tripRef = db.collection("trips").doc(tripId);
  const memberRef = tripRef.collection("members").doc(uid);

  await db.runTransaction(async (tx) => {
    const [trip, member, members, expenses, settlements] = await Promise.all([
      tx.get(tripRef),
      tx.get(memberRef),
      tx.get(tripRef.collection("members").where("joinStatus", "==", "APPROVED")),
      tx.get(tripRef.collection("expenses")),
      tx.get(tripRef.collection("settlements")),
    ]);
    if (!trip.exists) throw new HttpsError("not-found", "Không tìm thấy chuyến đi");
    if (trip.get("createdBy") === uid) {
      throw new HttpsError("failed-precondition", "Trưởng nhóm không được rời nhóm; hãy hủy chuyến đi");
    }
    if (!member.exists || member.get("joinStatus") !== "APPROVED" || member.get("isActive") !== true) {
      throw new HttpsError("failed-precondition", "Bạn không còn là thành viên đang hoạt động");
    }
    // Số dư tính ở server (Mục 7.2, cùng logic client; bộ dữ liệu chung test-fixtures/debt_cases.json, TC-20).
    const net = computeNetBalances(
      members.docs.map((m) => m.id),
      expenses.docs.map((e) => {
        const x = e.data();
        return { payerId: String(x.payerId ?? ""), amount: Number(x.amount ?? 0), splits: x.splits ?? {} } as ExpenseRecord;
      }),
      settlements.docs.map((s) => {
        const x = s.data();
        return { fromId: String(x.fromId ?? ""), toId: String(x.toId ?? ""), amount: Number(x.amount ?? 0) } as SettlementRecord;
      }),
    );
    const balance = balanceOf(net, uid);
    if (balance !== 0) {
      throw new HttpsError("failed-precondition", "Còn số dư chưa tất toán", { balance });
    }
    tx.update(memberRef, { isActive: false, leftAt: Timestamp.fromDate(now) });
    tx.update(tripRef, { memberIds: FieldValue.arrayRemove(uid), updatedAt: FieldValue.serverTimestamp() });
  });
  return { left: true };
}
