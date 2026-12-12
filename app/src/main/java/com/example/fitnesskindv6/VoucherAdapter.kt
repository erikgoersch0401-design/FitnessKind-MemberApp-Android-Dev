package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.*

class VoucherAdapter(
    private val entries: List<ContestEntry>,
    private val onItemClick: (ContestEntry) -> Unit
) : RecyclerView.Adapter<VoucherAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvVoucherTitle)
        val tvDate: TextView = view.findViewById(R.id.tvVoucherWonInfo)
        val tvStatus: TextView = view.findViewById(R.id.tvVoucherExpiryInfo)
        val ivVoucher: android.widget.ImageView = view.findViewById(R.id.ivVoucherImage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_voucher, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val entry = entries[position]
        holder.tvTitle.text = entry.prizeName
        
        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())
        holder.tvDate.text = "Gewonnen: ${sdf.format(Date(entry.timestamp))}"
        
        val isGuest = entry.identifier.startsWith("guest_")
        if (isGuest) {
            val sixtyDaysMillis = 60L * 24 * 60 * 60 * 1000
            val expiryTime = entry.timestamp + sixtyDaysMillis
            val now = System.currentTimeMillis()
            
            if (now > expiryTime) {
                holder.tvStatus.text = "Abgelaufen"
                holder.tvStatus.setTextColor(android.graphics.Color.GRAY)
            } else {
                val daysLeft = (expiryTime - now) / (24 * 60 * 60 * 1000)
                holder.tvStatus.text = "Gültig: noch $daysLeft Tage"
                // Match the red color from design
                holder.tvStatus.setTextColor(android.graphics.Color.parseColor("#E30613")) 
            }
        } else {
            holder.tvStatus.text = "Unlimitiert"
            holder.tvStatus.setTextColor(android.graphics.Color.parseColor("#2E7D32")) // Material Green 700
        }

        // Consistent circle-crop rendering for all vouchers (V2 and legacy)
        // If it's V2, we might have a specific banner, otherwise use default logo
        val imageResource = R.drawable.logo_fitness_kind
        
        com.bumptech.glide.Glide.with(holder.ivVoucher.context)
            .load(imageResource)
            .circleCrop()
            .into(holder.ivVoucher)

        holder.itemView.setOnClickListener {
            onItemClick(entry)
        }
    }

    override fun getItemCount() = entries.size
}
