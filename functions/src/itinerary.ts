/**
 * Phần thuần của generateItinerary (DAC_TA_V7 Mục 5.6): kiểm tra đầu vào, dựng prompt, kiểm tra JSON do LLM trả,
 * dựng danh sách hoạt động khớp trường của activities (Mục 5.1). Không phụ thuộc Firebase để test thuần.
 */

export const PACE_LEVELS = ["RELAXED", "BALANCED", "EXPLORE"] as const;
export const BUDGET_TIERS = ["ECONOMY", "MODERATE", "LUXURY"] as const;
export const PLACE_CATEGORIES = ["SIGHTSEEING", "FOOD", "BEACH", "CAFE", "HOTEL", "NIGHT_MARKET"] as const;

/** Ví dụ trong Mục 5.6: 5 lần mỗi chuyến mỗi ngày. */
export const DAILY_GENERATE_LIMIT = 5;
export const MAX_PLACES_IN_PROMPT = 100;
const MAX_TRIP_ID_LENGTH = 128;
const LAST_MINUTE_OF_DAY = 1439;
const MAX_NOTE_LENGTH = 200;

export interface GenerateRequest {
  tripId: string;
  paceLevel: string;
  budgetTier: string;
  preferredTopics: string[];
}

export interface PlaceInfo {
  id: string;
  name: string;
  category: string;
  address: string;
  latitude: number;
  longitude: number;
  openHours: string;
  suggestedDurationMin: number;
  ticketPrice: number;
}

/** Một phần tử activities trả về client; client tự gắn updatedAt khi ghi batch. */
export interface GeneratedActivity {
  dayIndex: number;
  orderIndex: number;
  placeId: string;
  title: string;
  category: string;
  location: string;
  lat: number;
  lng: number;
  startTimeMin: number;
  endTimeMin: number;
  transportMode: string;
  travelFromPrevMin: number;
  distanceFromPrevKm: number;
  costEstimate: number;
  note: string | null;
  status: "PENDING";
}

export class InvalidInputError extends Error {}

/** Mọi hàm kiểm tra kiểu và độ dài đầu vào (Mục 12.6). */
export function parseGenerateRequest(data: unknown): GenerateRequest {
  if (typeof data !== "object" || data === null) throw new InvalidInputError("Thiếu dữ liệu");
  const d = data as Record<string, unknown>;
  const tripId = d.tripId;
  if (typeof tripId !== "string" || tripId.length === 0 || tripId.length > MAX_TRIP_ID_LENGTH || tripId.includes("/")) {
    throw new InvalidInputError("tripId không hợp lệ");
  }
  if (typeof d.paceLevel !== "string" || !(PACE_LEVELS as readonly string[]).includes(d.paceLevel)) {
    throw new InvalidInputError("paceLevel không hợp lệ");
  }
  if (typeof d.budgetTier !== "string" || !(BUDGET_TIERS as readonly string[]).includes(d.budgetTier)) {
    throw new InvalidInputError("budgetTier không hợp lệ");
  }
  const topics = d.preferredTopics;
  if (
    !Array.isArray(topics) ||
    topics.length === 0 ||
    topics.length > PLACE_CATEGORIES.length ||
    !topics.every((t) => typeof t === "string" && (PLACE_CATEGORIES as readonly string[]).includes(t))
  ) {
    throw new InvalidInputError("preferredTopics không hợp lệ");
  }
  return { tripId, paceLevel: d.paceLevel, budgetTier: d.budgetTier, preferredTopics: [...new Set(topics as string[])] };
}

/** Ngày theo múi giờ Asia/Ho_Chi_Minh, dạng yyyy-MM-dd, làm khóa bộ đếm mỗi ngày. */
export function vnDateKey(date: Date): string {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh" }).format(date);
}

/** Số ngày của chuyến (tính cả hai đầu) theo ngày Việt Nam. */
export function tripDayCount(startDate: Date, endDate: Date): number {
  const start = Date.parse(vnDateKey(startDate));
  const end = Date.parse(vnDateKey(endDate));
  return Math.max(1, Math.round((end - start) / 86_400_000) + 1);
}

/**
 * Bộ đếm lưu trong trips (Mục 5.6): aiGenerateDate + aiGenerateCount.
 * Trả số lần mới, hoặc null nếu đã hết lượt hôm nay.
 */
export function nextGenerateCount(storedDate: unknown, storedCount: unknown, today: string): number | null {
  const count = storedDate === today && typeof storedCount === "number" ? storedCount : 0;
  return count >= DAILY_GENERATE_LIMIT ? null : count + 1;
}

export function buildPrompt(request: GenerateRequest, destination: string, days: number, places: PlaceInfo[]): string {
  const placeLines = places
    .map(
      (p) =>
        `- id=${p.id} | ${p.name} | ${p.category} | mở cửa: ${p.openHours || "không rõ"} | ` +
        `thời lượng gợi ý: ${p.suggestedDurationMin} phút | giá vé: ${p.ticketPrice} VNĐ`,
    )
    .join("\n");
  return [
    `Lập lịch trình du lịch ${days} ngày tại ${destination}.`,
    `Nhịp độ: ${request.paceLevel}. Mức chi: ${request.budgetTier}. Chủ đề ưu tiên: ${request.preferredTopics.join(", ")}.`,
    "Chỉ được chọn địa điểm trong danh sách sau (dùng đúng id):",
    placeLines,
    "Trả về DUY NHẤT một đối tượng JSON, không kèm giải thích, theo dạng:",
    '{"activities":[{"dayIndex":1,"placeId":"<id>","startTimeMin":450,"endTimeMin":540,"note":"<ghi chú ngắn>"}]}',
    `dayIndex từ 1 đến ${days}; startTimeMin và endTimeMin là số phút tính từ 00:00 (0 đến 1439), endTimeMin lớn hơn startTimeMin;` +
      " các hoạt động trong cùng một ngày không chồng giờ.",
  ].join("\n");
}

/** Lấy đối tượng JSON từ câu trả lời (bỏ khối ```json nếu có). */
export function extractJson(text: string): unknown {
  const fenced = text.match(/```(?:json)?\s*([\s\S]*?)```/);
  const body = (fenced ? fenced[1] : text).trim();
  const start = body.indexOf("{");
  const end = body.lastIndexOf("}");
  if (start < 0 || end <= start) throw new Error("Không có JSON trong câu trả lời");
  return JSON.parse(body.slice(start, end + 1));
}

const isInt = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v);

/**
 * Kiểm tra JSON do LLM trả (Mục 5.6): placeId phải tồn tại, giờ hợp lệ, không chồng giờ trong ngày.
 * Phần tử sai bị bỏ. Thông tin địa điểm lấy từ places, không lấy từ LLM.
 * travelFromPrevMin, distanceFromPrevKm, transportMode để 0/rỗng: đặc tả không quy định cách ước tính.
 */
export function toActivities(raw: unknown, places: Map<string, PlaceInfo>, days: number): GeneratedActivity[] {
  const items = (raw as { activities?: unknown })?.activities;
  if (!Array.isArray(items)) return [];

  const valid = items.flatMap((item) => {
    const a = item as Record<string, unknown>;
    if (!isInt(a?.dayIndex) || a.dayIndex < 1 || a.dayIndex > days) return [];
    if (typeof a.placeId !== "string") return [];
    const place = places.get(a.placeId);
    if (!place) return [];
    if (!isInt(a.startTimeMin) || a.startTimeMin < 0 || a.startTimeMin > LAST_MINUTE_OF_DAY) return [];
    const fallbackEnd = Math.min(LAST_MINUTE_OF_DAY, a.startTimeMin + Math.max(place.suggestedDurationMin, 0));
    const end =
      isInt(a.endTimeMin) && a.endTimeMin > a.startTimeMin && a.endTimeMin <= LAST_MINUTE_OF_DAY ? a.endTimeMin : fallbackEnd;
    const note = typeof a.note === "string" && a.note.trim() ? a.note.trim().slice(0, MAX_NOTE_LENGTH) : null;
    return [{ dayIndex: a.dayIndex, place, startTimeMin: a.startTimeMin, endTimeMin: end, note }];
  });

  const result: GeneratedActivity[] = [];
  for (let day = 1; day <= days; day++) {
    const ofDay = valid.filter((a) => a.dayIndex === day).sort((x, y) => x.startTimeMin - y.startTimeMin);
    let lastEnd = -1;
    for (const a of ofDay) {
      if (a.startTimeMin < lastEnd) continue; // chồng giờ: bỏ
      lastEnd = a.endTimeMin;
      result.push({
        dayIndex: day,
        orderIndex: result.filter((r) => r.dayIndex === day).length + 1,
        placeId: a.place.id,
        title: a.place.name,
        category: a.place.category,
        location: a.place.address,
        lat: a.place.latitude,
        lng: a.place.longitude,
        startTimeMin: a.startTimeMin,
        endTimeMin: a.endTimeMin,
        transportMode: "",
        travelFromPrevMin: 0,
        distanceFromPrevKm: 0,
        costEstimate: a.place.ticketPrice,
        note: a.note,
        status: "PENDING",
      });
    }
  }
  return result;
}
