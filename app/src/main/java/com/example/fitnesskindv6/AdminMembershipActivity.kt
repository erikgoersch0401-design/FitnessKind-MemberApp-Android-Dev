package com.example.fitnesskindv6

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AdminMembershipActivity : AppCompatActivity() {

    private lateinit var rvMemberships: RecyclerView
    private lateinit var btnTabActive: android.widget.Button
    private lateinit var btnTabInactive: android.widget.Button
    private var showActive = true

    private val db by lazy { AppDatabase.getDatabase(this) }
    private val membershipList = mutableListOf<MembershipEntity?>()
    private lateinit var adapter: AdminMembershipAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_membership)

        val root = findViewById<View>(R.id.adminMembershipRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminMembershipHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        rvMemberships = findViewById(R.id.rvMemberships)
        btnTabActive = findViewById(R.id.btnTabActive)
        btnTabInactive = findViewById(R.id.btnTabInactive)
        rvMemberships.layoutManager = LinearLayoutManager(this)

        btnTabActive.setOnClickListener {
            showActive = true
            updateTabs()
            observeMemberships()
        }
        btnTabInactive.setOnClickListener {
            showActive = false
            updateTabs()
            observeMemberships()
        }

        adapter = AdminMembershipAdapter(membershipList) { membership ->
            val intent = Intent(this, EditMembershipActivity::class.java)
            if (membership != null) {
                intent.putExtra("ID", membership.id)
            }
            startActivity(intent)
        }
        rvMemberships.adapter = adapter

        setupDragAndDrop()
        observeMemberships()
    }

    private fun updateTabs() {
        btnTabActive.isSelected = showActive
        btnTabInactive.isSelected = !showActive

        btnTabActive.setTextColor(android.graphics.Color.WHITE)
        btnTabInactive.setTextColor(android.graphics.Color.WHITE)

        if (showActive) {
            btnTabActive.paint.isFakeBoldText = true
            btnTabInactive.paint.isFakeBoldText = false
        } else {
            btnTabInactive.paint.isFakeBoldText = true
            btnTabActive.paint.isFakeBoldText = false
        }
    }

    private fun observeMemberships() {
        lifecycleScope.launch {
            db.membershipDao().getAllMemberships().collectLatest { list ->
                membershipList.clear()
                val filtered = list.filter { it.isActive == showActive }
                membershipList.addAll(filtered)
                if (showActive) {
                    membershipList.add(null) // Empty rectangle for "Plus" only in active tab
                }
                adapter.notifyDataSetChanged()
            }
        }
    }

    private fun setupDragAndDrop() {
        val itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val fromPos = viewHolder.adapterPosition
                val toPos = target.adapterPosition

                if (membershipList[fromPos] == null || membershipList[toPos] == null) return false

                val movedItem = membershipList.removeAt(fromPos)
                membershipList.add(toPos, movedItem)
                adapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                saveOrder()
            }
        })
        itemTouchHelper.attachToRecyclerView(rvMemberships)
    }

    private fun saveOrder() {
        lifecycleScope.launch {
            membershipList.filterNotNull().forEachIndexed { index, membership ->
                db.membershipDao().updateMembership(membership.copy(orderIndex = index))
            }
        }
    }
}

class AdminMembershipAdapter(
    private val list: List<MembershipEntity?>,
    private val onClick: (MembershipEntity?) -> Unit
) : RecyclerView.Adapter<AdminMembershipAdapter.VH>() {

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvName)
        val tvDuration: TextView = view.findViewById(R.id.tvDuration)
        val tvPromotionTag: TextView = view.findViewById(R.id.tvPromotionTag)
        val ivPlus: ImageView = view.findViewById(R.id.ivPlus)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_membership_admin, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = list[position]
        if (item == null) {
            holder.tvName.text = ""
            holder.tvDuration.text = ""
            holder.tvPromotionTag.visibility = View.GONE
            holder.ivPlus.visibility = View.VISIBLE
        } else {
            holder.tvName.text = item.name
            holder.tvDuration.text = item.minDuration.toString() + " Monate"
            holder.ivPlus.visibility = View.GONE
            
            if (!item.promotionName.isNullOrEmpty()) {
                holder.tvPromotionTag.text = item.promotionName
                holder.tvPromotionTag.visibility = View.VISIBLE
            } else {
                holder.tvPromotionTag.visibility = View.GONE
            }
        }
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount() = list.size
}
