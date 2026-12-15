package eu.belgium.perevoznyk.measures

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** Shows a photo with editable measurement lines. */
class MeasureView(ctx: Context) : View(ctx) {
    var bmp: Bitmap? = null
    var lines: MutableList<MLine> = mutableListOf()
    var selected: MLine? = null
    var drawMode = false
    var currentColor = Color.rgb(170, 0, 170)
    var onSelection: (MLine?) -> Unit = {}
    var onCreated: (MLine) -> Unit = {}

    private enum class Mode { NONE, MOVE, P1, P2, ROT }
    private var mode = Mode.NONE
    private var creating = false
    private var lx = 0f
    private var ly = 0f
    private val m = Matrix()
    private val inv = Matrix()
    private val d = resources.displayMetrics.density
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG)

    fun setPhoto(b: Bitmap, l: MutableList<MLine>) { bmp = b; lines = l; fit(); invalidate() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { fit() }

    private fun fit() {
        val b = bmp ?: return
        if (width == 0 || height == 0) return
        val s = min(width / b.width.toFloat(), height / b.height.toFloat())
        m.reset(); m.postScale(s, s)
        m.postTranslate((width - b.width * s) / 2, (height - b.height * s) / 2)
        m.invert(inv)
    }

    private fun toImg(x: Float, y: Float) = floatArrayOf(x, y).also { inv.mapPoints(it) }
    private fun toView(x: Float, y: Float) = floatArrayOf(x, y).also { m.mapPoints(it) }
    private fun zoom() = FloatArray(9).also { m.getValues(it) }[Matrix.MSCALE_X]

    /** Rotation handle sits 48dp off the middle of the selected line, in screen space. */
    private fun rotHandle(l: MLine): FloatArray {
        val a = toView(l.x1, l.y1); val e = toView(l.x2, l.y2)
        val mx = (a[0] + e[0]) / 2; val my = (a[1] + e[1]) / 2
        val len = max(hypot(e[0] - a[0], e[1] - a[1]), 1f)
        val ux = (e[0] - a[0]) / len; val uy = (e[1] - a[1]) / len
        return floatArrayOf(mx + uy * 48 * d, my - ux * 48 * d, mx, my)
    }

    private fun distSeg(l: MLine, px: Float, py: Float): Float {
        val dx = l.x2 - l.x1; val dy = l.y2 - l.y1
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((px - l.x1) * dx + (py - l.y1) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (l.x1 + t * dx), py - (l.y1 + t * dy))
    }

    fun select(l: MLine?) { selected = l; onSelection(l); invalidate() }

    fun deleteSelected() { selected?.let { lines.remove(it) }; select(null) }

    override fun onDraw(canvas: Canvas) {
        val b = bmp ?: return
        canvas.save(); canvas.concat(m)
        canvas.drawBitmap(b, 0f, 0f, null)
        Renderer.draw(canvas, lines, b.width / 1000f)
        canvas.restore()

        val l = selected ?: return
        val a = toView(l.x1, l.y1); val e = toView(l.x2, l.y2); val r = rotHandle(l)
        hp.style = Paint.Style.STROKE; hp.strokeWidth = 1.5f * d; hp.color = Color.WHITE
        canvas.drawLine(r[2], r[3], r[0], r[1], hp)
        for (p in listOf(a, e, r)) {
            hp.style = Paint.Style.FILL; hp.color = Color.WHITE
            canvas.drawCircle(p[0], p[1], 11 * d, hp)
            hp.style = Paint.Style.STROKE; hp.strokeWidth = 3 * d; hp.color = l.color
            canvas.drawCircle(p[0], p[1], 11 * d, hp)
        }
        // small "rotate" dot in handle
        hp.style = Paint.Style.FILL; hp.color = l.color
        canvas.drawCircle(r[0], r[1], 4 * d, hp)
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (bmp == null) return false
        val p = toImg(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lx = p[0]; ly = p[1]; mode = Mode.NONE; creating = false
                parent?.requestDisallowInterceptTouchEvent(true)
                if (drawMode) {
                    val l = MLine(p[0], p[1], p[0], p[1], color = currentColor)
                    lines.add(l); select(l); mode = Mode.P2; creating = true
                    return true
                }
                val tol = 28 * d
                selected?.let { s ->
                    val h = rotHandle(s)
                    val a = toView(s.x1, s.y1); val b = toView(s.x2, s.y2)
                    mode = when {
                        hypot(e.x - h[0], e.y - h[1]) < tol -> Mode.ROT
                        hypot(e.x - a[0], e.y - a[1]) < tol -> Mode.P1
                        hypot(e.x - b[0], e.y - b[1]) < tol -> Mode.P2
                        else -> Mode.NONE
                    }
                }
                if (mode == Mode.NONE) {
                    val hit = lines.lastOrNull { distSeg(it, p[0], p[1]) * zoom() < tol }
                    select(hit)
                    if (hit != null) mode = Mode.MOVE
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val l = selected ?: return true
                val dx = p[0] - lx; val dy = p[1] - ly
                when (mode) {
                    Mode.MOVE -> { l.x1 += dx; l.y1 += dy; l.x2 += dx; l.y2 += dy }
                    Mode.P1 -> { l.x1 = p[0]; l.y1 = p[1] }
                    Mode.P2 -> { l.x2 = p[0]; l.y2 = p[1] }
                    Mode.ROT -> {
                        val mx = (l.x1 + l.x2) / 2; val my = (l.y1 + l.y2) / 2
                        val half = hypot(l.x2 - l.x1, l.y2 - l.y1) / 2
                        val a = atan2(p[1] - my, p[0] - mx) + PI.toFloat() / 2
                        l.x1 = mx - half * cos(a); l.y1 = my - half * sin(a)
                        l.x2 = mx + half * cos(a); l.y2 = my + half * sin(a)
                    }
                    Mode.NONE -> {}
                }
                lx = p[0]; ly = p[1]
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
                if (creating) {
                    creating = false; drawMode = false
                    val l = selected
                    if (l != null) {
                        if (hypot(l.x2 - l.x1, l.y2 - l.y1) * zoom() < 24 * d) { lines.remove(l); select(null) }
                        else { select(l); onCreated(l) }
                    }
                }
                mode = Mode.NONE
            }
        }
        return true
    }
}
