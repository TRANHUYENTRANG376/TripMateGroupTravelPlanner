package vn.udn.ute.tripmate.ui.member

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.WriterException
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentInviteQrBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.MediaExport
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.viewmodel.MemberViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel

/**
 * Frame 29 Mã QR mời (Hiền, H-05): QR chứa liên kết tripmate://join?code={tripCode} (có cả mã), sinh bằng ZXing.
 * "Chia sẻ ngay" gửi ảnh QR (PNG qua FileProvider) kèm lời mời + mã + liên kết vào bảng chia sẻ hệ thống
 * (Zalo, Messenger, Facebook, Instagram, SMS...) và luôn chép mã vào bộ nhớ tạm vì một số app bỏ qua văn bản.
 * Nhấn giữ QR để lưu ảnh vào Pictures/TripMate.
 */
class InviteQrFragment : Fragment() {
    private var _binding: FragmentInviteQrBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: MemberViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var shownCode: String? = null
    private var tripTitle: String = ""

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentInviteQrBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutInviteRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.invite_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.header.btnHeaderAction.isVisible = true
        binding.header.btnHeaderAction.setImageResource(R.drawable.ic_download)
        binding.header.btnHeaderAction.contentDescription = getString(R.string.invite_save_qr)
        binding.header.btnHeaderAction.setOnClickListener { saveQrImage() }
        binding.btnCopyCode.setOnClickListener { copyCode() }
        binding.btnShareCode.setOnClickListener { shareCode() }
        binding.ivInviteQr.setOnLongClickListener {
            saveQrImage()
            true
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch {
                    viewModel.screen.collect { state ->
                        val trip = (state as? UiState.Success)?.data?.trip ?: return@collect
                        tripTitle = trip.title
                        binding.tvInviteTripTitle.text = trip.title
                        showCode(trip.tripCode)
                    }
                }
            }
        }
    }

    /** Chỉ vẽ lại QR khi mã đổi (snapshot phát lại không tốn công sinh ảnh). */
    private fun showCode(code: String) {
        if (code == shownCode) return
        shownCode = code
        binding.tvInviteCode.text = code
        val enabled = code.isNotBlank()
        binding.btnCopyCode.isEnabled = enabled
        binding.btnShareCode.isEnabled = enabled
        if (!enabled) return
        try {
            binding.ivInviteQr.setImageBitmap(QrCodes.bitmap(QrCodes.inviteContent(code), QR_SIZE_PX))
        } catch (e: WriterException) {
            binding.ivInviteQr.setImageDrawable(null)
        }
    }

    private fun copyCode(
        @androidx.annotation.StringRes message: Int = R.string.invite_copied,
    ) {
        val code = shownCode ?: return
        requireContext().getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(code, code))
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun shareCode() {
        val code = shownCode ?: return
        val text = getString(R.string.invite_share_text_link, tripTitle, code, QrCodes.inviteContent(code))
        val image =
            try {
                MediaExport.cacheForShare(requireContext(), SHARED_DIR, "TripMate_$code.png", qrPng(code))
            } catch (e: Exception) {
                null
            }
        val send =
            Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.invite_share_subject))
                if (image != null) {
                    type = MediaExport.MIME_PNG
                    putExtra(Intent.EXTRA_STREAM, image)
                    clipData = ClipData.newRawUri(code, image)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } else {
                    type = "text/plain"
                }
            }
        // Facebook/Instagram thường bỏ văn bản dựng sẵn: chép mã trước để người dùng dán.
        copyCode(R.string.invite_copied_for_share)
        Log.i(TAG, "Calling Intent.createChooser: action=${send.action}, type=${send.type}, code=$code, hasImage=${image != null}")
        try {
            startActivity(Intent.createChooser(send, getString(R.string.invite_share)))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "ActivityNotFoundException for share chooser", e)
            Toast.makeText(requireContext(), R.string.invite_no_share_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveQrImage() {
        val code = shownCode ?: return
        val saved = MediaExport.saveToPublic(requireContext(), "TripMate_$code.png", MediaExport.MIME_PNG, qrPng(code))
        Toast
            .makeText(
                requireContext(),
                if (saved != null) R.string.invite_qr_saved else R.string.invite_qr_save_failed,
                Toast.LENGTH_SHORT,
            ).show()
    }

    /** Ảnh PNG nền trắng: QR + mã chuyến bên dưới để người nhận nhập tay khi không quét được. */
    private fun qrPng(code: String): ByteArray {
        val qr = QrCodes.bitmap(QrCodes.inviteContent(code), QR_SIZE_PX)
        val out = Bitmap.createBitmap(QR_SIZE_PX, QR_SIZE_PX + CAPTION_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(qr, 0f, 0f, null)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = CAPTION_TEXT_PX
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.15f
            }
        canvas.drawText(code, QR_SIZE_PX / 2f, QR_SIZE_PX + CAPTION_PX * 0.62f, paint)
        return java.io.ByteArrayOutputStream().use { stream ->
            out.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, stream)
            stream.toByteArray()
        }
    }

    override fun onDestroyView() {
        shownCode = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val QR_SIZE_PX = 600
        private const val CAPTION_PX = 110
        private const val CAPTION_TEXT_PX = 56f
        private const val PNG_QUALITY = 100
        private const val SHARED_DIR = "shared"
        private const val TAG = "InviteQrShare"

        fun newInstance() = InviteQrFragment()
    }
}
