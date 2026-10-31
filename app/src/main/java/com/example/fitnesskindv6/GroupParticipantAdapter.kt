package com.example.fitnesskindv6

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class GroupParticipantAdapter(
    private val participants: List<UserProfile>
) : RecyclerView.Adapter<GroupParticipantAdapter.VH>() {

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val ivPic: ImageView = v.findViewById(R.id.ivParticipantPic)
        val tvName: TextView = v.findViewById(R.id.tvParticipantName)
        val tvUsername: TextView = v.findViewById(R.id.tvParticipantUsername)
        val ivVerified: ImageView? = null // Optional if we want to show it, but item_group_participant.xml doesn't have it yet based on what I read, wait let me check.
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_group_participant, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = participants[position]
        holder.tvUsername.text = "@${p.save_username}"
        holder.tvName.text = p.view_username
        
        val isDefault = p.profilePicUrl == "default" || p.profilePicUrl.isNullOrEmpty()
        if (isDefault) {
            holder.ivPic.setImageResource(R.drawable.ic_person)
            holder.ivPic.imageTintList = android.content.res.ColorStateList.valueOf(
                ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
            )
            holder.ivPic.colorFilter = null
            val density = holder.itemView.context.resources.displayMetrics.density
            val padding = (8 * density).toInt()
            holder.ivPic.setPadding(padding, padding, padding, padding)
        } else {
            holder.ivPic.imageTintList = null
            holder.ivPic.colorFilter = null
            holder.ivPic.setPadding(0, 0, 0, 0)
            Glide.with(holder.itemView.context)
                .load(p.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivPic)
        }

        holder.itemView.setOnClickListener {
            val intent = Intent(holder.itemView.context, OtherUserProfileActivity::class.java).apply {
                putExtra("user_profile", p)
            }
            holder.itemView.context.startActivity(intent)
        }
    }

    override fun getItemCount() = participants.size
}
