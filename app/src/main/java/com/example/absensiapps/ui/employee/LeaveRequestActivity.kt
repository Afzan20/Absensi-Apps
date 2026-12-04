package com.example.absensiapps.ui.employee

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.absensiapps.databinding.ActivityLeaveRequestBinding
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import com.example.absensiapps.data.remote.SupabaseClientProvider
import com.example.absensiapps.utils.applySystemBarInsets
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.storage.storage
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.put
import io.github.jan.supabase.functions.functions

class LeaveRequestActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLeaveRequestBinding

    private var startDate: String? = null
    private var endDate: String? = null
    private var selectedFileUri: Uri? = null

    private val leaveTypes = listOf(
        "Sakit",
        "Izin Pribadi",
        "Izin Keluarga",
        "Keperluan Mendesak",
        "Cuti Tahunan",
        "Lainnya"
    )

    private val leaveTypeValues = listOf(
        "sakit",
        "izin_pribadi",
        "izin_keluarga",
        "keperluan_mendesak",
        "cuti_tahunan",
        "lainnya"
    )

    private val selectFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val mimeType = contentResolver.getType(uri)

                if (mimeType != "image/jpeg" && mimeType != "image/png") {
                    Toast.makeText(
                        this,
                        "File harus berupa JPG atau PNG.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@registerForActivityResult
                }

                val fileSize = contentResolver
                    .openFileDescriptor(uri, "r")
                    ?.use { it.statSize } ?: 0L

                if (fileSize <= 0L || fileSize > 5 * 1024 * 1024) {
                    Toast.makeText(
                        this,
                        "Ukuran file maksimal 5 MB.",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@registerForActivityResult
                }

                selectedFileUri = uri
                binding.tvSelectedFile.text =
                    uri.lastPathSegment ?: "Foto surat berhasil dipilih"
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityLeaveRequestBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupLeaveTypes()
        setupDatePickers()
        setupAttachment()
        setupButtons()
    }

    private fun setupLeaveTypes() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            leaveTypes
        )

        adapter.setDropDownViewResource(
            android.R.layout.simple_spinner_dropdown_item
        )

        binding.spinnerLeaveType.adapter = adapter

        binding.spinnerLeaveType.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {

                override fun onItemSelected(
                    parent: android.widget.AdapterView<*>?,
                    view: android.view.View?,
                    position: Int,
                    id: Long
                ) {
                    val isSick = leaveTypeValues[position] == "sakit"

                    binding.layoutAttachment.visibility =
                        if (isSick) android.view.View.VISIBLE
                        else android.view.View.GONE

                    if (!isSick) {
                        selectedFileUri = null
                        binding.tvSelectedFile.text =
                            "Belum ada file dipilih"
                    }
                }

                override fun onNothingSelected(
                    parent: android.widget.AdapterView<*>?
                ) = Unit
            }
    }

    private fun setupDatePickers() {
        binding.btnStartDate.setOnClickListener {
            showDatePicker { date, display ->
                startDate = date
                binding.btnStartDate.text = display
            }
        }

        binding.btnEndDate.setOnClickListener {
            showDatePicker { date, display ->
                endDate = date
                binding.btnEndDate.text = display
            }
        }
    }

    private fun showDatePicker(
        onSelected: (String, String) -> Unit
    ) {
        val calendar = Calendar.getInstance()

        DatePickerDialog(
            this,
            { _, year, month, day ->
                val selectedCalendar = Calendar.getInstance()
                selectedCalendar.set(year, month, day)

                val date = SimpleDateFormat(
                    "yyyy-MM-dd",
                    Locale.US
                ).format(selectedCalendar.time)

                val display = SimpleDateFormat(
                    "dd MMMM yyyy",
                    Locale("id", "ID")
                ).format(selectedCalendar.time)

                onSelected(date, display)
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun setupAttachment() {
        binding.btnChooseAttachment.setOnClickListener {
            selectFileLauncher.launch(
                arrayOf("image/jpeg", "image/png")
            )
        }
    }


    private suspend fun uploadAttachment(): String? {
        val uri = selectedFileUri ?: return null

        return withContext(Dispatchers.IO) {
            val userId = SupabaseClientProvider.client
                .auth.currentSessionOrNull()?.user?.id
                ?: throw Exception("Sesi login tidak ditemukan.")

            val mimeType = contentResolver.getType(uri)
                ?: throw Exception("Tipe file tidak diketahui.")

            val extension = when (mimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> "png"
                else -> throw Exception("Format file tidak didukung.")
            }

            val bytes = contentResolver
                .openInputStream(uri)
                ?.use { it.readBytes() }
                ?: throw Exception("Gagal membaca file.")

            if (bytes.size > 5 * 1024 * 1024) {
                throw Exception("Ukuran file maksimal 5 MB.")
            }

            val fileName = "surat_sakit_${UUID.randomUUID()}.$extension"
            val filePath = "$userId/$fileName"

            val contentType = when (mimeType) {
                "image/jpeg" -> ContentType.Image.JPEG
                else -> ContentType.Image.PNG
            }

            SupabaseClientProvider.client.storage
                .from("leave-attachments")
                .upload(filePath, bytes) {
                    upsert = false
                    this.contentType = contentType
                }

            filePath
        }
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.btnSubmitLeave.setOnClickListener {
            validateForm()
        }
    }


    private fun validateForm() {
        val position = binding.spinnerLeaveType.selectedItemPosition
        val leaveType = leaveTypeValues[position]

        val reason = binding.etLeaveReason.text.toString().trim()

        if (startDate == null || endDate == null) {
            showMessage("Pilih tanggal mulai dan selesai.")
            return
        }

        if (endDate!! < startDate!!) {
            showMessage("Tanggal selesai tidak boleh sebelum tanggal mulai.")
            return
        }

        if (reason.length < 3) {
            showMessage("Alasan pengajuan wajib diisi.")
            return
        }

        if (leaveType == "sakit" && selectedFileUri == null) {
            showMessage("Foto surat keterangan sakit wajib diunggah.")
            return
        }

        binding.btnSubmitLeave.isEnabled = false
        binding.btnSubmitLeave.text = "Mengirim..."

        lifecycleScope.launch {
            try {
                // Upload foto jika ada lampiran
                val attachmentPath = if (selectedFileUri != null) {
                    uploadAttachment()
                } else {
                    null
                }

                // Kirim data ke Edge Function
                val response = SupabaseClientProvider.client.functions.invoke(
                    function = "submit-leave-request",
                    body = buildJsonObject {
                        put("leave_type", leaveType)
                        put("start_date", startDate!!)
                        put("end_date", endDate!!)
                        put("reason", reason)

                        if (attachmentPath != null) {
                            put("attachment_path", attachmentPath)
                        }
                    }
                )

                val responseText = response.bodyAsText()
                val result = Json.parseToJsonElement(responseText).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive
                    ?.booleanOrNull ?: false

                if (!success) {
                    val message = result["message"]?.toString()
                        ?.trim('"') ?: "Pengajuan gagal dikirim."

                    throw Exception(message)
                }

                Toast.makeText(
                    this@LeaveRequestActivity,
                    "Pengajuan berhasil dikirim!",
                    Toast.LENGTH_LONG
                ).show()

                finish()

            } catch (e: Exception) {
                Toast.makeText(
                    this@LeaveRequestActivity,
                    e.message ?: "Gagal mengirim pengajuan.",
                    Toast.LENGTH_LONG
                ).show()

            } finally {
                binding.btnSubmitLeave.isEnabled = true
                binding.btnSubmitLeave.text = "Kirim Pengajuan"
            }
        }
    }

    private fun showMessage(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}