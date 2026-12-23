package vn.udn.ute.tripmate.data.remote.firestore.dto

import com.google.firebase.Timestamp

/** trips/{id}/polls/{pid} kèm mảng options (DAC_TA_V7 Mục 5.3). */
data class PollDto(
    val question: String = "",
    val deadlineAt: Timestamp = Timestamp(0, 0),
    val status: String = "OPEN",
    val createdBy: String = "",
    val options: List<PollOptionDto> = emptyList(),
    val createdAt: Timestamp = Timestamp(0, 0),
)

data class PollOptionDto(
    val id: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val addedBy: String = "",
)

/** trips/{id}/polls/{pid}/votes/{uid}: ID = uid nên một người một phiếu. */
data class VoteDto(
    val optionId: String = "",
    val votedAt: Timestamp = Timestamp(0, 0),
)
