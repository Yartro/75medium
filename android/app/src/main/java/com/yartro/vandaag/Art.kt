package com.yartro.vandaag

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.palette.graphics.Palette
import java.io.File

/**
 * Album-art voor de Spotify-kaart: de hoes zelf, een vervaagde/donkere versie als
 * kaart-achtergrond, en een accentkleur voor de play-knop.
 */
object Art {
    fun cover(context: Context) = File(context.filesDir, "art.png")
    private fun backdrop(context: Context) = File(context.filesDir, "art_bg.png")

    fun save(context: Context, src: Bitmap) {
        val cover = Bitmap.createScaledBitmap(src, 200, 200, true)
        write(cover, cover(context))

        // "Blur" zonder RenderScript: heel klein schalen en weer groot, twee keer.
        val tiny = Bitmap.createScaledBitmap(src, 12, 12, true)
        val mid = Bitmap.createScaledBitmap(tiny, 48, 24, true)
        val bg = Bitmap.createScaledBitmap(mid, 240, 120, true).copy(Bitmap.Config.ARGB_8888, true)
        Canvas(bg).drawColor(Color.argb(110, 0, 0, 0)) // donkerder voor leesbare witte tekst
        write(bg, backdrop(context))

        val p = Palette.from(cover).generate()
        val swatch = p.vibrantSwatch ?: p.lightVibrantSwatch ?: p.dominantSwatch
        val accent = swatch?.rgb ?: Color.WHITE
        Store(context).spotify = Store(context).spotify.put("accent", lighten(accent))
    }

    fun clear(context: Context) {
        cover(context).delete(); backdrop(context).delete()
    }

    fun loadCover(context: Context): Bitmap? = load(cover(context))
    fun loadBackdrop(context: Context): Bitmap? = load(backdrop(context))

    private fun load(f: File) = f.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    private fun write(b: Bitmap, f: File) {
        val tmp = File(f.path + ".tmp")
        tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(f)
    }

    /** Zorg dat de accentkleur licht genoeg is voor een knop op een donkere achtergrond. */
    private fun lighten(c: Int): Int {
        val hsv = FloatArray(3); Color.colorToHSV(c, hsv)
        hsv[2] = hsv[2].coerceAtLeast(0.85f); hsv[1] = hsv[1].coerceAtMost(0.75f)
        return Color.HSVToColor(hsv)
    }

}
