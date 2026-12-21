package com.example.fitnesskindv6

import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class AdminNewsActivity : AppCompatActivity() {

    private lateinit var rvNews: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminNewsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_news)

        val root = findViewById<View>(R.id.adminNewsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminNewsHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<View>(R.id.btnAddNews).setOnClickListener { showEditDialog(null) }

        rvNews = findViewById(R.id.rvNews)
        rvNews.layoutManager = LinearLayoutManager(this)
        adapter = AdminNewsAdapter(
            onEdit = { showEditDialog(it) },
            onDelete = { showDeleteConfirmation(it) }
        )
        rvNews.adapter = adapter

        lifecycleScope.launch {
            db.newsDao().getAllNewsFlow().collectLatest {
                adapter.submitList(it)
            }
        }
    }

    private fun showDeleteConfirmation(news: NewsEntity) {
        AlertDialog.Builder(this)
            .setTitle("News löschen")
            .setMessage("Möchtest du diese News wirklich löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                lifecycleScope.launch {
                    db.newsDao().deleteNews(news)
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showEditDialog(news: NewsEntity?) {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_news_edit, null)
        
        val etTitle = view.findViewById<EditText>(R.id.etNewsTitle)
        val etContent = view.findViewById<EditText>(R.id.etNewsContent)
        val etImage = view.findViewById<EditText>(R.id.etNewsImage)
        val btnStart = view.findViewById<Button>(R.id.btnStartDate)
        val btnEnd = view.findViewById<Button>(R.id.btnEndDate)
        val btnSave = view.findViewById<Button>(R.id.btnSaveNews)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseNewsSheet)

        btnClose.setOnClickListener { dialog.dismiss() }

        var startTime = news?.startTime ?: System.currentTimeMillis()
        var endTime = news?.endTime ?: (System.currentTimeMillis() + 604800000L) // +1 week

        val sdf = SimpleDateFormat("dd.MM.yyyy", Locale.GERMAN)
        btnStart.text = "Start: ${sdf.format(Date(startTime))}"
        btnEnd.text = "Ende: ${sdf.format(Date(endTime))}"

        news?.let {
            etTitle.setText(it.title)
            etContent.setText(it.content)
            etImage.setText(it.imageUrl)
        }

        btnStart.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = startTime }
            DatePickerDialog(this, { _, y, m, d ->
                cal.set(y, m, d)
                startTime = cal.timeInMillis
                btnStart.text = "Start: ${sdf.format(cal.time)}"
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        btnEnd.setOnClickListener {
            val cal = Calendar.getInstance().apply { timeInMillis = endTime }
            DatePickerDialog(this, { _, y, m, d ->
                cal.set(y, m, d)
                endTime = cal.timeInMillis
                btnEnd.text = "Ende: ${sdf.format(cal.time)}"
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }

        btnSave.setOnClickListener {
            val title = etTitle.text.toString()
            val content = etContent.text.toString()
            if (title.isBlank()) return@setOnClickListener

            val newNews = (news ?: NewsEntity(title = "", content = "")).copy(
                title = title,
                content = content,
                imageUrl = etImage.text.toString(),
                startTime = startTime,
                endTime = endTime
            )

            lifecycleScope.launch {
                if (newNews.id == 0) db.newsDao().insertNews(newNews)
                else db.newsDao().updateNews(newNews)
                dialog.dismiss()
            }
        }

        dialog.setContentView(view)
        dialog.show()
    }

    inner class AdminNewsAdapter(
        private val onEdit: (NewsEntity) -> Unit,
        private val onDelete: (NewsEntity) -> Unit
    ) : RecyclerView.Adapter<AdminNewsAdapter.ViewHolder>() {

        private var list = emptyList<NewsEntity>()

        fun submitList(newList: List<NewsEntity>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_news_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val news = list[position]
            holder.tvTitle.text = news.title
            NewsBannerManager.setBanner(news.title, news.imageUrl, holder.ivBanner)
            
            holder.btnEdit.setOnClickListener { onEdit(news) }
            holder.btnDelete.setOnClickListener { onDelete(news) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val ivBanner = v.findViewById<ImageView>(R.id.ivNewsBanner)
            val tvTitle = v.findViewById<TextView>(R.id.tvNewsTitle)
            val btnEdit = v.findViewById<ImageButton>(R.id.btnEdit)
            val btnDelete = v.findViewById<ImageButton>(R.id.btnDelete)
        }
    }
}