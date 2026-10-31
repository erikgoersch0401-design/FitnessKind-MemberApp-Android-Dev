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
        
        if (friend.bitMeConfig != null) {
            // Priority: BitMe Avatar
            val bitmap = createBitMeBitmap(holder.itemView.context, friend.bitMeConfig)
            holder.ivFriendAvatar.setImageBitmap(bitmap)
        } else if (friend.profilePicUrl != "default" && friend.profilePicUrl.isNotEmpty()) {
            Glide.with(holder.itemView.context)
                .load(friend.profilePicUrl)
                .circleCrop()
                .placeholder(R.drawable.ic_person)
                .into(holder.ivFriendAvatar)
        } else {
            holder.ivFriendAvatar.setImageResource(R.drawable.ic_person)
            holder.ivFriendAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
            )
            val density = holder.itemView.context.resources.displayMetrics.density
            val padding = (8 * density).toInt()
            holder.ivFriendAvatar.setPadding(padding, padding, padding, padding)
        }

        holder.itemView.setOnClickListener {
            onFriendClick(friend)
        }
    }

    private fun createBitMeBitmap(context: android.content.Context, config: BitMeConfiguration): android.graphics.Bitmap {
        val size = 120
        val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)

        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            isAntiAlias = true
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2.2f, paint)

        val layers = listOfNotNull(
            config.bodyResId, 
            config.armsResId,
            config.legsResId,
            config.feetResId,
            config.pantsResId.takeIf { it != 0 },
            config.shirtResId.takeIf { it != 0 },
            config.pulloverResId.takeIf { it != 0 },
            config.hemdResId.takeIf { it != 0 },
            config.headResId, 
            config.hairResId.takeIf { it != 0 },
            config.eyesResId.takeIf { it != 0 }, 
            config.eyebrowsResId.takeIf { it != 0 }, 
            config.noseResId.takeIf { it != 0 }, 
            config.mouthResId.takeIf { it != 0 },
            config.facialHairResId.takeIf { it != 0 }
        )

        layers.forEach { resId ->
            if (resId != 0) {
                val drawable = androidx.core.content.ContextCompat.getDrawable(context, resId)
                drawable?.setBounds(20, 20, size - 20, size - 20)
                drawable?.draw(canvas)
            }
        }
        return bitmap
    }

    override fun getItemCount(): Int = friends.size
}
