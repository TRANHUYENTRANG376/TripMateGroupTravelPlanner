package vn.udn.ute.tripmate.ui.expense

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentExportReportBinding
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.MediaExport
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.io.ByteArrayOutputStream
import java.time.temporal.ChronoUnit

/**
 * Frame Figma "Xuất báo cáo" (Hiền, H-04; giao diện làm lại theo Figma, logic dữ liệu giữ nguyên):
 * chọn Tệp PDF / Bảng Excel (.xlsx thật), 3 công tắc (lịch trình, chi tiêu + dư nợ, ảnh hóa đơn),
 * "Tải xuống báo cáo" lưu vào Downloads/TripMate qua MediaStore (không cần quyền) và giữ một bản trong cache/exports
 * để chia sẻ bằng ACTION_SEND + FileProvider. Dữ liệu lấy từ Firestore (ExpenseViewModel), không phụ thuộc server SQL.
 * Công tắc ảnh hóa đơn ẩn khi Constants.STORAGE_AVAILABLE = false (gói Spark không có Storage).
 */
class ExportReportFragment : Fragment() {
    private var _binding: FragmentExportReportBinding? = null
    private val binding get() = _binding!!

    private val factory get() = (requireActivity().application as TripMateApplication).viewModelFactory
    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private var latest: ExpenseOverview? = null
    private var lastShareUri: Uri? = null
    private var lastMime: String = MediaExport.MIME_PDF
    private var formatXlsx = false
    private var working = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { state ->
            formatXlsx = state.getBoolean(STATE_XLSX, false)
            lastMime = state.getString(STATE_MIME) ?: MediaExport.MIME_PDF
            lastShareUri = state.getString(STATE_URI)?.let(Uri::parse)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_XLSX, formatXlsx)
        outState.putString(STATE_MIME, lastMime)
        outState.putString(STATE_URI, lastShareUri?.toString())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExportReportBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutExportRoot.applySystemInsetsPadding(bottom = true)
        binding.header.tvHeaderTitle.setText(R.string.export_title)
        binding.header.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        binding.cardFormatPdf.setOnClickListener { selectFormat(xlsx = false) }
        binding.cardFormatXlsx.setOnClickListener { selectFormat(xlsx = true) }
        if (savedInstanceState == null) {
            binding.switchSchedule.isChecked = true
            binding.switchExpenses.isChecked = true
            binding.switchReceipts.isChecked = Constants.STORAGE_AVAILABLE
        }
        // Gói Spark không có Storage nên không có ảnh hóa đơn để đính kèm: ẩn công tắc.
        binding.switchReceipts.isVisible = Constants.STORAGE_AVAILABLE
        binding.dividerReceipts.isVisible = Constants.STORAGE_AVAILABLE
        binding.btnDownloadReport.setOnClickListener { export() }
        binding.btnShareReport.setOnClickListener { shareLatest() }
        selectFormat(formatXlsx)
        binding.btnShareReport.isVisible = lastShareUri != null

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.currentTripId.collect(viewModel::bind) }
                launch { viewModel.overview.collect(::render) }
                // Giữ luồng lịch trình hoạt động để có sẵn khi bấm xuất.
                launch { viewModel.activities.collect { } }
                launch { viewModel.events.collect(::showExpenseEvent) }
            }
        }
    }

    private fun selectFormat(xlsx: Boolean) {
        formatXlsx = xlsx
        val stroke = resources.getDimensionPixelSize(R.dimen.export_card_stroke)
        binding.cardFormatPdf.strokeWidth = if (xlsx) 0 else stroke
        binding.cardFormatXlsx.strokeWidth = if (xlsx) stroke else 0
        binding.cardFormatPdf.isChecked = !xlsx
        binding.cardFormatXlsx.isChecked = xlsx
    }

    private fun render(state: UiState<ExpenseOverview>) {
        latest = (state as? UiState.Success)?.data
        val data = latest
        val days =
            data?.trip?.let { (ChronoUnit.DAYS.between(it.startDate, it.endDate) + 1).toInt().coerceAtLeast(1) }
        binding.switchSchedule.text =
            if (days != null) getString(R.string.export_include_schedule, days) else getString(R.string.export_include_schedule_plain)
        binding.tvExportSummary.text =
            when {
                data != null -> getString(R.string.export_summary, data.expenses.size, data.budget.totalSpent.toCurrencyVn())
                state is UiState.Error -> state.message
                state is UiState.Empty -> getString(R.string.state_empty_no_trip)
                else -> getString(R.string.state_loading)
            }
        updateButtons()
    }

    private fun updateButtons() {
        binding.btnDownloadReport.isEnabled = latest != null && !working
        binding.btnDownloadReport.text = if (working) "" else getString(R.string.export_download)
        binding.btnDownloadReport.icon =
            if (working) null else androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_download)
        binding.progressExport.isVisible = working
    }

    private fun export() {
        val data =
            latest ?: run {
                toast(getString(R.string.export_not_ready))
                return
            }
        val options =
            ExpenseReportWriter.Options(
                includeSchedule = binding.switchSchedule.isChecked,
                includeExpenses = binding.switchExpenses.isChecked,
                includeReceipts = Constants.STORAGE_AVAILABLE && binding.switchReceipts.isChecked,
            )
        if (!options.includeSchedule && !options.includeExpenses && !options.includeReceipts) {
            toast(getString(R.string.export_nothing_selected))
            return
        }
        val xlsx = formatXlsx
        val mime = if (xlsx) MediaExport.MIME_XLSX else MediaExport.MIME_PDF
        val name = fileName(if (xlsx) "xlsx" else "pdf")
        val activities = viewModel.activities.value
        val appContext = requireContext().applicationContext
        val writer = ExpenseReportWriter(appContext)
        working = true
        updateButtons()
        viewLifecycleOwner.lifecycleScope.launch {
            val result =
                try {
                    val receipts = if (!xlsx && options.includeReceipts) loadReceipts(data) else emptyMap()
                    Result.success(
                        withContext(Dispatchers.IO) {
                            val bytes =
                                ByteArrayOutputStream().use { out ->
                                    if (xlsx) {
                                        writer.writeXlsx(out, data, activities, options)
                                    } else {
                                        writer.writePdf(out, data, activities, receipts, options)
                                    }
                                    out.toByteArray()
                                }
                            val share = MediaExport.cacheForShare(appContext, EXPORT_DIR, name, bytes)
                            val saved = MediaExport.saveToPublic(appContext, name, mime, bytes)
                            share to saved
                        },
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            working = false
            if (_binding == null) return@launch
            updateButtons()
            result
                .onSuccess { (share, saved) ->
                    lastShareUri = share
                    lastMime = mime
                    binding.btnShareReport.isVisible = true
                    val message =
                        if (saved != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            getString(R.string.export_saved_downloads, name)
                        } else {
                            getString(R.string.export_saved_app_folder, name)
                        }
                    Snackbar
                        .make(binding.root, message, Snackbar.LENGTH_LONG)
                        .setAction(R.string.export_open) { shareLatest() }
                        .show()
                }.onFailure { toast(getString(R.string.export_failed, it.message.orEmpty())) }
        }
    }

    /**
     * Ảnh hóa đơn cho PDF (H-10, tối ưu bộ nhớ): ưu tiên bản thu nhỏ 400 px (thumbUrl) vì khung ảnh trong PDF nhỏ,
     * giải mã RGB_565 (2 byte/điểm ảnh, bằng nửa ARGB_8888), cạnh tối đa RECEIPT_MAX_PX. Ảnh tải lỗi thì bỏ qua.
     */
    private suspend fun loadReceipts(data: ExpenseOverview): Map<String, Bitmap> {
        val context = requireContext()
        val loader = context.imageLoader
        return data.expenses
            .mapNotNull { e ->
                val url = e.thumbUrl ?: e.receiptUrl ?: return@mapNotNull null
                val request =
                    ImageRequest
                        .Builder(context)
                        .data(url)
                        .size(RECEIPT_MAX_PX)
                        .allowHardware(false)
                        .bitmapConfig(Bitmap.Config.RGB_565)
                        .build()
                val drawable = (loader.execute(request) as? SuccessResult)?.drawable ?: return@mapNotNull null
                e.id to drawable.toBitmap()
            }.toMap()
    }

    private fun shareLatest() {
        val uri =
            lastShareUri ?: run {
                toast(getString(R.string.export_need_file_first))
                return
            }
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = lastMime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        try {
            startActivity(Intent.createChooser(send, getString(R.string.export_share_chooser)))
        } catch (e: ActivityNotFoundException) {
            toast(getString(R.string.export_failed, e.message.orEmpty()))
        }
    }

    private fun fileName(ext: String): String {
        val code =
            latest
                ?.trip
                ?.tripCode
                ?.filter { it.isLetterOrDigit() }
                .orEmpty()
                .ifEmpty { "chuyen_di" }
        return "TripMate_${code}_${System.currentTimeMillis() / 1000}.$ext"
    }

    private fun toast(text: String) {
        if (isAdded) Toast.makeText(requireContext(), text, Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        latest = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val EXPORT_DIR = "exports"
        private const val RECEIPT_MAX_PX = 400
        private const val STATE_XLSX = "formatXlsx"
        private const val STATE_MIME = "lastMime"
        private const val STATE_URI = "lastUri"

        fun newInstance() = ExportReportFragment()
    }
}
