/**
 * Nạp địa điểm MẪU vào places (K2). Tên trường khớp PlaceDto.kt (có test đối chiếu), searchKey cùng thuật toán
 * với String.toSearchKey() (dùng chung test-fixtures/search_key_cases.json).
 *
 * DỮ LIỆU MẪU CHƯA KIỂM CHỨNG: tọa độ, giờ mở cửa, giá vé là ước lượng để chạy thử, không dùng cho người thật.
 * openHours chỉ hai dạng "HH:mm-HH:mm" hoặc "Cả ngày" (VIEC_CON_TREO.md mục 5).
 *
 * Cách chạy (trong thư mục functions, Node 24):
 *   node scripts/seedPlaces.ts                          # chỉ in danh sách, không ghi
 *   npx firebase emulators:exec --only firestore --project demo-tripmate "node scripts/seedPlaces.ts --write"
 *   node scripts/seedPlaces.ts --write --real --project <id>   # ghi vào dự án thật (cần Application Default Credentials)
 *
 * Không bao giờ ghi đè: địa điểm đã có (cùng ID, hoặc cùng searchKey và destination, kể cả nhập tay) được bỏ qua.
 */
import { initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";

// \s của JavaScript rộng hơn \s của Kotlin, nên liệt kê đúng các khoảng trắng ASCII.
export function toSearchKey(text: string): string {
  return text
    .toLocaleLowerCase("vi-VN")
    .trim()
    .normalize("NFD")
    .replace(/\p{Mn}+/gu, "")
    .replace(/đ/g, "d")
    .replace(/[ \t\n\v\f\r]+/g, " ");
}

type Category = "SIGHTSEEING" | "FOOD" | "BEACH" | "CAFE" | "HOTEL" | "NIGHT_MARKET";

interface Sample {
  id: string;
  name: string;
  address: string;
  category: Category;
  latitude: number;
  longitude: number;
  openHours: string;
  suggestedDurationMin: number;
  ticketPrice: number;
  highlightsNote: string;
  destination: string;
}

const DN = "Đà Nẵng";
const DL = "Đà Lạt";
const HA = "Hội An";
const PQ = "Phú Quốc";

const SAMPLES: Sample[] = [
  { id: "seed_ban_dao_son_tra", name: "Bán đảo Sơn Trà & Chùa Linh Ứng", address: "Sơn Trà, Đà Nẵng", category: "SIGHTSEEING", latitude: 16.1004, longitude: 108.2779, openHours: "06:00-18:00", suggestedDurationMin: 150, ticketPrice: 0, highlightsNote: "Đường dốc, đi xe máy cần cẩn thận.", destination: DN },
  { id: "seed_bai_bien_my_khe", name: "Bãi biển Mỹ Khê", address: "Võ Nguyên Giáp, Đà Nẵng", category: "BEACH", latitude: 16.0614, longitude: 108.247, openHours: "Cả ngày", suggestedDurationMin: 90, ticketPrice: 0, highlightsNote: "Đẹp nhất vào sáng sớm.", destination: DN },
  { id: "seed_ngu_hanh_son", name: "Ngũ Hành Sơn", address: "Ngũ Hành Sơn, Đà Nẵng", category: "SIGHTSEEING", latitude: 16.0039, longitude: 108.2635, openHours: "07:00-17:30", suggestedDurationMin: 120, ticketPrice: 40000, highlightsNote: "Nhiều bậc thang.", destination: DN },
  { id: "seed_ba_na_hills", name: "Bà Nà Hills", address: "Hòa Vang, Đà Nẵng", category: "SIGHTSEEING", latitude: 15.9977, longitude: 107.9881, openHours: "08:00-17:00", suggestedDurationMin: 420, ticketPrice: 900000, highlightsNote: "Nên dành cả ngày.", destination: DN },
  { id: "seed_cho_han", name: "Chợ Hàn", address: "Trần Phú, Đà Nẵng", category: "FOOD", latitude: 16.0685, longitude: 108.2247, openHours: "06:00-19:00", suggestedDurationMin: 60, ticketPrice: 0, highlightsNote: "Đặc sản mua làm quà.", destination: DN },
  { id: "seed_ca_phe_bac_xiu", name: "Cộng Cà Phê Bạch Đằng", address: "Bạch Đằng, Đà Nẵng", category: "CAFE", latitude: 16.069, longitude: 108.2249, openHours: "07:00-23:00", suggestedDurationMin: 60, ticketPrice: 0, highlightsNote: "Ngồi nhìn sông Hàn.", destination: DN },
  { id: "seed_cho_dem_son_tra", name: "Chợ đêm Sơn Trà", address: "Mai Hắc Đế, Đà Nẵng", category: "NIGHT_MARKET", latitude: 16.0617, longitude: 108.2317, openHours: "18:00-24:00", suggestedDurationMin: 90, ticketPrice: 0, highlightsNote: "Gần cầu Rồng.", destination: DN },
  { id: "seed_khach_san_mau", name: "Khách sạn mẫu ven biển", address: "Võ Nguyên Giáp, Đà Nẵng", category: "HOTEL", latitude: 16.064, longitude: 108.246, openHours: "Cả ngày", suggestedDurationMin: 0, ticketPrice: 0, highlightsNote: "Dữ liệu giả để thử bộ lọc.", destination: DN },
  { id: "seed_ho_xuan_huong", name: "Hồ Xuân Hương", address: "Phường 1, Đà Lạt, Lâm Đồng", category: "SIGHTSEEING", latitude: 11.9404, longitude: 108.448, openHours: "Cả ngày", suggestedDurationMin: 60, ticketPrice: 0, highlightsNote: "Đi dạo quanh hồ buổi sáng sớm hoặc chiều tối.", destination: DL },
  { id: "seed_quang_truong_lam_vien", name: "Quảng trường Lâm Viên", address: "Trần Quốc Toản, Đà Lạt", category: "SIGHTSEEING", latitude: 11.9367, longitude: 108.445, openHours: "Cả ngày", suggestedDurationMin: 45, ticketPrice: 0, highlightsNote: "Gần Hồ Xuân Hương, đẹp lúc lên đèn.", destination: DL },
  { id: "seed_doi_che_cau_dat", name: "Đồi chè Cầu Đất", address: "Xuân Trường, Đà Lạt, Lâm Đồng", category: "CAFE", latitude: 11.8722, longitude: 108.5583, openHours: "07:00-17:00", suggestedDurationMin: 120, ticketPrice: 0, highlightsNote: "Cách trung tâm khoảng 25 km, nên đi sớm.", destination: DL },
  { id: "seed_cho_dem_da_lat", name: "Chợ đêm Đà Lạt", address: "Nguyễn Thị Minh Khai, Đà Lạt", category: "NIGHT_MARKET", latitude: 11.9428, longitude: 108.4368, openHours: "17:00-23:00", suggestedDurationMin: 90, ticketPrice: 0, highlightsNote: "Mang áo ấm, buổi tối khá lạnh.", destination: DL },
  { id: "seed_pho_co_hoi_an", name: "Phố cổ Hội An", address: "Minh An, Hội An, Quảng Nam", category: "SIGHTSEEING", latitude: 15.8801, longitude: 108.338, openHours: "Cả ngày", suggestedDurationMin: 180, ticketPrice: 120000, highlightsNote: "Đẹp nhất khi thả đèn lồng buổi tối.", destination: HA },
  { id: "seed_com_ga_pho_hoi", name: "Cơm gà Phố Hội", address: "Phan Chu Trinh, Hội An", category: "FOOD", latitude: 15.8794, longitude: 108.335, openHours: "10:00-21:00", suggestedDurationMin: 60, ticketPrice: 0, highlightsNote: "Đặc sản Hội An.", destination: HA },
  { id: "seed_rung_dua_bay_mau", name: "Rừng dừa Bảy Mẫu", address: "Cẩm Thanh, Hội An, Quảng Nam", category: "SIGHTSEEING", latitude: 15.8705, longitude: 108.3692, openHours: "07:00-17:30", suggestedDurationMin: 120, ticketPrice: 150000, highlightsNote: "Đi thuyền thúng, nên mang mũ.", destination: HA },
  { id: "seed_bai_sao_phu_quoc", name: "Bãi Sao Phú Quốc", address: "An Thới, Phú Quốc, Kiên Giang", category: "BEACH", latitude: 10.0553, longitude: 104.0358, openHours: "Cả ngày", suggestedDurationMin: 180, ticketPrice: 0, highlightsNote: "Cát trắng mịn, nước trong.", destination: PQ },
  { id: "seed_lang_chai_ham_ninh", name: "Làng chài Hàm Ninh", address: "Hàm Ninh, Phú Quốc, Kiên Giang", category: "FOOD", latitude: 10.1812, longitude: 104.0435, openHours: "08:00-21:00", suggestedDurationMin: 90, ticketPrice: 0, highlightsNote: "Hải sản tươi, ngắm hoàng hôn.", destination: PQ },
  { id: "seed_cho_dem_phu_quoc", name: "Chợ đêm Phú Quốc", address: "Bạch Đằng, Dương Đông, Phú Quốc", category: "NIGHT_MARKET", latitude: 10.2155, longitude: 103.9598, openHours: "17:00-23:00", suggestedDurationMin: 90, ticketPrice: 0, highlightsNote: "Nhiều quầy hải sản nướng.", destination: PQ },
];

/** Tài liệu places đúng các trường của PlaceDto; createdAt do người ghi gắn. */
export const PLACES = SAMPLES.map(({ id, ...place }) => ({
  id,
  data: {
    ...place,
    searchKey: toSearchKey(place.name),
    ratingAvg: 0,
    reviewCount: 0,
    imageUrls: [] as string[],
  },
}));

async function main(args: string[]): Promise<void> {
  if (!args.includes("--write")) {
    for (const { id, data } of PLACES) console.log(id, "|", data.category, "|", data.openHours, "|", data.searchKey);
    console.log(`${PLACES.length} địa điểm mẫu. Chưa ghi gì (thêm --write để ghi).`);
    return;
  }
  const emulator = process.env.FIRESTORE_EMULATOR_HOST;
  const projectFlag = args.indexOf("--project");
  const projectId = projectFlag >= 0 ? args[projectFlag + 1] : process.env.GCLOUD_PROJECT;
  if (!emulator && !(args.includes("--real") && projectFlag >= 0 && projectId)) {
    throw new Error("Không thấy Emulator. Muốn ghi vào dự án thật phải thêm --real --project <id>.");
  }
  initializeApp({ projectId });
  const places = getFirestore().collection("places");
  let created = 0;
  for (const { id, data } of PLACES) {
    const byId = await places.doc(id).get();
    const byName = await places.where("searchKey", "==", data.searchKey).get();
    if (byId.exists || byName.docs.some((d) => d.get("destination") === data.destination)) {
      console.log("bỏ qua (đã có):", data.name);
      continue;
    }
    await places.doc(id).create({ ...data, createdAt: FieldValue.serverTimestamp() });
    created++;
  }
  console.log(`Đã tạo ${created}, bỏ qua ${PLACES.length - created} (${emulator ? "Emulator" : "dự án thật"}).`);
}

if (process.argv[1]?.endsWith("seedPlaces.ts")) {
  main(process.argv.slice(2)).catch((error: unknown) => {
    console.error(error instanceof Error ? error.message : error);
    process.exitCode = 1;
  });
}
