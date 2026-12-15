package eu.belgium.perevoznyk.measures

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

fun android.content.Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

/** A measurement line. Coordinates are in image pixels. */
class MLine(
    var x1: Float, var y1: Float, var x2: Float, var y2: Float,
    var value: String = "", var unit: String = "cm",
    var color: Int = Color.rgb(170, 0, 170), var textScale: Float = 2.5f,
    var thickness: Float = 2.5f
) {
    val label get() = if (value.isBlank()) "?" else "$value $unit"

    fun toJson() = JSONObject()
        .put("x1", x1.toDouble()).put("y1", y1.toDouble())
        .put("x2", x2.toDouble()).put("y2", y2.toDouble())
        .put("value", value).put("unit", unit)
        .put("color", color).put("ts", textScale.toDouble()).put("th", thickness.toDouble())

    companion object {
        fun from(o: JSONObject) = MLine(
            o.getDouble("x1").toFloat(), o.getDouble("y1").toFloat(),
            o.getDouble("x2").toFloat(), o.getDouble("y2").toFloat(),
            o.optString("value"), o.optString("unit", "cm"),
            o.optInt("color", Color.rgb(170, 0, 170)), o.optDouble("ts", 1.0).toFloat(),
            o.optDouble("th", 1.0).toFloat()
        )
    }
}

class Group(val id: String, var name: String)

class Photo(
    val id: String, var title: String, var groupId: String,
    var lines: MutableList<MLine>, var rev: Long
)

object Store {
    lateinit var dir: File

    // Copy-on-write lists: the UI thread, thumbnail threads and the import thread all touch these.
    val groups = CopyOnWriteArrayList<Group>()
    val photos = CopyOnWriteArrayList<Photo>()

    /** Shared background executor (thumbnails, import, export). Lives as long as the process. */
    val io: ExecutorService = Executors.newFixedThreadPool(2)

    private fun db() = File(dir, "data.json")
    fun file(p: Photo) = File(dir, "${p.id}.jpg")

    @Synchronized
    fun init(c: Context) {
        if (::dir.isInitialized) return
        dir = File(c.applicationContext.filesDir, "photos").apply { mkdirs() }
        try {
            if (db().exists()) {
                val o = JSONObject(db().readText())
                val g = o.getJSONArray("groups")
                for (i in 0 until g.length()) {
                    val x = g.getJSONObject(i)
                    groups += Group(x.getString("id"), x.getString("name"))
                }
                val a = o.getJSONArray("photos")
                for (i in 0 until a.length()) {
                    val x = a.getJSONObject(i)
                    val ls = x.getJSONArray("lines")
                    val lines = CopyOnWriteArrayList<MLine>(List(ls.length()) { MLine.from(ls.getJSONObject(it)) })
                    photos += Photo(x.getString("id"), x.getString("title"), x.getString("group"), lines, x.optLong("rev"))
                }
            }
        } catch (_: Exception) {
            // corrupt index: start with what could be read
        }
        if (groups.isEmpty()) groups += Group("default", "Default")
    }

    /** Writes the index atomically (temp file + rename) so a crash can't leave a half-written file. */
    @Synchronized
    fun save() {
        val g = JSONArray()
        groups.forEach { g.put(JSONObject().put("id", it.id).put("name", it.name)) }
        val a = JSONArray()
        photos.forEach { p ->
            a.put(
                JSONObject().put("id", p.id).put("title", p.title).put("group", p.groupId)
                    .put("rev", p.rev)
                    .put("lines", JSONArray().also { arr -> p.lines.forEach { arr.put(it.toJson()) } })
            )
        }
        val tmp = File(dir, "data.json.tmp")
        tmp.writeText(JSONObject().put("groups", g).put("photos", a).toString())
        if (!tmp.renameTo(db())) {
            db().writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun delete(p: Photo) = deletePhotos(listOf(p))

    fun deletePhotos(list: List<Photo>) {
        list.forEach { photos.remove(it); file(it).delete() }
        save()
    }

    /** Copies an image (gallery or camera) into app storage, fixes EXIF rotation, limits size to 3000px. */
    fun importUri(c: Context, uri: Uri, groupId: String): Photo {
        val r = c.contentResolver
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > 3000) s *= 2
        var bmp = r.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s })
        }!!
        val deg = r.openInputStream(uri)!!.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        }
        if (deg != 0) {
            val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
            if (rotated !== bmp) bmp.recycle()
            bmp = rotated
        }
        val p = Photo(UUID.randomUUID().toString(), "Photo ${photos.size + 1}", groupId, CopyOnWriteArrayList<MLine>(), System.currentTimeMillis())
        file(p).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        bmp.recycle()
        photos += p
        save()
        return p
    }
}
