package com.example.fitnesskindv6

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AdminUserManagementActivity : AppCompatActivity() {

    private lateinit var rvUsers: RecyclerView
    private lateinit var etSearch: EditText
    private lateinit var btnTabMembers: Button
    private lateinit var btnTabInteressenten: Button
    
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminUserAdapter
    private var isInteressentenTab = false

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_user_management)

        val root = findViewById<View>(R.id.adminUserManagementRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<View>(R.id.adminUserManagementHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        etSearch = findViewById(R.id.etSearchUser)
        rvUsers = findViewById(R.id.rvUsers)
        btnTabMembers = findViewById(R.id.btnTabMembers)
        btnTabInteressenten = findViewById(R.id.btnTabInteressenten)

        rvUsers.layoutManager = LinearLayoutManager(this)
        
        adapter = AdminUserAdapter { user ->
            showEditDialog(user)
        }
        rvUsers.adapter = adapter

        btnTabMembers.setOnClickListener { switchTab(false) }
        btnTabInteressenten.setOnClickListener { switchTab(true) }

        lifecycleScope.launch {
            db.userDao().getAllUsers().collectLatest { users ->
                adapter.submitList(users)
            }
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                adapter.filter(s.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        switchTab(false)
    }

    private fun switchTab(isInteressenten: Boolean) {
        isInteressentenTab = isInteressenten
        
        btnTabMembers.isSelected = !isInteressenten
        btnTabInteressenten.isSelected = isInteressenten

        if (isInteressenten) {
            btnTabInteressenten.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btnTabInteressenten.paint.isFakeBoldText = true
            btnTabMembers.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
            btnTabMembers.paint.isFakeBoldText = false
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
        
        adapter.filter(etSearch.text.toString())
    }

    private fun showEditDialog(user: User) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_user_edit, null)
        
        val etLabel = view.findViewById<EditText>(R.id.etUserLabel)
        val cbVerified = view.findViewById<CheckBox>(R.id.cbVerified)
        val cbMember = view.findViewById<CheckBox>(R.id.cbMember)
        val cbAdmin = view.findViewById<CheckBox>(R.id.cbAdmin)
        val btnSave = view.findViewById<Button>(R.id.btnSave)

        etLabel.setText(user.userLabel)
        cbVerified.isChecked = user.isVerified
        cbMember.isChecked = user.isMember
        cbAdmin.isChecked = user.isAdmin

        btnSave.setOnClickListener {
            val updatedUser = user.copy(
                userLabel = etLabel.text.toString(),
                isVerified = cbVerified.isChecked,
                isMember = cbMember.isChecked,
                isAdmin = cbAdmin.isChecked
            )
            lifecycleScope.launch {
                db.userDao().updateUser(updatedUser)
                dialog.dismiss()
            }
        }

        dialog.setContentView(view)
        dialog.show()
    }

    inner class AdminUserAdapter(private val onItemClick: (User) -> Unit) :
        RecyclerView.Adapter<AdminUserAdapter.ViewHolder>() {

        private var fullList = emptyList<User>()
        private var filteredList = emptyList<User>()

        fun submitList(newList: List<User>) {
            fullList = newList
            filter(etSearch.text.toString())
        }

        fun filter(query: String) {
            val typeFiltered = fullList.filter { 
                if (isInteressentenTab) !it.isMember else it.isMember 
            }
            
            filteredList = if (query.isEmpty()) {
                typeFiltered
            } else {
                typeFiltered.filter { it.username.contains(query, true) || it.displayName.contains(query, true) }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_user_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = filteredList[position]
            holder.tvName.text = user.displayName
            holder.tvStatus.text = "@${user.username} • ${user.userLabel.ifEmpty { "Keine Rolle" }}"
            
            holder.ivVerified.visibility = if (user.isVerified) View.VISIBLE else View.GONE
            
            holder.itemView.setOnClickListener { onItemClick(user) }
        }

        override fun getItemCount() = filteredList.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvUserName)
            val tvStatus = v.findViewById<TextView>(R.id.tvUserStatus)
            val ivVerified = v.findViewById<ImageView>(R.id.ivVerified)
        }
    }
}