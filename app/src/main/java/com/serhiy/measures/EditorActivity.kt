package com.serhiy.measures

import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.*
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import com.google.android.material.R as MR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

class EditorActivity : AppCompatActivity() {
    private lateinit var photo: Photo
    private lateinit var mv: MeasureView
    private class Act(val root: LinearLayout, val iv: ImageView, val tv: TextView)
    private lateinit var aLine: Act
    private lateinit var aEdit: Act
    private lateinit var aColor: Act
    private lateinit var aDelete: Act
    private lateinit var aExport: Act

    private val colors = intArrayOf(
        0xFFAA00AA.toInt(), 0xFFE53935.toInt(), 0xFF1E88E5.toInt(), 0xFF43A047.toInt(),
        0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt()
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Store.init(this)
        photo = Store.photos.firstOrNull { it.id == intent.getStringExtra("id") } ?: run { finish(); return }
        val bitmap = BitmapFactory.decodeFile(Store.file(photo).path)
        if (bitmap == null) {
            Toast.makeText(this, "Photo file is missing", Toast.LENGTH_SHORT).show()
            finish(); return
        }

        val toolbar = MaterialToolbar(this).apply {
            title = photo.title
            setBackgroundColor(themeColor(MR.attr.colorSurface))
        }
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        mv = MeasureView(this)
        mv.setBackgroundColor(Color.BLACK)
        mv.setPhoto(bitmap, photo.lines)
        mv.onSelection = { refreshUi() }
        mv.onCreated = { editLine(it) }

        aLine = action(R.drawable.ic_line, "Line") { mv.drawMode = !mv.drawMode; if (mv.drawMode) mv.select(null); refreshUi() }
        aEdit = action(R.drawable.ic_edit, "Edit") { mv.selected?.let { editLine(it) } }
        aColor = action(R.drawable.ic_palette, "Color") { mv.selected?.let { pickColor(it) } }
        aDelete = action(R.drawable.ic_delete, "Delete") { mv.deleteSelected() }
        aExport = action(R.drawable.ic_share, "Export") { export() }

        val barColor = themeColor(MR.attr.colorSurfaceContainer)
        val bar = LinearLayout(this).apply {
            setBackgroundColor(barColor)
            setPadding(dp(8), dp(10), dp(8), dp(12))
            listOf(aLine, aEdit, aColor, aDelete, aExport).forEach { addView(it.root, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)) }
        }
        val header = LinearLayout(this).apply {
            setBackgroundColor(themeColor(MR.attr.colorSurface))
            addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(themeColor(MR.attr.colorSurface))
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(mv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        // edge-to-edge: keep the toolbar below the status bar and the action bar above the navigation bar
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val b = systemBarInsets(insets)
            header.setPadding(b.left, b.top, b.right, 0)
            bar.setPadding(b.left + dp(8), dp(10), b.right + dp(8), b.bottom + dp(12))
            insets
        }
        setContentView(root)
        refreshUi()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Done").setIcon(R.drawable.ic_check).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    // ---------- bottom action bar ----------
    private fun action(icon: Int, label: String, click: () -> Unit): Act {
        val iv = ImageView(this).apply { setImageResource(icon); scaleType = ImageView.ScaleType.CENTER }
        val tv = TextView(this).apply { text = label; textSize = 11f; gravity = Gravity.CENTER; setPadding(0, dp(4), 0, 0) }
        val tv2 = TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv2, true)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundResource(tv2.resourceId)
            addView(iv, LinearLayout.LayoutParams(dp(56), dp(32)))
            addView(tv, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            setOnClickListener { click() }
        }
        return Act(root, iv, tv)
    }

    private fun style(a: Act, enabled: Boolean, active: Boolean = false) {
        a.root.isEnabled = enabled
        a.root.alpha = if (enabled) 1f else 0.38f
        a.iv.background = if (active) roundBg(themeColor(MR.attr.colorSecondaryContainer), dp(16).toFloat()) else null
        a.iv.imageTintList = ColorStateList.valueOf(themeColor(if (active) MR.attr.colorOnSecondaryContainer else MR.attr.colorOnSurfaceVariant))
        a.tv.setTextColor(themeColor(if (active) MR.attr.colorOnSurface else MR.attr.colorOnSurfaceVariant))
    }

    private fun refreshUi() {
        val has = mv.selected != null
        style(aLine, true, mv.drawMode)
        style(aEdit, has); style(aColor, has); style(aDelete, has); style(aExport, true)
        supportActionBar?.title = photo.title
        supportActionBar?.subtitle = when {
            mv.drawMode -> "Drag on the photo to draw a line"
            has -> "Drag to move • end dots resize • top dot rotates"
            else -> "Tap a line to select it"
        }
    }

    // ---------- dialogs ----------
    private fun palette(cur: Int, pick: (Int) -> Unit): LinearLayout {
        var sel = cur
        val views = colors.map {
            View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) } }
        }
        fun paint() = views.forEachIndexed { i, v ->
            val c = colors[i]
            val on = c == sel
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                setStroke(dp(if (on) 3 else 1), themeColor(if (on) androidx.appcompat.R.attr.colorPrimary else MR.attr.colorOutline))
            }
        }
        views.forEachIndexed { i, v -> v.setOnClickListener { sel = colors[i]; pick(sel); paint() } }
        paint()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        views.chunked(4).forEach { r -> box.addView(LinearLayout(this).apply { r.forEach { addView(it) } }) }
        return box
    }

    @Suppress("DEPRECATION")  // Slider.isTickVisible: still the simplest way to hide the tick dots
    /** Style screen: text size, line thickness and the (single) color selector. */
    private fun pickColor(l: MLine) {
        val sizeSlider = Slider(this).apply {
            valueFrom = 0.5f; valueTo = 6f; stepSize = 0.1f
            value = (l.textScale.coerceIn(0.5f, 6f) * 10).roundToInt() / 10f
            isTickVisible = false
        }
        val thick = Slider(this).apply {
            valueFrom = 0.5f; valueTo = 6f; stepSize = 0.1f
            value = (l.thickness.coerceIn(0.5f, 6f) * 10).roundToInt() / 10f
            isTickVisible = false
        }
        var col = l.color
        fun label(t: String, top: Int = 16) = TextView(this).apply {
            text = t; textSize = 12f; setPadding(0, dp(top), 0, 0)
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(0), dp(24), dp(8))
            addView(label("Text size", 0))
            addView(sizeSlider, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(label("Line thickness"))
            addView(thick, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(label("Color"))
            addView(palette(col) { col = it })
        }
        MaterialAlertDialogBuilder(this).setTitle("Line style").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK") { _, _ ->
                l.textScale = sizeSlider.value
                l.thickness = thick.value
                l.color = col; mv.currentColor = col
                mv.invalidate()
            }
            .setNegativeButton("Cancel", null).show()
    }

    /** Edit screen: only length and unit. */
    private fun editLine(l: MLine) {
        val units = arrayOf("mm", "cm", "m")
        val (til, et) = outlinedField("Length", l.value, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val tg = MaterialButtonToggleGroup(this).apply { isSingleSelection = true; isSelectionRequired = true }
        val ids = units.map { u ->
            val vid = View.generateViewId()
            tg.addView(MaterialButton(this, null, MR.attr.materialButtonOutlinedStyle).apply {
                id = vid; text = u; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            })
            vid
        }
        tg.check(ids[units.indexOf(l.unit).coerceAtLeast(0)])
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(8))
            addView(til, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(tg, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        }
        val d = MaterialAlertDialogBuilder(this).setTitle("Measurement").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("OK") { _, _ ->
                l.value = et.text.toString().trim().replace(',', '.')
                l.unit = units[ids.indexOf(tg.checkedButtonId).coerceAtLeast(0)]
                mv.invalidate()
            }
            .setNegativeButton("Cancel", null).create()
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
        et.requestFocus()
    }

    private fun export() {
        MaterialAlertDialogBuilder(this).setTitle("Export")
            .setItems(arrayOf("Save to gallery", "Share image", "Share PDF")) { _, i ->
                Exporter.exportAsync(this, photo, i)   // 0 = gallery, 1 = image, 2 = PDF
            }.show()
    }

    override fun onPause() {
        super.onPause()
        photo.rev = System.currentTimeMillis()
        Store.save()
    }
}
