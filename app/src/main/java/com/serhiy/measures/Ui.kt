package eu.belgium.perevoznyk.measures

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.R as MR
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

fun Context.themeColor(attr: Int, fallback: Int = Color.GRAY) = MaterialColors.getColor(this, attr, fallback)

fun roundBg(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

/** Material outlined text field + its edit text. */
fun Context.outlinedField(label: String, init: String = "", type: Int = InputType.TYPE_CLASS_TEXT): Pair<TextInputLayout, TextInputEditText> {
    val til = TextInputLayout(this, null, MR.attr.textInputOutlinedStyle)
    til.hint = label
    val et = TextInputEditText(til.context)
    et.inputType = type
    et.setText(init)
    et.setSelection(init.length)
    til.addView(et)
    return til to et
}

/** Clips the view (and its children) to rounded top corners. */
fun View.roundTop(radiusPx: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(v: View, o: Outline) {
            o.setRoundRect(0, 0, v.width, (v.height + radiusPx).toInt(), radiusPx)
        }
    }
    clipToOutline = true
}

/** System bars + display cutout, for edge-to-edge layouts (mandatory when targeting API 35+). */
fun systemBarInsets(insets: WindowInsetsCompat): Insets =
    insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
