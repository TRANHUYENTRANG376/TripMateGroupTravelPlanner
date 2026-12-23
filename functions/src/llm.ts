/**
 * Lớp gọi LLM tách riêng (DAC_TA_V7 Mục 5.6). Đặc tả chỉ quy định khóa LLM_API_KEY nằm trong Secret Manager
 * (Mục 8.2 bước 5), không nêu nhà cung cấp.
 *
 * TODO(Trang): chọn nhà cung cấp LLM rồi cài đặt createLlmClient(). Cho đến khi đó generateItinerary trả lỗi
 * failed-precondition ("LLM chưa được cấu hình") và bộ test dùng LLM giả.
 */
export interface LlmClient {
  /** Gửi prompt, trả văn bản trả lời (kỳ vọng là JSON theo định dạng trong prompt). */
  complete(prompt: string): Promise<string>;
}

export class LlmNotConfiguredError extends Error {
  constructor() {
    super("LLM chưa được cấu hình");
  }
}

export function createLlmClient(apiKey: string): LlmClient {
  return {
    async complete(): Promise<string> {
      // TODO(Trang): gọi API của nhà cung cấp đã chọn bằng apiKey, kèm thời gian chờ.
      void apiKey;
      throw new LlmNotConfiguredError();
    },
  };
}
