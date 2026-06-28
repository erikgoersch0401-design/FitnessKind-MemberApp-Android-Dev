package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class DeviceAdapter(
    private val items: List<Any>,
    private val onDeviceClick: (DeviceData) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_ITEM = 1
    }

    override fun getItemViewType(position: Int): Int {
        return if (items[position] is String) TYPE_HEADER else TYPE_ITEM
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_HEADER) {
            val view = inflater.inflate(android.R.layout.simple_list_item_1, parent, false)
            HeaderViewHolder(view)
        } else {
            val view = inflater.inflate(R.layout.item_device, parent, false)
            DeviceViewHolder(view)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is HeaderViewHolder) {
            val title = items[position] as String
            holder.tvTitle.text = title
            holder.tvTitle.setTextColor(android.graphics.Color.GRAY)
            holder.tvTitle.textSize = 14f
            holder.tvTitle.setPadding(32, 32, 0, 8)
        } else if (holder is DeviceViewHolder) {
            val device = items[position] as DeviceData
            holder.tvName.text = device.name
            holder.tvSubtext.text = "Verbunden über: ${device.sourceApp}"
            holder.tvLastSync.text = "Zuletzt synchronisiert: ${device.lastSync}"
            
            val statusRes = when(device.status) {
                DeviceData.Status.CONNECTED -> android.R.drawable.presence_online
                DeviceData.Status.STANDBY -> android.R.drawable.presence_away
                DeviceData.Status.ERROR -> android.R.drawable.presence_busy
            }
            holder.viewStatus.setBackgroundResource(statusRes)

            // Icon basierend auf Typ
            if (device.type == DeviceData.Type.DEVICE) {
                holder.ivIcon.setImageResource(android.R.drawable.ic_lock_idle_alarm) // Watch Symbol
            } else {
                holder.ivIcon.setImageResource(android.R.drawable.ic_menu_agenda) // App Symbol
            }

            holder.itemView.setOnClickListener { onDeviceClick(device) }
        }
    }

    override fun getItemCount() = items.size

    class HeaderViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(android.R.id.text1)
    }

    class DeviceViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivDeviceIcon)
        val tvName: TextView = view.findViewById(R.id.tvDeviceName)
        val tvSubtext: TextView = view.findViewById(R.id.tvDeviceSubtext)
        val tvLastSync: TextView = view.findViewById(R.id.tvLastSync)
        val viewStatus: View = view.findViewById(R.id.viewStatusDot)
    }
}