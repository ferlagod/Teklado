// SPDX-FileCopyrightText: 2027 ferlagod
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ferlagod.teklado.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import com.ferlagod.teklado.data.Prefs
import java.io.File
import kotlin.math.max

class KbTheme(
    val bg: Int, val key: Int, val func: Int, val text: Int, val hint: Int, val accent: Int, val onAccent: Int,
    val borders: Boolean, val gradient: IntArray? = null, val photo: Bitmap? = null, val dim: Int = 0,
) {
    val dark = lum(text) > 0.5f
    val pressed = mix(key, text, 0.18f)
    val popup = if (Color.alpha(key) < 255) mix(bg, text, 0.12f) else key

    fun background(): Drawable = when {
        photo != null -> Cover(photo, dim)
        gradient != null -> Gradient(gradient)
        else -> ColorDrawable(bg)
    }

    private class Gradient(val c: IntArray) : Draw() {
        override fun onBoundsChange(b: Rect) {
            p.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), c, null, Shader.TileMode.CLAMP)
        }
        override fun draw(canvas: Canvas) = canvas.drawRect(bounds, p)
    }

    private class Cover(val bmp: Bitmap, val dim: Int) : Draw() {
        override fun draw(canvas: Canvas) {
            val b = bounds; if (b.isEmpty) return
            val s = max(b.width() / bmp.width.toFloat(), b.height() / bmp.height.toFloat())
            val w = (b.width() / s).toInt(); val h = (b.height() / s).toInt()
            val x = (bmp.width - w) / 2; val y = (bmp.height - h) / 2
            p.isFilterBitmap = true
            canvas.drawBitmap(bmp, Rect(x, y, x + w, y + h), b, p)
            canvas.drawColor(Color.argb(dim * 255 / 100, 0, 0, 0))
        }
    }

    private abstract class Draw : Drawable() {
        protected val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("") override fun getOpacity() = PixelFormat.OPAQUE
    }

    companion object {
        val SOLID = linkedMapOf(
            "indigo" to 0xFF3949AB.toInt(), "azul" to 0xFF1976D2.toInt(), "verde" to 0xFF2E7D32.toInt(), "turquesa" to 0xFF00838F.toInt(),
            "rojo" to 0xFFC62828.toInt(), "naranja" to 0xFFD84315.toInt(), "rosa" to 0xFFAD1457.toInt(), "violeta" to 0xFF6A1B9A.toInt(), "gris" to 0xFF455A64.toInt(),
        )
        val GRADIENTS = linkedMapOf(
            "amanecer" to intArrayOf(0xFF5B247A.toInt(), 0xFFD1495B.toInt(), 0xFFEDAE49.toInt()),
            "oceano" to intArrayOf(0xFF0F2027.toInt(), 0xFF1C5D72.toInt(), 0xFF2C9AA0.toInt()),
            "aurora" to intArrayOf(0xFF0B1D3A.toInt(), 0xFF1B6B5A.toInt(), 0xFF5B3A8C.toInt()),
            "bosque" to intArrayOf(0xFF10291C.toInt(), 0xFF2F6B3F.toInt(), 0xFF7A8F3A.toInt()),
            "noche" to intArrayOf(0xFF0D0D1A.toInt(), 0xFF27235C.toInt(), 0xFF4A2C6B.toInt()),
        )
        fun photoFile(c: Context) = File(c.filesDir, "theme_photo.jpg")

        fun load(c: Context, p: Prefs): KbTheme {
            val night = c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val t = p.theme; val b = p.keyBorders
            SOLID[t]?.let { s ->
                return KbTheme(mix(s, Color.BLACK, .25f), mix(s, Color.WHITE, .12f), mix(s, Color.BLACK, .05f), Color.WHITE, 0xB3FFFFFF.toInt(), mix(s, Color.WHITE, .75f), mix(s, Color.BLACK, .5f), b)
            }
            GRADIENTS[t]?.let { return glass(it[1], b, gradient = it) }
            if (t == "photo") decode(photoFile(c))?.let { return glass(Color.DKGRAY, b, photo = it, dim = p.photoDim) }
            val dark = t == "dark" || t == "black" || (t != "light" && night)
            if (t == "black") return KbTheme(Color.BLACK, 0xFF1C1C1E.toInt(), 0xFF111113.toInt(), 0xFFF2F2F2.toInt(), 0xFF9A9A9E.toInt(), 0xFF7CE0C3.toInt(), 0xFF00382B.toInt(), b)
            if (t == "auto" && Build.VERSION.SDK_INT >= 31) {
                fun col(id: Int) = c.getColor(id)
                return if (dark) KbTheme(col(android.R.color.system_neutral1_900), col(android.R.color.system_neutral1_800), col(android.R.color.system_accent2_700),
                    col(android.R.color.system_neutral1_50), col(android.R.color.system_neutral2_300), col(android.R.color.system_accent1_200), col(android.R.color.system_accent1_800), b)
                else KbTheme(col(android.R.color.system_neutral2_100), col(android.R.color.system_neutral1_10), col(android.R.color.system_accent2_200),
                    col(android.R.color.system_neutral1_900), col(android.R.color.system_neutral2_600), col(android.R.color.system_accent1_600), Color.WHITE, b)
            }
            return if (dark) KbTheme(0xFF202124.toInt(), 0xFF4A4C50.toInt(), 0xFF323438.toInt(), 0xFFE8EAED.toInt(), 0xFFA6A9AD.toInt(), 0xFF9FA8FF.toInt(), 0xFF15195A.toInt(), b)
            else KbTheme(0xFFE9EBF2.toInt(), Color.WHITE, 0xFFCFD3E0.toInt(), 0xFF1B1C20.toInt(), 0xFF5C5F68.toInt(), 0xFF3F4BC9.toInt(), Color.WHITE, b)
        }

        private fun glass(bg: Int, b: Boolean, gradient: IntArray? = null, photo: Bitmap? = null, dim: Int = 0) =
            KbTheme(bg, 0x40FFFFFF, 0x26FFFFFF, Color.WHITE, 0xCCFFFFFF.toInt(), Color.WHITE, mix(bg, Color.BLACK, .5f), b, gradient, photo, dim)

        @Volatile private var cache: Pair<Long, Bitmap>? = null
        /** La foto anterior no se recicla a mano: otra vista puede seguir dibujándola. */
        @Synchronized private fun decode(f: File): Bitmap? {
            if (!f.exists()) return null
            cache?.let { if (it.first == f.lastModified()) return it.second }
            cache = null
            return try {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
                o.inSampleSize = max(1, max(o.outWidth, o.outHeight) / 1600); o.inJustDecodeBounds = false
                BitmapFactory.decodeFile(f.path, o)?.also { cache = f.lastModified() to it }
            } catch (_: OutOfMemoryError) { null }
        }

        fun mix(a: Int, b: Int, t: Float): Int {
            fun m(x: Int, y: Int) = (x + (y - x) * t).toInt()
            return Color.argb(m(Color.alpha(a), Color.alpha(b)), m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
        }
        fun lum(c: Int) = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255f
    }
}
