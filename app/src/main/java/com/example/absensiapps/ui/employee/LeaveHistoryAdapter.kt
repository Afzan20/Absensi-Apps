package com.example.absensiapps.ui.employee

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.absensiapps.databinding.ItemLeaveHistoryBinding
import java.text.SimpleDateFormat
import java.util.Locale

data class LeaveRequestItem(
    val id: String,
    val leaveType: String,
    val startDate: String,
    val endDate: String,
    val reason: String,
    val status: String,
    val reviewNote: String?
)

class LeaveHistoryAdapter :
    RecyclerView.Adapter<LeaveHistoryAdapter.ViewHolder>() {

    private val items = mutableListOf<LeaveRequestItem>()

    fun submitItems(newItems: List<LeaveRequestItem>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    class ViewHolder(
        val binding: ItemLeaveHistoryBinding
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): ViewHolder {
        val binding = ItemLeaveHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        val binding = holder.binding

        binding.tvLeaveType.text = getLeaveTypeName(item.leaveType)
        binding.tvLeavePeriod.text =
            "${formatDate(item.startDate)} - ${formatDate(item.endDate)}"

        binding.tvReason.text = item.reason

        when (item.status.lowercase(Locale.ROOT)) {
            "approved", "disetujui" -> {
                binding.tvStatus.text = "Disetujui"
                binding.tvStatus.setTextColor(
                    android.graphics.Color.parseColor("#1B5E20")
                )
                binding.tvStatus.backgroundTintList =
                    ColorStateList.valueOf(
                        android.graphics.Color.parseColor("#D4EDDA")
                    )
            }

            "rejected", "ditolak" -> {
                binding.tvStatus.text = "Ditolak"
                binding.tvStatus.setTextColor(
                    android.graphics.Color.parseColor("#B71C1C")
                )
                binding.tvStatus.backgroundTintList =
                    ColorStateList.valueOf(
                        android.graphics.Color.parseColor("#F8D7DA")
                    )
            }

            else -> {
                binding.tvStatus.text = "Menunggu"
                binding.tvStatus.setTextColor(
                    android.graphics.Color.parseColor("#856404")
                )
                binding.tvStatus.backgroundTintList =
                    ColorStateList.valueOf(
                        android.graphics.Color.parseColor("#FFF3CD")
                    )
            }
        }

        if (!item.reviewNote.isNullOrBlank()) {
            binding.layoutReviewNote.visibility = View.VISIBLE
            binding.tvReviewNote.text = item.reviewNote
        } else {
            binding.layoutReviewNote.visibility = View.GONE
        }
    }

    override fun getItemCount(): Int = items.size

    private fun getLeaveTypeName(value: String): String {
        return when (value) {
            "sakit" -> "Sakit"
            "izin_pribadi" -> "Izin Pribadi"
            "izin_keluarga" -> "Izin Keluarga"
            "keperluan_mendesak" -> "Keperluan Mendesak"
            "cuti_tahunan" -> "Cuti Tahunan"
            "lainnya" -> "Lainnya"
            else -> value
        }
    }

    private fun formatDate(value: String): String {
        return try {
            val inputFormat = SimpleDateFormat(
                "yyyy-MM-dd",
                Locale.US
            )
            val outputFormat = SimpleDateFormat(
                "dd MMM yyyy",
                Locale("id", "ID")
            )

            val date = inputFormat.parse(value)
            if (date != null) outputFormat.format(date) else value
        } catch (e: Exception) {
            value
        }
    }
}