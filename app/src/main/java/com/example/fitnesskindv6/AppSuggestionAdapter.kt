package com.example.fitnesskindv6

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppSuggestionAdapter(
    private var apps: List<AppSuggestion>,
    private val onConnectClick: (AppSuggestion) -> Unit
) : RecyclerView.Adapter<AppSuggestionAdapter.ViewHolder>() {

    fun updateList(newItems: List<AppSuggestion>) {
        apps = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_app_suggestion, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val app = apps[position]
        holder.tvName.text = app.name
        holder.tvStatus.text = if (app.isInstalled) "Installiert" else "Vorschlag (Play Store)"
        holder.btnConnect.text = if (app.isInstalled) "Jetzt verbinden" else "Installieren"
        
        val pm = holder.itemView.context.packageManager
        
        if (app.isInstalled) {
            try {
                // Das echte App-Icon vom System laden
                val icon = pm.getApplicationIcon(app.packageName)
                holder.ivIcon.setImageDrawable(icon)
            } catch (e: Exception) {
                holder.ivIcon.setImageResource(android.R.drawable.ic_menu_agenda)
            }
        } else {
            // Standard-Icon für nicht installierte Apps
            holder.ivIcon.setImageResource(android.R.drawable.ic_menu_agenda)
        }
        
        holder.btnConnect.setOnClickListener { onConnectClick(app) }
    }

    override fun getItemCount() = apps.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val tvName: TextView = view.findViewById(R.id.tvAppName)
        val tvStatus: TextView = view.findViewById(R.id.tvAppStatus)
        val btnConnect: Button = view.findViewById(R.id.btnConnectApp)
    }
}