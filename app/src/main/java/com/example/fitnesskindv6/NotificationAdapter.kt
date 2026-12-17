package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.*

class NotificationAdapter(
    private val onProtectToggle: (NotificationEntity, Boolean) -> Unit
) : ListAdapter<NotificationEntity, NotificationAdapter.NotificationViewHolder>(DiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_notification, parent, false)
        return NotificationViewHolder(view, onProtectToggle)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class NotificationViewHolder(
        itemView: View,
        private val onProtectToggle: (NotificationEntity, Boolean) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {
        private val tvTitle: TextView = itemView.findViewById(R.id.tvNotificationTitle)
        private val tvMeta: TextView? = itemView.findViewById(R.id.tvNotificationMeta)
        private val tvMessage: TextView = itemView.findViewById(R.id.tvNotificationMessage)
        private val tvTime: TextView = itemView.findViewById(R.id.tvNotificationTime)
        private val switchProtect: androidx.appcompat.widget.SwitchCompat = itemView.findViewById(R.id.switchProtect)

        fun bind(notification: NotificationEntity) {
            tvTitle.text = notification.title
            tvMessage.text = notification.message
            if (tvMeta != null) {
                val sender = notification.senderName.ifBlank { "FitnessKind Cloud" }
                val rec = notification.recipientUsername.ifBlank { notification.userUid }
                if (rec.isNotBlank()) {
                    tvMeta.text = "Von: $sender · Für: @$rec"
                    tvMeta.visibility = View.VISIBLE
                } else {
                    tvMeta.visibility = View.GONE
                }
            }
            
            val sdf = SimpleDateFormat("dd.MM, HH:mm", Locale.getDefault())
            tvTime.text = sdf.format(Date(notification.timestamp))

            switchProtect.setOnCheckedChangeListener(null)
            switchProtect.isChecked = notification.isProtected
            switchProtect.setOnCheckedChangeListener { _, isChecked ->
                onProtectToggle(notification, isChecked)
            }
        }
    }

    class DiffCallback : DiffUtil.ItemCallback<NotificationEntity>() {
        override fun areItemsTheSame(oldItem: NotificationEntity, newItem: NotificationEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: NotificationEntity, newItem: NotificationEntity) = oldItem == newItem
    }
}
