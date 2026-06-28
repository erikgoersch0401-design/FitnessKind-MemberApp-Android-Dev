package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AdminSupportActivity : AppCompatActivity() {

    private lateinit var rvChats: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: SupportChatAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_support)

        val root = findViewById<View>(R.id.adminSupportRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<View>(R.id.adminSupportHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvChats = findViewById(R.id.rvSupportChats)
        rvChats.layoutManager = LinearLayoutManager(this)
        adapter = SupportChatAdapter { session ->
            // Navigate to DirectChatActivity for this user/session
            val intent = Intent(this, DirectChatActivity::class.java).apply {
                putExtra("USER_ID", session.session.userId)
            }
            startActivity(intent)
        }
        rvChats.adapter = adapter

        lifecycleScope.launch {
            db.chatDao().getAllChatSessions().collectLatest { sessions ->
                adapter.submitList(sessions)
            }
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
            // We need the user name for display. 
            // Usually, ChatSessionEntity would have partnerName or we fetch from UserDao.
            // For now, using session.session.id as placeholder or looking at last message.
            holder.tvChatPartner.text = "Chat #${session.session.id} (User ID: ${session.session.userId})"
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