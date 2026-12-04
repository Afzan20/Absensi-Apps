package com.example.absensiapps.ui.employee

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.absensiapps.R
import com.example.absensiapps.data.remote.SupabaseClientProvider
import com.example.absensiapps.databinding.ActivityLeaveHistoryBinding
import com.example.absensiapps.utils.applySystemBarInsets
import io.github.jan.supabase.functions.functions
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class LeaveHistoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLeaveHistoryBinding
    private lateinit var adapter: LeaveHistoryAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityLeaveHistoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupRecyclerView()
        setupButtons()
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

        binding.root.findViewById<View>(R.id.navProfile)
            .setOnClickListener {
                startActivity(
                    Intent(this, EmployeeProfileActivity::class.java)
                )
            }
    }

    override fun onResume() {
        super.onResume()
        loadLeaveHistory()
    }

    private fun setupRecyclerView() {
        adapter = LeaveHistoryAdapter()

        binding.rvLeaveHistory.layoutManager = LinearLayoutManager(this)
        binding.rvLeaveHistory.adapter = adapter
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener {
            finish()
        }

        binding.btnNewRequest.setOnClickListener {
            startActivity(Intent(this, LeaveRequestActivity::class.java))
        }
    }

    private fun loadLeaveHistory() {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvEmpty.visibility = View.GONE

            try {
                val responseText = withContext(Dispatchers.IO) {
                    val response = SupabaseClientProvider.client.functions.invoke(
                        function = "get-my-leave-requests",
                        body = buildJsonObject {}
                    )

                    response.bodyAsText()
                }

                val result = Json.parseToJsonElement(responseText).jsonObject

                val success = result["success"]
                    ?.jsonPrimitive
                    ?.booleanOrNull ?: false

                if (!success) {
                    val message = result["message"]
                        ?.jsonPrimitive
                        ?.content ?: "Gagal mengambil riwayat pengajuan."

                    throw Exception(message)
                }

                val dataArray = result["data"]?.jsonArray
                    ?: throw Exception("Data riwayat tidak ditemukan.")

                val requests = dataArray.map { element ->
                    val item = element.jsonObject

                    val reviewNoteElement = item["review_note"]

                    LeaveRequestItem(
                        id = item["id"]?.jsonPrimitive?.content ?: "",
                        leaveType = item["leave_type"]?.jsonPrimitive?.content ?: "",
                        startDate = item["start_date"]?.jsonPrimitive?.content ?: "",
                        endDate = item["end_date"]?.jsonPrimitive?.content ?: "",
                        reason = item["reason"]?.jsonPrimitive?.content ?: "",
                        status = item["status"]?.jsonPrimitive?.content ?: "pending",
                        reviewNote = if (
                            reviewNoteElement == null ||
                            reviewNoteElement == JsonNull
                        ) {
                            null
                        } else {
                            reviewNoteElement.jsonPrimitive.content
                        }
                    )
                }

                adapter.submitItems(requests)

                binding.tvEmpty.visibility =
                    if (requests.isEmpty()) View.VISIBLE else View.GONE

            } catch (e: Exception) {
                Toast.makeText(
                    this@LeaveHistoryActivity,
                    e.message ?: "Gagal memuat riwayat pengajuan.",
                    Toast.LENGTH_LONG
                ).show()

                binding.tvEmpty.visibility = View.VISIBLE
                binding.tvEmpty.text = "Gagal memuat riwayat pengajuan."
            } finally {
                binding.progressBar.visibility = View.GONE
            }
        }
    }
}