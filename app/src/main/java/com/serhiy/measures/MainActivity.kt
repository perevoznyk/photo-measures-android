package eu.belgium.perevoznyk.measures

import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.R as MR
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import java.io.File
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private var groupId = "default"
    private var shown = listOf<Photo>()
    private lateinit var groupAdapter: GroupAdapter
    private lateinit var photoAdapter: PhotoAdapter
    private lateinit var empty: TextView
    private lateinit var drawer: DrawerLayout
    private val camFile by lazy { File(cacheDir, "camera.jpg") }

    // thumbnails are cached by size (KB), not by count
    private val thumbs = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16 / 1024).toInt().coerceAtLeast(4096)
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { it?.let(::addPhoto) }
    private val shoot = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) addPhoto(Uri.fromFile(camFile))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Edge-to-edge is mandatory for apps targeting API 35+; status-bar icons follow the blue header.
        val primary = themeColor(androidx.appcompat.R.attr.colorPrimary)
        val onPrimary = themeColor(MR.attr.colorOnPrimary, Color.WHITE)
        val lightHeader = ColorUtils.calculateLuminance(primary) > 0.5
        enableEdgeToEdge(
            statusBarStyle = if (lightHeader) SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            else SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        Store.init(this)
        Store.io.execute { Exporter.cleanCache(this) }

        groupId = savedInstanceState?.getString("group")?.takeIf { id -> Store.groups.any { it.id == id } }
            ?: Store.groups.first().id
        groupAdapter = GroupAdapter()
        photoAdapter = PhotoAdapter()

        val toolbar = MaterialToolbar(this).apply {
            setBackgroundColor(Color.TRANSPARENT)
            setTitleTextColor(onPrimary)
            setSubtitleTextColor(ColorUtils.setAlphaComponent(onPrimary, 200))
        }
        setSupportActionBar(toolbar)
        val header = LinearLayout(this).apply {
            addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        // --- groups panel: slides in from the left (like Gmail) ---
        val groupList = RecyclerView(this).apply { layoutManager = LinearLayoutManager(context); adapter = groupAdapter }
        val title = TextView(this).apply {
            text = "Groups"; textSize = 22f
            setTextColor(themeColor(MR.attr.colorOnSurface))
            setPadding(dp(24), dp(24), dp(24), dp(12))
        }
        val onSec = themeColor(MR.attr.colorOnSecondaryContainer)
        val addGroup = MaterialButton(this).apply {
            text = "New group"
            setIconResource(R.drawable.ic_add)
            backgroundTintList = ColorStateList.valueOf(themeColor(MR.attr.colorSecondaryContainer))
            setTextColor(onSec)
            iconTint = ColorStateList.valueOf(onSec)
            cornerRadius = dp(16)
            setOnClickListener { drawer.closeDrawer(GravityCompat.START); newGroup() }
        }
        val r = dp(20).toFloat()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(themeColor(MR.attr.colorSurfaceContainer))
                cornerRadii = floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            }
            isClickable = true   // don't let touches fall through to the content behind
            elevation = dp(16).toFloat()
            addView(title)
            addView(groupList, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(addGroup, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)).apply { setMargins(dp(16), dp(8), dp(16), dp(16)) })
        }

        // --- photo grid: as many columns as the width allows ---
        val cols = (resources.configuration.screenWidthDp / 170).coerceIn(2, 6)
        val photoList = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(context, cols); adapter = photoAdapter
            clipToPadding = false; setPadding(dp(6), dp(8), dp(6), dp(96))
        }
        empty = TextView(this).apply {
            text = "No photos yet\nTap New photo to start measuring"
            gravity = Gravity.CENTER; textSize = 15f
            setTextColor(themeColor(MR.attr.colorOnSurfaceVariant))
        }
        val fab = ExtendedFloatingActionButton(this).apply {
            text = "New photo"
            setIconResource(R.drawable.ic_add)
            setOnClickListener { newPhoto() }
        }
        val fabParams = FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(0, 0, dp(16), dp(16)) }
        // content "sheet" with rounded top corners on the blue header background
        val sheet = FrameLayout(this).apply {
            setBackgroundColor(themeColor(MR.attr.colorSurface))
            roundTop(dp(24).toFloat())
            addView(photoList, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(empty, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            addView(fab, fabParams)
        }
        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(primary)
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(sheet, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }

        val panelWidth = minOf(dp(300), (resources.displayMetrics.widthPixels * 0.85f).toInt())
        drawer = DrawerLayout(this).apply {
            addView(main, DrawerLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(panel, DrawerLayout.LayoutParams(panelWidth, MATCH_PARENT, Gravity.START))
        }
        // keep everything clear of the system bars / cutouts
        ViewCompat.setOnApplyWindowInsetsListener(drawer) { _, insets ->
            val b = systemBarInsets(insets)
            header.setPadding(b.left, b.top, b.right, dp(10))
            photoList.setPadding(dp(6) + b.left, dp(8), dp(6) + b.right, dp(96) + b.bottom)
            fabParams.setMargins(0, 0, dp(16) + b.right, dp(16) + b.bottom)
            fab.layoutParams = fabParams
            panel.setPadding(b.left, b.top, 0, b.bottom)
            insets
        }
        setContentView(drawer)

        // hamburger icon opens the panel
        toolbar.navigationIcon = ContextCompat.getDrawable(this, R.drawable.ic_menu)!!.mutate().apply { setTint(onPrimary) }
        toolbar.navigationContentDescription = "Groups"
        toolbar.setNavigationOnClickListener { drawer.openDrawer(GravityCompat.START) }

        // back closes the panel first
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawer.isDrawerOpen(GravityCompat.START)) drawer.closeDrawer(GravityCompat.START)
                else { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("group", groupId)
    }

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        if (Store.groups.none { it.id == groupId }) groupId = Store.groups.first().id
        shown = Store.photos.filter { it.groupId == groupId }
        supportActionBar?.subtitle = Store.groups.first { it.id == groupId }.name
        empty.visibility = if (shown.isEmpty()) View.VISIBLE else View.GONE
        groupAdapter.notifyDataSetChanged(); photoAdapter.notifyDataSetChanged()
    }

    // ---------- adding photos ----------
    private fun newPhoto() {
        MaterialAlertDialogBuilder(this).setItems(arrayOf("Take photo", "From gallery")) { _, i ->
            if (i == 0) {
                camFile.delete()   // never import a stale picture if the camera app writes nothing
                shoot.launch(FileProvider.getUriForFile(this, "$packageName.fileprovider", camFile))
            } else pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }.show()
    }

    private fun addPhoto(uri: Uri) {
        val gid = groupId
        Store.io.execute {
            try {
                val p = Store.importUri(this, uri, gid)
                runOnUiThread { startActivity(Intent(this, EditorActivity::class.java).putExtra("id", p.id)) }
            } catch (e: Throwable) {
                runOnUiThread { Toast.makeText(this, "Could not load the photo", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    // ---------- dialogs ----------
    private fun ask(title: String, init: String, ok: (String) -> Unit) {
        val (til, et) = outlinedField("Name", init)
        et.setSingleLine()
        val box = FrameLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(til) }
        val d = MaterialAlertDialogBuilder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> et.text.toString().trim().takeIf { it.isNotEmpty() }?.let(ok) }
            .setNegativeButton("Cancel", null).create()
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        d.show()
        et.requestFocus()
    }

    private fun confirm(msg: String, ok: () -> Unit) {
        MaterialAlertDialogBuilder(this).setMessage(msg)
            .setPositiveButton("Delete") { _: DialogInterface, _: Int -> ok() }
            .setNegativeButton("Cancel", null).show()
    }

    private fun newGroup() = ask("New group", "") {
        val g = Group(UUID.randomUUID().toString(), it)
        Store.groups += g; Store.save(); groupId = g.id; refresh()
    }

    private fun groupMenu(g: Group) {
        val items = mutableListOf("Rename", "Share as PDF")
        if (Store.groups.size > 1) items += "Delete group (keep photos)"
        items += "Delete group and photos"
        MaterialAlertDialogBuilder(this).setTitle(g.name).setItems(items.toTypedArray()) { _, i ->
            when (items[i]) {
                "Rename" -> ask("Rename group", g.name) { g.name = it; Store.save(); refresh() }
                "Share as PDF" -> sharePdfDialog(g)
                "Delete group (keep photos)" -> confirm("Delete group \"${g.name}\"? Its photos move to another group.") {
                    Store.groups.remove(g)
                    val target = Store.groups.first().id
                    Store.photos.filter { it.groupId == g.id }.forEach { it.groupId = target }
                    Store.save(); refresh()
                }
                else -> {
                    val n = Store.photos.count { it.groupId == g.id }
                    confirm("Delete group \"${g.name}\" and its $n photo(s)? This cannot be undone.") {
                        Store.deletePhotos(Store.photos.filter { it.groupId == g.id })
                        Store.groups.remove(g)
                        if (Store.groups.isEmpty()) Store.groups += Group("default", "Default")
                        Store.save(); refresh()
                    }
                }
            }
        }.show()
    }

    private fun sharePdfDialog(g: Group) {
        val list = Store.photos.filter { it.groupId == g.id }
        if (list.isEmpty()) { Toast.makeText(this, "No photos in this group", Toast.LENGTH_SHORT).show(); return }
        MaterialAlertDialogBuilder(this).setTitle("Photos per page")
            .setItems(arrayOf("2 per page", "3 per page", "4 per page")) { _, i ->
                Toast.makeText(this, "Creating PDF…", Toast.LENGTH_SHORT).show()
                Store.io.execute {
                    try {
                        val f = Exporter.groupPdf(this, g.name, list, i + 2)
                        runOnUiThread { Exporter.send(this, f, "application/pdf") }
                    } catch (e: Throwable) {
                        runOnUiThread { Toast.makeText(this, "PDF failed", Toast.LENGTH_SHORT).show() }
                    }
                }
            }.show()
    }

    private fun photoMenu(p: Photo) {
        val items = arrayOf("Open", "Rename", "Move to group", "Share image", "Share PDF", "Send to gallery", "Delete")
        MaterialAlertDialogBuilder(this).setTitle(p.title).setItems(items) { _, i ->
            when (i) {
                0 -> open(p)
                1 -> ask("Rename photo", p.title) { p.title = it; Store.save(); refresh() }
                2 -> MaterialAlertDialogBuilder(this).setTitle("Move to")
                    .setItems(Store.groups.map { it.name }.toTypedArray()) { _, gi ->
                        p.groupId = Store.groups[gi].id; Store.save(); refresh()
                    }.show()
                3 -> Exporter.exportAsync(this, p, Exporter.IMAGE)
                4 -> Exporter.exportAsync(this, p, Exporter.PDF)
                5 -> Exporter.exportAsync(this, p, Exporter.GALLERY)
                6 -> confirm("Delete \"${p.title}\"?") { Store.delete(p); refresh() }
            }
        }.show()
    }

    private fun open(p: Photo) = startActivity(Intent(this, EditorActivity::class.java).putExtra("id", p.id))

    // ---------- thumbnails ----------
    private fun thumb(p: Photo): Bitmap {
        val f = Store.file(p).path
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f, o)
        var s = 1
        while (o.outWidth / s > 600) s *= 2
        val b = BitmapFactory.decodeFile(f, BitmapFactory.Options().apply { inSampleSize = s; inMutable = true })
            ?: return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(1f / s, 1f / s)
        Renderer.draw(c, p.lines.toList(), o.outWidth / 1000f)
        return b
    }

    // ---------- adapters ----------
    private inner class GroupAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = Store.groups.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = object : RecyclerView.ViewHolder(
            TextView(this@MainActivity).apply {
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(12), dp(2), dp(12), dp(2)) }
                setPadding(dp(20), dp(14), dp(20), dp(14)); gravity = Gravity.CENTER_VERTICAL
                textSize = 15f; maxLines = 1; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }) {}

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) {
            val g = Store.groups[i]
            val sel = g.id == groupId
            (h.itemView as TextView).apply {
                text = g.name
                background = roundBg(if (sel) themeColor(MR.attr.colorSecondaryContainer) else Color.TRANSPARENT, dp(16).toFloat())
                setTextColor(themeColor(if (sel) MR.attr.colorOnSecondaryContainer else MR.attr.colorOnSurfaceVariant))
                setOnClickListener { groupId = g.id; refresh(); drawer.closeDrawer(GravityCompat.START) }
                setOnLongClickListener { groupMenu(g); true }
            }
        }
    }

    private inner class PH(val img: ImageView, val title: TextView, val sub: TextView, root: MaterialCardView) : RecyclerView.ViewHolder(root)

    private inner class PhotoAdapter : RecyclerView.Adapter<PH>() {
        override fun getItemCount() = shown.size
        override fun onCreateViewHolder(parent: ViewGroup, type: Int): PH {
            val ctx = this@MainActivity
            val img = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(themeColor(MR.attr.colorSurfaceVariant))
            }
            val title = TextView(ctx).apply {
                textSize = 14f; setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(themeColor(MR.attr.colorOnSurface))
            }
            val sub = TextView(ctx).apply { textSize = 12f; setTextColor(themeColor(MR.attr.colorOnSurfaceVariant)) }
            val texts = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(10), dp(12), dp(12))
                addView(title); addView(sub)
            }
            val card = MaterialCardView(ctx).apply {
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(dp(6), dp(6), dp(6), dp(6)) }
                radius = dp(16).toFloat(); cardElevation = 0f
                setCardBackgroundColor(themeColor(MR.attr.colorSurfaceContainer))
                strokeWidth = dp(1); setStrokeColor(themeColor(MR.attr.colorOutlineVariant))
                isClickable = true; isFocusable = true
                addView(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(img, LinearLayout.LayoutParams(MATCH_PARENT, dp(120)))
                    addView(texts)
                })
            }
            return PH(img, title, sub, card)
        }

        override fun onBindViewHolder(h: PH, i: Int) {
            val p = shown[i]
            h.title.text = p.title
            val n = p.lines.size
            h.sub.text = if (n == 0) "No measurements" else "$n measurement" + if (n == 1) "" else "s"
            val key = "${p.id}:${p.rev}"
            h.img.tag = key
            val cached = thumbs.get(key)
            if (cached != null) h.img.setImageBitmap(cached)
            else {
                h.img.setImageDrawable(null)
                Store.io.execute {
                    val t = thumb(p)
                    thumbs.put(key, t)
                    runOnUiThread { if (h.img.tag == key) h.img.setImageBitmap(t) }
                }
            }
            h.itemView.setOnClickListener { open(p) }
            h.itemView.setOnLongClickListener { photoMenu(p); true }
        }
    }
}
