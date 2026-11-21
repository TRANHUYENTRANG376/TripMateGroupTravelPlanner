package vn.udn.ute.tripmate.domain.generator

data class DiaDiemGoiY(
    val ten: String,
    val chuDe: String,
    val mucChiPhi: String,
    val thoiLuong: String
)

data class HoatDongLichTrinh(
    val buoi: String,
    val tenDiaDiem: String,
    val moTa: String
)

data class NgayLichTrinh(
    val ngay: Int,
    val danhSachHoatDong: List<HoatDongLichTrinh>
)

object LocalItineraryGenerator {

    private val khoDiaDiem = listOf(
        DiaDiemGoiY("Tham quan danh lam thắng cảnh", "NATURE", "ECONOMY", "2 giờ"),
        DiaDiemGoiY("Khám phá ẩm thực địa phương", "FOOD", "ECONOMY", "1 giờ"),
        DiaDiemGoiY("Tham quan bảo tàng", "CULTURE", "ECONOMY", "2 giờ"),
        DiaDiemGoiY("Check-in địa điểm nổi tiếng", "PHOTOGRAPHY", "MODERATE", "1 giờ"),
        DiaDiemGoiY("Trải nghiệm mua sắm", "SHOPPING", "MODERATE", "2 giờ"),
        DiaDiemGoiY("Tham gia hoạt động ngoài trời", "ADVENTURE", "LUXURY", "3 giờ"),
        DiaDiemGoiY("Nghỉ dưỡng và thư giãn", "RELAX", "LUXURY", "2 giờ"),
        DiaDiemGoiY("Khám phá phố về đêm", "NIGHTLIFE", "MODERATE", "2 giờ")
    )

    fun taoLichTrinh(
        soNgay: Int,
        danhSachChuDe: List<String>,
        mucChiPhi: String
    ): List<NgayLichTrinh> {

        require(soNgay > 0)

        val diaDiemPhuHop = khoDiaDiem.filter { diaDiem ->
            diaDiem.chuDe in danhSachChuDe &&
                    mucChiPhiPhuHop(diaDiem.mucChiPhi, mucChiPhi)
        }

        val danhSach = if (diaDiemPhuHop.isEmpty()) {
            khoDiaDiem.filter {
                mucChiPhiPhuHop(it.mucChiPhi, mucChiPhi)
            }
        } else {
            diaDiemPhuHop
        }

        val cacBuoi = listOf("Buổi sáng", "Buổi trưa", "Buổi chiều", "Buổi tối")

        return (1..soNgay).map { ngay ->
            val hoatDong = cacBuoi.mapIndexed { index, buoi ->
                val diaDiem = danhSach[
                    ((ngay - 1) * cacBuoi.size + index) % danhSach.size
                ]

                HoatDongLichTrinh(
                    buoi = buoi,
                    tenDiaDiem = diaDiem.ten,
                    moTa = "Thời lượng dự kiến: ${diaDiem.thoiLuong}"
                )
            }

            NgayLichTrinh(
                ngay = ngay,
                danhSachHoatDong = hoatDong
            )
        }
    }

    private fun mucChiPhiPhuHop(
        chiPhiDiaDiem: String,
        mucChiPhi: String
    ): Boolean {
        return when (mucChiPhi) {
            "ECONOMY" -> chiPhiDiaDiem == "ECONOMY"
            "MODERATE" -> chiPhiDiaDiem != "LUXURY"
            "LUXURY" -> true
            else -> true
        }
    }
}
