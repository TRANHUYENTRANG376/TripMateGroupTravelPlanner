package vn.udn.ute.tripmate.ui.member

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.udn.ute.tripmate.R
import vn.udn.ute.tripmate.databinding.FragmentScanQrBinding
import vn.udn.ute.tripmate.utils.applySystemInsetsPadding
import vn.udn.ute.tripmate.utils.showSnackbar
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Frame 31 Quét QR (Hiền, H-05): CameraX (Preview + ImageAnalysis) và ML Kit Barcode Scanning (chỉ QR).
 * Xin quyền CAMERA khi mở màn; từ chối thì quay về Nhập mã để nhập tay (DAC_TA_V7 Mục 8 quyền).
 * Gửi mã về JoinCodeFragment qua Fragment Result trên parentFragmentManager (cùng FragmentManager của Activity).
 */
class ScanQrFragment : Fragment() {
    private var _binding: FragmentScanQrBinding? = null
    private val binding get() = _binding!!

    private var analysisExecutor: ExecutorService? = null
    private var scanner: BarcodeScanner? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private val delivered = AtomicBoolean(false)

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera() else giveUp(R.string.scan_permission_denied)
        }

    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) decodeImage(uri)
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentScanQrBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        binding.layoutScanOverlay.applySystemInsetsPadding(bottom = true)
        binding.btnBack.setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        delivered.set(false)
        binding.btnScanPick.setOnClickListener {
            imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        val granted =
            ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val context = requireContext()
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val binding = _binding ?: return@addListener
            try {
                val provider = future.get()
                cameraProvider = provider
                val preview = Preview.Builder().build().also { it.surfaceProvider = binding.previewScan.surfaceProvider }
                val qrScanner =
                    BarcodeScanning.getClient(
                        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
                    )
                scanner = qrScanner
                val executor = Executors.newSingleThreadExecutor()
                analysisExecutor = executor
                val analysis =
                    ImageAnalysis
                        .Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(executor) { image -> analyze(qrScanner, image) } }
                provider.unbindAll()
                val camera =
                    provider.bindToLifecycle(viewLifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                setUpFlash(camera)
            } catch (e: Exception) {
                giveUp(R.string.scan_camera_error)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun setUpFlash(camera: Camera) {
        val binding = _binding ?: return
        binding.btnFlash.isEnabled = camera.cameraInfo.hasFlashUnit()
        binding.btnFlash.setOnClickListener {
            val on = camera.cameraInfo.torchState.value == TorchState.ON
            camera.cameraControl.enableTorch(!on)
        }
    }

    /** toBitmap() tránh API thử nghiệm ImageProxy.getImage(); khung luôn được đóng sau khi ML Kit xử lý xong. */
    private fun analyze(
        qrScanner: BarcodeScanner,
        image: ImageProxy,
    ) {
        if (delivered.get()) {
            image.close()
            return
        }
        val input =
            try {
                InputImage.fromBitmap(image.toBitmap(), image.imageInfo.rotationDegrees)
            } catch (e: Exception) {
                image.close()
                return
            }
        qrScanner
            .process(input)
            .addOnSuccessListener { barcodes -> barcodes.firstNotNullOfOrNull { QrCodes.tripCodeFrom(it.rawValue) }?.let(::deliver) }
            .addOnCompleteListener { image.close() }
    }

    /** Đọc mã QR trong ảnh chọn từ máy bằng chính ML Kit đang quét camera. */
    private fun decodeImage(uri: Uri) {
        val input =
            try {
                InputImage.fromFilePath(requireContext(), uri)
            } catch (e: Exception) {
                Log.w(TAG, "decodeImage read error for uri=$uri", e)
                showImageError(R.string.scan_image_error)
                return
            }
        val imageScanner =
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
            )
        imageScanner
            .process(input)
            .addOnSuccessListener { barcodes ->
                val code = barcodes.firstNotNullOfOrNull { QrCodes.tripCodeFrom(it.rawValue) }
                Log.i(TAG, "decodeImage result: barcodes=${barcodes.size}, tripCode=$code")
                if (code != null) deliver(code) else showImageError(R.string.scan_image_no_code)
            }.addOnFailureListener { e ->
                Log.w(TAG, "decodeImage ML Kit failure", e)
                showImageError(R.string.scan_image_error)
            }.addOnCompleteListener { imageScanner.close() }
    }

    private fun showImageError(message: Int) {
        _binding?.root?.showSnackbar(getString(message))
    }

    private fun deliver(code: String) {
        if (!delivered.compareAndSet(false, true) || _binding == null) return
        val binding = _binding ?: return
        binding.scanFrame.setDetected(true)
        vibrateOnCapture(binding.root)
        viewLifecycleOwner.lifecycleScope.launch {
            delay(CAPTURE_FEEDBACK_MS)
            if (!isAdded) return@launch
            requireActivity().supportFragmentManager.setFragmentResult(
                REQ_KEY_SCAN_QR,
                Bundle().apply { putString(BUNDLE_TRIP_CODE, code) },
            )
            parentFragmentManager.popBackStack()
        }
    }

    private fun vibrateOnCapture(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        runCatching {
            val vibrator =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (requireContext().getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    requireContext().getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
            vibrator?.vibrate(VibrationEffect.createOneShot(VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    private fun giveUp(message: Int) {
        if (!isAdded) return
        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        parentFragmentManager.popBackStack()
    }

    override fun onDestroyView() {
        cameraProvider?.unbindAll()
        cameraProvider = null
        analysisExecutor?.shutdown()
        analysisExecutor = null
        scanner?.close()
        scanner = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        /** Fragment Result: ScanQr -> JoinCode (cùng parentFragmentManager là FragmentManager của Activity). */
        const val REQ_KEY_SCAN_QR = "REQ_KEY_SCAN_QR"
        const val BUNDLE_TRIP_CODE = "BUNDLE_TRIP_CODE"
        private const val CAPTURE_FEEDBACK_MS = 160L
        private const val VIBRATE_MS = 70L
        private const val TAG = "ScanQrGallery"

        fun newInstance() = ScanQrFragment()
    }
}
