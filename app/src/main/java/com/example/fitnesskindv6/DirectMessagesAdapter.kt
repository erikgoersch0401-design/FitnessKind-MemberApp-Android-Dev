package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import java.text.SimpleDateFormat
import java.util.*

class DirectMessagesAdapter(
    private val chatList: List<DirectChatSummary>,
    private val onClick: (DirectChatSummary) -> Unit
) : RecyclerView.Adapter<DirectMessagesAdapter.VH>() {

    var currentUsername: String = ""
    var currentUserUid: String = ""

    data class DirectChatSummary(
        val chatId: String,
        val targetUser: UserProfile,
        val lastMessage: String,
        val timestamp: Long,
        val isDeletedAccount: Boolean = false,
        val friendshipTimestamp: Long = 0L,
        val lastMessageSender: String = "",
        val isRead: Boolean = true,
        val unreadCount: Int = 0
    )

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val ivAvatar: ImageView = v.findViewById(R.id.ivChatListAvatar)
        val tvName: TextView = v.findViewById(R.id.tvChatListName)
        val tvLastMsg: TextView = v.findViewById(R.id.tvChatListLastMessage)
        val tvTime: TextView = v.findViewById(R.id.tvChatListTime)
        val ivVerified: ImageView? = v.findViewById(R.id.ivVerified)
        val tvUnread: TextView? = v.findViewById(R.id.tvUnreadCounter)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_direct_chat_list, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val chat = chatList[position]
        
        UserUIHelper.applyFitnessKindIdentity(chat.targetUser, holder.tvName, holder.ivVerified)

        val isMe = chat.lastMessageSender.isNotEmpty() && (
                (currentUserUid.isNotEmpty() && chat.lastMessageSender == currentUserUid) ||
                (currentUsername.isNotEmpty() && chat.lastMessageSender.lowercase().trim() == currentUsername.lowercase().trim())
        )

        val displayMessage = if (chat.isDeletedAccount) {
            chat.lastMessage
        } else if (isMe) {
            "Du: ${chat.lastMessage}"
        } else {
            chat.lastMessage
        }
        
        holder.tvLastMsg.text = displayMessage
        
        // Mark as bold if unread
        if (!chat.isRead) {
            holder.tvLastMsg.setTypeface(null, android.graphics.Typeface.BOLD)
            holder.tvLastMsg.setTextColor(android.graphics.Color.WHITE)
        } else {
            holder.tvLastMsg.setTypeface(null, android.graphics.Typeface.NORMAL)
            holder.tvLastMsg.setTextColor(android.graphics.Color.parseColor("#AAAAAA"))
        }
        
        if (chat.timestamp > 0) {
            val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
            holder.tvTime.text = sdf.format(Date(chat.timestamp))
            holder.tvTime.visibility = View.VISIBLE
        } else {
            holder.tvTime.text = ""
            holder.tvTime.visibility = View.GONE
        }

        if (chat.unreadCount > 0) {
            holder.tvUnread?.visibility = View.VISIBLE
            holder.tvUnread?.text = if (chat.unreadCount > 99) "99+" else chat.unreadCount.toString()
        } else {
            holder.tvUnread?.visibility = View.GONE
        }

        val isDefault = chat.targetUser.profilePicUrl == "default" || 
                        chat.targetUser.profilePicUrl == "default_group" || 
                        chat.targetUser.profilePicUrl.isNullOrEmpty()

        if (isDefault) {
            holder.ivAvatar.setImageResource(R.drawable.ic_person)
            holder.ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
            )
            holder.ivAvatar.colorFilter = null
            val padding = (8 * holder.itemView.resources.displayMetrics.density).toInt()
            holder.ivAvatar.setPadding(padding, padding, padding, padding)
        } else {
            holder.ivAvatar.imageTintList = null
            holder.ivAvatar.colorFilter = null
            holder.ivAvatar.setPadding(0, 0, 0, 0)
            Glide.with(holder.ivAvatar.context)
                .load(chat.targetUser.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)
        }

        holder.itemView.setOnClickListener { onClick(chat) }
    }

    override fun getItemCount() = chatList.size
}