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

    data class DirectChatSummary(
        val chatId: String,
        val targetUsername: String,
        val targetProfileName: String,
        val targetProfilePic: String,
        val lastMessage: String,
        val timestamp: Long,
        val isDeletedAccount: Boolean = false
    )

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val ivAvatar: ImageView = v.findViewById(R.id.ivChatListAvatar)
        val tvName: TextView = v.findViewById(R.id.tvChatListName)
        val tvLastMsg: TextView = v.findViewById(R.id.tvChatListLastMessage)
        val tvTime: TextView = v.findViewById(R.id.tvChatListTime)
        val ivVerified: ImageView? = v.findViewById(R.id.ivVerified)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_direct_chat_list, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val chat = chatList[position]
        
        val isVerified = chat.targetUsername.equals("FitnessKing", ignoreCase = true)
        UserUIHelper.applyFitnessKindIdentity(UserProfile(username = chat.targetUsername, profileName = chat.targetProfileName, isVerified = isVerified), holder.tvName, holder.ivVerified)

        holder.tvLastMsg.text = chat.lastMessage
        
        val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
        holder.tvTime.text = sdf.format(Date(chat.timestamp))

        Glide.with(holder.itemView.context)
            .load(if (chat.targetProfilePic == "default") R.drawable.ic_person else chat.targetProfilePic)
            .placeholder(R.drawable.ic_person)
            .circleCrop()
            .into(holder.ivAvatar)

        holder.itemView.setOnClickListener { onClick(chat) }
    }

    override fun getItemCount() = chatList.size
}