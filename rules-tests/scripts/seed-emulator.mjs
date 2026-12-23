// Nạp dữ liệu mẫu giống Figma vào Firebase Emulator (Auth + Firestore) để chạy app bản debug.
// CHỈ dùng với emulator: projectId "demo-tripmate" (tiền tố demo- không bao giờ trỏ tới dự án thật),
// host 127.0.0.1. Không ghi gì vào dự án Firebase thật.
//
// Chạy (ở thư mục rules-tests, Java 21+):
//   npm run emulator:start            (cửa sổ 1, giữ chạy)
//   npm run emulator:seed             (cửa sổ 2)
// Rồi cài app: ./gradlew installDebug -Ptripmate.useEmulator=true
//
// Tài khoản thử (chỉ tồn tại trong emulator):
//   leader@tripmate.test / Test@1234  (Trần Huyền Trang, Trưởng nhóm)
//   hien@tripmate.test, huy@tripmate.test, khuyen@tripmate.test, duy@tripmate.test / Test@1234
// Dữ liệu chỉ là minh họa (giống Figma), app luôn đọc dữ liệu thật từ Firestore emulator.
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, setDoc, Timestamp } from 'firebase/firestore';

const PROJECT_ID = 'demo-tripmate';
const HOST = '127.0.0.1';
const AUTH_PORT = 9099;
const FIRESTORE_PORT = 8080;
const PASSWORD = 'Test@1234';
const TRIP = 'trip-danang-hoian';
const CODE = 'TRIP-4821';
const DAY_MS = 24 * 60 * 60 * 1000;
const VN_OFFSET_MS = 7 * 60 * 60 * 1000;

if (!PROJECT_ID.startsWith('demo-')) throw new Error('Chỉ được nạp vào project demo- của emulator');

const people = [
  { key: 'leader', email: 'leader@tripmate.test', name: 'Trần Huyền Trang', phone: '0901234567', role: 'LEADER', subRole: null,
    bank: { bankCode: 'VCB', bankAccountNo: '0011000123456', bankAccountName: 'TRAN HUYEN TRANG' } },
  { key: 'hien', email: 'hien@tripmate.test', name: 'Đoàn Thị Mai Hiền', phone: '0912345678', role: 'MEMBER', subRole: 'Thủ quỹ',
    bank: { bankCode: 'TCB', bankAccountNo: '19033334444', bankAccountName: 'DOAN THI MAI HIEN' } },
  { key: 'huy', email: 'huy@tripmate.test', name: 'Hà An Huy', phone: '0923456789', role: 'MEMBER', subRole: 'Lái xe', bank: {} },
  { key: 'khuyen', email: 'khuyen@tripmate.test', name: 'Ka Khuyên', phone: '0934567890', role: 'MEMBER', subRole: null, bank: {} },
  { key: 'duy', email: 'duy@tripmate.test', name: 'Hoàng Đức Duy', phone: '0945678901', role: 'MEMBER', subRole: null, bank: {}, pending: true },
];

/** Tạo (hoặc đăng nhập nếu đã có) tài khoản trong Auth emulator, trả uid. */
async function ensureUser(email, displayName) {
  const base = `http://${HOST}:${AUTH_PORT}/identitytoolkit.googleapis.com/v1`;
  const body = JSON.stringify({ email, password: PASSWORD, displayName, returnSecureToken: true });
  let res = await fetch(`${base}/accounts:signUp?key=demo-key`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body });
  if (!res.ok) res = await fetch(`${base}/accounts:signInWithPassword?key=demo-key`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body });
  const json = await res.json();
  if (!json.localId) throw new Error(`Không tạo được ${email}: ${JSON.stringify(json)}`);
  return json.localId;
}

/** Ngày thứ n (0 = hôm nay) lúc 00:00 giờ Việt Nam. */
function vnDay(offsetDays) {
  const now = new Date(Date.now() + VN_OFFSET_MS);
  const midnightVn = Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate()) - VN_OFFSET_MS;
  return Timestamp.fromMillis(midnightVn + offsetDays * DAY_MS);
}
const at = (day, minutes) => Timestamp.fromMillis(day.toMillis() + minutes * 60 * 1000);
const searchKey = (s) => s.toLowerCase().normalize('NFD').replace(/\p{Mn}+/gu, '').replace(/đ/g, 'd').replace(/\s+/g, ' ').trim();

async function main() {
  for (const p of people) p.uid = await ensureUser(p.email, p.name);
  const byKey = Object.fromEntries(people.map((p) => [p.key, p]));
  const approved = people.filter((p) => !p.pending);
  const memberIds = approved.map((p) => p.uid);
  const start = vnDay(2);
  const end = vnDay(6);
  const now = Timestamp.now();

  const env = await initializeTestEnvironment({ projectId: PROJECT_ID, firestore: { host: HOST, port: FIRESTORE_PORT } });
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    const put = (path, data) => setDoc(doc(db, path), data);

    for (const p of people) {
      await put(`users/${p.uid}`, {
        email: p.email, phoneNumber: p.phone, fullName: p.name, avatarUrl: null,
        bankCode: p.bank.bankCode ?? null, bankAccountNo: p.bank.bankAccountNo ?? null, bankAccountName: p.bank.bankAccountName ?? null,
        fcmTokens: [], createdAt: now, updatedAt: now,
      });
      await put(`phoneIndex/${p.phone}`, { uid: p.uid });
    }

    await put(`trips/${TRIP}`, {
      tripCode: CODE, title: 'Đà Nẵng - Hội An', destination: 'Đà Nẵng', lodgingName: 'Khách sạn Sala Đà Nẵng',
      lodgingLat: 16.0610, lodgingLng: 108.2455, expectedMemberCount: 4, totalBudget: 5000000,
      startDate: start, endDate: end, paceLevel: 'BALANCED', budgetTier: 'MODERATE',
      preferredTopics: ['FOOD', 'BEACH', 'CHECKIN'], coverImageUrl: null, status: 'PLANNING',
      createdBy: byKey.leader.uid, memberIds, createdAt: now, updatedAt: now,
    });
    await put(`tripCodes/${CODE}`, { tripId: TRIP, createdAt: now, tripName: 'Đà Nẵng - Hội An' });

    for (const p of people) {
      await put(`trips/${TRIP}/members/${p.uid}`, {
        nickname: p.name, role: p.role, subRole: p.subRole, joinStatus: p.pending ? 'PENDING' : 'APPROVED',
        isActive: !p.pending, joinedAt: now, leftAt: null,
        bankCode: p.bank.bankCode ?? null, bankAccountNo: p.bank.bankAccountNo ?? null, bankAccountName: p.bank.bankAccountName ?? null,
        avatarUrl: null,
      });
    }

    const places = [
      { id: 'my-khe', dest: 'Đà Nẵng', name: 'Bãi biển Mỹ Khê', address: 'Phước Mỹ, Sơn Trà, Đà Nẵng', category: 'BEACH', lat: 16.0544, lng: 108.2475, price: 0, rating: 4.7 },
      { id: 'son-tra', dest: 'Đà Nẵng', name: 'Bán đảo Sơn Trà & Chùa Linh Ứng', address: 'Thọ Quang, Q. Sơn Trà, TP. Đà Nẵng', category: 'SIGHTSEEING', lat: 16.1003, lng: 108.2772, price: 0, rating: 4.8 },
      { id: 'nam-danh', dest: 'Đà Nẵng', name: 'Hải sản Năm Đảnh', address: 'K139 Trần Quang Khải, Sơn Trà', category: 'FOOD', lat: 16.0896, lng: 108.2447, price: 320000, rating: 4.5 },
      { id: 'cau-rong', dest: 'Đà Nẵng', name: 'Cầu Rồng & Chợ đêm', address: 'Nguyễn Văn Linh, Hải Châu', category: 'NIGHT_MARKET', lat: 16.0611, lng: 108.2275, price: 0, rating: 4.6 },
      { id: 'sala', dest: 'Đà Nẵng', name: 'Khách sạn Sala Đà Nẵng', address: '36-38 Lâm Hoành, Sơn Trà', category: 'HOTEL', lat: 16.0610, lng: 108.2455, price: 1050000, rating: 4.4 },
      { id: 'hoi-an', dest: 'Hội An', name: 'Phố cổ Hội An', address: 'TP. Hội An, Quảng Nam', category: 'SIGHTSEEING', lat: 15.8801, lng: 108.3380, price: 120000, rating: 4.9 },
      { id: 'com-ga-hoi-an', dest: 'Hội An', name: 'Cơm gà Phố Hội', address: '22 Phan Chu Trinh, Hội An', category: 'FOOD', lat: 15.8794, lng: 108.3350, price: 55000, rating: 4.6 },
      { id: 'rung-dua-bay-mau', dest: 'Hội An', name: 'Rừng dừa Bảy Mẫu', address: 'Cẩm Thanh, Hội An, Quảng Nam', category: 'SIGHTSEEING', lat: 15.8705, lng: 108.3692, price: 150000, rating: 4.7 },
      { id: 'ho-xuan-huong', dest: 'Đà Lạt', name: 'Hồ Xuân Hương', address: 'Phường 1, TP. Đà Lạt, Lâm Đồng', category: 'SIGHTSEEING', lat: 11.9404, lng: 108.4480, price: 0, rating: 4.8 },
      { id: 'doi-che-cau-dat', dest: 'Đà Lạt', name: 'Đồi chè Cầu Đất', address: 'Xuân Trường, TP. Đà Lạt, Lâm Đồng', category: 'CAFE', lat: 11.8722, lng: 108.5583, price: 90000, rating: 4.7 },
      { id: 'cho-dem-da-lat', dest: 'Đà Lạt', name: 'Chợ đêm Đà Lạt', address: 'Nguyễn Thị Minh Khai, TP. Đà Lạt', category: 'NIGHT_MARKET', lat: 11.9428, lng: 108.4368, price: 0, rating: 4.6 },
      { id: 'bai-sao-phu-quoc', dest: 'Phú Quốc', name: 'Bãi Sao Phú Quốc', address: 'An Thới, TP. Phú Quốc, Kiên Giang', category: 'BEACH', lat: 10.0553, lng: 104.0358, price: 0, rating: 4.8 },
      { id: 'lang-chai-ham-ninh', dest: 'Phú Quốc', name: 'Làng chài Hàm Ninh', address: 'Hàm Ninh, TP. Phú Quốc, Kiên Giang', category: 'FOOD', lat: 10.1812, lng: 104.0435, price: 250000, rating: 4.6 },
      { id: 'cho-dem-phu-quoc', dest: 'Phú Quốc', name: 'Chợ đêm Phú Quốc', address: 'Bạch Đằng, Dương Đông, Phú Quốc', category: 'NIGHT_MARKET', lat: 10.2155, lng: 103.9598, price: 0, rating: 4.5 },
    ];
    for (const pl of places) {
      await put(`places/${pl.id}`, {
        name: pl.name, searchKey: searchKey(pl.name), address: pl.address, category: pl.category,
        latitude: pl.lat, longitude: pl.lng, openHours: '06:00 - 21:00', suggestedDurationMin: 150,
        ticketPrice: pl.price, ratingAvg: pl.rating, reviewCount: 2340,
        highlightsNote: 'Cung đường ven biển thoáng đẹp, thích hợp đi buổi sáng 08:00-10:30.',
        imageUrls: [], destination: pl.dest, createdAt: now,
      });
    }

    const acts = [
      [1, 1, 'my-khe', 'Bãi biển Mỹ Khê', 'BEACH', 450, 540, 'GRAB', 12, 4.8, 0, 'Tắm biển sớm & chụp ảnh bình minh'],
      [1, 2, 'son-tra', 'Bán đảo Sơn Trà', 'SIGHTSEEING', 555, 690, 'MOTORBIKE', 18, 8.2, 0, 'Chùa Linh Ứng & Đỉnh Bàn Cờ'],
      [1, 3, 'nam-danh', 'Hải sản Năm Đảnh', 'FOOD', 735, 810, 'GRAB', 15, 5.5, 320000, 'Ăn trưa hải sản tươi sống địa phương'],
      [1, 4, 'cau-rong', 'Cầu Rồng & Chợ đêm', 'NIGHT_MARKET', 1170, 1290, 'GRAB', 10, 3.1, 0, 'Dạo bờ sông Hàn & thưởng thức đặc sản'],
      [2, 1, 'hoi-an', 'Phố cổ Hội An', 'SIGHTSEEING', 480, 690, 'CAR', 45, 30.0, 120000, 'Đi bộ phố cổ, chùa Cầu'],
      [2, 2, null, 'Cơm gà Bà Buội', 'FOOD', 720, 780, 'WALK', 8, 0.6, 50000, 'Đặc sản Hội An'],
      [3, 1, null, 'Bà Nà Hills', 'SIGHTSEEING', 480, 900, 'CAR', 50, 25.0, 900000, 'Cầu Vàng, làng Pháp'],
      [3, 2, null, 'Bánh tráng cuốn thịt heo Trần', 'FOOD', 1110, 1170, 'GRAB', 40, 24.0, 150000, 'Đặc sản Đà Nẵng'],
    ];
    for (const [day, order, placeId, title, category, startMin, endMin, mode, travel, km, cost, note] of acts) {
      const pl = places.find((p) => p.id === placeId);
      await put(`trips/${TRIP}/activities/d${day}-${order}`, {
        dayIndex: day, orderIndex: order, placeId, title, category, location: pl?.address ?? 'Đà Nẵng',
        lat: pl?.lat ?? 16.06 + order * 0.01, lng: pl?.lng ?? 108.22 + order * 0.01, startTimeMin: startMin, endTimeMin: endMin,
        transportMode: mode, travelFromPrevMin: travel, distanceFromPrevKm: km,
        costEstimate: cost, note, status: 'PENDING', updatedAt: now,
      });
    }

    const four = approved.map((p) => p.uid);
    const equal = (amount) => {
      const base = Math.floor(amount / four.length);
      const splits = Object.fromEntries(four.map((u) => [u, base]));
      splits[four[0]] += amount - base * four.length;
      return splits;
    };
    const expenses = [
      ['e1', 'leader', 'FOOD', 'Ăn tối hải sản Năm Đảnh', 1280000, at(start, 1185)],
      ['e2', 'huy', 'LODGING', 'Khách sạn Sala Đà Nẵng', 2100000, at(vnDay(3), 840)],
      ['e3', 'hien', 'TRANSPORT', 'Thuê 2 xe máy 2 ngày', 480000, at(start, 500)],
      ['e4', 'leader', 'TICKET', 'Vé tham quan Hội An', 340000, at(vnDay(3), 990)],
    ];
    for (const [id, payer, cat, title, amount, date] of expenses) {
      await put(`trips/${TRIP}/expenses/${id}`, {
        payerId: byKey[payer].uid, categoryId: cat, title, amount, receiptUrl: null, thumbUrl: null,
        expenseDate: date, splitType: 'EQUAL', splits: equal(amount), createdBy: byKey[payer].uid, createdAt: now, updatedAt: now,
      });
    }

    const deadline = Timestamp.fromMillis(Date.now() + 2 * DAY_MS);
    await put(`trips/${TRIP}/polls/poll-lunch`, {
      question: 'Trưa Ngày 1 nhóm ăn ở đâu?', deadlineAt: deadline, status: 'OPEN', createdBy: byKey.leader.uid, createdAt: now,
      options: [
        { id: 'o1', title: 'Hải sản Năm Đảnh · Sơn Trà', subtitle: 'Giá hợp lý', addedBy: byKey.leader.uid },
        { id: 'o2', title: 'Cơm niêu Nhà Đỏ · Trung tâm', subtitle: 'Món Việt gia đình', addedBy: byKey.hien.uid },
        { id: 'o3', title: 'Bánh tráng cuốn thịt heo Trần', subtitle: 'Đặc sản Đà Nẵng', addedBy: byKey.huy.uid },
      ],
    });
    const votes = [['leader', 'o1'], ['hien', 'o1'], ['huy', 'o1'], ['khuyen', 'o2']];
    for (const [who, option] of votes) {
      await put(`trips/${TRIP}/polls/poll-lunch/votes/${byKey[who].uid}`, { optionId: option, votedAt: now });
    }

    for (const p of approved) {
      await put(`trips/${TRIP}/prepConfigs/${p.uid}`, {
        speedMode: 'NORMAL', hygieneMin: 25, outfitMin: 20, breakfastMin: 30, bufferMin: 15, autoAlarmEnabled: true, updatedAt: now,
      });
    }
    // Báo thức của Trưởng nhóm: Dậy 05:48 · Đi 07:18 cho hoạt động đầu tiên 07:30 (5 ngày).
    for (let day = 1; day <= 5; day++) {
      await put(`trips/${TRIP}/alarms/${byKey.leader.uid}_${day}`, {
        userId: byKey.leader.uid, dayIndex: day, alarmDate: vnDay(1 + day), wakeUpTimeMin: 348, departTimeMin: 438,
        firstActivityTitle: day === 1 ? 'Bãi biển Mỹ Khê' : `Hoạt động đầu tiên ngày ${day}`, isManual: false, isEnabled: true,
      });
    }
    await put(`users/${byKey.leader.uid}/favorites/son-tra`, { savedAt: now });
    await put(`users/${byKey.leader.uid}/favorites/hoi-an`, { savedAt: now });
    await put(`users/${byKey.leader.uid}/favorites/my-khe`, { savedAt: now });

    await put(`places/son-tra/reviews/${byKey.leader.uid}`, {
      rating: 5,
      highlightTags: ['Cảnh đẹp', 'Thoáng mát'],
      comment: 'Đường ven biển buổi sáng rất thoáng và dễ đi.',
      authorName: byKey.leader.name,
      authorAvatarUrl: null,
      createdAt: now,
    });
    await put(`places/my-khe/reviews/${byKey.leader.uid}`, {
      rating: 5,
      highlightTags: ['Thoáng mát', 'Miễn phí vé'],
      comment: 'Bãi cát sạch, đón bình minh rất đẹp.',
      authorName: byKey.leader.name,
      authorAvatarUrl: null,
      createdAt: now,
    });
    await put(`places/son-tra/reviews/${byKey.hien.uid}`, {
      rating: 4,
      highlightTags: ['Chụp ảnh đẹp'],
      comment: 'Chùa Linh Ứng nhìn ra biển cực đẹp.',
      authorName: byKey.hien.name,
      authorAvatarUrl: null,
      createdAt: now,
    });
  });
  await env.cleanup();
  console.log(`Đã nạp dữ liệu mẫu vào emulator (project ${PROJECT_ID}): 5 tài khoản, chuyến ${CODE}, 8 hoạt động, 4 khoản chi, 1 bình chọn, 5 báo thức.`);
}

main().catch((e) => { console.error(e); process.exit(1); });
