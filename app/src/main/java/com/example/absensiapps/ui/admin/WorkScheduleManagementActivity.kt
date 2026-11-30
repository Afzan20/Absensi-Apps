package com.example.absensiapps.ui.admin

import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import android.app.DatePickerDialog
import androidx.appcompat.app.AlertDialog
import java.util.Calendar
import java.util.Locale
import com.example.absensiapps.R
import com.example.absensiapps.data.repository.AuthRepository
import com.example.absensiapps.databinding.ActivityWorkScheduleManagementBinding
import com.example.absensiapps.utils.applySystemBarInsets
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject
import org.json.JSONArray

class WorkScheduleManagementActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWorkScheduleManagementBinding
    private val authRepository = AuthRepository()

    private val scheduleWeeks = mutableListOf<ScheduleWeek>()
    private val assignments = mutableListOf<ScheduleAssignment>()

    private var currentWeekStart: String? = null
    private var currentWeekStatus: String = ""
    private var loadingWeeks = false

    private val shiftOptions = listOf("Pagi", "Sore", "Libur")

    private val shiftIdByName = mutableMapOf(
        "pagi" to 1L,
        "sore" to 2L
    )

    data class ScheduleWeek(
        val weekStart: String,
        val status: String
    ) {
        fun displayText(): String {
            return "$weekStart • ${status.uppercase()}"
        }
    }

    data class ScheduleAssignment(
        val employeeId: String,
        val employeeName: String,
        val day: Int,
        var assignmentType: String,
        var shiftId: Long?,
        var shiftName: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        binding = ActivityWorkScheduleManagementBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.applySystemBarInsets()

        setupBackButton()
        setupSaveButton()
        setupCreateButton()
        setupPublishButton()
        setupDeleteButton()
        loadScheduleWeeks()
    }

    private fun setupBackButton() {
        binding.btnBack.setOnClickListener {
            finish()
        }
    }

    private fun setupSaveButton() {
        binding.btnSaveSchedule.setOnClickListener {
            saveScheduleChanges()
        }
    }


    private fun setupCreateButton() {
        binding.btnCreateSchedule.setOnClickListener {
            val calendar = Calendar.getInstance()

            DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->

                    val selectedCalendar = Calendar.getInstance().apply {
                        set(year, month, dayOfMonth)
                    }

                    if (selectedCalendar.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
                        Toast.makeText(
                            this,
                            "Pilih tanggal hari Senin.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@DatePickerDialog
                    }

                    val weekStart = String.format(
                        Locale.US,
                        "%04d-%02d-%02d",
                        year,
                        month + 1,
                        dayOfMonth
                    )

                    createScheduleWeek(weekStart)
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            ).show()
        }
    }

    private fun createScheduleWeek(weekStart: String) {
        binding.btnCreateSchedule.isEnabled = false

        lifecycleScope.launch {
            try {
                val response = authRepository.createScheduleWeek(weekStart)
                val root = JSONObject(response)

                if (!root.optBoolean("success")) {
                    throw Exception(root.optString("message"))
                }

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    root.optString("message", "Jadwal berhasil dibuat."),
                    Toast.LENGTH_LONG
                ).show()

                loadScheduleWeeks(weekStart)

            } catch (e: Exception) {
                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal membuat jadwal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnCreateSchedule.isEnabled = true
            }
        }
    }

    private fun setupPublishButton() {
        binding.btnPublishSchedule.setOnClickListener {
            val weekStart = currentWeekStart ?: return@setOnClickListener

            if (!currentWeekStatus.equals("draft", ignoreCase = true)) {
                Toast.makeText(
                    this,
                    "Hanya jadwal draft yang bisa dipublikasikan.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            AlertDialog.Builder(this)
                .setTitle("Publikasikan Jadwal")
                .setMessage(
                    "Yakin ingin mempublikasikan jadwal minggu $weekStart?\n\n" +
                            "Setelah dipublikasikan, jadwal tidak bisa diedit lagi."
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Publikasikan") { _, _ ->
                    publishScheduleWeek(weekStart)
                }
                .show()
        }
    }

    private fun publishScheduleWeek(weekStart: String) {
        binding.btnPublishSchedule.isEnabled = false
        binding.btnPublishSchedule.text = "Memublikasikan..."

        lifecycleScope.launch {
            try {
                val response = authRepository.publishScheduleWeek(weekStart)
                val root = JSONObject(response)

                if (!root.optBoolean("success")) {
                    throw Exception(
                        root.optString("message", "Jadwal gagal dipublikasikan.")
                    )
                }

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    root.optString("message", "Jadwal berhasil dipublikasikan."),
                    Toast.LENGTH_LONG
                ).show()

                currentWeekStart = null
                loadScheduleWeeks(weekStart)

            } catch (e: Exception) {
                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal mempublikasikan jadwal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnPublishSchedule.isEnabled = true
                binding.btnPublishSchedule.text = "Publikasikan Jadwal"
            }
        }
    }


    private fun setupDeleteButton() {
        binding.btnDeleteSchedule.setOnClickListener {
            val weekStart = currentWeekStart ?: run {
                Toast.makeText(
                    this,
                    "Pilih jadwal yang ingin dihapus.",
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }

            AlertDialog.Builder(this)
                .setTitle("Hapus Jadwal")
                .setMessage(
                    "Yakin ingin menghapus jadwal minggu $weekStart?\n\n" +
                            "Jadwal yang memiliki riwayat absensi tidak dapat dihapus."
                )
                .setNegativeButton("Batal", null)
                .setPositiveButton("Hapus") { _, _ ->
                    deleteScheduleWeek(weekStart)
                }
                .show()
        }
    }

    private fun deleteScheduleWeek(weekStart: String) {
        binding.btnDeleteSchedule.isEnabled = false
        binding.btnDeleteSchedule.text = "Menghapus..."

        lifecycleScope.launch {
            try {
                val response = authRepository.deleteScheduleWeek(weekStart)
                val root = JSONObject(response)

                if (!root.optBoolean("success")) {
                    throw Exception(
                        root.optString("message", "Jadwal gagal dihapus.")
                    )
                }

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    root.optString("message", "Jadwal berhasil dihapus."),
                    Toast.LENGTH_LONG
                ).show()

                currentWeekStart = null
                assignments.clear()
                binding.containerSchedule.removeAllViews()

                loadScheduleWeeks()

            } catch (e: Exception) {
                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal menghapus jadwal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                binding.btnDeleteSchedule.isEnabled = true
                binding.btnDeleteSchedule.text = "Hapus Jadwal"
            }
        }
    }



    private fun loadScheduleWeeks(selectWeek: String? = null) {
        if (loadingWeeks) return
        loadingWeeks = true

        binding.tvScheduleStatus.text = "Memuat daftar minggu..."
        binding.btnSaveSchedule.visibility = View.GONE
        binding.btnPublishSchedule.visibility = View.GONE
        binding.btnDeleteSchedule.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val response = authRepository.getScheduleWeeks()
                val root = JSONObject(response)

                if (!root.optBoolean("success")) {
                    throw Exception(root.optString("message"))
                }

                val weeksJson = root.optJSONArray("data")
                    ?: throw Exception("Data minggu tidak ditemukan.")

                scheduleWeeks.clear()

                for (i in 0 until weeksJson.length()) {
                    val item = weeksJson.getJSONObject(i)

                    scheduleWeeks.add(
                        ScheduleWeek(
                            weekStart = item.getString("week_start"),
                            status = item.getString("status")
                        )
                    )
                }

                if (scheduleWeeks.isEmpty()) {
                    currentWeekStart = null
                    assignments.clear()

                    binding.tvScheduleStatus.text = "Belum ada jadwal."
                    binding.tvScheduleEmpty.visibility = View.VISIBLE
                    binding.tvScheduleEmpty.text = "Belum ada jadwal."
                    binding.btnSaveSchedule.visibility = View.GONE
                    binding.btnPublishSchedule.visibility = View.GONE
                    binding.btnDeleteSchedule.visibility = View.GONE
                    binding.containerSchedule.removeAllViews()

                    binding.spinnerScheduleWeek.adapter = null

                    return@launch
                }

                binding.tvScheduleEmpty.visibility = View.GONE

                val adapter = ArrayAdapter(
                    this@WorkScheduleManagementActivity,
                    android.R.layout.simple_spinner_item,
                    scheduleWeeks.map { it.displayText() }
                )

                adapter.setDropDownViewResource(
                    android.R.layout.simple_spinner_dropdown_item
                )

                binding.spinnerScheduleWeek.adapter = adapter

                binding.spinnerScheduleWeek.onItemSelectedListener =
                    object : AdapterView.OnItemSelectedListener {

                        override fun onItemSelected(
                            parent: AdapterView<*>?,
                            view: View?,
                            position: Int,
                            id: Long
                        ) {
                            val selectedWeek = scheduleWeeks[position]

                            if (currentWeekStart != selectedWeek.weekStart) {
                                loadScheduleDetail(selectedWeek.weekStart)
                            }
                        }

                        override fun onNothingSelected(
                            parent: AdapterView<*>?
                        ) = Unit
                    }

                // Pilih minggu tertentu setelah daftar diperbarui
                if (selectWeek != null) {
                    val selectedIndex = scheduleWeeks.indexOfFirst {
                        it.weekStart == selectWeek
                    }

                    if (selectedIndex >= 0) {
                        binding.spinnerScheduleWeek.setSelection(selectedIndex)

                        if (currentWeekStart != selectWeek) {
                            loadScheduleDetail(selectWeek)
                        }
                    }
                } else {
                    val firstWeek = scheduleWeeks.first()
                    binding.spinnerScheduleWeek.setSelection(0)

                    if (currentWeekStart != firstWeek.weekStart) {
                        loadScheduleDetail(firstWeek.weekStart)
                    }
                }

            } catch (e: Exception) {
                binding.tvScheduleStatus.text =
                    "Gagal memuat daftar minggu: ${e.message}"

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal memuat daftar minggu.",
                    Toast.LENGTH_LONG
                ).show()

            } finally {
                loadingWeeks = false
            }
        }
    }



    private fun loadScheduleDetail(weekStart: String) {
        currentWeekStart = weekStart
        assignments.clear()

        binding.tvScheduleStatus.text = "Memuat detail jadwal..."
        binding.tvScheduleEmpty.visibility = View.GONE
        binding.containerSchedule.removeAllViews()
        binding.btnSaveSchedule.visibility = View.GONE
        binding.btnPublishSchedule.visibility = View.GONE
        binding.btnDeleteSchedule.visibility = View.GONE

        lifecycleScope.launch {
            try {
                val response = authRepository.getScheduleWeek(weekStart)
                val root = JSONObject(response)

                if (!root.optBoolean("success")) {
                    throw Exception(root.optString("message"))
                }

                val week = root.getJSONObject("week")
                val employeesJson = root.optJSONArray("employees") ?: JSONArray()
                val assignmentsJson = root.optJSONArray("assignments") ?: JSONArray()
                val previousAssignmentsJson =
                    root.optJSONArray("previous_assignments") ?: JSONArray()

                currentWeekStatus = week.getString("status")

                val isDraft = currentWeekStatus.equals(
                    "draft",
                    ignoreCase = true
                )

                binding.btnDeleteSchedule.visibility = View.VISIBLE
                binding.btnDeleteSchedule.isEnabled = true
                binding.btnDeleteSchedule.text = "Hapus Jadwal"

                // Jika jadwal sudah tersedia, gunakan data yang tersimpan.
                if (assignmentsJson.length() > 0) {

                    for (i in 0 until assignmentsJson.length()) {
                        assignments.add(
                            parseScheduleAssignment(
                                assignmentsJson.getJSONObject(i)
                            )
                        )
                    }

                    binding.tvScheduleStatus.text =
                        "Minggu: $weekStart\nStatus: ${currentWeekStatus.uppercase()}"

                } else if (isDraft) {

                    // Jika masih kosong, buat usulan rotasi.
                    if (employeesJson.length() == 0) {
                        throw Exception("Daftar pegawai aktif tidak ditemukan.")
                    }

                    assignments.addAll(
                        generateRotatedAssignments(
                            employeesJson,
                            previousAssignmentsJson
                        )
                    )

                    binding.tvScheduleStatus.text =
                        "Minggu: $weekStart\nStatus: DRAFT • USULAN ROTASI"

                } else {
                    binding.tvScheduleStatus.text =
                        "Minggu: $weekStart\nStatus: ${currentWeekStatus.uppercase()}"

                    binding.tvScheduleEmpty.visibility = View.VISIBLE
                    binding.tvScheduleEmpty.text =
                        "Belum ada assignment untuk minggu ini."

                    return@launch
                }

                binding.tvScheduleEmpty.visibility = View.GONE

                renderSchedule(isDraft)

                binding.btnSaveSchedule.visibility =
                    if (isDraft) View.VISIBLE else View.GONE

                binding.btnSaveSchedule.isEnabled = isDraft
                binding.btnSaveSchedule.text = "Simpan Perubahan"

                binding.btnPublishSchedule.visibility =
                    if (isDraft) View.VISIBLE else View.GONE

                binding.btnPublishSchedule.isEnabled = isDraft

            } catch (e: Exception) {
                binding.tvScheduleStatus.text =
                    "Gagal memuat detail: ${e.message}"

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal mengambil detail jadwal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }


    private fun parseScheduleAssignment(
        item: JSONObject
    ): ScheduleAssignment {

        val employee = item.optJSONObject("employees")
        val profile = employee?.optJSONObject("profiles")

        val employeeName = profile
            ?.optString("full_name")
            ?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: "Pegawai"

        val shift = item.optJSONObject("work_shifts")

        val shiftId = if (item.isNull("shift_id")) {
            null
        } else {
            item.optLong("shift_id").takeIf { it > 0L }
        }

        val shiftName = shift
            ?.optString("name")
            ?.takeIf { !it.isNullOrBlank() && it != "null" }
            ?: ""

        if (shiftId != null && shiftName.isNotBlank()) {
            shiftIdByName[shiftName.lowercase()] = shiftId
        }

        return ScheduleAssignment(
            employeeId = item.optString("employee_id"),
            employeeName = employeeName,
            day = item.getInt("day_of_week"),
            assignmentType = item.optString("assignment_type"),
            shiftId = shiftId,
            shiftName = shiftName
        )
    }


    private fun generateRotatedAssignments(
        employeesJson: JSONArray,
        previousAssignmentsJson: JSONArray
    ): List<ScheduleAssignment> {

        data class EmployeeInfo(
            val id: String,
            val name: String
        )

        val employees = mutableListOf<EmployeeInfo>()

        for (i in 0 until employeesJson.length()) {
            val item = employeesJson.getJSONObject(i)
            val profile = item.optJSONObject("profiles")

            employees.add(
                EmployeeInfo(
                    id = item.getString("id"),
                    name = profile?.optString("full_name")
                        ?.takeIf { !it.isNullOrBlank() && it != "null" }
                        ?: "Pegawai"
                )
            )
        }

        employees.sortBy { it.id }

        if (employees.size < 3) {
            throw Exception(
                "Minimal diperlukan 3 pegawai aktif untuk memenuhi jadwal Pagi dan Sore."
            )
        }

        val previousAssignments = mutableListOf<ScheduleAssignment>()

        for (i in 0 until previousAssignmentsJson.length()) {
            previousAssignments.add(
                parseScheduleAssignment(
                    previousAssignmentsJson.getJSONObject(i)
                )
            )
        }

        val previousEmployeeIds = previousAssignments
            .map { it.employeeId }
            .distinct()
            .sorted()

        val previousMap = previousAssignments.associateBy {
            it.employeeId to it.day
        }

        val canRotate =
            previousAssignments.size == employees.size * 7 &&
                    previousEmployeeIds.size == employees.size

        val result = mutableListOf<ScheduleAssignment>()

        if (canRotate) {

            // Rotasi pola antarpegawai.
            employees.forEachIndexed { index, employee ->

                val previousEmployeeId =
                    previousEmployeeIds[
                        (index - 1 + previousEmployeeIds.size) %
                                previousEmployeeIds.size
                    ]

                for (day in 1..7) {

                    // Minggu sebelumnya berpindah menjadi Senin.
                    val previousDay = if (day == 1) 7 else day - 1

                    val previous = previousMap[
                        previousEmployeeId to previousDay
                    ] ?: throw Exception(
                        "Data jadwal minggu sebelumnya tidak lengkap."
                    )

                    if (previous.assignmentType == "off") {

                        result.add(
                            ScheduleAssignment(
                                employeeId = employee.id,
                                employeeName = employee.name,
                                day = day,
                                assignmentType = "off",
                                shiftId = null,
                                shiftName = "Libur"
                            )
                        )

                    } else {

                        // Shift Pagi dan Sore ditukar.
                        val previousShift = previous.shiftName.lowercase()

                        val newShift = when (previousShift) {
                            "pagi" -> "Sore"
                            "sore" -> "Pagi"
                            else -> throw Exception(
                                "Shift minggu sebelumnya tidak dikenali."
                            )
                        }

                        val newShiftId =
                            shiftIdByName[newShift.lowercase()]
                                ?: throw Exception(
                                    "ID shift $newShift tidak ditemukan."
                                )

                        result.add(
                            ScheduleAssignment(
                                employeeId = employee.id,
                                employeeName = employee.name,
                                day = day,
                                assignmentType = "work",
                                shiftId = newShiftId,
                                shiftName = newShift
                            )
                        )
                    }
                }
            }

        } else {

            // Pola awal jika belum ada jadwal sebelumnya yang lengkap.
            val initialPatterns = listOf(
                listOf("Libur", "Libur", "Pagi", "Sore", "Pagi", "Sore", "Pagi"),
                listOf("Pagi", "Sore", "Libur", "Libur", "Sore", "Pagi", "Sore"),
                listOf("Sore", "Pagi", "Sore", "Pagi", "Libur", "Libur", "Pagi")
            )

            employees.forEachIndexed { index, employee ->

                val pattern = initialPatterns[index % 3]

                for (day in 1..7) {
                    val shift = pattern[day - 1]

                    if (shift == "Libur") {
                        result.add(
                            ScheduleAssignment(
                                employeeId = employee.id,
                                employeeName = employee.name,
                                day = day,
                                assignmentType = "off",
                                shiftId = null,
                                shiftName = "Libur"
                            )
                        )
                    } else {
                        result.add(
                            ScheduleAssignment(
                                employeeId = employee.id,
                                employeeName = employee.name,
                                day = day,
                                assignmentType = "work",
                                shiftId = shiftIdByName[shift.lowercase()]
                                    ?: throw Exception(
                                        "ID shift $shift tidak ditemukan."
                                    ),
                                shiftName = shift
                            )
                        )
                    }
                }
            }
        }

        return result
    }

    private fun renderSchedule(isDraft: Boolean) {
        binding.containerSchedule.removeAllViews()

        val dayNames = listOf(
            "Senin", "Selasa", "Rabu", "Kamis",
            "Jumat", "Sabtu", "Minggu"
        )

        for (day in 1..7) {
            val dayContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24, 20, 24, 20)
                setBackgroundResource(R.drawable.bg_login_card)
            }

            val title = TextView(this).apply {
                text = dayNames[day - 1]
                textSize = 20f
                setTextColor(android.graphics.Color.parseColor("#31A968"))
                setTypeface(null, android.graphics.Typeface.BOLD)
            }

            dayContainer.addView(title)

            val dayAssignments = assignments.filter { it.day == day }

            if (dayAssignments.isEmpty()) {
                val empty = TextView(this).apply {
                    text = "Belum ada jadwal."
                    textSize = 14f
                    setTextColor(android.graphics.Color.DKGRAY)
                }
                dayContainer.addView(empty)
            } else {
                dayAssignments.forEach { assignment ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 12, 0, 8)
                    }

                    val employeeName = TextView(this).apply {
                        text = assignment.employeeName
                        textSize = 14f
                        setTextColor(android.graphics.Color.DKGRAY)
                    }

                    val spinner = Spinner(this)

                    val adapter = object : ArrayAdapter<String>(
                        this,
                        android.R.layout.simple_spinner_item,
                        shiftOptions
                    ) {
                        override fun getView(
                            position: Int,
                            convertView: View?,
                            parent: android.view.ViewGroup
                        ): View {
                            val view = super.getView(position, convertView, parent)
                            (view as? TextView)?.setTextColor(android.graphics.Color.BLACK)
                            return view
                        }

                        override fun getDropDownView(
                            position: Int,
                            convertView: View?,
                            parent: android.view.ViewGroup
                        ): View {
                            val view = super.getDropDownView(position, convertView, parent)
                            (view as? TextView)?.setTextColor(android.graphics.Color.WHITE)
                            return view
                        }
                    }

                    adapter.setDropDownViewResource(
                        android.R.layout.simple_spinner_dropdown_item
                    )

                    spinner.adapter = adapter
                    spinner.isEnabled = isDraft

                    val selectedOption = when {
                        assignment.assignmentType == "off" -> "Libur"
                        assignment.shiftName.equals("Pagi", ignoreCase = true) -> "Pagi"
                        assignment.shiftName.equals("Sore", ignoreCase = true) -> "Sore"
                        assignment.shiftId == shiftIdByName["pagi"] -> "Pagi"
                        assignment.shiftId == shiftIdByName["sore"] -> "Sore"
                        else -> "Libur"
                    }

                    spinner.setSelection(shiftOptions.indexOf(selectedOption))

                    spinner.onItemSelectedListener =
                        object : AdapterView.OnItemSelectedListener {

                            override fun onItemSelected(
                                parent: AdapterView<*>?,
                                view: View?,
                                position: Int,
                                id: Long
                            ) {
                                when (shiftOptions[position]) {
                                    "Pagi" -> {
                                        assignment.assignmentType = "work"
                                        assignment.shiftId = shiftIdByName["pagi"]
                                        assignment.shiftName = "Pagi"
                                    }

                                    "Sore" -> {
                                        assignment.assignmentType = "work"
                                        assignment.shiftId = shiftIdByName["sore"]
                                        assignment.shiftName = "Sore"
                                    }

                                    "Libur" -> {
                                        assignment.assignmentType = "off"
                                        assignment.shiftId = null
                                        assignment.shiftName = "Libur"
                                    }
                                }
                            }

                            override fun onNothingSelected(
                                parent: AdapterView<*>?
                            ) = Unit
                        }

                    row.addView(employeeName)
                    row.addView(spinner)
                    dayContainer.addView(row)
                }
            }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = 16
            }

            binding.containerSchedule.addView(dayContainer, params)
        }
    }

    private fun saveScheduleChanges() {
        val weekStart = currentWeekStart ?: return

        if (!currentWeekStatus.equals("draft", ignoreCase = true)) {
            Toast.makeText(
                this,
                "Jadwal yang sudah dipublikasikan tidak bisa diubah.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (assignments.isEmpty()) {
            Toast.makeText(this, "Tidak ada jadwal untuk disimpan.", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnSaveSchedule.isEnabled = false
        binding.btnSaveSchedule.text = "Menyimpan..."

        lifecycleScope.launch {
            try {
                val assignmentsJson = buildJsonArray {
                    assignments.forEach { item ->
                        add(
                            buildJsonObject {
                                put("employee_id", item.employeeId)
                                put("day_of_week", item.day)
                                put("assignment_type", item.assignmentType)

                                if (item.shiftId == null) {
                                    put("shift_id", JsonNull)
                                } else {
                                    put("shift_id", item.shiftId!!)
                                }
                            }
                        )
                    }
                }

                authRepository.saveScheduleAssignments(
                    weekStart = weekStart,
                    assignments = assignmentsJson
                )

                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Perubahan jadwal berhasil disimpan.",
                    Toast.LENGTH_LONG
                ).show()

                loadScheduleDetail(weekStart)

            } catch (e: Exception) {
                Toast.makeText(
                    this@WorkScheduleManagementActivity,
                    "Gagal menyimpan jadwal: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()

                binding.btnSaveSchedule.isEnabled = true
                binding.btnSaveSchedule.text = "Simpan Perubahan"
            }
        }
    }
}