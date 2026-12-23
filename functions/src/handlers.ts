/**
 * Thân xử lý của generateItinerary và deleteTrip, nhận Firestore/Storage và LLM qua tham số để test trên Emulator
 * với LLM giả (DAC_TA_V7 Mục 5.6, 12.6). index.ts chỉ bọc onCall.
 */
import type { Firestore } from "firebase-admin/firestore";
import { HttpsError } from "firebase-functions/v2/https";
import { computeNetBalances, countUnsettled, type ExpenseRecord, type SettlementRecord } from "./balance.js";
import {
  InvalidInputError,
  MAX_PLACES_IN_PROMPT,
  buildPrompt,
  extractJson,
  nextGenerateCount,
  parseGenerateRequest,
  toActivities,
  tripDayCount,
  vnDateKey,
  type GeneratedActivity,
  type PlaceInfo,
} from "./itinerary.js";
import { LlmNotConfiguredError, type LlmClient } from "./llm.js";

/** Bucket Storage tối thiểu mà deleteTrip cần. */
export interface PrefixDeleter {
  deleteFiles(options: { prefix: string; force?: boolean }): Promise<unknown>;
}

const MAX_TRIP_ID_LENGTH = 128;

function requireUid(uid: string | undefined): string {
  if (!uid) throw new HttpsError("unauthenticated", "Cần đăng nhập");
  return uid;
}

function asDate(value: unknown): Date | null {
  return value && typeof (value as { toDate?: unknown }).toDate === "function"
    ? (value as { toDate(): Date }).toDate()
    : null;
}

export async function handleGenerateItinerary(
  db: Firestore,
  llm: LlmClient,
  uidOrUndefined: string | undefined,
  data: unknown,
  now: Date = new Date(),
): Promise<{ activities: GeneratedActivity[] }> {
  const uid = requireUid(uidOrUndefined);
  let request;
  try {
    request = parseGenerateRequest(data);
  } catch (e) {
    throw new HttpsError("invalid-argument", (e as InvalidInputError).message);
  }

  const tripRef = db.collection("trips").doc(request.tripId);
  const today = vnDateKey(now);

  // Kiểm tra Trưởng nhóm và giới hạn số lần gọi trong một transaction (bộ đếm lưu trong trips, Mục 5.6).
  const trip = await db.runTransaction(async (tx) => {
    const snap = await tx.get(tripRef);
    if (!snap.exists) throw new HttpsError("not-found", "Không tìm thấy chuyến đi");
    const t = snap.data() ?? {};
    if (t.createdBy !== uid) throw new HttpsError("permission-denied", "Chỉ Trưởng nhóm được tạo lịch trình");
    if (t.status === "CANCELLED") throw new HttpsError("failed-precondition", "Chuyến đã bị hủy");
    const next = nextGenerateCount(t.aiGenerateDate, t.aiGenerateCount, today);
    if (next === null) throw new HttpsError("resource-exhausted", "Đã hết lượt tạo lịch trình hôm nay");
    tx.update(tripRef, { aiGenerateDate: today, aiGenerateCount: next });
    return t;
  });

  const start = asDate(trip.startDate);
  const end = asDate(trip.endDate);
  if (!start || !end) throw new HttpsError("failed-precondition", "Chuyến thiếu ngày đi hoặc ngày về");
  const days = tripDayCount(start, end);
  const destination = typeof trip.destination === "string" ? trip.destination : "";

  const placesSnap = await db
    .collection("places")
    .where("destination", "==", destination)
    .limit(MAX_PLACES_IN_PROMPT)
    .get();
  const places = new Map<string, PlaceInfo>(
    placesSnap.docs.map((doc) => {
      const p = doc.data();
      return [
        doc.id,
        {
          id: doc.id,
          name: String(p.name ?? ""),
          category: String(p.category ?? "SIGHTSEEING"),
          address: String(p.address ?? ""),
          latitude: Number(p.latitude ?? 0),
          longitude: Number(p.longitude ?? 0),
          openHours: String(p.openHours ?? ""),
          suggestedDurationMin: Number(p.suggestedDurationMin ?? 0),
          ticketPrice: Number(p.ticketPrice ?? 0),
        },
      ];
    }),
  );
  if (places.size === 0) throw new HttpsError("failed-precondition", "Chưa có địa điểm cho điểm đến này");

  let answer: string;
  try {
    answer = await llm.complete(buildPrompt(request, destination, days, [...places.values()]));
  } catch (e) {
    if (e instanceof LlmNotConfiguredError) throw new HttpsError("failed-precondition", e.message);
    throw new HttpsError("internal", "Gọi LLM thất bại");
  }

  let activities: GeneratedActivity[];
  try {
    activities = toActivities(extractJson(answer), places, days);
  } catch {
    throw new HttpsError("internal", "LLM trả dữ liệu không hợp lệ");
  }
  if (activities.length === 0) throw new HttpsError("internal", "LLM không trả hoạt động hợp lệ");
  return { activities };
}

export async function handleDeleteTrip(
  db: Firestore,
  bucket: PrefixDeleter,
  uidOrUndefined: string | undefined,
  data: unknown,
): Promise<{ deleted: true }> {
  const uid = requireUid(uidOrUndefined);
  const d = (typeof data === "object" && data !== null ? data : {}) as Record<string, unknown>;
  const tripId = d.tripId;
  if (typeof tripId !== "string" || tripId.length === 0 || tripId.length > MAX_TRIP_ID_LENGTH || tripId.includes("/")) {
    throw new HttpsError("invalid-argument", "tripId không hợp lệ");
  }
  if (d.confirmDataLoss !== undefined && typeof d.confirmDataLoss !== "boolean") {
    throw new HttpsError("invalid-argument", "confirmDataLoss không hợp lệ");
  }
  const confirmDataLoss = d.confirmDataLoss === true;

  const tripRef = db.collection("trips").doc(tripId);
  const snap = await tripRef.get();
  if (!snap.exists) throw new HttpsError("not-found", "Không tìm thấy chuyến đi");
  const trip = snap.data() ?? {};
  if (trip.createdBy !== uid) throw new HttpsError("permission-denied", "Chỉ Trưởng nhóm được xóa chuyến");

  // Mục 12.6: còn thành viên có số dư ròng khác 0 thì từ chối, trừ khi đã xác nhận hai bước.
  if (!confirmDataLoss) {
    const [members, expenses, settlements] = await Promise.all([
      tripRef.collection("members").where("joinStatus", "==", "APPROVED").get(),
      tripRef.collection("expenses").get(),
      tripRef.collection("settlements").get(),
    ]);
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
    const unsettled = countUnsettled(net);
    if (unsettled > 0) {
      throw new HttpsError("failed-precondition", "Còn thành viên chưa tất toán", { unsettledMembers: unsettled });
    }
  }

  // Hard Delete (Mục 5.6): mã chuyến, tài liệu chuyến cùng mọi subcollection, rồi thư mục Storage trips/{id}/.
  const code = typeof trip.tripCode === "string" ? trip.tripCode : "";
  if (code && !code.includes("/")) {
    const codeRef = db.collection("tripCodes").doc(code);
    const codeSnap = await codeRef.get();
    if (codeSnap.exists && codeSnap.get("tripId") === tripId) await codeRef.delete();
  }
  await db.recursiveDelete(tripRef);
  await bucket.deleteFiles({ prefix: `trips/${tripId}/`, force: true });
  return { deleted: true };
}
