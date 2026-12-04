package com.example.absensiapps.ui.employee

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.example.absensiapps.R
import com.example.absensiapps.databinding.ActivityEmployeeProfileBinding
import com.example.absensiapps.utils.applySystemBarInsets

class EmployeeProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEmployeeProfileBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityEmployeeProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupBottomNavigation()
    }

    private fun setupBottomNavigation() {

        // Beranda: tetap di halaman dashboard
        binding.root.findViewById<View>(R.id.navHome)
            .setOnClickListener {
                startActivity(
                    Intent(this, EmployeeDashboardActivity::class.java)
                )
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
    }
}