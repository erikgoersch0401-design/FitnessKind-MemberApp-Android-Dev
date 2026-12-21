package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AdminSupportActivity : AppCompatActivity() {

    private lateinit var rvChats: RecyclerView
    private lateinit var btnTabMembers: Button
    private lateinit var btnTabInteressenten: Button
    private lateinit var pbLoading: ProgressBar
    
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: SupportChatAdapter
    private var isInteressentenTab = false

    data class SupportChatUIModel(
        val sessionWithMessages: ChatSessionWithMessages,
        val user: User?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_support)

        val root = findViewById<View>(R.id.adminSupportRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminSupportHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvChats = findViewById(R.id.rvSupportChats)
        btnTabMembers = findViewById(R.id.btnTabMembers)
        btnTabInteressenten = findViewById(R.id.btnTabInteressenten)
        pbLoading = findViewById(R.id.pbLoading)

        rvChats.layoutManager = LinearLayoutManager(this)
        adapter = SupportChatAdapter { uiModel ->
            val it = uiModel.user
            it?.let {
                val profile = UserProfile(
                    uid = it.uid,
                    save_username = it.save_username,
                    view_username = it.view_username,
                    profilePicUrl = it.profileImageUri ?: "default",
                    isVerified = it.isVerified,
                    userLabel = it.userLabel
                )
                MenuHelper.showDirectChatMenu(this@AdminSupportActivity, profile)
            }
        }
        rvChats.adapter = adapter

        btnTabMembers.setOnClickListener { switchTab(false) }
        btnTabInteressenten.setOnClickListener { switchTab(true) }

        switchTab(false)
    }

    private fun switchTab(isInteressenten: Boolean) {
        isInteressentenTab = isInteressenten
        
        btnTabMembers.isSelected = !isInteressenten
        btnTabInteressenten.isSelected = isInteressenten

        val activeColor = ThemeHelper.getColorFromAttr(this, R.attr.text_primary)
        val inactiveColor = ThemeHelper.getColorFromAttr(this, R.attr.text_secondary)
        btnTabMembers.setTextColor(if (!isInteressenten) activeColor else inactiveColor)
        btnTabInteressenten.setTextColor(if (isInteressenten) activeColor else inactiveColor)
        btnTabMembers.setBackgroundResource(R.drawable.bg_tab_bubble_grey)
        btnTabInteressenten.setBackgroundResource(R.drawable.bg_tab_bubble_grey)

        if (isInteressenten) {
            btnTabInteressenten.paint.isFakeBoldText = true
            btnTabMembers.paint.isFakeBoldText = false
        } else {
            btnTabMembers.paint.isFakeBoldText = true
            btnTabInteressenten.paint.isFakeBoldText = false
        }
        
        loadChats()
    }

    private fun loadChats() {
        pbLoading.visibility = View.VISIBLE
        lifecycleScope.launch {
            val allUsers = db.userDao().getAllUsers().first()
            val allSessions = db.chatDao().getAllChatSessions().first()
            
            val filtered = allSessions.mapNotNull { session ->
                val user = allUsers.find { it.id == session.session.userId }
                val matchesTab = if (isInteressentenTab) {
                    user?.isMember == false
                } else {
                    user?.isMember == true
                }
                
                if (matchesTab) SupportChatUIModel(session, user) else null
            }
            
            adapter.submitList(filtered)
            pbLoading.visibility = View.GONE
        }
    }

    inner class SupportChatAdapter(private val onClick: (SupportChatUIModel) -> Unit) :
        RecyclerView.Adapter<SupportChatAdapter.ViewHolder>() {

        private var list = emptyList<SupportChatUIModel>()

        fun submitList(newList: List<SupportChatUIModel>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_support_chat_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val uiModel = list[position]
            val user = uiModel.user
            
            holder.tvChatPartner.text = user?.view_username ?: "Unbekannter Nutzer"
            holder.tvLastMessage.text = uiModel.sessionWithMessages.messages.lastOrNull()?.text ?: "Keine Nachrichten"
            
            val profilePic = user?.profileImageUri ?: "default"
            val isDefault = profilePic == "default" || profilePic.isEmpty()
            
            if (isDefault) {
                holder.ivAvatar.setImageResource(R.drawable.ic_person)
                holder.ivAvatar.imageTintList = android.content.res.ColorStateList.valueOf(
                    ThemeHelper.getColorFromAttr(holder.itemView.context, R.attr.text_secondary)
                )
                holder.ivAvatar.colorFilter = null
                val density = holder.itemView.context.resources.displayMetrics.density
                val padding = (8 * density).toInt()
                holder.ivAvatar.setPadding(padding, padding, padding, padding)
            } else {
                holder.ivAvatar.imageTintList = null
                holder.ivAvatar.colorFilter = null
                holder.ivAvatar.setPadding(0, 0, 0, 0)
                Glide.with(holder.itemView.context)
                    .load(profilePic)
                    .placeholder(R.drawable.ic_person)
                    .circleCrop()
                    .into(holder.ivAvatar)
            }

            holder.itemView.setOnClickListener { onClick(uiModel) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val ivAvatar = v.findViewById<ImageView>(R.id.ivUserAvatar)
            val tvChatPartner = v.findViewById<TextView>(R.id.tvChatPartner)
            val tvLastMessage = v.findViewById<TextView>(R.id.tvLastMessage)
        }
    }
}
