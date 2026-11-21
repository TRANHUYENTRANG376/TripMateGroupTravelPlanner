package vn.udn.ute.tripmate.ui.expense

import android.app.DatePickerDialog
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.data.local.entity.CategoriesEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** H-02: Room save/update + per-expense split amounts, linked to a real trip_id. */
class AddExpenseFragment : DialogFragment(R.layout.fragment_add_expense) {
    companion object {
        const val BUNDLE_EXPENSE_ID = "BUNDLE_EXPENSE_ID"
        const val RESULT_KEY = "expense_saved"
        fun newInstance(tripId: Long, expenseId: Long? = null): AddExpenseFragment = AddExpenseFragment().apply {
            arguments = FinanceTripArgs.of(tripId).apply {
                if (expenseId != null) putLong(BUNDLE_EXPENSE_ID, expenseId)
            }
        }
    }

    private var members = listOf<ExpenseMemberChoice>()
    private var categories = listOf<CategoriesEntity>()
    private var existing: ExpenseDraft? = null
    private var selectedReceiptPath: String? = null
    private var pendingCameraFile: File? = null
    private var selectedDate: Long = System.currentTimeMillis()
    private val checkboxes = mutableMapOf<Long, CheckBox>()

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val ext = if (requireContext().contentResolver.getType(uri) == "image/png") "png" else "jpg"
                val dest = receiptDestination(ext)
                requireContext().contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Không mở được ảnh" }
                    dest.outputStream().use { input.copyTo(it) }
                }
                selectedReceiptPath = dest.absolutePath
                view?.let(::showReceipt)
            } catch (e: Exception) { showError("Không lưu được ảnh: ${e.message}") }
        }
    }

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val temp = pendingCameraFile
        if (ok && temp != null && temp.exists() && temp.length() > 0) {
            selectedReceiptPath = temp.absolutePath
            view?.let(::showReceipt)
        } else temp?.delete()
        pendingCameraFile = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCameraFile = savedInstanceState?.getString("pending_camera_path")?.let(::File)
        selectedReceiptPath = savedInstanceState?.getString("selected_receipt_path")
        savedInstanceState?.getLong("selected_date")?.let { selectedDate = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_camera_path", pendingCameraFile?.absolutePath)
        outState.putString("selected_receipt_path", selectedReceiptPath)
        outState.putLong("selected_date", selectedDate)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val tripId = FinanceTripArgs.get(this)
        val title = view.findViewById<EditText>(R.id.edtExpenseTitle)
        val amount = view.findViewById<EditText>(R.id.edtExpenseAmount)
        val note = view.findViewById<EditText>(R.id.edtExpenseNote)
        val payer = view.findViewById<Spinner>(R.id.spinnerExpensePayer)
        val category = view.findViewById<Spinner>(R.id.spinnerExpenseCategory)
        val memberContainer = view.findViewById<LinearLayout>(R.id.containerExpenseMembers)
        val dateLabel = view.findViewById<TextView>(R.id.tvAddExpenseDate)
        val heading = view.findViewById<TextView>(R.id.tvAddExpenseHeading)
        val save = view.findViewById<Button>(R.id.btnSaveAddExpense)
        save.isEnabled = false

        fun refreshDate() {
            dateLabel.text = "Ngày chi: " + SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN")).format(Date(selectedDate))
        }
        refreshDate()
        dateLabel.setOnClickListener {
            val day = Calendar.getInstance().apply { timeInMillis = selectedDate }
            DatePickerDialog(requireContext(), { _, year, month, date ->
                selectedDate = Calendar.getInstance().apply {
                    set(year, month, date, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                refreshDate()
            }, day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH)).show()
        }
        view.findViewById<Button>(R.id.btnPickExpenseReceipt).setOnClickListener { pickImage.launch("image/*") }
        view.findViewById<Button>(R.id.btnTakeExpenseReceipt).setOnClickListener {
            try {
                val file = receiptDestination("jpg")
                pendingCameraFile = file
                takePicture.launch(FileProvider.getUriForFile(requireContext(), "${requireContext().packageName}.fileprovider", file))
            } catch (e: Exception) { showError("Không mở được camera: ${e.message}") }
        }
        if (tripId == null) { heading.text = "Chưa chọn chuyến đi (thiếu tripId)"; return }

        val repository = ExpenseRoomRepository(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching {
                repository.trip(tripId)
                val editId = arguments?.takeIf { it.containsKey(BUNDLE_EXPENSE_ID) }?.getLong(BUNDLE_EXPENSE_ID)
                existing = editId?.let { repository.expense(tripId, it) }
                if (editId != null) requireNotNull(existing) { "Khoản chi không tồn tại" }
                members = repository.members(tripId).filter {
                    (it.joinStatus == "APPROVED" && it.isActive) ||
                        (it.id == existing?.payerMemberId) || (it.id in existing?.splitMemberIds.orEmpty())
                }
                categories = repository.categories()
            }.onSuccess {
                if (members.isEmpty()) {
                    heading.text = "Chưa có thành viên đã duyệt và đang hoạt động"
                    return@onSuccess
                }
                payer.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, members.map { it.name })
                category.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, categories.map { it.name })
                val editing = existing
                if (editing != null) {
                    heading.text = "Sửa khoản chi"
                    title.setText(editing.title)
                    amount.setText(editing.amount.toString())
                    note.setText(editing.note)
                    selectedDate = editing.expenseDate
                    if (savedInstanceState == null) selectedReceiptPath = editing.receiptImagePath
                    payer.setSelection(members.indexOfFirst { it.id == editing.payerMemberId }.coerceAtLeast(0))
                    category.setSelection(categories.indexOfFirst { it.categoryId == editing.categoryId }.coerceAtLeast(0))
                }
                checkboxes.clear()
                memberContainer.removeAllViews()
                members.forEach { m ->
                    val checkbox = CheckBox(requireContext()).apply {
                        text = if (m.isActive) m.name else "${m.name} (đã rời nhóm)"
                        isChecked = editing?.let { m.id in it.splitMemberIds } ?: true
                        isEnabled = m.isActive && m.joinStatus == "APPROVED" || isChecked
                        setPadding(0, 4, 0, 4)
                    }
                    checkboxes[m.id] = checkbox
                    memberContainer.addView(checkbox)
                }
                refreshDate()
                showReceipt(view)
                save.isEnabled = true
            }.onFailure { heading.text = "Lỗi Room: ${it.message}" }
        }

        save.setOnClickListener {
            val amountValidation = ExpenseAmountValidator.validateAmount(amount.text.toString())
            val chosenMembers = checkboxes.filterValues { it.isChecked }.keys.sorted()
            val payerId = members.getOrNull(payer.selectedItemPosition)?.id
            val categoryId = categories.getOrNull(category.selectedItemPosition)?.categoryId
            when {
                title.text.isBlank() -> title.error = "Vui lòng nhập tên khoản chi"
                !amountValidation.isValid -> amount.error = "Số tiền phải là số nguyên dương"
                chosenMembers.isEmpty() -> showError("Hãy chọn ít nhất một người chia tiền")
                payerId == null || categoryId == null -> showError("Thiếu người thanh toán hoặc danh mục")
                else -> {
                    save.isEnabled = false
                    val draft = ExpenseDraft(
                        id = existing?.id ?: 0L,
                        title = title.text.toString().trim(),
                        amount = requireNotNull(amountValidation.amount),
                        payerMemberId = payerId,
                        splitMemberIds = chosenMembers,
                        category = categories.first { it.categoryId == categoryId }.name,
                        categoryId = categoryId,
                        expenseDate = selectedDate,
                        receiptImagePath = selectedReceiptPath,
                        note = note.text.toString().trim()
                    )
                    viewLifecycleOwner.lifecycleScope.launch {
                        runCatching { repository.save(tripId, draft) }.onSuccess { id ->
                            parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle().apply { putLong("expense_id", id) })
                            dismiss()
                        }.onFailure {
                            save.isEnabled = true
                            showError("Lưu Room thất bại: ${it.message}")
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun receiptDestination(ext: String): File {
        val dir = File(requireContext().filesDir, "receipts").apply { mkdirs() }
        return File(dir, "receipt_${UUID.randomUUID()}.$ext")
    }

    private fun showReceipt(view: View) {
        val image = view.findViewById<ImageView>(R.id.ivExpenseReceipt)
        val file = selectedReceiptPath?.let(::File)
        if (file?.isFile == true) {
            image.visibility = View.VISIBLE
            image.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = 4 }))
        } else image.visibility = View.GONE
    }

    private fun showError(message: String) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }
}
