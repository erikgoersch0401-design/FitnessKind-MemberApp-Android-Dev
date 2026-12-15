package com.example.fitnesskindv6

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.PaintCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import java.util.Locale

/**
 * Full categorized and searchable smartphone-style Emoji Picker backed by assets/emoji_catalog.json.
 * Used both for placing sticker emojis onto media (MediaPreviewActivity) and full chat reactions.
 */
object EmojiPickerDialog {

    data class EmojiEntry(val emoji: String, val category: Int, val keywords: String)

    private data class CategoryDef(val id: Int, val label: String)

    private val CATEGORIES = listOf(
        CategoryDef(-1, "Alle"),
        CategoryDef(0, "😀 Smileys"),
        CategoryDef(1, "👋 Menschen"),
        CategoryDef(2, "🌿 Natur"),
        CategoryDef(3, "🍕 Essen"),
        CategoryDef(4, "⚽ Sport"),
        CategoryDef(5, "🚗 Reisen"),
        CategoryDef(6, "💡 Objekte"),
        CategoryDef(7, "❤️ Symbole"),
        CategoryDef(8, "🏁 Flaggen")
    )

    @Volatile
    private var cachedCatalog: List<EmojiEntry>? = null

    private fun loadCatalog(context: Context): List<EmojiEntry> {
        cachedCatalog?.let { return it }
        val list = mutableListOf<EmojiEntry>()
        val paint = Paint()
        try {
            val raw = context.assets.open("emoji_catalog.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val row = arr.getJSONArray(i)
                val em = row.optString(0, "")
                val cat = row.optInt(1, 0)
                val kw = row.optString(2, "")
                if (em.isEmpty()) continue
                // Skip unrendered single-codepoint boxes on older system fonts (keep flags & ZWJ sequences)
                if (cat != 8 && em.codePointCount(0, em.length) == 1 && !PaintCompat.hasGlyph(paint, em)) {
                    continue
                }
                list.add(EmojiEntry(em, cat, kw))
            }
        } catch (_: Exception) {
        }
        cachedCatalog = list
        return list
    }

    fun show(context: Context, title: String = "Emoji auswählen", onPick: (String) -> Unit) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val allItems = loadCatalog(context)
        var selectedCategory = -1
        var searchQuery = ""
        val filtered = allItems.toMutableList()

        val dialog = BottomSheetDialog(context)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(8))
        }
        val tvTitle = TextView(context).apply {
            text = title
            textSize = 16f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnClose = TextView(context).apply {
            text = "✕"
            textSize = 18f
            setTextColor(Color.parseColor("#9CA3AF"))
            setPadding(dp(10), dp(4), dp(6), dp(4))
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(tvTitle)
        header.addView(btnClose)
        root.addView(header)

        val searchInput = EditText(context).apply {
            hint = "Emoji suchen (z. B. Herz, Hund, Flagge)..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1F2937"))
                cornerRadius = 20f * density
                setStroke(dp(1), Color.parseColor("#374151"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        root.addView(searchInput)

        val catScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val catRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        catScroll.addView(catRow)
        root.addView(catScroll)

        val rv = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, 7)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(340)
            )
        }
        val gridAdapter = EmojiGridAdapter(filtered) { picked ->
            dialog.dismiss()
            onPick(picked)
        }
        rv.adapter = gridAdapter
        root.addView(rv)

        val catViews = mutableListOf<Pair<Int, TextView>>()
        fun updateCategoryStyles() {
            for ((catId, tv) in catViews) {
                val active = catId == selectedCategory
                tv.background = GradientDrawable().apply {
                    setColor(if (active) Color.parseColor("#DC2626") else Color.parseColor("#1F2937"))
                    cornerRadius = 16f * density
                }
                tv.setTextColor(if (active) Color.WHITE else Color.parseColor("#D1D5DB"))
            }
        }

        fun applyFilter() {
            val q = searchQuery.trim().lowercase(Locale.GERMANY)
            filtered.clear()
            for (entry in allItems) {
                if (selectedCategory != -1 && entry.category != selectedCategory) continue
                if (q.isNotEmpty() && !entry.keywords.contains(q) && !entry.emoji.contains(q)) continue
                filtered.add(entry)
            }
            gridAdapter.notifyDataSetChanged()
        }

        for (cat in CATEGORIES) {
            val pill = TextView(context).apply {
                text = cat.label
                textSize = 12f
                setPadding(dp(11), dp(6), dp(11), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener {
                    selectedCategory = cat.id
                    updateCategoryStyles()
                    applyFilter()
                }
            }
            catViews.add(cat.id to pill)
            catRow.addView(pill)
        }
        updateCategoryStyles()

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString() ?: ""
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.setContentView(root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true
        dialog.show()
    }

    private class EmojiGridAdapter(
        private val items: List<EmojiEntry>,
        private val onClick: (String) -> Unit
    ) : RecyclerView.Adapter<EmojiGridAdapter.VH>() {

        class VH(val tv: TextView) : RecyclerView.ViewHolder(tv)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val pad = (4 * parent.resources.displayMetrics.density).toInt()
            val tv = TextView(parent.context).apply {
                textSize = 26f
                gravity = Gravity.CENTER
                setPadding(pad, pad, pad, pad)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (46 * parent.resources.displayMetrics.density).toInt()
                )
            }
            return VH(tv)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.tv.text = item.emoji
            holder.tv.setOnClickListener { onClick(item.emoji) }
        }

        override fun getItemCount(): Int = items.size
    }
}
