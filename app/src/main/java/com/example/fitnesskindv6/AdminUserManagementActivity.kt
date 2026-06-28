package com.example.fitnesskindv6

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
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

class AdminUserManagementActivity : AppCompatActivity() {

    private lateinit var rvUsers: RecyclerView
    private lateinit var etSearch: EditText
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminUserAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_user_management)

        val root = findViewById<View>(R.id.adminUserManagementRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            findViewById<View>(R.id.adminUserManagementHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        etSearch = findViewById(R.id.etSearchUser)
        rvUsers = findViewById(R.id.rvUsers)
        rvUsers.layoutManager = LinearLayoutManager(this)
        
        adapter = AdminUserAdapter { user, isVerified ->
            lifecycleScope.launch {
                db.userDao().updateUser(user.copy(isVerified = isVerified))
            }
        }
        rvUsers.adapter = adapter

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
    }

    inner class AdminUserAdapter(private val onVerifyToggle: (User, Boolean) -> Unit) :
        RecyclerView.Adapter<AdminUserAdapter.ViewHolder>() {

        private var fullList = emptyList<User>()
        private var filteredList = emptyList<User>()

        fun submitList(newList: List<User>) {
            fullList = newList
            filteredList = newList
            notifyDataSetChanged()
        }

        fun filter(query: String) {
            filteredList = if (query.isEmpty()) {
                fullList
            } else {
                fullList.filter { it.username.contains(query, true) || it.displayName.contains(query, true) }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_user_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = filteredList[position]
            holder.tvName.text = "${user.displayName} (@${user.username})"
            holder.tvStatus.text = "Role: ${user.userLabel} | Member: ${user.isMember}"
            
            holder.cbVerified.setOnCheckedChangeListener(null)
            holder.cbVerified.isChecked = user.isVerified
            holder.cbVerified.setOnCheckedChangeListener { _, isChecked ->
                onVerifyToggle(user, isChecked)
            }
        }

        override fun getItemCount() = filteredList.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvName = v.findViewById<TextView>(R.id.tvUserName)
            val tvStatus = v.findViewById<TextView>(R.id.tvUserStatus)
            val cbVerified = v.findViewById<CheckBox>(R.id.cbVerified)
        }
    }
}