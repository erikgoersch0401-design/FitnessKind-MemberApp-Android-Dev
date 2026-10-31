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
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        dialog.setContentView(view)

        // Sections
        val containerAdmin = view.findViewById<LinearLayout>(R.id.containerAdmin)
        val containerPersonal = view.findViewById<LinearLayout>(R.id.containerPersonal)
        val containerStudios = view.findViewById<LinearLayout>(R.id.containerStudios)
        val containerPayment = view.findViewById<LinearLayout>(R.id.containerPayment)

        val ivExpandAdmin = view.findViewById<ImageView>(R.id.ivExpandAdmin)
        val ivExpandPersonal = view.findViewById<ImageView>(R.id.ivExpandPersonal)
        val ivExpandStudios = view.findViewById<ImageView>(R.id.ivExpandStudios)
        val ivExpandPayment = view.findViewById<ImageView>(R.id.ivExpandPayment)

        fun toggleSection(container: View, icon: ImageView) {
            val isVisible = container.visibility == View.VISIBLE
            container.visibility = if (isVisible) View.GONE else View.VISIBLE
            icon.rotation = if (isVisible) 0f else 180f
        }

        view.findViewById<View>(R.id.headerAdmin).setOnClickListener { toggleSection(containerAdmin, ivExpandAdmin) }
        view.findViewById<View>(R.id.headerPersonal).setOnClickListener { toggleSection(containerPersonal, ivExpandPersonal) }
        view.findViewById<View>(R.id.headerStudios).setOnClickListener { toggleSection(containerStudios, ivExpandStudios) }
        view.findViewById<View>(R.id.headerPayment).setOnClickListener { toggleSection(containerPayment, ivExpandPayment) }

        // Role/Status Data
        val etLabel = view.findViewById<EditText>(R.id.etUserLabel)
        val cbVerified = view.findViewById<CheckBox>(R.id.cbVerified)
        val cbMember = view.findViewById<CheckBox>(R.id.cbMember)
        val cbAdmin = view.findViewById<CheckBox>(R.id.cbAdmin)
        val cgRoles = view.findViewById<ChipGroup>(R.id.cgRoles)
        val btnSave = view.findViewById<Button>(R.id.btnSave)
        val btnClose = view.findViewById<Button>(R.id.btnClose)

        btnClose.setOnClickListener { dialog.dismiss() }

        etLabel.setText(user.userLabel)
        cbVerified.isChecked = user.isVerified
        cbMember.isChecked = user.isMember
        cbAdmin.isChecked = user.isAdmin

        val allRoles = listOf("Studioleitung", "Admin", "Trainer", "Trainerin", "Coach", "Kundendienst", "Mitglied")
        val currentRoles = user.rolesList.split(",").map { it.trim() }.filter { it.isNotEmpty() }

        allRoles.forEach { role ->
            val chip = Chip(this).apply {
                text = role
                isCheckable = true
                isChecked = currentRoles.contains(role)
                setTextColor(ContextCompat.getColor(context, android.R.color.white))
                setChipBackgroundColorResource(if (isChecked) R.color.selected_red else android.R.color.darker_gray)
                setOnCheckedChangeListener { _, isChecked ->
                    setChipBackgroundColorResource(if (isChecked) R.color.selected_red else android.R.color.darker_gray)
                    
                    // Validation logic: Trainer only if Male, Trainerin only if Female
                    // Note: We need the gender for this. For now we just show a toast if it doesn't match
                    if (isChecked) {
                        if (role == "Trainer" && user.gender == "Weiblich") {
                            Toast.makeText(context, "Trainer nur für männliche Nutzer", Toast.LENGTH_SHORT).show()
                            this.isChecked = false
                        } else if (role == "Trainerin" && user.gender == "Männlich") {
                            Toast.makeText(context, "Trainerin nur für weibliche Nutzer", Toast.LENGTH_SHORT).show()
                            this.isChecked = false
                        }
                    }
                }
            }
            cgRoles.addView(chip)
        }

        // Fetch Cloud Data (UserProfile)
        FirebaseFirestore.getInstance().collection("users").document(user.uid)
            .get().addOnSuccessListener { doc ->
                val profile = doc.toObject(UserProfile::class.java) ?: return@addOnSuccessListener
                
                // Personal Data
                setupDataRow(view.findViewById(R.id.rowGender), "Geschlecht", profile.gender)
                setupDataRow(view.findViewById(R.id.rowFirstName), "Vorname", profile.firstName)
                setupDataRow(view.findViewById(R.id.rowLastName), "Nachname", profile.lastName)
                setupDataRow(view.findViewById(R.id.rowBirthDate), "Geburtsdatum", profile.birthDate)
                setupDataRow(view.findViewById(R.id.rowZip), "PLZ", profile.zipCode)
                setupDataRow(view.findViewById(R.id.rowCity), "Stadt", profile.city)
                setupDataRow(view.findViewById(R.id.rowStreet), "Str. + Nr.", "${profile.street} ${profile.houseNumber}")
                setupDataRow(view.findViewById(R.id.rowMobile), "Mobil", profile.phoneMobile)
                setupDataRow(view.findViewById(R.id.rowLandline), "Festnetz", profile.phoneLandline)
                setupDataRow(view.findViewById(R.id.rowEmail), "E-Mail", profile.email)

                // Studios
                setupDataRow(view.findViewById(R.id.rowFavoriteStudio), "Favorit", profile.favoriteStudio)
                val otherStudios = profile.studios.filter { it != profile.favoriteStudio }
                view.findViewById<TextView>(R.id.tvOtherStudios).text = if (otherStudios.isNotEmpty()) {
                    "Weitere: " + otherStudios.joinToString(", ")
                } else "Keine weiteren Studios"

                // Payment
                setupDataRow(view.findViewById(R.id.rowAccountHolder), "Inhaber", profile.accountHolder)
                setupDataRow(view.findViewById(R.id.rowIban), "IBAN", profile.iban)

                // Visibility logic: Hide Member-specific categories if not a member
                if (!profile.isMember && !user.isMember) {
                    view.findViewById<View>(R.id.headerPersonal).visibility = View.GONE
                    view.findViewById<View>(R.id.headerStudios).visibility = View.GONE
                    view.findViewById<View>(R.id.headerPayment).visibility = View.GONE
                }
            }

        btnSave.setOnClickListener {
            val selectedRoles = mutableListOf<String>()
            for (i in 0 until cgRoles.childCount) {
                val chip = cgRoles.getChildAt(i) as Chip
                if (chip.isChecked) selectedRoles.add(chip.text.toString())
            }

            val newIsAdmin = cbAdmin.isChecked || etLabel.text.toString() == "Admin"
            
            val updatedUser = user.copy(
                userLabel = etLabel.text.toString(),
                isVerified = cbVerified.isChecked,
                isMember = cbMember.isChecked,
                isAdmin = newIsAdmin,
                rolesList = selectedRoles.joinToString(",")
            )
            
            // Sync to Firestore if the user exists there
            FirebaseFirestore.getInstance().collection("users").document(user.uid)
                .update(mapOf(
                    "userLabel" to updatedUser.userLabel,
                    "isVerified" to updatedUser.isVerified,
                    "isMember" to updatedUser.isMember,
                    "isAdmin" to newIsAdmin,
                    "rolesList" to selectedRoles
                ))

            lifecycleScope.launch {
                db.userDao().updateUser(updatedUser)
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    private fun setupDataRow(row: View, label: String, value: String) {
        row.findViewById<TextView>(R.id.tvLabel).text = label
        row.findViewById<TextView>(R.id.tvValue).text = value.ifEmpty { "-" }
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
                typeFiltered.filter { it.save_username.contains(query, true) || it.view_username.contains(query, true) }
            }
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_user_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val user = filteredList[position]
            holder.tvName.text = user.view_username
            holder.tvStatus.text = "@${user.save_username} • ${user.userLabel.ifEmpty { "Keine Rolle" }}"
            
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