/**
 * Cloud Functions của TripMate (DAC_TA_V7 Mục 5.6). P7 (Trang): generateItinerary, deleteTrip.
 * Hàm của Hiền (joinTripByCode, reviewJoinRequest, leaveTrip, onExpenseCreated, onPollCreated) và
 * Khuyên: onReviewWritten (Đợt C, export ở cuối tệp).
 *
 * Khóa LLM chỉ đọc qua defineSecret (Secret Manager), đặt bằng: firebase functions:secrets:set LLM_API_KEY (Mục 8.2 bước 5).
 */
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { getStorage } from "firebase-admin/storage";
import { defineSecret } from "firebase-functions/params";
import { onCall } from "firebase-functions/v2/https";
import { setGlobalOptions } from "firebase-functions/v2/options";
import { handleDeleteTrip, handleGenerateItinerary } from "./handlers.js";
import { createLlmClient } from "./llm.js";
import { handleJoinTripByCode, handleLeaveTrip, handleReviewJoinRequest } from "./members.js";
import { firestoreTokenStore } from "./push.js";

initializeApp();
// us-central1 khớp FirebaseFunctions.getInstance() mặc định của client. Đổi sang vùng gần Việt Nam
// (ví dụ asia-southeast1) thì phải đổi cả AppContainer. TODO(Trang): chọn vùng.
setGlobalOptions({ region: "us-central1", maxInstances: 10 });

const llmApiKey = defineSecret("LLM_API_KEY");

export const generateItinerary = onCall(
  { secrets: [llmApiKey], timeoutSeconds: 60, memory: "512MiB" },
  (request) => handleGenerateItinerary(getFirestore(), createLlmClient(llmApiKey.value()), request.auth?.uid, request.data),
);

export const deleteTrip = onCall({ timeoutSeconds: 300 }, (request) =>
  handleDeleteTrip(getFirestore(), getStorage().bucket(), request.auth?.uid, request.data),
);

// Khuyên (K-02): tính lại ratingAvg và reviewCount khi đánh giá đổi. Đặt sau setGlobalOptions để nhận cùng vùng.
export { onReviewWritten } from "./onReviewWritten.js";

// Hiền (H-01): FCM "Có khoản chi mới" cho người trong splits, trừ người tạo; dọn token chết.
export { onExpenseCreated } from "./onExpenseCreated.js";

// Hiền (H-05): tham gia bằng mã, duyệt, rời nhóm. Thông báo FCM dùng chung push.ts.
const memberPush = () => ({ store: firestoreTokenStore(getFirestore()), sender: getMessaging() });

export const joinTripByCode = onCall((request) =>
  handleJoinTripByCode(getFirestore(), memberPush(), request.auth?.uid, request.data),
);

export const reviewJoinRequest = onCall((request) =>
  handleReviewJoinRequest(getFirestore(), memberPush(), request.auth?.uid, request.data),
);

export const leaveTrip = onCall((request) => handleLeaveTrip(getFirestore(), request.auth?.uid, request.data));

// Hiền (H-06): FCM "Có bình chọn mới" tới thành viên của chuyến, trừ người tạo.
export { onPollCreated } from "./onPollCreated.js";
