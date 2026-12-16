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
    initialParticipants: List<UserProfile>
) : RecyclerView.Adapter<GroupParticipantAdapter.VH>() {

    private var allParticipants: List<UserProfile> = initialParticipants.toList()
    private var visibleParticipants: List<UserProfile> = initialParticipants.toList()
    private var lastQuery: String = ""

    fun updateParticipants(newParticipants: List<UserProfile>) {
        allParticipants = newParticipants.toList()
        filter(lastQuery)
    }

    fun filter(query: String): Int {
        lastQuery = query
        val q = query.trim().lowercase(java.util.Locale.ROOT)
        visibleParticipants = if (q.isEmpty()) {
            allParticipants
        } else {
            allParticipants.filter { p ->
                p.view_username.lowercase(java.util.Locale.ROOT).contains(q) ||
                    p.save_username.lowercase(java.util.Locale.ROOT).contains(q) ||
                    p.profileName.lowercase(java.util.Locale.ROOT).contains(q)
            }
        }
        notifyDataSetChanged()
        return visibleParticipants.size
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val ivPic: ImageView = v.findViewById(R.id.ivParticipantPic)
        val tvName: TextView = v.findViewById(R.id.tvParticipantName)
        val tvUsername: TextView = v.findViewById(R.id.tvParticipantUsername)
        val ivVerified: ImageView? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_group_participant, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val p = visibleParticipants[position]
        holder.tvUsername.text = "@${p.save_username}"
        holder.tvName.text = p.view_username

        UserUIHelper.loadProfileAvatar(holder.ivPic, p, 8)

        holder.itemView.setOnClickListener {
            val intent = Intent(holder.itemView.context, OtherUserProfileActivity::class.java).apply {
                putExtra("user_profile", p)
            }
            holder.itemView.context.startActivity(intent)
        }
    }

    override fun getItemCount() = visibleParticipants.size
}
