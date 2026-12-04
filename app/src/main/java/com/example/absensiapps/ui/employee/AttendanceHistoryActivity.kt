
package com.example.absensiapps.ui.employee

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.absensiapps.R

import com.example.absensiapps.data.remote.SupabaseClientProvider
import com.example.absensiapps.databinding.ActivityAttendanceHistoryBinding
import com.example.absensiapps.databinding.ItemAttendanceHistoryBinding
import com.example.absensiapps.utils.applySystemBarInsets

import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class AttendanceHistoryItem(
    val date: String,
    val checkIn: String?,
    val checkOut: String?,
    val status: String
)

class AttendanceHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAttendanceHistoryBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityAttendanceHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.rvAttendanceHistory.layoutManager =
            LinearLayoutManager(this)

        loadAttendanceHistory()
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
    // LOAD ATTENDANCE HISTORY
    // =====================================

    private fun loadAttendanceHistory() {

        binding.progressHistory.visibility = View.VISIBLE
        binding.tvEmptyHistory.visibility = View.GONE

        lifecycleScope.launch {

            try {

                val response = withTimeout(15000) {
                    withContext(Dispatchers.IO) {
                        SupabaseClientProvider.client.functions.invoke(
                            function = "get-attendance-history",
                            body = buildJsonObject {}
                        )
                    }
                }

                val responseText = withContext(Dispatchers.IO) {
                    response.bodyAsText()
                }

                Log.d(
                    "ATTENDANCE_HISTORY",
                    "Response: $responseText"
                )

                val result = Json.parseToJsonElement(
                    responseText
                ).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive
                    ?.contentOrNull
                    ?.equals("true", ignoreCase = true)
                    ?: false

                if (!success) {
                    val message = result["message"]
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: "Gagal mengambil riwayat absensi."

                    Toast.makeText(
                        this@AttendanceHistoryActivity,
                        message,
                        Toast.LENGTH_LONG
                    ).show()

                    return@launch
                }

                val attendanceArray = result["attendance"]
                    ?.jsonArray

                val historyList = attendanceArray?.map { element ->

                    val item = element.jsonObject

                    AttendanceHistoryItem(
                        date = item["attendance_date"]
                            ?.jsonPrimitive
                            ?.contentOrNull ?: "",

                        checkIn = item["check_in_at"]
                            ?.jsonPrimitive
                            ?.contentOrNull,

                        checkOut = item["check_out_at"]
                            ?.jsonPrimitive
                            ?.contentOrNull,

                        status = item["attendance_status"]
                            ?.jsonPrimitive
                            ?.contentOrNull ?: "present"
                    )

                } ?: emptyList()

                // Statistik kehadiran
                binding.tvTotalAttendance.text =
                    historyList.size.toString()

                binding.tvLateAttendance.text =
                    historyList.count {
                        it.status.equals("late", ignoreCase = true)
                    }.toString()

                // Tampilkan data
                binding.rvAttendanceHistory.adapter =
                    AttendanceHistoryAdapter(historyList)

                binding.tvEmptyHistory.visibility =
                    if (historyList.isEmpty()) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }

            } catch (e: Exception) {

                Log.e(
                    "ATTENDANCE_HISTORY",
                    "Gagal mengambil riwayat absensi",
                    e
                )

                Toast.makeText(
                    this@AttendanceHistoryActivity,
                    "Gagal mengambil riwayat: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

                binding.tvEmptyHistory.visibility = View.VISIBLE

            } finally {

                binding.progressHistory.visibility = View.GONE
            }
        }
    }
}

// =====================================
// RECYCLER VIEW ADAPTER
// =====================================

private class AttendanceHistoryAdapter(
    private val items: List<AttendanceHistoryItem>
) : RecyclerView.Adapter<AttendanceHistoryAdapter.HistoryViewHolder>() {

    inner class HistoryViewHolder(
        val binding: ItemAttendanceHistoryBinding
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): HistoryViewHolder {

        val binding = ItemAttendanceHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )

        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(
        holder: HistoryViewHolder,
        position: Int
    ) {

        val item = items[position]
        val binding = holder.binding

        binding.tvHistoryDate.text =
            formatHistoryDate(item.date)

        binding.tvHistoryCheckIn.text =
            formatHistoryTime(item.checkIn)

        binding.tvHistoryCheckOut.text =
            formatHistoryTime(item.checkOut)

        val isLate = item.status.equals(
            "late",
            ignoreCase = true
        )

        if (isLate) {

            binding.tvHistoryStatus.text = "Terlambat"
            binding.tvHistoryStatus.setBackgroundResource(
                com.example.absensiapps.R.drawable.bg_status_danger
            )
            binding.tvHistoryStatus.setTextColor(
                android.graphics.Color.rgb(190, 65, 65)
            )

        } else {

            binding.tvHistoryStatus.text = "Hadir"
            binding.tvHistoryStatus.setBackgroundResource(
                com.example.absensiapps.R.drawable.bg_status_pending
            )
            binding.tvHistoryStatus.setTextColor(
                android.graphics.Color.rgb(49, 169, 104)
            )
        }
    }

    override fun getItemCount(): Int = items.size
}

// =====================================
// DATE FORMATTING
// =====================================

private fun formatHistoryDate(value: String): String {

    return try {

        LocalDate.parse(value).format(
            DateTimeFormatter.ofPattern(
                "EEEE, dd MMMM yyyy",
                Locale("id", "ID")
            )
        )

    } catch (e: Exception) {
        value
    }
}

// =====================================
// TIME FORMATTING
// =====================================

private fun formatHistoryTime(value: String?): String {

    if (value.isNullOrBlank()) return "--:--"

    return try {

        Instant.parse(value)
            .atZone(ZoneId.of("Asia/Jakarta"))
            .format(
                DateTimeFormatter.ofPattern("HH:mm")
            )

    } catch (e: Exception) {
        "--:--"
    }
}
