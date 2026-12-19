package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class FriendAvatarAdapter(
    private val friends: List<UserProfile>,
    private val onFriendClick: (UserProfile) -> Unit
) : RecyclerView.Adapter<FriendAvatarAdapter.FriendViewHolder>() {

    class FriendViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivFriendAvatar: ImageView = itemView.findViewById(R.id.ivFriendAvatar)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FriendViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_friend_avatar_map, parent, false)
        return FriendViewHolder(view)
    }

    override fun onBindViewHolder(holder: FriendViewHolder, position: Int) {
        val friend = friends[position]
        
        // Reset state for reused views
        holder.ivFriendAvatar.imageTintList = null
        holder.ivFriendAvatar.colorFilter = null
        holder.ivFriendAvatar.setPadding(0, 0, 0, 0)
        
        UserUIHelper.loadProfileAvatar(holder.ivFriendAvatar, friend, 8)

        holder.itemView.setOnClickListener {
            onFriendClick(friend)
        }
    }

    override fun getItemCount(): Int = friends.size
}
