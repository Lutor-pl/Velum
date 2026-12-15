// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.graphics.Bitmap
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Wärmekarte der Fotos wie bei einer Wettervorhersage: hellblau bei wenigen Fotos, über türkis,
 * grün, gelb und orange bis tiefrot, wo besonders viele entstanden sind.
 *
 * Gerechnet wird auf einem groben Raster (etwa 6 dp je Zelle) mit drei Kastenfiltern hintereinander
 * (≈ Gauß); das Ergebnis ist eine kleine Bitmap, die weich vergrößert über die Karte gelegt wird.
 * So bleibt es auch auf schwachen Fernsehern flüssig.
 */
class HeatLayer(private val wx: FloatArray, private val wy: FloatArray) {
    private var gw = 0; private var gh = 0; private var pad = 0
    private var grid = FloatArray(0); private var tmp = FloatArray(0); private var px = IntArray(0)
    private val bitmaps = arrayOfNulls<Bitmap>(2)
    private var flip = 0

    /** Rand in Zellen außerhalb des Bildschirms, damit Punkte knapp außerhalb mitglühen. */
    val padCells get() = pad
    val cellsW get() = gw
    val cellsH get() = gh

    /**
     * Zeichnet die Wärmekarte für die aktuelle Ansicht.
     * [toX]/[toY] rechnen Weltkoordinaten in Bildschirmpixel um; [cellPx] ist die Zellgröße in Pixeln.
     */
    fun render(
        wPx: Float, hPx: Float, cellPx: Float, radiusPx: Float, intensity: Float,
        toX: (Float) -> Float, toY: (Float) -> Float,
    ): Bitmap {
        val sigma = (radiusPx / cellPx / 3f).coerceAtLeast(0.6f)        // wie MapLibre: Radius = 3 σ
        val box = ((sqrt(4f * sigma * sigma + 1f) - 1f) / 2f).let { kotlin.math.round(it).toInt() }.coerceAtLeast(1)
        val p = (box * 3 + 2).coerceAtLeast(4)
        val w = ceil(wPx / cellPx).toInt(); val h = ceil(hPx / cellPx).toInt()
        if (w + 2 * p != gw || h + 2 * p != gh || p != pad) {
            pad = p; gw = w + 2 * p; gh = h + 2 * p
            grid = FloatArray(gw * gh); tmp = FloatArray(gw * gh); px = IntArray(gw * gh)
            bitmaps[0] = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
            bitmaps[1] = Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888)
        } else grid.fill(0f)

        // Jedes Foto bringt so viel „Masse“, dass ein einzelnes nach dem Weichzeichnen etwa 0,4 erreicht (wie MapLibre).
        val effSigma2 = 3f * ((2 * box + 1f) * (2 * box + 1f) - 1f) / 12f
        val mass = (0.3989f * 2f * Math.PI.toFloat() * effSigma2) * WEIGHT * intensity
        for (i in wx.indices) {
            val gx = (toX(wx[i]) / cellPx).toInt() + pad
            val gy = (toY(wy[i]) / cellPx).toInt() + pad
            if (gx < 0 || gy < 0 || gx >= gw || gy >= gh) continue
            grid[gy * gw + gx] += mass
        }
        repeat(3) { blurH(grid, tmp, box); blurV(tmp, grid, box) }

        for (i in grid.indices) {
            val v = grid[i]
            px[i] = if (v <= 0.002f) 0 else LUT[(v.coerceAtMost(1f) * 255f).toInt()]
        }
        flip = 1 - flip
        val bmp = bitmaps[flip]!!
        bmp.setPixels(px, 0, gw, 0, 0, gw, gh)
        return bmp
    }

    private fun blurH(src: FloatArray, dst: FloatArray, r: Int) {
        val norm = 1f / (2 * r + 1)
        for (y in 0 until gh) {
            val row = y * gw
            var acc = 0f
            for (x in -r..r) acc += src[row + x.coerceIn(0, gw - 1)]
            for (x in 0 until gw) {
                dst[row + x] = acc * norm
                acc += src[row + (x + r + 1).coerceAtMost(gw - 1)] - src[row + (x - r).coerceAtLeast(0)]
            }
        }
    }

    private fun blurV(src: FloatArray, dst: FloatArray, r: Int) {
        val norm = 1f / (2 * r + 1)
        for (x in 0 until gw) {
            var acc = 0f
            for (y in -r..r) acc += src[y.coerceIn(0, gh - 1) * gw + x]
            for (y in 0 until gh) {
                dst[y * gw + x] = acc * norm
                acc += src[(y + r + 1).coerceAtMost(gh - 1) * gw + x] - src[(y - r).coerceAtLeast(0) * gw + x]
            }
        }
    }

    companion object {
        private const val WEIGHT = 0.03f
        private const val OPACITY = 0.82f

        /** Farbverlauf (Dichte 0…1) wie in der Vorschau. */
        private val STOPS = listOf(
            0f to 0x00A9DCFF, 0.06f to 0x8CA9DCFF.toInt(), 0.18f to 0xFF4AA8FF.toInt(), 0.32f to 0xFF2FC7B0.toInt(),
            0.46f to 0xFF9FDC4A.toInt(), 0.60f to 0xFFFFD83D.toInt(), 0.74f to 0xFFFF9A2E.toInt(),
            0.87f to 0xFFEC4A2B.toInt(), 1f to 0xFF8E0B22.toInt(),
        )

        val LUT = IntArray(256) { i ->
            val t = i / 255f
            val k = STOPS.indexOfLast { it.first <= t }.coerceIn(0, STOPS.size - 2)
            val (t0, c0) = STOPS[k]; val (t1, c1) = STOPS[k + 1]
            val f = ((t - t0) / (t1 - t0)).coerceIn(0f, 1f)
            fun ch(c: Int, s: Int) = (c ushr s) and 0xFF
            fun mix(s: Int) = (ch(c0, s) + (ch(c1, s) - ch(c0, s)) * f).toInt()
            val a = (mix(24) * OPACITY).toInt()
            (a shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
        }

        /** Kartenzoom (wie MapLibre) aus der sichtbaren Breite in Weltkoordinaten. */
        fun zoomLevel(span: Float): Float = 1.9f + (ln(1.0 / span) / ln(2.0)).toFloat()

        private fun interp(z: Float, vararg pts: Float): Float {
            if (z <= pts[0]) return pts[1]
            var i = 0
            while (i + 3 < pts.size) {
                if (z <= pts[i + 2]) return pts[i + 1] + (pts[i + 3] - pts[i + 1]) * (z - pts[i]) / (pts[i + 2] - pts[i])
                i += 2
            }
            return pts[pts.size - 1]
        }

        /** Radius in dp und Stärke je Zoom – dieselben Werte wie in der Vorschau. */
        fun radiusDp(z: Float) = interp(z, 0f, 5f, 4f, 12f, 8f, 18f, 12f, 26f, 15f, 36f)
        fun intensity(z: Float) = interp(z, 0f, 0.5f, 6f, 0.8f, 9f, 1.6f, 12f, 3.2f, 15f, 5f)

    }
}
