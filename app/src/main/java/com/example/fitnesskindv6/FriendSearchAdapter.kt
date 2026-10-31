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

        val isDefault = user.profilePicUrl == "default" || user.profilePicUrl == "default_group" || user.profilePicUrl.isNullOrEmpty()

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
                .load(user.profilePicUrl)
                .circleCrop()
                .placeholder(R.drawable.ic_person)
                .into(holder.ivAvatar)
        }

        holder.btnAdd.setImageResource(android.R.drawable.ic_input_add)
        holder.btnAdd.setOnClickListener { onUserClick(user) }
        holder.itemView.setOnClickListener { onUserClick(user) }
    }

    override fun getItemCount() = users.size
}
