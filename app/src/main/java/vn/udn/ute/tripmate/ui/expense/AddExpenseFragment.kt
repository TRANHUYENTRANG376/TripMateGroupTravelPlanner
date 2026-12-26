package vn.udn.ute.tripmate.ui.expense

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.google.android.material.chip.Chip
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.TripMateApplication
import vn.udn.ute.tripmate.databinding.FragmentAddExpenseBinding
import vn.udn.ute.tripmate.databinding.ItemExpenseChipBinding
import vn.udn.ute.tripmate.model.Expense
import vn.udn.ute.tripmate.model.ExpenseCategory
import vn.udn.ute.tripmate.model.JoinStatus
import vn.udn.ute.tripmate.model.TripMember
import vn.udn.ute.tripmate.model.UiState
import vn.udn.ute.tripmate.utils.Constants
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.toCurrencyVn
import vn.udn.ute.tripmate.viewmodel.ExpenseOverview
import vn.udn.ute.tripmate.viewmodel.ExpenseViewModel
import vn.udn.ute.tripmate.viewmodel.SaveState
import vn.udn.ute.tripmate.viewmodel.SessionViewModel
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

class AddExpenseFragment : Fragment() {

    private var _binding: FragmentAddExpenseBinding? = null
    private val binding get() = _binding!!

    private val factory get() =
        (requireActivity().application as TripMateApplication).viewModelFactory

    private val viewModel: ExpenseViewModel by activityViewModels { factory }
    private val session: SessionViewModel by activityViewModels { factory }

    private val editingId: String?
        get() = arguments?.getString(BUNDLE_EXPENSE_ID)

    private var initialized = false
    private var selectedDate: LocalDate = LocalDate.now()
    private var payerId: String? = null
    private var categoryId: String = ExpenseCategory.FOOD.name
    private var splitType: String = SPLIT_EQUAL
    private var splitIds: MutableSet<String> = linkedSetOf()

    private val customAmounts: MutableMap<String, Long> = linkedMapOf()

    private var receiptUri: Uri? = null
    private var cameraFile: File? = null
    private var removeExistingReceipt = false
    private var isFormattingAmount = false
    private var baseUpdatedAt: Long? = null
    private var existing: Expense? = null
    private var choices: List<TripMember> = emptyList()

    private val pickImage =
        registerForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                cameraFile?.delete()
                cameraFile = null
                receiptUri = uri
                renderReceipt()
            }
        }

    private var pendingCamera: File? = null

    private val takePicture =
        registerForActivityResult(
            ActivityResultContracts.TakePicture()
        ) { ok ->
            val file = pendingCamera
            pendingCamera = null

            if (ok && file != null && file.length() > 0L) {
                cameraFile?.delete()
                cameraFile = file
                receiptUri = providerUri(file)
                renderReceipt()
            } else {
                file?.delete()
            }
        }

    private val cameraPermission =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                launchCamera()
            } else {
                toast(R.string.expense_error_camera)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            viewModel.resetSave()
        }

        savedInstanceState?.let { s ->

            initialized = s.getBoolean(STATE_INITIALIZED)

            selectedDate = LocalDate.ofEpochDay(
                s.getLong(STATE_DATE, selectedDate.toEpochDay())
            )

            payerId = s.getString(STATE_PAYER)

            categoryId = s.getString(STATE_CATEGORY) ?: categoryId

            splitType = s.getString(STATE_SPLIT_TYPE) ?: SPLIT_EQUAL

            splitIds = s.getStringArrayList(STATE_SPLITS)
                ?.toCollection(linkedSetOf()) ?: linkedSetOf()

            val customKeys =
                s.getStringArrayList(STATE_CUSTOM_KEYS).orEmpty()

            val customVals = s.getLongArray(STATE_CUSTOM_VALS)

            if (customVals != null) {
                customKeys.forEachIndexed { idx, uid ->
                    if (idx < customVals.size) {
                        customAmounts[uid] = customVals[idx]
                    }
                }
            }

            receiptUri = s.getString(STATE_RECEIPT)?.let(Uri::parse)

            cameraFile = s.getString(STATE_CAMERA_FILE)?.let(::File)

            pendingCamera =
                s.getString(STATE_PENDING_CAMERA)?.let(::File)

            removeExistingReceipt =
                s.getBoolean(STATE_REMOVE_RECEIPT)

            baseUpdatedAt =
                if (s.containsKey(STATE_BASE_UPDATED_AT)) {
                    s.getLong(STATE_BASE_UPDATED_AT)
                } else {
                    null
                }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        outState.putBoolean(STATE_INITIALIZED, initialized)
        outState.putLong(STATE_DATE, selectedDate.toEpochDay())
        outState.putString(STATE_PAYER, payerId)
        outState.putString(STATE_CATEGORY, categoryId)
        outState.putString(STATE_SPLIT_TYPE, splitType)

        outState.putStringArrayList(
            STATE_SPLITS,
            ArrayList(splitIds)
        )

        val keys = customAmounts.keys.toList()

        outState.putStringArrayList(
            STATE_CUSTOM_KEYS,
            ArrayList(keys)
        )

        outState.putLongArray(
            STATE_CUSTOM_VALS,
            keys.map { customAmounts[it] ?: 0L }.toLongArray()
        )

        outState.putString(
            STATE_RECEIPT,
            receiptUri?.toString()
        )

        outState.putString(
            STATE_CAMERA_FILE,
            cameraFile?.absolutePath
        )

        outState.putString(
            STATE_PENDING_CAMERA,
            pendingCamera?.absolutePath
        )

        outState.putBoolean(
            STATE_REMOVE_RECEIPT,
            removeExistingReceipt
        )

        baseUpdatedAt?.let {
            outState.putLong(STATE_BASE_UPDATED_AT, it)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding = FragmentAddExpenseBinding.inflate(
            inflater,
            container,
            false
        )

        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(view, savedInstanceState)

        binding.layoutAddExpenseRoot.applySystemInsetsPadding(
            bottom = true,
            includeIme = true
        )

        binding.header.tvHeaderTitle.setText(
            if (editingId == null) {
                R.string.expense_add_title
            } else {
                R.string.expense_edit_title
            }
        )

        binding.header.btnBack.setOnClickListener {
            requireActivity().onBackPressedDispatcher.onBackPressed()
        }

        binding.btnSaveAddExpense.isEnabled = false

        buildCategoryChips()

        // Ẩn thông báo lỗi khi nhập lại tên
        binding.edtExpenseTitle.doAfterTextChanged {
            binding.tvTitleError.isVisible = false
        }

        // Định dạng số tiền khi nhập
        binding.edtExpenseAmount.doAfterTextChanged { editable ->

            if (isFormattingAmount) return@doAfterTextChanged

            val digits = editable
                ?.toString()
                .orEmpty()
                .filter(Char::isDigit)

            val formatted =
                if (digits.isEmpty()) "" else formatDigits(digits)

            if (editable?.toString() != formatted) {

                isFormattingAmount = true

                binding.edtExpenseAmount.setText(formatted)

                binding.edtExpenseAmount.setSelection(
                    formatted.length
                )

                isFormattingAmount = false
            }

            binding.tvAmountError.isVisible = false
            renderSplitPreview()
        }

        binding.rowPayerPicker.setOnClickListener {
            showPayerPicker()
        }

        binding.rowSplitMode.setOnClickListener {
            showSplitModePicker()
        }

        binding.rowExpenseDate.setOnClickListener {
            showDatePicker()
        }

        datePicker()?.let(::attachDateListener)

        renderDate()

        binding.tvReceiptLabel.isVisible =
            Constants.STORAGE_AVAILABLE

        binding.layoutReceiptPicker.isVisible =
            Constants.STORAGE_AVAILABLE

        binding.btnPickExpenseReceipt.setOnClickListener {
            pickImage.launch(
                PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }

        binding.btnTakeExpenseReceipt.setOnClickListener {

            val granted =
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED

            if (granted) {
                launchCamera()
            } else {
                cameraPermission.launch(Manifest.permission.CAMERA)
            }
        }

        binding.btnRemoveReceipt.setOnClickListener {
            cameraFile?.delete()
            cameraFile = null
            receiptUri = null
            removeExistingReceipt = true
            renderReceipt()
        }

        // Sự kiện nhấn nút lưu khoản chi
        binding.btnSaveAddExpense.setOnClickListener {
            save()
        }

        viewLifecycleOwner.lifecycleScope.launch {

            viewLifecycleOwner.repeatOnLifecycle(
                Lifecycle.State.STARTED
            ) {
                launch {
                    session.currentTripId.collect(viewModel::bind)
                }

                launch {
                    viewModel.overview.collect(::render)
                }

                launch {
                    viewModel.events.collect(::showExpenseEvent)
                }

                launch {
                    viewModel.saveState.collect(::onSaveState)
                }
            }
        }
    }

    private fun render(state: UiState<ExpenseOverview>) {

        val data =
            (state as? UiState.Success)?.data ?: run {
                binding.btnSaveAddExpense.isEnabled = false
                return
            }

        val id = editingId

        existing = id?.let { eid ->
            data.expenses.firstOrNull { it.id == eid }
        }

        if (id != null && existing == null) {
            toast(R.string.expense_not_found)
            parentFragmentManager.popBackStack()
            return
        }

        if (choices.isEmpty()) {
            setUpMembers(data)

            if (initialized) {
                applySelections()
            } else {
                prefill()
            }
        }

        binding.btnSaveAddExpense.isEnabled =
            choices.isNotEmpty() &&
                    viewModel.saveState.value != SaveState.Saving

        renderReceipt()
    }

    private fun setUpMembers(data: ExpenseOverview) {

        val old = existing

        val keep = old?.let {
            it.splits.keys + it.payerId
        }.orEmpty()

        choices = data.members
            .filter {
                (it.joinStatus == JoinStatus.APPROVED &&
                        it.isActive) || it.uid in keep
            }
            .sortedBy {
                it.nickname.lowercase()
            }

        if (choices.isEmpty()) {

            binding.tvSplitError.setText(
                R.string.expense_error_no_members
            )

            binding.tvSplitError.isVisible = true
            return
        }

        binding.chipGroupSplitMembers.removeAllViews()

        choices.forEach { member ->

            val chip = newChip(memberLabel(member))

            chip.tag = member.uid

            chip.setOnCheckedChangeListener { _, checked ->

                if (checked) {
                    splitIds.add(member.uid)
                } else {
                    splitIds.remove(member.uid)
                }

                binding.tvSplitError.isVisible = false

                rebuildCustomSplitInputs()
                renderSplitPreview()
            }

            binding.chipGroupSplitMembers.addView(chip)
        }
    }

    private fun prefill() {

        initialized = true

        val old = existing
        val uid = viewModel.currentUid

        if (old != null) {

            baseUpdatedAt = old.updatedAtMillis

            binding.edtExpenseTitle.setText(old.title)

            binding.edtExpenseAmount.setText(
                formatDigits(old.amount.toString())
            )

            selectedDate =
                ExpenseDates.toLocalDate(old.expenseDateMillis)

            payerId = old.payerId

            categoryId =
                ExpenseCategory.fromId(old.categoryId).name

            splitType =
                if (old.splitType == SPLIT_CUSTOM) {
                    SPLIT_CUSTOM
                } else {
                    SPLIT_EQUAL
                }

            splitIds =
                old.splits.keys.toCollection(linkedSetOf())

            customAmounts.clear()
            customAmounts.putAll(old.splits)

        } else {

            payerId =
                choices.firstOrNull { it.uid == uid }?.uid
                    ?: choices.firstOrNull()?.uid

            splitType = SPLIT_EQUAL

            splitIds = choices
                .filter {
                    it.isActive &&
                            it.joinStatus == JoinStatus.APPROVED
                }
                .map { it.uid }
                .toCollection(linkedSetOf())
        }

        applySelections()
    }

    private fun applySelections() {

        val payer = choices.firstOrNull {
            it.uid == payerId
        }

        binding.tvPayerValue.text =
            payer?.let(::memberLabel).orEmpty()

        for (i in 0 until binding.chipGroupSplitMembers.childCount) {

            val chip =
                binding.chipGroupSplitMembers.getChildAt(i)
                        as? Chip ?: continue

            chip.isChecked =
                splitIds.contains(chip.tag as? String)
        }

        checkCategoryChip()
        rebuildCustomSplitInputs()
        renderDate()
        renderSplitPreview()
    }

    private fun showPayerPicker() {

        if (choices.isEmpty()) return

        val labels =
            choices.map(::memberLabel).toTypedArray()

        val currentIdx =
            choices.indexOfFirst {
                it.uid == payerId
            }.coerceAtLeast(0)

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.expense_field_payer)
            .setSingleChoiceItems(
                labels,
                currentIdx
            ) { dialog, which ->

                val picked = choices[which]

                payerId = picked.uid

                binding.tvPayerValue.text =
                    memberLabel(picked)

                binding.tvPayerError.isVisible = false

                dialog.dismiss()
            }
            .setNegativeButton(R.string.expense_cancel, null)
            .show()
    }

    private fun showSplitModePicker() {

        val options = arrayOf(
            getString(R.string.expense_split_mode_equal),
            getString(R.string.expense_split_mode_custom)
        )

        val selected =
            if (splitType == SPLIT_CUSTOM) 1 else 0

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.expense_split_mode_title)
            .setSingleChoiceItems(
                options,
                selected
            ) { dialog, which ->

                splitType =
                    if (which == 1) SPLIT_CUSTOM else SPLIT_EQUAL

                if (
                    splitType == SPLIT_CUSTOM &&
                    customAmounts.isEmpty()
                ) {
                    val amount = parsedAmount() ?: 0L

                    val selectedIds = splitIds.filter { id ->
                        choices.any { it.uid == id }
                    }

                    if (amount > 0L && selectedIds.isNotEmpty()) {
                        customAmounts.putAll(
                            DebtSimplifier.splitEqually(
                                amount,
                                selectedIds
                            )
                        )
                    }
                }

                binding.tvSplitError.isVisible = false

                rebuildCustomSplitInputs()
                renderSplitPreview()

                dialog.dismiss()
            }
            .setNegativeButton(R.string.expense_cancel, null)
            .show()
    }

    private fun rebuildCustomSplitInputs() {

        val container = binding.layoutCustomSplits

        val isCustom = splitType == SPLIT_CUSTOM

        container.isVisible = isCustom

        container.removeAllViews()

        if (!isCustom) return

        val density = resources.displayMetrics.density

        choices.filter {
            it.uid in splitIds
        }.forEach { member ->

            val row = LinearLayout(requireContext()).apply {

                orientation = LinearLayout.HORIZONTAL

                gravity = Gravity.CENTER_VERTICAL

                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = (6 * density).toInt()
                }
            }

            val label = TextView(requireContext()).apply {

                text = memberLabel(member)

                textSize = 13f

                setTextColor(
                    ContextCompat.getColor(
                        context,
                        R.color.color_text_body
                    )
                )

                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }

            val input = EditText(requireContext()).apply {

                val preset = customAmounts[member.uid] ?: 0L

                if (preset > 0L) {
                    setText(preset.toString())
                }

                hint = "0"

                inputType = InputType.TYPE_CLASS_NUMBER

                gravity = Gravity.END

                textSize = 14f

                minHeight = (40 * density).toInt()

                setPadding(
                    (10 * density).toInt(),
                    0,
                    (10 * density).toInt(),
                    0
                )

                setTextColor(
                    ContextCompat.getColor(
                        context,
                        R.color.color_primary
                    )
                )

                setBackgroundResource(R.drawable.bg_pill_surface)

                layoutParams = LinearLayout.LayoutParams(
                    (120 * density).toInt(),
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )

                doAfterTextChanged { text ->

                    val v = text
                        ?.toString()
                        .orEmpty()
                        .filter(Char::isDigit)
                        .toLongOrNull() ?: 0L

                    customAmounts[member.uid] = v

                    binding.tvSplitError.isVisible = false

                    renderSplitPreview()
                }
            }

            row.addView(label)
            row.addView(input)
            container.addView(row)
        }
    }

    private fun buildCategoryChips() {

        binding.chipGroupCategory.removeAllViews()

        ExpenseCategory.entries.forEach { category ->

            val chip = newChip(
                getString(category.labelRes())
            )

            chip.tag = category.name

            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) {
                    categoryId = category.name
                }
            }

            binding.chipGroupCategory.addView(chip)
        }

        checkCategoryChip()
    }

    private fun checkCategoryChip() {

        for (i in 0 until binding.chipGroupCategory.childCount) {

            val chip =
                binding.chipGroupCategory.getChildAt(i)
                        as? Chip ?: continue

            chip.isChecked = chip.tag == categoryId
        }
    }

    private fun newChip(text: String): Chip =
        ItemExpenseChipBinding.inflate(
            layoutInflater,
            null,
            false
        ).root.apply {
            id = View.generateViewId()
            this.text = text
        }

    private fun memberLabel(member: TripMember): String =
        if (member.isActive) {
            member.nickname
        } else {
            getString(
                R.string.expense_member_left,
                member.nickname
            )
        }

    private fun showDatePicker() {

        if (
            childFragmentManager.findFragmentByTag(
                TAG_DATE_PICKER
            ) != null
        ) return

        val picker = MaterialDatePicker.Builder
            .datePicker()
            .setTitleText(R.string.expense_detail_date_label)
            .setSelection(
                ExpenseDates.toPickerUtc(selectedDate)
            )
            .build()

        attachDateListener(picker)

        picker.show(
            childFragmentManager,
            TAG_DATE_PICKER
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun datePicker(): MaterialDatePicker<Long>? =
        childFragmentManager.findFragmentByTag(
            TAG_DATE_PICKER
        ) as? MaterialDatePicker<Long>

    private fun attachDateListener(
        picker: MaterialDatePicker<Long>
    ) {
        picker.addOnPositiveButtonClickListener { selection ->

            selectedDate =
                ExpenseDates.fromPickerUtc(selection)

            if (_binding != null) {
                renderDate()
            }
        }
    }

    private fun renderDate() {

        val millis = ExpenseDates.noonMillis(selectedDate)

        binding.tvAddExpenseDate.text =
            ExpenseDates.format(millis)
    }

    private fun parsedAmount(): Long? {

        val raw = binding.edtExpenseAmount.text
            ?.toString()
            .orEmpty()
            .replace(".", "")
            .replace(",", "")

        return ExpenseAmountValidator.validateAmount(raw).amount
    }

    private fun renderSplitPreview() {

        val amount = parsedAmount()

        val count = splitIds.size

        binding.tvSplitModeValue.text =
            if (splitType == SPLIT_CUSTOM) {
                getString(
                    R.string.expense_split_custom_count,
                    count
                )
            } else {
                getString(
                    R.string.expense_split_equal_count,
                    count
                )
            }

        binding.tvSplitPreview.text =
            when {

                splitType == SPLIT_CUSTOM && amount != null -> {

                    val sum = splitIds.sumOf {
                        customAmounts[it] ?: 0L
                    }

                    "${sum.toCurrencyVn()} / ${amount.toCurrencyVn()}"
                }

                amount != null && count > 0 -> {
                    getString(
                        R.string.expense_split_preview,
                        (amount / count).toCurrencyVn()
                    )
                }

                else -> ""
            }
    }

    private fun renderReceipt() {

        val old = existing

        val image: Any? =
            receiptUri ?: if (removeExistingReceipt) {
                null
            } else {
                old?.thumbUrl
                    ?: old?.receiptUrl
                    ?: old?.let(viewModel::pendingReceipt)
            }

        binding.ivExpenseReceipt.isVisible = image != null

        binding.btnRemoveReceipt.isVisible = image != null

        binding.tvReceiptPending.isVisible = receiptUri != null

        if (image != null) {

            binding.ivExpenseReceipt.load(image) {
                crossfade(true)
                placeholder(R.color.color_bg_subtle)
                error(R.color.color_bg_subtle)
            }
        }
    }

    private fun launchCamera() {

        try {

            val dir = File(
                requireContext().filesDir,
                RECEIPT_DIR
            ).apply {
                mkdirs()
            }

            val file = File(
                dir,
                "receipt_${UUID.randomUUID()}.jpg"
            )

            pendingCamera = file

            takePicture.launch(providerUri(file))

        } catch (e: IllegalArgumentException) {

            pendingCamera = null

            toast(R.string.expense_error_camera)
        }
    }

    private fun providerUri(file: File): Uri =
        FileProvider.getUriForFile(
            requireContext(),
            "${requireContext().packageName}.fileprovider",
            file
        )

    // SV01 - Kiểm tra dữ liệu khoản chi trước khi lưu
    private fun save() {

        val title = binding.edtExpenseTitle.text
            ?.toString()
            ?.trim()
            .orEmpty()

        val amount = parsedAmount()

        val payer = payerId?.takeIf { p ->
            choices.any { it.uid == p }
        }

        val split = splitIds.filter { s ->
            choices.any { it.uid == s }
        }

        var ok = true

        // 1. Kiểm tra tên khoản chi
        if (title.isBlank()) {

            binding.tvTitleError.text =
                "Tên khoản chi không được để trống"

            binding.tvTitleError.isVisible = true

            ok = false
        }

        // 2. Kiểm tra số tiền hợp lệ
        if (amount == null || amount <= 0L) {

            binding.tvAmountError.text =
                "Số tiền phải lớn hơn 0"

            binding.tvAmountError.isVisible = true

            ok = false
        }

        // 3. Lấy thông tin chuyến đi
        val trip =
            (viewModel.overview.value as? UiState.Success)
                ?.data?.trip

        // 4. Kiểm tra ngày chi tiêu
        if (trip == null || trip.id != session.currentTripId.value) {

            Toast.makeText(
                requireContext(),
                "Chưa có thông tin chuyến đi",
                Toast.LENGTH_SHORT
            ).show()

            ok = false

        } else if (
            selectedDate.isBefore(trip.startDate) ||
            selectedDate.isAfter(trip.endDate)
        ) {

            Toast.makeText(
                requireContext(),
                "Ngày chi tiêu phải nằm trong thời gian chuyến đi",
                Toast.LENGTH_LONG
            ).show()

            ok = false
        }

        // 5. Kiểm tra người thanh toán
        if (payer == null) {

            binding.tvPayerError.setText(
                R.string.expense_error_payer
            )

            binding.tvPayerError.isVisible = true

            ok = false
        }

        // 6. Kiểm tra thành viên tham gia chia tiền
        if (split.isEmpty()) {

            binding.tvSplitError.setText(
                R.string.expense_error_split
            )

            binding.tvSplitError.isVisible = true

            ok = false
        }

        // Dừng lưu nếu dữ liệu không hợp lệ
        if (!ok || amount == null || payer == null) {
            return
        }

        // Kiểm tra chia tiền tùy chỉnh
        val splitsMap =
            if (splitType == SPLIT_CUSTOM) {

                val map = split.associateWith {
                    (customAmounts[it] ?: 0L).coerceAtLeast(0L)
                }.filterValues {
                    it > 0L
                }

                val sum = map.values.sum()

                if (map.isEmpty() || sum != amount) {

                    binding.tvSplitError.text = getString(
                        R.string.expense_split_custom_mismatch,
                        sum.toCurrencyVn(),
                        amount.toCurrencyVn()
                    )

                    binding.tvSplitError.isVisible = true

                    return
                }

                map

            } else {

                DebtSimplifier.splitEqually(amount, split)
            }

        val tripId = session.currentTripId.value

        val old = existing

        val id = old?.id ?: viewModel.newExpenseId()

        val uid = viewModel.currentUid

        if (tripId == null || id == null || uid == null) {

            toast(R.string.state_empty_no_trip)

            return
        }

        // Khởi tạo đối tượng khoản chi
        val expense = Expense(
            id = id,
            tripId = tripId,
            payerId = payer,
            categoryId = categoryId,
            title = title,
            amount = amount,
            receiptUrl =
                if (removeExistingReceipt) null else old?.receiptUrl,
            expenseDateMillis =
                ExpenseDates.noonMillis(selectedDate),
            splitType = splitType,
            splits = splitsMap,
            createdBy = old?.createdBy ?: uid,
            updatedAtMillis = 0L,
            thumbUrl =
                if (removeExistingReceipt) null else old?.thumbUrl
        )

        // Lưu dữ liệu sau khi kiểm tra thành công
        viewModel.saveExpense(
            expense,
            baseUpdatedAtMillis =
                if (old == null) {
                    null
                } else {
                    baseUpdatedAt ?: old.updatedAtMillis
                },
            receipt = receiptUri,
            localCopy = cameraFile,
            removeReceipt = removeExistingReceipt
        )
    }

    private fun onSaveState(state: SaveState) {

        when (state) {

            SaveState.Idle -> Unit

            SaveState.Saving -> {
                binding.btnSaveAddExpense.isEnabled = false
            }

            is SaveState.Saved -> {

                cameraFile = null
                receiptUri = null

                viewModel.resetSave()

                requireActivity()
                    .supportFragmentManager
                    .setFragmentResult(
                        RESULT_KEY,
                        Bundle().apply {
                            putString(
                                RESULT_EXPENSE_ID,
                                state.expenseId
                            )
                        }
                    )

                toast(R.string.expense_saved)

                parentFragmentManager.popBackStack()
            }

            SaveState.Conflict -> {

                viewModel.resetSave()

                Toast.makeText(
                    requireContext(),
                    ExpenseViewModel.CONFLICT,
                    Toast.LENGTH_LONG
                ).show()

                reloadFromServer()
            }

            is SaveState.Failed -> {

                viewModel.resetSave()

                Toast.makeText(
                    requireContext(),
                    state.message,
                    Toast.LENGTH_LONG
                ).show()

                binding.btnSaveAddExpense.isEnabled =
                    choices.isNotEmpty()
            }
        }
    }

    private fun reloadFromServer() {

        initialized = false
        baseUpdatedAt = null
        removeExistingReceipt = false
        choices = emptyList()

        render(viewModel.overview.value)
    }

    private fun formatDigits(digits: String): String {

        val number = digits.toLongOrNull() ?: return digits

        return NumberFormat
            .getIntegerInstance(VN_LOCALE)
            .format(number)
    }

    private fun toast(res: Int) {

        if (isAdded) {
            Toast.makeText(
                requireContext(),
                res,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onDestroyView() {

        choices = emptyList()
        _binding = null

        super.onDestroyView()
    }

    override fun onDestroy() {

        if (activity?.isChangingConfigurations != true) {
            cameraFile?.delete()
        }

        super.onDestroy()
    }

    companion object {

        const val BUNDLE_EXPENSE_ID = "BUNDLE_EXPENSE_ID"

        const val RESULT_KEY = "REQ_KEY_EXPENSE_SAVED"

        const val RESULT_EXPENSE_ID = "expenseId"

        private const val SPLIT_EQUAL = "EQUAL"

        private const val SPLIT_CUSTOM = "CUSTOM"

        private const val RECEIPT_DIR = "receipts"

        private const val TAG_DATE_PICKER = "expense_date_picker"

        private const val STATE_INITIALIZED = "initialized"

        private const val STATE_DATE = "date"

        private const val STATE_PAYER = "payer"

        private const val STATE_CATEGORY = "category"

        private const val STATE_SPLIT_TYPE = "splitType"

        private const val STATE_SPLITS = "splits"

        private const val STATE_CUSTOM_KEYS = "customKeys"

        private const val STATE_CUSTOM_VALS = "customVals"

        private const val STATE_RECEIPT = "receipt"

        private const val STATE_CAMERA_FILE = "cameraFile"

        private const val STATE_PENDING_CAMERA = "pendingCamera"

        private const val STATE_REMOVE_RECEIPT = "removeReceipt"

        private const val STATE_BASE_UPDATED_AT = "baseUpdatedAt"

        private val VN_LOCALE: Locale =
            Locale.forLanguageTag("vi-VN")

        fun newInstance(expenseId: String? = null) =
            AddExpenseFragment().apply {

                arguments = Bundle().apply {
                    putString(BUNDLE_EXPENSE_ID, expenseId)
                }
            }
    }
}