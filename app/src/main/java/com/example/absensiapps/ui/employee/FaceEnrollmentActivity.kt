package com.example.absensiapps.ui.employee

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import android.content.Intent

import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope

import com.example.absensiapps.databinding.ActivityFaceEnrollmentBinding
import com.example.absensiapps.utils.FaceAligner
import com.example.absensiapps.utils.MobileFaceNetEngine
import com.example.absensiapps.utils.applySystemBarInsets

import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.android.gms.tasks.Tasks

import com.example.absensiapps.data.remote.SupabaseClientProvider
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max
import android.util.Log

class FaceEnrollmentActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFaceEnrollmentBinding
    private lateinit var faceDetector: FaceDetector
    private lateinit var faceEngine: MobileFaceNetEngine
    private var selectedBitmap: Bitmap? = null
    private var alignedFace: Bitmap? = null
    private var faceEmbedding: FloatArray? = null

    private var isProcessing = false

    private var isSaving = false

    private val photoPicker =
        registerForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri: Uri? ->

            if (uri != null) {
                handleSelectedPhoto(uri)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        binding = ActivityFaceEnrollmentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.main.applySystemBarInsets()

        setupFaceDetector()
        setupFaceEngine()
        setupButtons()
        setupBackHandler()
    }

    private fun setupFaceDetector() {

        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE
            )
            .setLandmarkMode(
                FaceDetectorOptions.LANDMARK_MODE_ALL
            )
            .build()

        faceDetector = FaceDetection.getClient(options)
    }

    private fun setupFaceEngine() {

        try {
            faceEngine = MobileFaceNetEngine(this)

        } catch (e: Exception) {

            binding.tvEnrollmentStatus.text =
                "Gagal memuat model wajah."

            binding.tvEnrollmentStatus.setTextColor(
                getColor(android.R.color.holo_red_dark)
            )

            binding.btnSelectPhoto.isEnabled = false
            binding.btnRegisterFace.isEnabled = false
        }
    }

    private fun setupButtons() {

        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.btnSelectPhoto.setOnClickListener {

            if (isProcessing) return@setOnClickListener

            photoPicker.launch(
                PickVisualMediaRequest(
                    ActivityResultContracts.PickVisualMedia.ImageOnly
                )
            )
        }

        binding.btnRegisterFace.setOnClickListener {
            registerFaceOnServer()
        }
    }

    private fun registerFaceOnServer() {

        val embedding = faceEmbedding

        if (embedding == null) {
            showStatus(
                "Pilih dan proses foto wajah terlebih dahulu.",
                false
            )
            return
        }

        if (isSaving) return

        isSaving = true

        binding.btnRegisterFace.isEnabled = false
        binding.btnSelectPhoto.isEnabled = false

        showStatus(
            "Mengirim dan menyimpan data wajah...",
            null
        )

        lifecycleScope.launch {

            try {

                val successMessage = withContext(Dispatchers.IO) {

                    // Ubah FloatArray menjadi JSON Array.
                    val embeddingJson = JsonArray(
                        embedding.map { value ->
                            JsonPrimitive(value.toDouble())
                        }
                    )

                    // Kirim embedding ke Edge Function.
                    val response =
                        SupabaseClientProvider.client.functions.invoke(
                            function = "save-face-profile",
                            body = buildJsonObject {
                                put("embedding", embeddingJson)
                            }
                        )

                    // Baca response dari server.
                    val responseText = response.bodyAsText()

                    val responseJson = Json.parseToJsonElement(
                        responseText
                    ).jsonObject

                    val success = responseJson["success"]
                        ?.jsonPrimitive
                        ?.booleanOrNull == true

                    val message = responseJson["message"]
                        ?.jsonPrimitive
                        ?.contentOrNull

                    if (!success) {
                        throw Exception(
                            message ?: "Registrasi wajah gagal."
                        )
                    }

                    message ?: "Registrasi wajah berhasil disimpan."
                }

                // Berhasil disimpan.
                Toast.makeText(
                    this@FaceEnrollmentActivity,
                    successMessage,
                    Toast.LENGTH_LONG
                ).show()

                // Kembali ke Employee Dashboard.
                val intent = Intent(
                    this@FaceEnrollmentActivity,
                    EmployeeDashboardActivity::class.java
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                }

                startActivity(intent)
                finish()

            } catch (e: Exception) {

                showStatus(
                    e.message ?: "Gagal menyimpan data wajah ke server.",
                    false
                )

                // Izinkan mencoba kembali.
                binding.btnRegisterFace.isEnabled =
                    faceEmbedding != null

            } finally {

                isSaving = false
                binding.btnSelectPhoto.isEnabled = true

            }
        }
    }

    private fun setupBackHandler() {

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    finish()
                }
            }
        )
    }


    private fun handleSelectedPhoto(uri: Uri) {

        if (isProcessing) return

        isProcessing = true
        resetEnrollment()

        binding.btnSelectPhoto.isEnabled = false
        binding.btnRegisterFace.isEnabled = false

        showStatus("Membaca foto dari galeri...", null)

        lifecycleScope.launch {
            try {
                // TAHAP 1: Baca foto dari URI galeri.
                val bitmap = withContext(Dispatchers.IO) {
                    loadBitmap(uri)
                }

                // Tampilkan foto langsung setelah berhasil dibaca.
                selectedBitmap = bitmap
                binding.ivFacePreview.setImageBitmap(bitmap)
                binding.tvEmptyPreview.visibility = View.GONE

                showStatus("Foto berhasil dimuat. Memeriksa wajah...", null)

                // TAHAP 2: Deteksi dan proses wajah.
                val result = withContext(Dispatchers.IO) {

                    val inputImage = InputImage.fromBitmap(bitmap, 0)

                    val faces = Tasks.await(
                        faceDetector.process(inputImage)
                    )

                    if (faces.isEmpty()) {
                        throw Exception("Tidak ada wajah terdeteksi. Pilih foto lain.")
                    }

                    if (faces.size != 1) {
                        throw Exception("Foto harus memiliki tepat satu wajah.")
                    }

                    val face = faces.first()
                    val box = face.boundingBox

                    val minFaceSize = minOf(
                        bitmap.width,
                        bitmap.height
                    ) * 0.15f

                    if (
                        box.width() < minFaceSize ||
                        box.height() < minFaceSize
                    ) {
                        throw Exception(
                            "Ukuran wajah terlalu kecil. Gunakan foto lebih dekat."
                        )
                    }

                    val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
                    val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
                    val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
                    val leftMouth = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
                    val rightMouth = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position

                    if (
                        leftEye == null ||
                        rightEye == null ||
                        nose == null ||
                        leftMouth == null ||
                        rightMouth == null
                    ) {
                        throw Exception(
                            "Landmark wajah tidak lengkap. Gunakan foto wajah yang lebih jelas dan menghadap kamera."
                        )
                    }

                    val landmarks = listOf(
                        leftEye,
                        rightEye,
                        nose,
                        leftMouth,
                        rightMouth
                    )

                    val aligned = FaceAligner.align(bitmap, landmarks)

                    val embedding = faceEngine.extractEmbedding(aligned)

                    if (embedding.size != MobileFaceNetEngine.EMBEDDING_SIZE) {
                        throw Exception("Dimensi embedding wajah tidak sesuai.")
                    }

                    Pair(aligned, embedding)
                }

                // TAHAP 3: Simpan hasil pemrosesan ke memori.
                alignedFace = result.first
                faceEmbedding = result.second

                showStatus(
                    "Wajah berhasil dideteksi dan diproses. Embedding siap disimpan.",
                    true
                )

                binding.btnRegisterFace.isEnabled = true

            } catch (e: Exception) {

                Log.e(
                    "FACE_ENROLLMENT",
                    "Gagal memproses foto wajah",
                    e
                )

                showStatus(
                    e.message ?: "Gagal memproses foto wajah.",
                    false
                )

                // Jangan hapus preview jika foto sudah berhasil dibaca.
                binding.btnRegisterFace.isEnabled = false

            } finally {

                isProcessing = false
                binding.btnSelectPhoto.isEnabled = true
            }
        }
    }


    private fun loadBitmap(uri: Uri): Bitmap {

        Log.d("FACE_ENROLLMENT", "Selected URI: $uri")

        // Baca informasi ukuran gambar.
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }

        val boundsStream = contentResolver.openInputStream(uri)
            ?: throw IOException("Gagal membuka foto dari galeri: $uri")

        boundsStream.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Format foto tidak valid.")
        }

        // Batasi ukuran gambar agar tidak terlalu berat.
        val sampleSize = maxOf(
            1,
            maxOf(
                bounds.outWidth / 1600,
                bounds.outHeight / 1600
            )
        )

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        // Baca bitmap sebenarnya.
        val bitmapStream = contentResolver.openInputStream(uri)
            ?: throw IOException("Tidak dapat membuka file foto.")

        val bitmap = bitmapStream.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IOException("Gagal mengubah foto menjadi Bitmap.")

        // Baca orientasi EXIF.
        val orientation = try {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            Log.w("FACE_ENROLLMENT", "EXIF tidak dapat dibaca", e)
            ExifInterface.ORIENTATION_NORMAL
        }

        val matrix = Matrix()

        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 ->
                matrix.postRotate(90f)

            ExifInterface.ORIENTATION_ROTATE_180 ->
                matrix.postRotate(180f)

            ExifInterface.ORIENTATION_ROTATE_270 ->
                matrix.postRotate(270f)

            ExifInterface.ORIENTATION_FLIP_HORIZONTAL ->
                matrix.postScale(-1f, 1f)

            ExifInterface.ORIENTATION_FLIP_VERTICAL ->
                matrix.postScale(1f, -1f)

            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postScale(-1f, 1f)
                matrix.postRotate(90f)
            }

            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postScale(-1f, 1f)
                matrix.postRotate(270f)
            }
        }

        val finalBitmap = if (!matrix.isIdentity) {
            Bitmap.createBitmap(
                bitmap,
                0,
                0,
                bitmap.width,
                bitmap.height,
                matrix,
                true
            )
        } else {
            bitmap
        }

        Log.d(
            "FACE_ENROLLMENT",
            "Bitmap berhasil dibaca: ${finalBitmap.width}x${finalBitmap.height}"
        )

        return finalBitmap
    }

    private fun resetEnrollment() {

        faceEmbedding = null
        alignedFace = null
        selectedBitmap = null

        binding.btnRegisterFace.isEnabled = false
    }

    private fun showStatus(
        message: String,
        success: Boolean?
    ) {

        binding.tvEnrollmentStatus.text = message

        val color = when (success) {
            true -> 0xFF31A968.toInt()
            false -> 0xFFD04444.toInt()
            null -> 0xFF829087.toInt()
        }

        binding.tvEnrollmentStatus.setTextColor(color)
    }

    override fun onDestroy() {
        super.onDestroy()

        faceDetector.close()

        if (::faceEngine.isInitialized) {
            faceEngine.close()
        }
    }
}
