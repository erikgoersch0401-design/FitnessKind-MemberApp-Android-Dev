package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryAdapter(
    private val sessions: List<ChatSessionData>,
    private val onSessionClick: (ChatSessionData) -> Unit,
    private val onSessionDelete: ((ChatSessionData) -> Unit)? = null
) : RecyclerView.Adapter<HistoryAdapter.ViewHolder>() {

    private val dateFmt = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.GERMANY)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_chat_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val session = sessions[position]
        holder.tvTitle.text = session.title.ifBlank { "Crownbot Chat" }
        val ts = session.messages.lastOrNull()?.timestamp ?: session.createdAt
        val count = session.messages.size
        val meta = "${dateFmt.format(Date(ts))} • $count ${if (count == 1) "Nachricht" else "Nachrichten"}"
        holder.tvMeta.text = meta
        holder.itemView.setOnClickListener { onSessionClick(session) }
        if (onSessionDelete != null) {
            holder.btnDelete.visibility = View.VISIBLE
            holder.btnDelete.setOnClickListener { onSessionDelete.invoke(session) }
        } else {
            holder.btnDelete.visibility = View.GONE
        }
    }

    override fun getItemCount() = sessions.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvHistoryTitle)
        val tvMeta: TextView = view.findViewById(R.id.tvHistoryMeta)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteHistoryItem)
    }
}
