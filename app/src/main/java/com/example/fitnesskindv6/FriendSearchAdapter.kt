package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class FriendSearchAdapter(
    private val users: List<UserProfile>,
    private val onUserClick: (UserProfile) -> Unit
) : RecyclerView.Adapter<FriendSearchAdapter.UserViewHolder>() {

    class UserViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivAvatar: ImageView = itemView.findViewById(R.id.ivSearchAvatar)
        val tvName: TextView = itemView.findViewById(R.id.tvSearchProfileName)
        val tvUser: TextView = itemView.findViewById(R.id.tvSearchUsername)
        val btnAdd: ImageButton = itemView.findViewById(R.id.btnChat)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_friendlist_search, parent, false)
        return UserViewHolder(view)
    }

    override fun onBindViewHolder(holder: UserViewHolder, position: Int) {
        val user = users[position]
        holder.tvName.text = user.view_username
        holder.tvUser.text = "@${user.save_username}"

        UserUIHelper.loadProfileAvatar(holder.ivAvatar, user, 8)

        holder.btnAdd.setImageResource(android.R.drawable.ic_input_add)
        holder.btnAdd.setOnClickListener { onUserClick(user) }
        holder.itemView.setOnClickListener { onUserClick(user) }
    }

    override fun getItemCount() = users.size
}
