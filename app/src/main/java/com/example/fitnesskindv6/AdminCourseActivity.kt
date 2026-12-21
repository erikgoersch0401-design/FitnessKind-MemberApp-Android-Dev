package com.example.fitnesskindv6

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AdminCourseActivity : AppCompatActivity() {

    private lateinit var rvCourses: RecyclerView
    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var adapter: AdminCourseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.applyTheme(this)
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_admin_course)

        val root = findViewById<View>(R.id.adminCourseRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            findViewById<View>(R.id.adminCourseHeader).setPadding(0, systemBars.top, 0, 0)
            view.setPadding(systemBars.left, 0, systemBars.right, 0)
            windowInsets
        }

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        rvCourses = findViewById(R.id.rvCourses)
        rvCourses.layoutManager = LinearLayoutManager(this)

        adapter = AdminCourseAdapter(
            onEdit = { showEditDialog(it) },
            onDelete = { showDeleteConfirmation(it) }
        )
        rvCourses.adapter = adapter

        findViewById<View>(R.id.btnAddCourse).setOnClickListener {
            showEditDialog(null)
        }

        lifecycleScope.launch {
            db.courseDao().getAllCoursesFlow().collectLatest {
                adapter.submitList(it)
            }
        }
    }

    private fun showEditDialog(course: CourseEntity?) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_edit_course, null)
        val etTitle = dialogView.findViewById<EditText>(R.id.etTitle)
        val etInstructor = dialogView.findViewById<EditText>(R.id.etInstructor)
        val etTime = dialogView.findViewById<EditText>(R.id.etTime)
        val etDuration = dialogView.findViewById<EditText>(R.id.etDuration)
        val etDescription = dialogView.findViewById<EditText>(R.id.etDescription)
        val etMaxParticipants = dialogView.findViewById<EditText>(R.id.etMaxParticipants)

        course?.let {
            etTitle.setText(it.title)
            etInstructor.setText(it.instructor)
            etTime.setText(it.time)
            etDuration.setText(it.duration)
            etDescription.setText(it.description)
            etMaxParticipants.setText(it.maxParticipants.toString())
        }

        AlertDialog.Builder(this)
            .setView(dialogView)
            .setPositiveButton("Speichern") { _, _ ->
                val title = etTitle.text.toString()
                val instructor = etInstructor.text.toString()
                val time = etTime.text.toString()
                val duration = etDuration.text.toString()
                val description = etDescription.text.toString()
                val maxParticipants = etMaxParticipants.text.toString().toIntOrNull() ?: 20

                if (title.isNotEmpty()) {
                    lifecycleScope.launch {
                        val newCourse = course?.copy(
                            title = title,
                            instructor = instructor,
                            time = time,
                            duration = duration,
                            description = description,
                            maxParticipants = maxParticipants
                        ) ?: CourseEntity(
                            title = title,
                            instructor = instructor,
                            time = time,
                            duration = duration,
                            description = description,
                            maxParticipants = maxParticipants
                        )
                        db.courseDao().insertCourse(newCourse)
                        Toast.makeText(this@AdminCourseActivity, "Kurs gespeichert", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showDeleteConfirmation(course: CourseEntity) {
        AlertDialog.Builder(this)
            .setTitle("Kurs löschen")
            .setMessage("Möchtest du den Kurs '${course.title}' wirklich löschen?")
            .setPositiveButton("Löschen") { _, _ ->
                lifecycleScope.launch {
                    db.courseDao().deleteCourse(course)
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    inner class AdminCourseAdapter(
        private val onEdit: (CourseEntity) -> Unit,
        private val onDelete: (CourseEntity) -> Unit
    ) : RecyclerView.Adapter<AdminCourseAdapter.ViewHolder>() {

        private var list = emptyList<CourseEntity>()

        fun submitList(newList: List<CourseEntity>) {
            list = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_course_admin, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val course = list[position]
            holder.tvTitle.text = course.title
            holder.tvTime.text = "${course.time} (${course.duration})"
            holder.tvInstructor.text = "Trainer: ${course.instructor}"
            holder.btnEdit.setOnClickListener { onEdit(course) }
            holder.btnDelete.setOnClickListener { onDelete(course) }
        }

        override fun getItemCount() = list.size

        inner class ViewHolder(v: View) : RecyclerView.ViewHolder(v) {
            val tvTitle = v.findViewById<TextView>(R.id.tvCourseTitle)
            val tvTime = v.findViewById<TextView>(R.id.tvCourseTime)
            val tvInstructor = v.findViewById<TextView>(R.id.tvCourseInstructor)
            val btnEdit = v.findViewById<View>(R.id.btnEdit)
            val btnDelete = v.findViewById<View>(R.id.btnDelete)
        }
    }
}