package com.example.absensiapps.ui.admin

import android.util.Log
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.absensiapps.MainActivity
import com.example.absensiapps.data.repository.AuthRepository
import com.example.absensiapps.databinding.ActivityAdminDashboardBinding
import com.example.absensiapps.ui.admin.WorkScheduleManagementActivity
import com.example.absensiapps.utils.applySystemBarInsets
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AdminDashboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminDashboardBinding

    private val authRepository = AuthRepository()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        binding = ActivityAdminDashboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupDashboard()
        setupMenu()
//        setupTestSchedule()
//        setupPublishSchedule()
        setupLogout()
        setupBackPress()

    }

    // =====================================
    // DASHBOARD
    // =====================================

    private fun setupDashboard() {

        val fullName = intent.getStringExtra("full_name") ?: "Admin"

        binding.tvWelcome.text = "Halo, $fullName!"

        val dateFormat = SimpleDateFormat(
            "EEEE, dd MMMM yyyy",
            Locale("id", "ID")
        )

        binding.tvCurrentDate.text = dateFormat.format(Date())
    }

    // =====================================
    // NAVIGATION MENU
    // =====================================
    private fun setupMenu() {

        // Menu Manajemen Pegawai
        binding.cardEmployees.setOnClickListener {

            val intent = Intent(
                this,
                EmployeeManagementActivity::class.java
            )

            startActivity(intent)
        }

        // Menu Data Kehadiran
        binding.cardAttendance.setOnClickListener {

            val intent = Intent(
                this,
                AttendanceManagementActivity::class.java
            )

            startActivity(intent)
        }

        binding.btnTestSchedule.setOnClickListener {
            startActivity(
                Intent(this, WorkScheduleManagementActivity::class.java)
            )
        }
    }

    // =====================================
    // TEST SAVE SCHEDULE
    // =====================================

//    private fun setupTestSchedule() {
//        binding.btnTestSchedule.setOnClickListener {
//            binding.btnTestSchedule.isEnabled = false
//            binding.tvTestScheduleTitle.text = "Menyimpan jadwal..."
//
//            lifecycleScope.launch {
//                try {
//                    val result = authRepository.testSaveSchedule()
//
//                    Toast.makeText(
//                        this@AdminDashboardActivity,
//                        "Berhasil menyimpan jadwal: $result",
//                        Toast.LENGTH_LONG
//                    ).show()
//
//                } catch (e: Exception) {
//                    Log.e("SCHEDULE_TEST", "Gagal menyimpan jadwal", e)
//
//                    Toast.makeText(
//                        this@AdminDashboardActivity,
//                        "Gagal menyimpan jadwal. Cek Logcat!",
//                        Toast.LENGTH_LONG
//                    ).show()
//                } finally {
//                    binding.btnTestSchedule.isEnabled = true
//                    binding.tvTestScheduleTitle.text = "Tes Simpan Jadwal"
//                }
//            }
//        }
//    }

    private fun setupPublishSchedule() {
        binding.btnPublishSchedule.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Publikasikan Jadwal")
                .setMessage(
                    "Yakin ingin mempublikasikan jadwal minggu 7–13 Desember 2026?"
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Publikasikan") { _, _ ->

                    binding.btnPublishSchedule.isEnabled = false
                    binding.tvPublishScheduleTitle.text = "Memublikasikan..."

                    lifecycleScope.launch {
                        try {
                            val result = authRepository.publishScheduleWeek(
                                "2026-12-07"
                            )

                            Toast.makeText(
                                this@AdminDashboardActivity,
                                "Publikasi berhasil: $result",
                                Toast.LENGTH_LONG
                            ).show()

                        } catch (e: Exception) {
                            Log.e("SCHEDULE_PUBLISH", "Gagal publikasi", e)

                            Toast.makeText(
                                this@AdminDashboardActivity,
                                "Publikasi gagal. Cek Logcat!",
                                Toast.LENGTH_LONG
                            ).show()

                        } finally {
                            binding.btnPublishSchedule.isEnabled = true
                            binding.tvPublishScheduleTitle.text =
                                "Publikasikan Jadwal"
                        }
                    }
                }
                .show()
        }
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
                    this@AdminDashboardActivity,
                    MainActivity::class.java
                ).apply {

                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TASK

                }

                startActivity(intent)

            } catch (e: Exception) {

                Toast.makeText(
                    this@AdminDashboardActivity,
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

                    AlertDialog.Builder(this@AdminDashboardActivity)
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
}
