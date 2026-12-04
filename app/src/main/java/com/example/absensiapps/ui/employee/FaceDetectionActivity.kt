package com.example.absensiapps.ui.employee
import com.example.absensiapps.utils.LocationHelper
import com.example.absensiapps.utils.AttendanceLocation

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Surface

import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat

import com.example.absensiapps.databinding.ActivityFaceDetectionBinding
import com.example.absensiapps.utils.FaceAligner
import com.example.absensiapps.utils.MobileFaceNetEngine
import com.example.absensiapps.utils.applySystemBarInsets
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark

import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

import android.view.View
import androidx.lifecycle.lifecycleScope
import com.example.absensiapps.data.remote.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive


class FaceDetectionActivity : AppCompatActivity() {

    // =====================================
    // VIEW BINDING
    // =====================================

    private lateinit var binding: ActivityFaceDetectionBinding


    // =====================================
    // FACE DETECTOR
    // =====================================

    private lateinit var faceDetector: FaceDetector


    // =====================================
    // CAMERA
    // =====================================

    private lateinit var cameraExecutor: ExecutorService

    private var cameraProvider: ProcessCameraProvider? = null

    private var imageAnalysis: ImageAnalysis? = null


    // =====================================
    // MOBILE FACENET
    // =====================================

    private var faceEngine: MobileFaceNetEngine? = null

    // =====================================
    // LOCATION
    // =====================================

    private lateinit var locationHelper: LocationHelper

    private var pendingEmbedding: FloatArray? = null

    private val locationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { permissions ->

            val granted = permissions.values.any { it }

            if (granted) {

                val embedding = pendingEmbedding

                if (embedding != null) {
                    getLocationAndSubmitAttendance(embedding)
                }

            } else {

                pendingEmbedding = null

                binding.tvInstruction.text =
                    "Izin lokasi diperlukan untuk melakukan absensi."

                updateFaceStatus(
                    "AKSES LOKASI DITOLAK",
                    Color.RED
                )

                binding.btnCaptureFirst.isEnabled = true
            }
        }


    // =====================================
    // FRAME CONTROL
    // =====================================

    private val frameBusy = AtomicBoolean(false)

    @Volatile
    private var activityDestroyed = false

    // 0 = tidak ada permintaan
    // 1 = ambil wajah pertama
    // 2 = ambil wajah kedua
    private val captureRequest = AtomicInteger(0)

    private var lastAnalysisAtMs = 0L

    @Volatile
    private var preserveVerificationStatus = false


    // =====================================
    // CAMERA PERMISSION
    // =====================================

    private val cameraPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->

            if (activityDestroyed || isFinishing) {
                return@registerForActivityResult
            }

            if (granted) {

                startCamera()

            } else {

                binding.tvCameraStatus.text =
                    "Izin kamera diperlukan untuk melanjutkan."

                binding.tvCameraStatus.setTextColor(Color.RED)

                binding.tvFaceStatus.text =
                    "Akses kamera belum diberikan."
            }
        }

    companion object {
        const val EXTRA_ATTENDANCE_MODE = "attendance_mode"

        const val MODE_CHECK_IN = "check_in"
        const val MODE_CHECK_OUT = "check_out"
    }

    private val attendanceMode: String by lazy {
        intent.getStringExtra(EXTRA_ATTENDANCE_MODE)
            ?: MODE_CHECK_IN
    }

    private val isCheckOut: Boolean
        get() = attendanceMode == MODE_CHECK_OUT

    // =====================================
    // ON CREATE
    // =====================================

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)

        Log.d(
            "FACE_TEST",
            "1. FaceDetectionActivity onCreate dipanggil"
        )

        enableEdgeToEdge()

        binding = ActivityFaceDetectionBinding.inflate(layoutInflater)

        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        locationHelper = LocationHelper(this)

        // Executor khusus analisis kamera
        cameraExecutor = Executors.newSingleThreadExecutor()

        // Inisialisasi ML Kit
        setupFaceDetector()

        // Inisialisasi MobileFaceNet
        setupFaceEngine()

        // Setup tombol
        setupButtons()

        // Setup tombol back Android
        setupBackPress()

        // Periksa izin kamera
        checkCameraPermission()
    }


    // =====================================
    // INITIALIZE FACE DETECTOR
    // =====================================

    private fun setupFaceDetector() {

        val options = FaceDetectorOptions.Builder()

            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_FAST
            )

            .setLandmarkMode(
                FaceDetectorOptions.LANDMARK_MODE_ALL
            )

            .setClassificationMode(
                FaceDetectorOptions.CLASSIFICATION_MODE_ALL
            )

            .build()

        faceDetector = FaceDetection.getClient(options)

        Log.d(
            "FACE_TEST",
            "Face Detector berhasil diinisialisasi"
        )
    }


    // =====================================
    // INITIALIZE MOBILEFACENET
    // =====================================

    private fun setupFaceEngine() {

        Log.d(
            "FACE_TEST",
            "2. setupFaceEngine mulai"
        )

        try {

            faceEngine = MobileFaceNetEngine(this)

            Log.d(
                "FACE_TEST",
                faceEngine!!.getModelInfo()
            )

            updateFaceStatus(
                "MobileFaceNet berhasil dimuat",
                Color.rgb(49, 169, 104)
            )

        } catch (e: Exception) {

            faceEngine = null

            Log.e(
                "FACE_TEST",
                "Gagal memuat MobileFaceNet",
                e
            )

            updateFaceStatus(
                "Model gagal dimuat: ${e.message}",
                Color.RED
            )
        }
    }


    // =====================================
    // BUTTON SETUP
    // =====================================

    private fun setupButtons() {

        binding.btnBack.setOnClickListener {
            finish()
        }

//        binding.btnClose.setOnClickListener {
//            finish()
//        }

        binding.btnCaptureFirst.setOnClickListener {

            preserveVerificationStatus = false

            requestFaceCapture(1)
        }
    }

    private fun requestFaceCapture(slot: Int) {

        if (faceEngine == null) {
            updateFaceStatus(
                "MobileFaceNet belum siap.",
                Color.RED
            )
            return
        }

        if (!captureRequest.compareAndSet(0, slot)) {
            updateFaceStatus(
                "Tunggu proses pengambilan sebelumnya.",
                Color.rgb(217, 155, 41)
            )
            return
        }

        val message = if (slot == 1) {
            "Posisikan wajah untuk pengambilan pertama..."
        } else {
            "Posisikan wajah untuk pengambilan kedua..."
        }

        binding.tvInstruction.text = message

        updateFaceStatus(
            message,
            Color.rgb(217, 155, 41)
        )
    }


    // =====================================
    // BACK BUTTON
    // =====================================

    private fun setupBackPress() {

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {
                    finish()
                }
            }
        )
    }


    // =====================================
    // CHECK CAMERA PERMISSION
    // =====================================

    private fun checkCameraPermission() {

        when {

            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED -> {

                startCamera()
            }

            else -> {

                cameraPermissionLauncher.launch(
                    Manifest.permission.CAMERA
                )
            }
        }
    }


    // =====================================
    // START CAMERA
    // =====================================

    private fun startCamera() {

        if (activityDestroyed || isFinishing || isDestroyed) {
            return
        }

        Log.d(
            "FACE_TEST",
            "3. startCamera dipanggil"
        )

        binding.tvCameraStatus.text =
            "Menghubungkan kamera..."

        val cameraProviderFuture =
            ProcessCameraProvider.getInstance(this)

        cameraProviderFuture.addListener({

            if (activityDestroyed || isFinishing || isDestroyed) {
                return@addListener
            }

            try {

                val provider = cameraProviderFuture.get()

                cameraProvider = provider

                val rotation =
                    binding.previewView.display?.rotation
                        ?: Surface.ROTATION_0


                // =====================================
                // PREVIEW
                // =====================================

                val preview = Preview.Builder()

                    .setTargetRotation(rotation)

                    .build()

                    .also {

                        it.setSurfaceProvider(
                            binding.previewView.surfaceProvider
                        )
                    }


                // =====================================
                // IMAGE ANALYSIS
                // =====================================

                val analysis = ImageAnalysis.Builder()

                    .setTargetRotation(rotation)

                    .setBackpressureStrategy(
                        ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                    )

                    .build()

                imageAnalysis = analysis

                analysis.setAnalyzer(cameraExecutor) { imageProxy ->

                    if (activityDestroyed) {

                        imageProxy.close()

                        return@setAnalyzer
                    }

                    Log.d(
                        "FACE_FLOW",
                        "ANALYZER DIPANGGIL: " +
                                "${imageProxy.width}x${imageProxy.height}"
                    )

                    analyzeImage(imageProxy)
                }


                // =====================================
                // FRONT CAMERA
                // =====================================

                val cameraSelector =
                    CameraSelector.DEFAULT_FRONT_CAMERA

                provider.unbindAll()

                provider.bindToLifecycle(
                    this,
                    cameraSelector,
                    preview,
                    analysis
                )

                binding.tvCameraStatus.text =
                    "Kamera aktif"

                binding.tvCameraStatus.setTextColor(
                    Color.rgb(49, 169, 104)
                )

                Log.d(
                    "FACE_TEST",
                    "Kamera depan berhasil diaktifkan"
                )

            } catch (e: Exception) {

                Log.e(
                    "FACE_TEST",
                    "Gagal membuka kamera",
                    e
                )

                binding.tvCameraStatus.text =
                    "Gagal membuka kamera: ${e.localizedMessage}"

                binding.tvCameraStatus.setTextColor(Color.RED)
            }

        }, ContextCompat.getMainExecutor(this))
    }


    // =====================================
    // ROTATE BITMAP
    // =====================================

    private fun rotateBitmap(
        source: Bitmap,
        rotationDegrees: Int
    ): Bitmap {

        if (rotationDegrees == 0) {
            return source
        }

        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
        }

        return Bitmap.createBitmap(
            source,
            0,
            0,
            source.width,
            source.height,
            matrix,
            true
        )
    }


    // =====================================
    // ANALYZE IMAGE
    // =====================================

    private fun analyzeImage(imageProxy: ImageProxy) {

        // Jangan proses frame setelah Activity ditutup
        if (activityDestroyed) {

            imageProxy.close()

            return
        }

        Log.d(
            "FACE_FLOW",
            "MASUK ANALYZE IMAGE"
        )

        val currentTime = SystemClock.elapsedRealtime()

        // Batasi analisis setiap 250 ms
        if (currentTime - lastAnalysisAtMs < 250L) {

            imageProxy.close()

            return
        }

        lastAnalysisAtMs = currentTime

        // Cegah proses frame bertumpuk
        if (!frameBusy.compareAndSet(false, true)) {

            imageProxy.close()

            return
        }

        var rawBitmap: Bitmap? = null

        var uprightBitmap: Bitmap? = null

        try {

            Log.d(
                "FACE_TEST",
                "4. analyzeImage berjalan"
            )


            // =====================================
            // 1. CONVERT IMAGEPROXY TO BITMAP
            // =====================================

            rawBitmap = imageProxy.toBitmap()

            if (activityDestroyed) {
                return
            }


            // =====================================
            // 2. ROTATE BITMAP
            // =====================================

            uprightBitmap = rotateBitmap(
                rawBitmap,
                imageProxy.imageInfo.rotationDegrees
            )

            if (uprightBitmap !== rawBitmap) {

                rawBitmap.recycle()

                rawBitmap = null
            }


            // =====================================
            // 3. CREATE INPUT IMAGE
            // =====================================

            val inputImage = InputImage.fromBitmap(
                uprightBitmap,
                0
            )


            // =====================================
            // 4. RUN ML KIT FACE DETECTION
            // =====================================

            // Menunggu hasil ML Kit di cameraExecutor.
            // Tidak menggunakan callback cameraExecutor
            // yang berisiko dipanggil setelah executor mati.

            val faces = Tasks.await(
                faceDetector.process(inputImage)
            )

            Log.d(
                "FACE_TEST",
                "Jumlah wajah terdeteksi: ${faces.size}"
            )

            if (activityDestroyed || isFinishing || isDestroyed) {
                return
            }


            // =====================================
            // 5. PROCESS DETECTION RESULT
            // =====================================

            when {

                faces.isEmpty() -> {

                    binding.faceLandmarkOverlay.clear()

                    if (!preserveVerificationStatus) {
                        updateFaceStatus(
                            "Wajah belum terdeteksi",
                            Color.rgb(217, 155, 41)
                        )
                    }
                }

                faces.size > 1 -> {

                    binding.faceLandmarkOverlay.clear()

                    if (!preserveVerificationStatus) {
                        updateFaceStatus(
                            "${faces.size} wajah terdeteksi. Pastikan hanya satu orang.",
                            Color.RED
                        )
                    }
                }

                else -> {

                    if (!preserveVerificationStatus) {
                        updateFaceStatus(
                            "Satu wajah terdeteksi",
                            Color.rgb(49, 169, 104)
                        )
                    }

                    val face = faces.first()

                    val minimumFaceSize =
                        (uprightBitmap.width * 0.15f).toInt()

                    if (
                        face.boundingBox.width() < minimumFaceSize ||
                        face.boundingBox.height() < minimumFaceSize
                    ) {

                        binding.faceLandmarkOverlay.clear()

                        if (!preserveVerificationStatus) {
                            updateFaceStatus(
                                "Dekatkan wajah ke kamera",
                                Color.rgb(217, 155, 41)
                            )
                        }

                    } else {

                        extractFaceLandmarks(
                            face,
                            uprightBitmap
                        )
                    }
                }
            }

        } catch (e: Exception) {

            Log.e(
                "FACE_TEST",
                "Camera analysis error",
                e
            )

            if (!activityDestroyed) {

                updateFaceStatus(
                    "Analisis gagal: ${e.localizedMessage}",
                    Color.RED
                )
            }

        } finally {

            // =====================================
            // 6. RECYCLE BITMAP
            // =====================================

            uprightBitmap?.let {

                if (!it.isRecycled) {
                    it.recycle()
                }
            }

            rawBitmap?.let {

                if (!it.isRecycled) {
                    it.recycle()
                }
            }


            // =====================================
            // 7. CLOSE IMAGEPROXY
            // =====================================

            imageProxy.close()

            frameBusy.set(false)
        }
    }


    // =====================================
    // EXTRACT FIVE FACE LANDMARKS
    // =====================================

    private fun extractFaceLandmarks(
        face: Face,
        bitmap: Bitmap
    ) {

        try {

            val leftEye = face.getLandmark(
                FaceLandmark.LEFT_EYE
            )?.position

            val rightEye = face.getLandmark(
                FaceLandmark.RIGHT_EYE
            )?.position

            val nose = face.getLandmark(
                FaceLandmark.NOSE_BASE
            )?.position

            val mouthLeft = face.getLandmark(
                FaceLandmark.MOUTH_LEFT
            )?.position

            val mouthRight = face.getLandmark(
                FaceLandmark.MOUTH_RIGHT
            )?.position

            if (
                leftEye == null ||
                rightEye == null ||
                nose == null ||
                mouthLeft == null ||
                mouthRight == null
            ) {

                updateFaceStatus(
                    "Landmark belum lengkap. Hadapkan wajah ke kamera.",
                    Color.rgb(217, 155, 41)
                )

                return
            }

            val landmarks = listOf(
                leftEye,
                rightEye,
                nose,
                mouthLeft,
                mouthRight
            )

            binding.faceLandmarkOverlay.updateLandmarks(
                landmarks,
                bitmap.width,
                bitmap.height
            )

            // Periksa apakah pengguna meminta pengambilan embedding.
            val requestedSlot = captureRequest.get()

            if (requestedSlot == 0) {
                return
            }

            // Ambil permintaan agar tidak diproses berulang kali.
            if (!captureRequest.compareAndSet(requestedSlot, 0)) {
                return
            }

            updateFaceStatus(
                "Memproses wajah ${requestedSlot}...",
                Color.rgb(217, 155, 41)
            )

            var alignedFace: Bitmap? = null

            try {

                // Alignment wajah menjadi 112 x 112.
                alignedFace = FaceAligner.align(
                    bitmap,
                    landmarks
                )

                // Ekstraksi embedding MobileFaceNet.
                val engine = faceEngine
                    ?: throw IllegalStateException(
                        "MobileFaceNet belum siap."
                    )

                val embedding = engine.extractEmbedding(
                    alignedFace
                )

                check(embedding.size == 128) {
                    "Dimensi embedding tidak sesuai."
                }

                Log.d(
                    "FACE_TEST",
                    "Wajah $requestedSlot berhasil diambil"
                )

                Log.d(
                    "FACE_TEST",
                    "Embedding dimension: ${embedding.size}"
                )

                // Pindahkan hasil ke Main Thread.
                runOnUiThread {

                    if (
                        activityDestroyed ||
                        isFinishing ||
                        isDestroyed
                    ) {
                        return@runOnUiThread
                    }

                    binding.tvInstruction.text =
                        "Wajah berhasil ditangkap. Memverifikasi identitas..."

                    updateFaceStatus(
                        "Embedding berhasil dibuat. Mengirim ke server...",
                        Color.rgb(217, 155, 41)
                    )

                    startAttendanceWithLocation(embedding)
                }

            } catch (e: Exception) {

                Log.e(
                    "FACE_TEST",
                    "Gagal mengambil embedding wajah $requestedSlot",
                    e
                )

                // Jika gagal, pengguna boleh mencoba kembali.
                runOnUiThread {

                    if (
                        !activityDestroyed &&
                        !isFinishing &&
                        !isDestroyed
                    ) {

                        updateFaceStatus(
                            "Pengambilan gagal: ${e.message}. Coba lagi.",
                            Color.RED
                        )
                    }
                }

            } finally {

                alignedFace?.let {
                    if (!it.isRecycled) {
                        it.recycle()
                    }
                }
            }

        } catch (e: Exception) {

            Log.e(
                "FACE_TEST",
                "Landmark atau alignment gagal",
                e
            )

            updateFaceStatus(
                "Gagal memproses wajah: ${e.message}",
                Color.RED
            )
        }
    }



    // =====================================
    // START CHECK-IN
    // =====================================

    private fun startAttendanceWithLocation(embedding: FloatArray) {

        if (embedding.size != 128) {
            updateFaceStatus(
                "Embedding wajah tidak valid.",
                Color.RED
            )
            return
        }

        pendingEmbedding = embedding

        binding.btnCaptureFirst.isEnabled = false

        binding.tvInstruction.text =
            "Memeriksa izin dan mengambil lokasi..."

        updateFaceStatus(
            "PERSIAPAN ABSENSI\n\n" +
                    "1. Wajah berhasil ditangkap\n" +
                    "2. Embedding: 128 dimensi\n" +
                    "3. Memeriksa lokasi GPS...",
            Color.rgb(217, 155, 41)
        )

        val fineGranted =
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        val coarseGranted =
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {

            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )

            return
        }

        getLocationAndSubmitAttendance(embedding)
    }


    // =====================================
    // GET GPS LOCATION
    // =====================================

    private fun getLocationAndSubmitAttendance(embedding: FloatArray) {

        if (activityDestroyed || isFinishing || isDestroyed) {
            return
        }

        binding.tvInstruction.text =
            "Mengambil koordinat GPS..."

        updateFaceStatus(
            "MENGAMBIL LOKASI GPS\n\n" +
                    "Mohon tunggu sampai lokasi berhasil diperoleh.",
            Color.rgb(217, 155, 41)
        )

        locationHelper.getCurrentLocation { result ->

            if (activityDestroyed || isFinishing || isDestroyed) {
                return@getCurrentLocation
            }

            result.fold(

                onSuccess = { location ->

                    Log.d(
                        "CHECK_IN",
                        "Latitude: ${location.latitude}, " +
                                "Longitude: ${location.longitude}, " +
                                "Accuracy: ${location.accuracy}"
                    )

                    if (location.accuracy > 50f) {

                        pendingEmbedding = null

                        binding.tvInstruction.text =
                            "Akurasi GPS belum mencukupi."

                        updateFaceStatus(
                            "AKURASI GPS TERLALU RENDAH\n\n" +
                                    "Akurasi: ${location.accuracy} meter\n" +
                                    "Maksimal: 50 meter\n\n" +
                                    "Aktifkan lokasi dengan akurasi tinggi lalu coba kembali.",
                            Color.RED
                        )

                        binding.btnCaptureFirst.isEnabled = true

                        return@fold
                    }

                    submitAttendance(
                        embedding,
                        location
                    )
                },

                onFailure = { error ->

                    Log.e(
                        "CHECK_IN",
                        "Gagal mengambil lokasi GPS",
                        error
                    )

                    pendingEmbedding = null

                    binding.tvInstruction.text =
                        "Gagal mendapatkan lokasi."

                    updateFaceStatus(
                        "GAGAL MENGAMBIL LOKASI\n\n" +
                                (error.localizedMessage
                                    ?: "Periksa GPS perangkat."),
                        Color.RED
                    )

                    binding.btnCaptureFirst.isEnabled = true
                }
            )
        }
    }


    // =====================================
    // SEND CHECK-IN TO SUPABASE
    // =====================================

        private fun submitAttendance(
            embedding: FloatArray,
            location: AttendanceLocation
        ) {

        if (activityDestroyed || isFinishing || isDestroyed) {
            return
        }

        binding.tvInstruction.text =
            "Memvalidasi wajah dan lokasi..."

        updateFaceStatus(
            "MEMPROSES ABSENSI\n\n" +
                    "1. Wajah siap diverifikasi\n" +
                    "2. GPS berhasil diperoleh\n" +
                    "3. Mengirim data ke server...\n\n" +
                    "Mohon tunggu.",
            Color.rgb(217, 155, 41)
        )

        lifecycleScope.launch {

            try {

                val response = withContext(Dispatchers.IO) {

                    SupabaseClientProvider.client.functions.invoke(
                        function = if (isCheckOut) "check-out" else "check-in",
                        body = buildJsonObject {

                            put(
                                "embedding",
                                JsonArray(
                                    embedding.map {
                                        JsonPrimitive(it.toDouble())
                                    }
                                )
                            )

                            put(
                                "latitude",
                                JsonPrimitive(location.latitude)
                            )

                            put(
                                "longitude",
                                JsonPrimitive(location.longitude)
                            )

                            put(
                                "accuracy",
                                JsonPrimitive(location.accuracy.toDouble())
                            )
                        }
                    )
                }

                val responseText = withContext(Dispatchers.IO) {
                    response.bodyAsText()
                }

                Log.d(
                    "CHECK_IN",
                    "Server response: $responseText"
                )

                val result = Json.parseToJsonElement(
                    responseText
                ).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive
                    ?.content
                    ?.equals("true", ignoreCase = true)
                    ?: false

                val message = result["message"]
                    ?.jsonPrimitive
                    ?.content
                    ?: "Tidak ada pesan dari server."

                if (!success) {

                    binding.tvInstruction.text =
                        "Absensi tidak berhasil."

                    updateFaceStatus(
                        "ABSENSI DITOLAK\n\n$message",
                        Color.RED
                    )

                    return@launch
                }

                // =====================================
                // READ SERVER RESPONSE
                // =====================================

                val face = result["face"]?.jsonObject

                val locationResult =
                    result["location"]?.jsonObject

                val attendance =
                    result["attendance"]?.jsonObject

                val similarity = face
                    ?.get("similarity")
                    ?.jsonPrimitive
                    ?.content
                    ?.toDoubleOrNull()

                val threshold = face
                    ?.get("threshold")
                    ?.jsonPrimitive
                    ?.content
                    ?.toDoubleOrNull()

                val distance = locationResult
                    ?.get("distance_m")
                    ?.jsonPrimitive
                    ?.content
                    ?.toDoubleOrNull()

                val radius = locationResult
                    ?.get("radius_m")
                    ?.jsonPrimitive
                    ?.content
                    ?.toDoubleOrNull()

                val accuracy = locationResult
                    ?.get("accuracy_m")
                    ?.jsonPrimitive
                    ?.content
                    ?.toDoubleOrNull()

                val attendanceStatus = attendance
                    ?.get("attendance_status")
                    ?.jsonPrimitive
                    ?.content
                    ?: "present"

                val isLate = result["late"]
                    ?.jsonPrimitive
                    ?.content
                    ?.equals("true", ignoreCase = true)
                    ?: false

                val isEarly = result["early"]
                    ?.jsonPrimitive
                    ?.content
                    ?.equals("true", ignoreCase = true)
                    ?: false

                val similarityText = similarity?.let {
                    String.format(Locale.US, "%.4f", it)
                } ?: "-"

                val thresholdText = threshold?.let {
                    String.format(Locale.US, "%.4f", it)
                } ?: "-"

                val distanceText = distance?.let {
                    "${it.toInt()} meter"
                } ?: "-"

                val radiusText = radius?.let {
                    "${it.toInt()} meter"
                } ?: "-"

                val accuracyText = accuracy?.let {
                    String.format(Locale.US, "%.1f meter", it)
                } ?: "-"

                // =====================================
                // READ OVERTIME RESPONSE
                // =====================================

                val overtime = result["overtime"]?.jsonObject

                val overtimeMinutes = overtime
                    ?.get("minutes")
                    ?.jsonPrimitive
                    ?.content
                    ?.toIntOrNull() ?: 0

                val isOvertime = overtime
                    ?.get("is_overtime")
                    ?.jsonPrimitive
                    ?.content
                    ?.equals("true", ignoreCase = true)
                    ?: false

                val overtimeText = if (isOvertime) {

                    val hours = overtimeMinutes / 60
                    val minutes = overtimeMinutes % 60

                    if (hours > 0) {
                        "$hours jam $minutes menit"
                    } else {
                        "$minutes menit"
                    }

                } else {
                    "Tidak ada lembur"
                }

                // =====================================
                // SUCCESS RESULT
                // =====================================

                val statusText = when {
                    isLate -> "TERLAMBAT"
                    isEarly -> "LEBIH AWAL"
                    else -> "TEPAT WAKTU"
                }

                val resultText = if (isCheckOut) {

                    // HASIL ABSENSI PULANG

                    "ABSENSI PULANG BERHASIL\n\n" +
                            "STATUS SERVER\n" +
                            "VERIFIED\n\n" +
                            "COSINE SIMILARITY\n" +
                            similarityText +
                            "\nThreshold: " + thresholdText +
                            "\n\nLOKASI\n" +
                            "Jarak: $distanceText" +
                            "\nRadius: $radiusText" +
                            "\nAkurasi GPS: $accuracyText" +
                            "\n\nINFORMASI LEMBUR\n" +
                            overtimeText

                } else {

                    // HASIL ABSENSI MASUK

                    "ABSENSI MASUK BERHASIL\n\n" +
                            "STATUS SERVER\n" +
                            "VERIFIED\n\n" +
                            "COSINE SIMILARITY\n" +
                            similarityText +
                            "\nThreshold: " + thresholdText +
                            "\n\nSTATUS KEHADIRAN\n" +
                            statusText +
                            "\n\nLOKASI\n" +
                            "Jarak: $distanceText" +
                            "\nRadius: $radiusText" +
                            "\nAkurasi GPS: $accuracyText"
                }

                binding.tvInstruction.text = if (isCheckOut) {
                    "Absensi pulang berhasil!"
                } else {
                    "Absensi masuk berhasil!"
                }

                binding.tvFaceStatus.text = resultText

                binding.root.postDelayed({
                    returnToDashboard()
                }, 2500)

                updateFaceStatus(
                    resultText,
                    Color.rgb(49, 169, 104)
                )

                Log.d(
                    "CHECK_IN",
                    if (isCheckOut) {
                        "Check-out berhasil. Lembur: $overtimeMinutes menit"
                    } else {
                        "Check-in berhasil. Status: $attendanceStatus"
                    }
                )

                // Tidak perlu mengaktifkan tombol capture lagi
                // karena absensi masuk sudah berhasil.

            } catch (e: Exception) {

                Log.e(
                    "CHECK_IN",
                    "Gagal mengirim absensi",
                    e
                )

                val errorText = e.message.orEmpty()

                // Ambil pesan asli dari server Supabase
                val serverMessage = Regex(
                    "\"message\"\\s*:\\s*\"([^\"]*)\""
                ).find(errorText)
                    ?.groupValues
                    ?.get(1)
                    ?: "Gagal menghubungi server. Silakan coba kembali."

                val lowerMessage = serverMessage.lowercase(Locale.ROOT)

                // Hanya kegagalan verifikasi wajah yang ditampilkan merah
                val isFaceMismatch =
                    lowerMessage.contains("wajah tidak cocok") ||
                            lowerMessage.contains("wajah tidak sesuai") ||
                            lowerMessage.contains("face mismatch") ||
                            lowerMessage.contains("similarity di bawah")

                if (isFaceMismatch) {

                    binding.tvInstruction.text =
                        "Verifikasi identitas gagal."

                    updateFaceStatus(
                        "VERIFIKASI WAJAH GAGAL\n\n$serverMessage",
                        Color.RED
                    )

                } else {

                    // Kesalahan jadwal, GPS, dan validasi lainnya
                    // ditampilkan sebagai peringatan biasa.

                    showAttendanceWarning(
                        "PERINGATAN ABSENSI\n\n$serverMessage"
                    )
                }

                binding.btnCaptureFirst.isEnabled = true

            } finally {

                pendingEmbedding = null
            }
        }
    }

    private fun returnToDashboard() {
        if (isFinishing || isDestroyed) return

        val intent = Intent(
            this,
            EmployeeDashboardActivity::class.java
        )

        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP

        startActivity(intent)
        finish()
    }

    // =====================================
    // ATTENDANCE WARNING
    // =====================================

    private fun showAttendanceWarning(message: String) {

        if (activityDestroyed) return

        binding.tvInstruction.text = message

        binding.tvInstruction.setTextColor(
            Color.rgb(183, 121, 31)
        )
    }


    // =====================================
    // UPDATE FACE STATUS
    // =====================================

    private fun updateFaceStatus(
        message: String,
        color: Int
    ) {

        if (activityDestroyed) {
            return
        }

        runOnUiThread {

            if (!activityDestroyed && !isFinishing && !isDestroyed) {

                binding.tvFaceStatus.text = message

                binding.tvFaceStatus.setTextColor(color)
            }
        }
    }


    // =====================================
    // ON DESTROY
    // =====================================

    override fun onDestroy() {

        Log.d(
            "FACE_TEST",
            "FaceDetectionActivity onDestroy"
        )

        // Tandai Activity sudah dihentikan
        activityDestroyed = true


        // =====================================
        // 1. STOP IMAGE ANALYZER
        // =====================================

        imageAnalysis?.clearAnalyzer()

        imageAnalysis = null


        // =====================================
        // 2. STOP CAMERA
        // =====================================

        cameraProvider?.unbindAll()

        cameraProvider = null


        // =====================================
        // 3. CLEANUP EXECUTOR AND MODELS
        // =====================================

        if (::cameraExecutor.isInitialized) {

            try {

                // Cleanup dimasukkan ke antrean executor.
                // Proses analisis yang sedang berjalan akan
                // selesai terlebih dahulu.

                cameraExecutor.execute {

                    try {

                        if (::faceDetector.isInitialized) {
                            faceDetector.close()
                        }

                    } catch (e: Exception) {

                        Log.e(
                            "FACE_TEST",
                            "Gagal menutup Face Detector",
                            e
                        )
                    }

                    try {

                        faceEngine?.close()

                        faceEngine = null

                    } catch (e: Exception) {

                        Log.e(
                            "FACE_TEST",
                            "Gagal menutup MobileFaceNet",
                            e
                        )
                    }

                    Log.d(
                        "FACE_TEST",
                        "Cleanup model selesai"
                    )
                }

                // Tidak menerima pekerjaan baru.
                // Cleanup yang sudah masuk antrean tetap dijalankan.

                cameraExecutor.shutdown()

            } catch (e: Exception) {

                Log.e(
                    "FACE_TEST",
                    "Gagal menjadwalkan cleanup",
                    e
                )
            }

        } else {

            // Fallback jika executor belum pernah dibuat

            try {

                if (::faceDetector.isInitialized) {
                    faceDetector.close()
                }

                faceEngine?.close()

                faceEngine = null

            } catch (e: Exception) {

                Log.e(
                    "FACE_TEST",
                    "Gagal melakukan cleanup",
                    e
                )
            }
        }

        super.onDestroy()
    }
}