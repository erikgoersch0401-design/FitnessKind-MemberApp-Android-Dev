package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class SearchResultBottomSheet(
    private val query: String, 
    private val results: List<UserProfile>
) : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.bottom_sheet_search_results, container, false)

        val tvTitle = view.findViewById<TextView>(R.id.tvSearchTitle)
        val rvResults = view.findViewById<RecyclerView>(R.id.rvSearchResults)
        val tvNoResults = view.findViewById<TextView>(R.id.tvNoResults)
        val btnClose = view.findViewById<ImageButton>(R.id.btn_close_results)

        tvTitle.text = "Ergebnisse für '$query'"

        if (results.isEmpty()) {
            tvNoResults.visibility = View.VISIBLE
            rvResults.visibility = View.GONE
        } else {
            tvNoResults.visibility = View.GONE
            rvResults.visibility = View.VISIBLE
            rvResults.adapter = SearchAdapter(results) { userProfile ->
                // Wenn ein Nutzer angeklickt wird, öffne das Fullscreen Profil
                val intent = android.content.Intent(requireContext(), OtherUserProfileActivity::class.java).apply {
                    putExtra("user_profile_json", com.google.gson.Gson().toJson(userProfile))
                }
                startActivity(intent)
            }
        }

        btnClose.setOnClickListener { dismiss() }

        return view
    }

    class SearchAdapter(
        private val users: List<UserProfile>,
        private val onUserClick: (UserProfile) -> Unit
    ) : RecyclerView.Adapter<SearchAdapter.ViewHolder>() {
        
        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val ivAvatar: ImageView = view.findViewById(R.id.ivUserAvatar)
            val tvUsername: TextView = view.findViewById(R.id.tvUsername)
            val tvProfileName: TextView = view.findViewById(R.id.tvProfileName)
            val ivVerified: ImageView = view.findViewById(R.id.ivVerified)
            val tvUserLabel: TextView = view.findViewById(R.id.tvUserLabel)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context).inflate(R.layout.item_user_search, parent, false)
            return ViewHolder(view)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = users[position]
            holder.tvUsername.text = "@${user.username}"
            
            UserUIHelper.applyFitnessKindIdentity(user, holder.tvProfileName, holder.ivVerified, holder.tvUserLabel)
            
            Glide.with(holder.itemView.context)
                .load(if (user.profilePicUrl == "default") R.drawable.ic_person else user.profilePicUrl)
                .placeholder(R.drawable.ic_person)
                .circleCrop()
                .into(holder.ivAvatar)

            holder.itemView.setOnClickListener { onUserClick(user) }
        }

        override fun getItemCount() = users.size
    }
}
