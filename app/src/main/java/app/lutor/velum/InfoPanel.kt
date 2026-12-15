// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Angaben für das Info-Fenster. */
data class AssetInfo(
    val make: String? = null, val model: String? = null, val lens: String? = null,
    val lat: Double? = null, val lon: Double? = null,
    val city: String? = null, val state: String? = null, val country: String? = null,
    val fNumber: Double? = null, val exposure: String? = null, val iso: Int? = null, val focal: Double? = null,
    val width: Int? = null, val height: Int? = null, val bytes: Long? = null, val fileName: String? = null,
) {
    val hasGps get() = lat != null && lon != null && !(lat == 0.0 && lon == 0.0)

    /** „Apple iPhone 15 Pro“, „Google Pixel 8“, „Samsung SM-S918B“ – Hersteller nicht doppelt */
    val camera: String? get() {
        val mk = make?.trim()?.let { m -> if (m.equals("samsung", true)) "Samsung" else m.replaceFirstChar { it.uppercase() } }
        val md = model?.trim()
        return when {
            md == null -> mk
            mk == null || md.startsWith(mk, ignoreCase = true) -> md
            else -> "$mk $md"
        }
    }
}

/** Zwischenspeicher, damit beim Zurückblättern nichts neu geladen werden muss. */
object AssetInfos { val cache = ConcurrentHashMap<String, AssetInfo>() }

/** Englischer Ländername vom Server → deutscher Name („Germany“ → „Deutschland“). */
fun countryGerman(name: String?): String? {
    if (name == null) return null
    for (c in Locale.getISOCountries()) {
        val l = Locale("", c)
        if (l.getDisplayCountry(Locale.ENGLISH).equals(name, true)) return l.getDisplayCountry(L10n.locale)
    }
    return name
}

/** Deutscher Ländername (Kartendaten) → Name in der Gerätesprache. */
fun countryLocal(de: String?): String? {
    if (de == null || L10n.idx < 0) return de
    for (c in Locale.getISOCountries()) {
        val l = Locale("", c)
        if (l.getDisplayCountry(Locale.GERMAN).equals(de, true)) return l.getDisplayCountry(L10n.locale)
    }
    return de
}

private fun de(v: Double, digits: Int) = String.format(L10n.locale, "%.${digits}f", v).let { if (',' in it || '.' in it) it.trimEnd('0').trimEnd(',', '.') else it }

/** Info-Fenster rechts im Vollbild: kleine Karte (nur mit GPS), Datum, Ort, Kamera, Datei. */
@Composable
fun InfoPanel(a: Asset, info: AssetInfo?, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Column(modifier.floating(shape, true).clip(shape).background(Color(0xE6000000)).border(1.dp, Color(0x1AFFFFFF), shape)) {
        if (info?.hasGps == true) MiniMap(info.lat!!, info.lon!!, info.city ?: a.city, Modifier.fillMaxWidth().height(150.dp))
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (info != null && !info.hasGps) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.place, C.text3, 11.dp)
                    Spacer(Modifier.width(6.dp))
                    T("Keine GPS-Koordinaten vorhanden", 10.sp, C.text3)
                }
                Spacer(Modifier.height(8.dp))
            }
            T(a.takenAt?.long() ?: "Ohne Datum", 15.sp, weight = FontWeight.Bold)
            a.takenAt?.let { T("${it.toLocalTime().toString().take(5)} Uhr", 11.sp, C.text2) }
            val city = info?.city ?: a.city
            val region = info?.state?.takeIf { it != city }
            val country = countryGerman(info?.country ?: a.country)
            if (city != null || country != null) {
                Spacer(Modifier.height(6.dp))
                T(listOfNotNull(city, region).joinToString(", "), 12.sp, weight = FontWeight.Medium)
                country?.let { T(it, 11.sp, C.text2) }
            }
            if (info == null) { Spacer(Modifier.height(6.dp)); T("Angaben werden geladen …", 10.sp, C.text3) }
            info?.camera?.let { cam ->
                Line()
                T("KAMERA", 8.sp, C.accent, FontWeight.Bold)
                T(cam, 12.sp, weight = FontWeight.Medium)
                info.lens?.takeIf { it != cam && !cam.contains(it) }?.let { T(it, 10.sp, C.text3, maxLines = 2) }
                val tech = listOfNotNull(
                    info.fNumber?.let { "ƒ/${de(it, 1)}" },
                    info.exposure?.let { "$it s" },
                    info.iso?.let { "ISO $it" },
                    info.focal?.let { "${de(it, 1)} mm" },
                )
                if (tech.isNotEmpty()) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) { tech.forEach { Pill(it) } }
            }
            if (info != null) {
                val parts = listOfNotNull(
                    if (info.width != null && info.height != null && info.width > 0) "${info.width} × ${info.height}" else null,
                    if (!a.isVideo && info.width != null && info.height != null) "${de(info.width * info.height / 1e6, 0)} MP" else null,
                    a.duration?.let(::shortDuration),
                    info.bytes?.let { if (it >= 1e9) "${de(it / 1e9, 2)} GB" else "${de(it / 1e6, 1)} MB" },
                )
                if (parts.isNotEmpty() || info.fileName != null) {
                    Line()
                    T(if (a.isVideo) "VIDEO" else "DATEI", 8.sp, C.accent, FontWeight.Bold)
                    info.fileName?.let { T(it, 11.sp, C.text2) }
                    if (parts.isNotEmpty()) T(parts.joinToString(" · "), 10.sp, C.text3)
                }
            }
        }
    }
}

@Composable private fun Line() = Box(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(1.dp).background(Color(0x1FFFFFFF)))

@Composable private fun Pill(s: String) =
    Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x14FFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp)) { T(s, 9.5.sp, C.text2) }

private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color(0xB3FFFFFF).toArgb(); typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    setShadowLayer(3f, 0f, 1f, 0xCC000000.toInt())
}
private val cityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.WHITE; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    setShadowLayer(4f, 0f, 1f, 0xE6000000.toInt())
}
private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color(0x99FFFFFF).toArgb() }

/** Kleine Karte um den Aufnahmeort, im Hintergrund gezeichnet (gleiche Offline-Daten wie die Seite „Orte“). */
@Composable
private fun MiniMap(lat: Double, lon: Double, city: String?, modifier: Modifier) {
    val ctx = LocalContext.current
    val dens = LocalDensity.current.density
    val wPx = (300 * dens).toInt(); val hPx = (150 * dens).toInt()
    val img by produceState<ImageBitmap?>(null, lat, lon) {
        value = withContext(Dispatchers.Default) { runCatching { renderMini(MapData.get(ctx.assets), lat, lon, city, wPx, hPx, dens) }.getOrNull() }
    }
    Box(modifier.background(Color(0xFF0E1624)), contentAlignment = Alignment.Center) {
        img?.let { Image(it, null, Modifier.fillMaxWidth().height(150.dp), contentScale = ContentScale.Crop) }
        // Stecknadel in der Mitte
        Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0x40F5A524)), contentAlignment = Alignment.Center) {
            Box(Modifier.size(11.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(C.accent))
            }
        }
    }
}

private fun renderMini(map: MapData, lat: Double, lon: Double, city: String?, w: Int, h: Int, dens: Float): ImageBitmap {
    val img = ImageBitmap(w, h, ImageBitmapConfig.Argb8888)
    val cx = Geo.x(lon); val cy = Geo.y(lat)
    val span = Zoom.City.span * 0.6f            // knapp 1° Breite (etwa 60 km): die Stadt mit ihren Nachbarorten
    val scale = w / span
    val vx0 = cx - w / 2f / scale; val vx1 = cx + w / 2f / scale
    val vy0 = cy - h / 2f / scale; val vy1 = cy + h / 2f / scale
    fun inView(f: MapFeature) = f.world[2] >= vx0 && f.world[0] <= vx1 && f.world[3] >= vy0 && f.world[1] <= vy1
    CanvasDrawScope().draw(Density(dens), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(w.toFloat(), h.toFloat())) {
        drawRect(Color(0xFF0E1624))
        withTransform({ translate(w / 2f - cx * scale, h / 2f - cy * scale); scale(scale, scale, Offset.Zero) }) {
            val px = 1f / scale
            val countries = map.countries.features.filter(::inView)
            for (f in countries) drawPath(f.path(true), Color(0xFF242934))
            for (f in map.lakes.features) if (inView(f)) drawPath(f.path(true), Color(0xFF0E1624))
            for (f in map.rivers.features) if (inView(f)) drawPath(f.path(false), Color(0xFF284270), style = Stroke(1.3f * dens * px))
            for (f in map.regions.features) if (inView(f)) drawPath(f.path(true), Color(0xFF363C4A), style = Stroke(0.7f * dens * px))
            for (f in countries) drawPath(f.path(true), Color(0xFF66718A), style = Stroke(1.1f * dens * px))
        }
        // Name der Aufnahmestadt groß neben der Stecknadel
        val taken = arrayListOf(floatArrayOf(w / 2f - 16 * dens, h / 2f - 16 * dens, w / 2f + 16 * dens, h / 2f + 16 * dens))
        if (city != null) {
            cityPaint.textSize = 12.5f * dens
            val tw = cityPaint.measureText(city)
            val left = (w / 2f + 15 * dens).let { if (it + tw > w - 6 * dens) w / 2f - 15 * dens - tw else it }
            drawContext.canvas.nativeCanvas.drawText(city, left, h / 2f + 4.5f * dens, cityPaint)
            taken += floatArrayOf(left - 4 * dens, h / 2f - 11 * dens, left + tw + 4 * dens, h / 2f + 9 * dens)
        }
        // einige Nachbarorte zur Orientierung
        val p = map.places
        var shown = 0
        labelPaint.textSize = 9.5f * dens
        for (i in p.pop.indices) {
            if (p.pop[i] < 10_000) break
            if (city != null && p.names[i].equals(city, true)) continue
            val x = (Geo.x(p.lon[i].toDouble()) - cx) * scale + w / 2f
            val y = (Geo.y(p.lat[i].toDouble()) - cy) * scale + h / 2f
            if (x < 8 * dens || x > w - 50 * dens || y < 12 * dens || y > h - 8 * dens) continue
            val tw = labelPaint.measureText(p.names[i])
            val box = floatArrayOf(x - 4 * dens, y - 8 * dens, x + 8 * dens + tw, y + 8 * dens)
            if (taken.any { box[0] < it[2] && it[0] < box[2] && box[1] < it[3] && it[1] < box[3] }) continue
            taken += box
            drawContext.canvas.nativeCanvas.drawCircle(x, y, 2f * dens, dot)
            drawContext.canvas.nativeCanvas.drawText(p.names[i], x + 6 * dens, y + 3.3f * dens, labelPaint)
            if (++shown >= 8) break
        }
    }
    return img
}
