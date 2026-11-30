package com.example.absensiapps.ui.employee

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope

import com.example.absensiapps.MainActivity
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

import java.text.SimpleDateFormat
import android.util.Log
import java.util.Date
import java.util.Locale

class EmployeeDashboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmployeeDashboardBinding
    private val authRepository = AuthRepository()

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
        testAttendanceStatus()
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


//    private fun testAttendanceStatus() {
//        lifecycleScope.launch {
//            try {
//                val response = SupabaseClientProvider.client.functions.invoke(
//                    function = "get-attendance-status",
//                    body = buildJsonObject {}
//                )
//
//                val responseText = response.bodyAsText()
//
//                Log.d("ATTENDANCE_STATUS", responseText)
//
//            } catch (e: Exception) {
//                Log.e(
//                    "ATTENDANCE_STATUS",
//                    "Gagal mengambil status absensi",
//                    e
//                )
//            }
//        }
//    }

    private fun testAttendanceStatus() {
        Toast.makeText(
            this,
            "Dashboard memanggil status absensi...",
            Toast.LENGTH_SHORT
        ).show()

        Log.d("ATTENDANCE_STATUS", "Mulai memanggil function")

        lifecycleScope.launch {
            try {
                val response = kotlinx.coroutines.withTimeout(15_000) {
                    SupabaseClientProvider.client.functions.invoke(
                        function = "get-attendance-status",
                        body = buildJsonObject {}
                    )
                }

                val responseText = response.bodyAsText()

                Log.d("ATTENDANCE_STATUS", "Response: $responseText")

                Toast.makeText(
                    this@EmployeeDashboardActivity,
                    "Respons diterima. Cek Logcat.",
                    Toast.LENGTH_LONG
                ).show()

            } catch (e: Exception) {
                Log.e("ATTENDANCE_STATUS", "Request gagal", e)

                Toast.makeText(
                    this@EmployeeDashboardActivity,
                    "Request gagal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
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
                        startActivity(
                            Intent(
                                this@EmployeeDashboardActivity,
                                FaceDetectionActivity::class.java
                            )
                        )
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
