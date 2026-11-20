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
import vn.udn.ute.tripmate.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** H-02: giao diện có thể chạy DEMO, chưa nối DAO Room. */
class AddExpenseFragment : DialogFragment(R.layout.fragment_add_expense) {
    companion object {
        const val BUNDLE_EXPENSE_ID = "BUNDLE_EXPENSE_ID"
        const val RESULT_KEY = "expense_saved"

        fun newInstance(expenseId: Long? = null): AddExpenseFragment = AddExpenseFragment().apply {
            arguments = Bundle().apply {
                if (expenseId != null) putLong(BUNDLE_EXPENSE_ID, expenseId)
            }
        }
    }

    private val members by lazy {
        ExpenseDraftStore.eligibleForNewExpense(ExpenseDraftStore.demoMembers())
    }
    private var selectedReceiptPath: String? = null
    private var pendingCameraFile: File? = null
    private var selectedDate: Long = System.currentTimeMillis()
    private val checkboxes = mutableMapOf<Long, CheckBox>()

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            try {
                val ext = if (requireContext().contentResolver.getType(uri) == "image/png") "png" else "jpg"
                val dest = receiptDestination(ext)
                requireContext().contentResolver.openInputStream(uri).use { stream ->
                    requireNotNull(stream) { "Không mở được ảnh hóa đơn" }
                    dest.outputStream().use { stream.copyTo(it) }
                }
                selectedReceiptPath = dest.absolutePath
                view?.let { showReceipt(it) }
            } catch (error: Exception) {
                showError("Không thể lưu ảnh: ${error.message}")
            }
        }
    }

    private val takePicture = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val temp = pendingCameraFile
        if (success && temp != null && temp.exists() && temp.length() > 0L) {
            selectedReceiptPath = temp.absolutePath
            view?.let { showReceipt(it) }
        } else {
            temp?.delete()
        }
        pendingCameraFile = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingCameraFile = savedInstanceState?.getString("pending_camera_path")?.let(::File)
        selectedReceiptPath = savedInstanceState?.getString("selected_receipt_path")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_camera_path", pendingCameraFile?.absolutePath)
        outState.putString("selected_receipt_path", selectedReceiptPath)
        super.onSaveInstanceState(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val noteInput = view.findViewById<EditText>(R.id.edtExpenseNote)
        val titleInput = view.findViewById<EditText>(R.id.edtExpenseTitle)
        val amountInput = view.findViewById<EditText>(R.id.edtExpenseAmount)
        val payerSpinner = view.findViewById<Spinner>(R.id.spinnerExpensePayer)
        val categorySpinner = view.findViewById<Spinner>(R.id.spinnerExpenseCategory)
        val memberContainer = view.findViewById<LinearLayout>(R.id.containerExpenseMembers)
        val dateLabel = view.findViewById<TextView>(R.id.tvAddExpenseDate)
        val heading = view.findViewById<TextView>(R.id.tvAddExpenseHeading)

        val categories = listOf("Ăn uống", "Lưu trú", "Di chuyển", "Vé tham quan", "Khác")
        payerSpinner.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item, members.map { it.name }
        )
        categorySpinner.adapter = ArrayAdapter(
            requireContext(), android.R.layout.simple_spinner_dropdown_item, categories
        )

        members.forEach { member ->
            val checkBox = CheckBox(requireContext()).apply {
                text = member.name
                isChecked = true
                setPadding(0, 4, 0, 4)
            }
            checkboxes[member.id] = checkBox
            memberContainer.addView(checkBox)
        }

        fun refreshDate() {
            dateLabel.text = "Ngày chi: " + SimpleDateFormat("dd/MM/yyyy", Locale("vi", "VN"))
                .format(Date(selectedDate))
        }
        refreshDate()
        dateLabel.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = selectedDate }
            DatePickerDialog(requireContext(), { _, year, month, day ->
                selectedDate = Calendar.getInstance().apply {
                    set(year, month, day, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                refreshDate()
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        val editId = arguments?.takeIf { it.containsKey(BUNDLE_EXPENSE_ID) }
            ?.getLong(BUNDLE_EXPENSE_ID)
        val existing = editId?.let { ExpenseDraftStore.find(requireContext(), it) }
        if (existing != null) {
            heading.text = "Sửa khoản chi"
            titleInput.setText(existing.title)
            amountInput.setText(existing.amount.toString())
            noteInput.setText(existing.note)
            payerSpinner.setSelection(members.indexOfFirst { it.id == existing.payerMemberId }.coerceAtLeast(0))
            categorySpinner.setSelection(categories.indexOf(existing.category).coerceAtLeast(0))
            selectedDate = existing.expenseDate
            selectedReceiptPath = existing.receiptImagePath
            checkboxes.forEach { (id, checkbox) -> checkbox.isChecked = id in existing.splitMemberIds }
            refreshDate()
            showReceipt(view)
        }

        view.findViewById<Button>(R.id.btnPickExpenseReceipt).setOnClickListener { pickImage.launch("image/*") }
        view.findViewById<Button>(R.id.btnTakeExpenseReceipt).setOnClickListener {
            try {
                // Must be inside filesDir/receipts because FileProvider exposes only that path.
                val temp = receiptDestination("jpg")
                pendingCameraFile = temp
                val uri = FileProvider.getUriForFile(
                    requireContext(), "${requireContext().packageName}.fileprovider", temp
                )
                takePicture.launch(uri)
            } catch (error: Exception) {
                showError("Kiểm tra FileProvider trong AndroidManifest: ${error.message}")
            }
        }

        view.findViewById<Button>(R.id.btnSaveAddExpense).setOnClickListener {
            val title = titleInput.text.toString().trim()
            val result = ExpenseAmountValidator.validateAmount(amountInput.text.toString())
            val chosenMembers = checkboxes.filterValues { it.isChecked }.keys.sorted()
            when {
                title.isBlank() -> titleInput.error = "Vui lòng nhập tên khoản chi"
                !result.isValid -> amountInput.error = "Số tiền phải là số nguyên dương"
                chosenMembers.isEmpty() -> showError("Hãy chọn ít nhất một người chia tiền")
                members.isEmpty() -> showError("Không có thành viên đã duyệt, còn hoạt động")
                else -> {
                    val draft = ExpenseDraft(
                        id = existing?.id ?: 0L,
                        title = title,
                        amount = requireNotNull(result.amount),
                        payerMemberId = members[payerSpinner.selectedItemPosition].id,
                        splitMemberIds = chosenMembers,
                        category = categories[categorySpinner.selectedItemPosition],
                        expenseDate = selectedDate,
                        receiptImagePath = selectedReceiptPath,
                        note = noteInput.text.toString().trim()
                    )
                    val savedId = ExpenseDraftStore.save(requireContext(), draft)
                    parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle().apply {
                        putLong("expense_id", savedId)
                    })
                    showError("Đã lưu khoản chi (bản cục bộ)")
                    dismiss()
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

    private fun showReceipt(root: View) {
        val image = root.findViewById<ImageView>(R.id.ivExpenseReceipt)
        val file = selectedReceiptPath?.let(::File)
        if (file != null && file.isFile) {
            image.visibility = View.VISIBLE
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            image.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath, options))
        } else {
            image.setImageDrawable(null)
            image.visibility = View.GONE
        }
    }

    private fun showError(message: String) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
    }
}
