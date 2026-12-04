package com.example.absensiapps.ui.employee

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import android.os.Handler
import android.os.Looper

import com.example.absensiapps.MainActivity
import com.example.absensiapps.R
import com.example.absensiapps.data.remote.SupabaseClientProvider
import com.example.absensiapps.data.repository.AuthRepository
import com.example.absensiapps.databinding.ActivityEmployeeDashboardBinding
import com.example.absensiapps.utils.applySystemBarInsets

import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText

import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.contentOrNull

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.time.ZonedDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class EmployeeDashboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmployeeDashboardBinding
    private val authRepository = AuthRepository()

    private var hasCheckedIn = false
    private var hasCheckedOut = false

    private val clockHandler = Handler(Looper.getMainLooper())

    private val clockRunnable = object : Runnable {
        override fun run() {
            val currentTime = ZonedDateTime.now(
                ZoneId.of("Asia/Jakarta")
            ).format(
                DateTimeFormatter.ofPattern("HH:mm:ss")
            )

            binding.tvMainClockIn.text = currentTime

            clockHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d("EMPLOYEE_DASHBOARD", "EmployeeDashboardActivity berhasil dibuka")

        enableEdgeToEdge()

        binding = ActivityEmployeeDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupDashboard()
        setupLogout()
        setupBackPress()
        setupFaceEnrollment()
        setupAttendance()
        setupHistory()
        setupLeaveRequest()
        setupBottomNavigation()
    }

    override fun onResume() {
        super.onResume()
        clockHandler.post(clockRunnable)
        loadAttendanceStatus()
    }

    override fun onPause() {
        super.onPause()
        clockHandler.removeCallbacks(clockRunnable)
    }

    private fun setupBottomNavigation() {

        // Beranda: tetap di halaman dashboard
        binding.root.findViewById<View>(R.id.navHome)
            .setOnClickListener {
                // Tidak perlu pindah halaman
            }

        // Riwayat absensi
        binding.root.findViewById<View>(R.id.navHistory)
            .setOnClickListener {
                startActivity(
                    Intent(this, AttendanceHistoryActivity::class.java)
                )
            }

        // Tombol Absensi di tengah
        binding.root.findViewById<View>(R.id.navAttendance)
            .setOnClickListener {
                startActivity(
                    Intent(this, FaceDetectionActivity::class.java)
                )
            }

        // Pengajuan izin
        binding.root.findViewById<View>(R.id.navLeave)
            .setOnClickListener {
                startActivity(
                    Intent(this, LeaveHistoryActivity::class.java)
                )
            }

        binding.root.findViewById<View>(R.id.navProfile)
            .setOnClickListener {
                startActivity(
                    Intent(this, EmployeeProfileActivity::class.java)
                )
            }
    }

    // =====================================
    // DASHBOARD
    // =====================================

    private fun setupDashboard() {
        val fullName = intent.getStringExtra("full_name") ?: "Pegawai"

        binding.tvWelcome.text = "Halo, $fullName!"

        val dateFormat = SimpleDateFormat(
            "EEEE, dd MMMM yyyy",
            Locale("id", "ID")
        )

        binding.tvCurrentDate.text = dateFormat.format(Date())
    }

    // =====================================
    // LOGOUT
    // =====================================

    private fun setupLogout() {
        binding.btnLogout.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Keluar dari Akun?")
                .setMessage(
                    "Apakah Anda yakin ingin mengakhiri sesi login?"
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Logout") { _, _ ->
                    processLogout()
                }
                .show()
        }
    }

    private fun processLogout() {
        binding.btnLogout.isEnabled = false
        binding.btnLogout.text = "Keluar..."

        lifecycleScope.launch {
            try {
                authRepository.logout()

                val intent = Intent(
                    this@EmployeeDashboardActivity,
                    MainActivity::class.java
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK
                }

                startActivity(intent)

            } catch (e: Exception) {
                Toast.makeText(
                    this@EmployeeDashboardActivity,
                    "Logout gagal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

                binding.btnLogout.isEnabled = true
                binding.btnLogout.text = "Keluar dari Akun"
            }
        }
    }

    // =====================================
    // BACK BUTTON
    // =====================================

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {
                    AlertDialog.Builder(this@EmployeeDashboardActivity)
                        .setTitle("Keluar Aplikasi?")
                        .setMessage(
                            "Apakah Anda yakin ingin keluar dari Absensi Apps?"
                        )
                        .setNegativeButton("Batal", null)
                        .setPositiveButton("Keluar") { _, _ ->
                            finish()
                        }
                        .show()
                }
            }
        )
    }

    // =====================================
    // FACE ENROLLMENT BUTTON
    // =====================================

    private fun setupFaceEnrollment() {
        binding.btnRegisterFace.setOnClickListener {
            checkFaceProfile(isAttendance = false)
        }
    }

    private fun loadAttendanceStatus() {
        lifecycleScope.launch {
            try {
                val response = withTimeout(15_000) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "get-attendance-status",
                        body = buildJsonObject {}
                    )
                }

                val responseText = response.bodyAsText()
                val result = Json.parseToJsonElement(responseText).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive?.booleanOrNull ?: false

                if (!success) {
                    val message = result["message"]
                        ?.jsonPrimitive?.contentOrNull
                        ?: "Gagal mengambil status absensi."

                    Toast.makeText(
                        this@EmployeeDashboardActivity,
                        message,
                        Toast.LENGTH_LONG
                    ).show()
                    return@launch
                }

                hasCheckedIn = result["has_checked_in"]
                    ?.jsonPrimitive?.booleanOrNull ?: false

                hasCheckedOut = result["has_checked_out"]
                    ?.jsonPrimitive?.booleanOrNull ?: false

                val attendanceStatus = result["attendance_status"]
                    ?.jsonPrimitive?.contentOrNull

                val checkInAt = result["check_in_at"]
                    ?.jsonPrimitive?.contentOrNull

                val checkOutAt = result["check_out_at"]
                    ?.jsonPrimitive?.contentOrNull

                binding.tvClockIn.text = formatAttendanceTime(checkInAt)
                binding.tvClockOut.text = formatAttendanceTime(checkOutAt)

                when {
                    !hasCheckedIn -> {
                        binding.tvAttendanceStatus.text = "Belum Absen"
                        binding.btnStartAttendance.text = "Mulai Absensi"
                        binding.btnStartAttendance.isEnabled = true
                    }

                    hasCheckedIn && !hasCheckedOut -> {
                        binding.tvAttendanceStatus.text =
                            if (attendanceStatus == "late") {
                                "Sudah Absen Masuk - Terlambat"
                            } else {
                                "Sudah Absen Masuk"
                            }

                        binding.btnStartAttendance.text = "Absen Pulang"
                        binding.btnStartAttendance.isEnabled = true
                    }

                    else -> {
                        binding.tvAttendanceStatus.text =
                            if (attendanceStatus == "late") {
                                "Absensi Selesai - Terlambat"
                            } else {
                                "Absensi Selesai"
                            }

                        binding.btnStartAttendance.text = "Absensi Selesai"
                        binding.btnStartAttendance.isEnabled = false
                    }
                }

                Log.d("ATTENDANCE_STATUS", responseText)

            } catch (e: Exception) {
                Log.e("ATTENDANCE_STATUS", "Gagal mengambil status absensi", e)

                Toast.makeText(
                    this@EmployeeDashboardActivity,
                    "Gagal mengambil status absensi: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun formatAttendanceTime(value: String?): String {
        if (value.isNullOrBlank()) return "--:--"

        return try {
            java.time.Instant.parse(value)
                .atZone(java.time.ZoneId.of("Asia/Jakarta"))
                .format(
                    java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                )
        } catch (e: Exception) {
            "--:--"
        }
    }

    // =====================================
    // ATTENDANCE BUTTON
    // =====================================

    private fun setupAttendance() {
        binding.btnStartAttendance.setOnClickListener {
            checkFaceProfile(isAttendance = true)
        }
    }

    // =====================================
    // ATTENDANCE HISTORY
    // =====================================

    private fun setupHistory() {
        binding.cardHistory.setOnClickListener {
            startActivity(
                Intent(
                    this,
                    AttendanceHistoryActivity::class.java
                )
            )
        }
    }


    private fun setupLeaveRequest() {
        binding.cardLeave.setOnClickListener {
            startActivity(
                Intent(this, LeaveHistoryActivity::class.java)
            )
        }
    }


    // =====================================
    // CHECK FACE PROFILE
    // =====================================


    private fun checkFaceProfile(isAttendance: Boolean) {

        binding.btnRegisterFace.isEnabled = false
        binding.btnStartAttendance.isEnabled = false

        lifecycleScope.launch {
            try {
                val response = SupabaseClientProvider.client.functions.invoke(
                    function = "check-face-profile",
                    body = buildJsonObject {}
                )

                val responseText = response.bodyAsText()
                val result = Json.parseToJsonElement(responseText).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive
                    ?.booleanOrNull ?: false

                if (!success) {
                    val message = result["message"]
                        ?.jsonPrimitive
                        ?.content ?: "Gagal memeriksa data wajah."

                    Toast.makeText(
                        this@EmployeeDashboardActivity,
                        message,
                        Toast.LENGTH_LONG
                    ).show()

                    return@launch
                }

                val hasConsent = result["has_consent"]
                    ?.jsonPrimitive
                    ?.booleanOrNull ?: false

                val registered = result["registered"]
                    ?.jsonPrimitive
                    ?.booleanOrNull ?: false

                when {
                    !hasConsent -> {
                        startActivity(
                            Intent(
                                this@EmployeeDashboardActivity,
                                BiometricConsentActivity::class.java
                            )
                        )
                    }

                    isAttendance && !registered -> {
                        Toast.makeText(
                            this@EmployeeDashboardActivity,
                            "Wajah belum terdaftar. Silakan daftarkan wajah terlebih dahulu.",
                            Toast.LENGTH_LONG
                        ).show()

                        startActivity(
                            Intent(
                                this@EmployeeDashboardActivity,
                                FaceEnrollmentActivity::class.java
                            )
                        )
                    }

                    isAttendance && registered -> {

                        val attendanceIntent = Intent(
                            this@EmployeeDashboardActivity,
                            FaceDetectionActivity::class.java
                        ).apply {

                            putExtra(
                                FaceDetectionActivity.EXTRA_ATTENDANCE_MODE,
                                if (hasCheckedIn && !hasCheckedOut) {
                                    FaceDetectionActivity.MODE_CHECK_OUT
                                } else {
                                    FaceDetectionActivity.MODE_CHECK_IN
                                }
                            )
                        }

                        startActivity(attendanceIntent)
                    }

                    !isAttendance && registered -> {
                        AlertDialog.Builder(this@EmployeeDashboardActivity)
                            .setTitle("Wajah Sudah Terdaftar")
                            .setMessage(
                                "Data wajah kamu sudah tersimpan. " +
                                        "Apakah kamu ingin melakukan registrasi ulang?"
                            )
                            .setNegativeButton("Batal", null)
                            .setPositiveButton("Registrasi Ulang") { _, _ ->
                                startActivity(
                                    Intent(
                                        this@EmployeeDashboardActivity,
                                        FaceEnrollmentActivity::class.java
                                    )
                                )
                            }
                            .show()
                    }

                    else -> {
                        startActivity(
                            Intent(
                                this@EmployeeDashboardActivity,
                                FaceEnrollmentActivity::class.java
                            )
                        )
                    }
                }

            } catch (e: Exception) {

                Toast.makeText(
                    this@EmployeeDashboardActivity,
                    "Gagal memeriksa registrasi wajah: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

            } finally {
                binding.btnRegisterFace.isEnabled = true
                binding.btnStartAttendance.isEnabled = true
            }
        }
    }
}
