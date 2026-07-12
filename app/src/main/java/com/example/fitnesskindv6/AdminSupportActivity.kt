package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_support)

        val root = findViewById<View>(R.id.adminSupportRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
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
        adapter = SupportChatAdapter { session ->
            lifecycleScope.launch {
                val user = db.userDao().getAllUsers().first().find { it.id == session.session.userId }
                user?.let {
                    val profile = UserProfile(username = it.username, profileName = it.displayName)
                    DirectChatBottomSheet(profile).show(supportFragmentManager, "DirectChat")
                }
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

        if (isInteressenten) {
            btnTabInteressenten.setBackgroundResource(R.drawable.bg_tab_bubble)
            btnTabMembers.setBackgroundResource(R.drawable.bg_tab_bubble_grey)
        } else {
            btnTabMembers.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabMembers.paint.isFakeBoldText = true
            btnTabInteressenten.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabInteressenten.paint.isFakeBoldText = false
            btnTabMembers.setBackgroundResource(R.drawable.bg_tab_bubble)
            btnTabInteressenten.setBackgroundResource(R.drawable.bg_tab_bubble_grey)
        }
        
        loadChats()
    }

    private fun loadChats() {
        pbLoading.visibility = View.VISIBLE
        lifecycleScope.launch {
            // Fetch all sessions and then filter by user type
            val allSessions = db.chatDao().getAllChatSessions().first()
            val filtered = allSessions.filter { session ->
                val user = db.userDao().getAllUsers().first().find { it.id == session.session.userId }
                if (isInteressentenTab) {
                    user?.isMember == false
                } else {
                    user?.isMember == true
                }
            }
            adapter.submitList(filtered)
            pbLoading.visibility = View.GONE
        }
    }

    inner class SupportChatAdapter(private val onClick: (ChatSessionWithMessages) -> Unit) :
        RecyclerView.Adapter<SupportChatAdapter.ViewHolder>() {

        private var list = emptyList<ChatSessionWithMessages>()

        fun submitList(newList: List<ChatSessionWithMessages>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_support_chat_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val session = list[position]
            
            lifecycleScope.launch {
                val user = db.userDao().getAllUsers().first().find { it.id == session.session.userId }
                holder.tvChatPartner.text = user?.displayName ?: "Unbekannter Nutzer"
            }

            holder.tvLastMessage.text = session.messages.lastOrNull()?.text ?: "Keine Nachrichten"
            holder.itemView.setOnClickListener { onClick(session) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvChatPartner = v.findViewById<TextView>(R.id.tvChatPartner)
            val tvLastMessage = v.findViewById<TextView>(R.id.tvLastMessage)
        }
    }
}