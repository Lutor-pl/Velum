// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Zoomstufen: sichtbare Breite in Weltkoordinaten (1 = ganze Welt). */
enum class Zoom(val label: String, val span: Float, val minPop: Int) {
    World("Welt", 1f, 3_000_000), Country("Land", 22f / 360f, 400_000), Region("Region", 6f / 360f, 40_000),
    City("Stadt", 1.4f / 360f, 10_000), Spot("Ort", 0.35f / 360f, 10_000)
}

class Cluster(val x: Float, val y: Float, val ids: List<String>, val city: String?, val country: String?) {
    val lon get() = Geo.lon(x)
    val lat get() = Geo.lat(y)
}

private fun cluster(markers: List<Marker>, zoom: Zoom, cellWorld: Float): List<Cluster> {
    val groups = HashMap<Long, MutableList<Marker>>()
    for (m in markers) {
        val x = Geo.x(m.lon); val y = Geo.y(m.lat)
        val k = (floor(x / cellWorld).toLong() shl 32) or (floor(y / cellWorld).toLong() and 0xFFFFFFFFL)
        groups.getOrPut(k) { ArrayList() } += m
    }
    return groups.values.map { g ->
        val x = g.sumOf { Geo.x(it.lon).toDouble() } / g.size
        val y = g.sumOf { Geo.y(it.lat).toDouble() } / g.size
        Cluster(x.toFloat(), y.toFloat(), g.map { it.id },
            g.mapNotNull { it.city }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key,
            g.mapNotNull { it.country }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key)
    }
}

/** Orte: eigene Offline-Karte, Punkte mit Fotos, Zoom über 1 s langes OK. */
@Composable
fun PlacesScreen(state: AppState) {
    val api = LocalApi.current ?: return
    val ctx = LocalContext.current
    val map by produceState<MapData?>(null) { value = withContext(Dispatchers.IO) { MapData.get(ctx.assets) } }
    LaunchedEffect(api) { if (state.data.markers == null) state.data.markers = runCatching { api.markers() }.getOrDefault(emptyList()) }
    val markers = state.data.markers
    if (map == null || markers == null) return Centered("Lade Karte …")
    if (markers.isEmpty()) return Centered("Keine Fotos mit Ort", "Fotos erscheinen hier, sobald sie GPS-Daten haben.")
    MapView(state, map!!, markers)
}

@Composable
private fun MapView(state: AppState, map: MapData, markers: List<Marker>) {
    val api = LocalApi.current ?: return
    val density = LocalDensity.current
    var zoom by remember { mutableStateOf(Zoom.Country) }
    var anchorId by remember { mutableStateOf<String?>(null) }   // ein Foto im gewählten Punkt, über Zoomstufen hinweg
    var zoomMode by remember { mutableStateOf(false) }
    var zoomPlus by remember { mutableStateOf(true) }
    var highlight by remember { mutableStateOf<MapFeature?>(null) }
    var mapFocused by remember { mutableStateOf(false) }
    var photosOpen by remember { mutableStateOf(false) }   // Fotoreihe unten erst nach OK auf einem Punkt
    val mapFr = remember { FocusRequester() }
    val rowFr = remember { FocusRequester() }
    val zoomFr = remember { FocusRequester() }
    DisposableEffect(Unit) { onDispose { state.railHidden = false } }
    LaunchedEffect(zoomMode) {
        state.railHidden = zoomMode
        delay(60)
        runCatching { if (zoomMode) zoomFr.requestFocus() else mapFr.requestFocus() }
    }
    LaunchedEffect(photosOpen) {
        delay(80)
        runCatching { if (photosOpen) rowFr.requestFocus() else mapFr.requestFocus() }
    }
    BackHandler(enabled = photosOpen) { photosOpen = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat(); val hPx = constraints.maxHeight.toFloat()
        val cellPx = with(density) { 46.dp.toPx() }
        val clusters by produceState(emptyList<Cluster>(), zoom, markers) {
            value = withContext(Dispatchers.Default) { cluster(markers, zoom, cellPx * zoom.span / wPx) }
        }
        if (clusters.isEmpty()) return@BoxWithConstraints
        // Wärmekarte: Weltkoordinaten aller Fotos einmal vorrechnen
        val heat = remember(markers) {
            HeatLayer(FloatArray(markers.size) { Geo.x(markers[it].lon) }, FloatArray(markers.size) { Geo.y(markers[it].lat) })
        }
        val sel = clusters.firstOrNull { anchorId != null && anchorId in it.ids }
            ?: clusters.maxBy { it.ids.size }.also { anchorId = it.ids.first() }

        // Hervorhebung: auf Land/Welt das Land, ab Region die Region. Beim Herauszoomen bleibt die Region hell.
        LaunchedEffect(sel, zoom) {
            val f = withContext(Dispatchers.Default) {
                if (zoom.ordinal >= Zoom.Region.ordinal) map.regions.find(sel.lon, sel.lat)
                else if (highlight != null && highlight!!.contains(sel.lon, sel.lat)) highlight
                else map.countriesLow.find(sel.lon, sel.lat)
            }
            highlight = f
        }

        val cx by animateFloatAsState(sel.x, tween(380), label = "cx")
        val cy by animateFloatAsState(sel.y, tween(380), label = "cy")
        val span by animateFloatAsState(zoom.span, tween(380), label = "span")
        val scale = wPx / span
        fun sx(x: Float) = (x - cx) * scale + wPx / 2f
        fun sy(y: Float) = (y - cy) * scale + hPx * 0.42f

        fun move(dx: Int, dy: Int): Boolean {
            val ang0 = atan2(dy.toDouble(), dx.toDouble())
            val best = clusters.filter { it !== sel }.mapNotNull { c ->
                val vx = (c.x - sel.x).toDouble(); val vy = (c.y - sel.y).toDouble()
                val d = hypot(vx, vy); if (d == 0.0) return@mapNotNull null
                var da = abs(atan2(vy, vx) - ang0); if (da > Math.PI) da = 2 * Math.PI - da
                if (da > Math.PI / 3) null else c to d * (1 + 2 * da)
            }.minByOrNull { it.second }?.first ?: return false
            anchorId = best.ids.first()
            return true
        }

        // Ländername deutsch aus unserer Karte (der Server liefert englische Namen)
        val countryDe = remember(sel) { countryLocal(map.countriesLow.find(sel.lon, sel.lat)?.name) ?: countryGerman(sel.country) }

        // Grundkarte: einmal pro Ziel im Hintergrund als Bild gezeichnet; während der Bewegung wird nur dieses
        // Bild verschoben/skaliert. Sonst müssten bei jedem Animationsschritt alle Grenzen neu gezeichnet werden.
        var base by remember { mutableStateOf<BaseMap?>(null) }
        val heatLock = remember { Mutex() }
        LaunchedEffect(sel.x, sel.y, zoom, highlight, wPx, hPx) {
            delay(if (base == null) 0 else 420)     // erst nach der Bewegung neu zeichnen
            base = withContext(Dispatchers.Default) { heatLock.withLock { renderBase(map, heat, highlight, zoom, sel.x, sel.y, wPx / zoom.span, wPx, hPx, density.density) } }
        }

        // Karte
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color(0xFF0E1624))
            base?.let { b ->
                val k = scale / b.scale
                withTransform({
                    translate((b.cx - cx) * scale + wPx / 2f - (b.ox + wPx / 2f) * k, (b.cy - cy) * scale + hPx * 0.42f - (b.oy + hPx * 0.42f) * k)
                    scale(k, k, Offset.Zero)
                }) { drawImage(b.img, filterQuality = FilterQuality.Low) }
            }
            val d = density.density
            drawPlaces(map.places, zoom, ::sx, ::sy, emptyList(), Offset(sx(sel.x), sy(sel.y)), photosOpen)
            // Gewählter Ort: weißer Ring, bei Fokus mit orangem Schein
            val so = Offset(sx(sel.x), sy(sel.y))
            val sr = 14f * d
            if (mapFocused || zoomMode || photosOpen) drawCircle(C.accent.copy(alpha = 0.30f), sr + 8f * d, so)
            drawCircle(Color(0x66000000), sr + 1.5f * d, so, style = Stroke(4f * d))
            drawCircle(Color.White, sr, so, style = Stroke(2.5f * d))
        }

        // Name und Anzahl des gewählten Orts neben dem Ring
        Column(Modifier.offset { IntOffset((sx(sel.x) + with(density) { 28.dp.toPx() }).roundToInt(), (sy(sel.y) - with(density) { 19.dp.toPx() }).roundToInt()) }) {
            T(sel.city ?: countryDe ?: "", 17.sp, weight = FontWeight.Bold)
            T(fotos(sel.ids.size), 10.sp, C.text2)
        }

        // Legende unten rechts
        if (!photosOpen) Column(
            Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 22.dp)
                .clip(RoundedCornerShape(10.dp)).background(C.tile).padding(horizontal = 11.dp, vertical = 8.dp),
        ) {
            T("Fotos pro Region", 8.5.sp, C.text2)
            Box(Modifier.padding(vertical = 5.dp).size(150.dp, 7.dp).clip(RoundedCornerShape(4.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFFA9DCFF), Color(0xFF4AA8FF), Color(0xFF2FC7B0), Color(0xFF9FDC4A), Color(0xFFFFD83D), Color(0xFFFF9A2E), Color(0xFFEC4A2B), Color(0xFF8E0B22)))))
            Row(Modifier.width(150.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                T("wenige", 8.5.sp, C.text2); T("viele", 8.5.sp, C.text2)
            }
        }

        // Fokus-Fläche der Karte: Steuerkreuz wechselt den Punkt, OK öffnet die Fotos, 1 s OK = Zoom
        Box(
            Modifier.fillMaxWidth().height(with(density) { (hPx * 0.72f).toDp() })
                .focusRequester(mapFr)
                .onFocusChanged { mapFocused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionLeft -> move(-1, 0)
                        Key.DirectionRight -> move(1, 0)
                        Key.DirectionUp -> move(0, -1)
                        Key.DirectionDown -> move(0, 1)
                        else -> false
                    }
                }
                .okKeys(
                    // OK: Fotos dieses Ortes als Raster wie „Alle Fotos“
                    onClick = { state.open(Overlay.Grid(countryDe ?: tr("Ort"), TimelineFilter(local = LocalSet("ort:${sel.lat},${sel.lon},${sel.ids.size}", sel.ids)))) },
                    onLongClick = { zoomMode = true; zoomPlus = true },
                )
                .focusable()
        )

        // Oben: Ort, Anzahl, Hinweis
        Column(Modifier.padding(start = 100.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Ort")
            T(listOfNotNull(countryDe, fotos(sel.ids.size)).joinToString(" · "), 12.sp, C.text2)
        }
        Box(Modifier.align(Alignment.TopCenter).padding(top = 20.dp).floating(RoundedCornerShape(11.dp)).clip(RoundedCornerShape(11.dp)).background(C.tile).padding(horizontal = 11.dp, vertical = 5.dp)) {
            T(when {
                zoomMode -> "Zoom · ▲ ▼ wählen, OK zoomen · 1 s OK: zurück zur Karte"
                photosOpen -> "◀ ▶ Foto wählen · OK öffnen · ▲ oder Zurück: Karte"
                else -> "◀ ▶ ▲ ▼ Ort wählen · OK Fotos · 1 s OK: Zoom"
            }, 10.sp, weight = FontWeight.Medium)
        }

        // Zoom-Kacheln links (nur im Zoom-Modus)
        if (zoomMode) Column(
            Modifier.padding(start = 14.dp, top = 165.dp)
                .focusRequester(zoomFr)
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionUp -> { zoomPlus = true; true }
                        Key.DirectionDown -> { zoomPlus = false; true }
                        Key.DirectionLeft, Key.DirectionRight -> true
                        else -> false
                    }
                }
                .okKeys(
                    onClick = {
                        val next = if (zoomPlus) zoom.ordinal + 1 else zoom.ordinal - 1
                        if (next in Zoom.entries.indices) zoom = Zoom.entries[next]
                    },
                    onLongClick = { zoomMode = false },
                )
                .focusable(),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ZoomControls(Zoom.entries.map { it.label }, zoom.ordinal, zoomPlus)
        }

        // Unten: Fotos des gewählten Orts – erst nach OK, damit beim Wandern über die Karte nichts nachgeladen wird
        if (photosOpen && !zoomMode) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.62f to Color.Transparent, 1f to Color(0xEB080A0E))))
            val ids = remember(sel) { sel.ids.take(300) }
            val photos = remember(ids) { ids.take(40).map { Asset(it, false, null) } }
            Box(
                Modifier.fillMaxSize().onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) { photosOpen = false; true } else false
                },
                contentAlignment = Alignment.BottomStart,
            ) {
                Carousel(photos, { it.id }, 150.dp, 85.dp, Modifier.padding(bottom = 8.dp), firstFocus = rowFr,
                    onClick = { i, _ -> state.open(Overlay.Viewer(ids.map { Asset(it, false, null) }, i, false)) }) {
                    NetImage(api.thumbUrl(it.id), Modifier.fillMaxSize(), 260)
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(200); runCatching { mapFr.requestFocus() } }
}

private val placePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color(0xE0FFFFFF).toArgb(); typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
}
private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color(0xD9FFFFFF).toArgb() }

/** Ortsnamen nach Größe; was sich überlappen würde, entfällt. */
private fun DrawScope.drawPlaces(p: Places, zoom: Zoom, sx: (Float) -> Float, sy: (Float) -> Float, pins: List<Offset>, sel: Offset, rowOpen: Boolean) {
    val taken = ArrayList<FloatArray>()
    val d = density
    for (o in pins) taken += floatArrayOf(o.x - 18 * d, o.y - 18 * d, o.x + 18 * d, o.y + 18 * d)
    taken += floatArrayOf(sel.x - 30 * d, sel.y - 30 * d, sel.x + 160 * d, sel.y + 30 * d)
    taken += floatArrayOf(0f, 0f, size.width, 70 * d)                    // Kopfzeile
    taken += floatArrayOf(0f, 0f, 66 * d, size.height)                   // Leiste links
    if (!rowOpen) taken += floatArrayOf(size.width - 210 * d, size.height - 80 * d, size.width, size.height) // Legende
    if (rowOpen) taken += floatArrayOf(0f, size.height - 120 * d, size.width, size.height) // Fotoreihe
    var shown = 0
    for (i in p.pop.indices) {
        if (p.pop[i] < zoom.minPop) break
        val x = sx(Geo.x(p.lon[i].toDouble())); val y = sy(Geo.y(p.lat[i].toDouble()))
        if (x < 0 || x > size.width || y < 0 || y > size.height) continue
        val fs = (if (p.pop[i] >= 1_000_000) 15f else if (p.pop[i] >= 200_000) 13f else if (p.pop[i] >= 50_000) 11.5f else 10f) * d
        placePaint.textSize = fs
        placePaint.isFakeBoldText = p.pop[i] >= 1_000_000
        val w = placePaint.measureText(p.names[i])
        val box = floatArrayOf(x - 4 * d, y - fs * 0.7f, x + 8 * d + w, y + fs * 0.7f)
        if (taken.any { box[0] < it[2] && it[0] < box[2] && box[1] < it[3] && it[1] < box[3] }) continue
        taken += box
        drawContext.canvas.nativeCanvas.drawCircle(x, y, 2.6f * d, dotPaint)
        drawContext.canvas.nativeCanvas.drawText(p.names[i], x + 7 * d, y + fs * 0.35f, placePaint)
        if (++shown >= 70) break
    }
}

/** Fertig gezeichnete Grundkarte mit Rand [ox]/[oy] (Pixel) für die Ansicht um ([cx], [cy]) bei [scale]. */
class BaseMap(val img: ImageBitmap, val cx: Float, val cy: Float, val scale: Float, val ox: Float, val oy: Float)

private fun renderBase(map: MapData, heat: HeatLayer, highlight: MapFeature?, zoom: Zoom, cx: Float, cy: Float, scale: Float, wPx: Float, hPx: Float, dens: Float): BaseMap {
    val ox = wPx * 0.25f; val oy = hPx * 0.25f
    val bw = (wPx + 2 * ox).toInt(); val bh = (hPx + 2 * oy).toInt()
    val img = ImageBitmap(bw, bh, ImageBitmapConfig.Rgb565)
    val detailed = zoom.ordinal >= Zoom.Region.ordinal
    val vx0 = cx - (wPx / 2f + ox) / scale; val vx1 = cx + (wPx / 2f + ox) / scale
    val vy0 = cy - (hPx * 0.42f + oy) / scale; val vy1 = cy + (hPx * 0.58f + oy) / scale
    fun inView(f: MapFeature) = f.world[2] >= vx0 && f.world[0] <= vx1 && f.world[3] >= vy0 && f.world[1] <= vy1
    val countries = (if (detailed) map.countries else map.countriesLow).features.filter(::inView)
    val lakes = (if (detailed) map.lakes else map.lakesLow).features.filter(::inView)
    CanvasDrawScope().draw(Density(dens), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(bw.toFloat(), bh.toFloat())) {
        drawRect(Color(0xFF0E1624))
        withTransform({
            translate(ox + wPx / 2f - cx * scale, oy + hPx * 0.42f - cy * scale)
            scale(scale, scale, Offset.Zero)
        }) {
            val px = 1f / scale
            for (f in countries) drawPath(f.path(true), Color(0xFF21252E))
            highlight?.let { drawPath(it.path(true), Color(0xFF303642)) }
            for (f in lakes) drawPath(f.path(true), Color(0xFF0E1624))
            if (detailed) for (f in map.rivers.features) if (inView(f)) drawPath(f.path(false), Color(0xFF284270), style = Stroke(1.6f * dens * px))
            if (zoom != Zoom.World) for (f in map.regions.features) if (inView(f)) drawPath(f.path(true), Color(0xFF353B48), style = Stroke(0.8f * dens * px))
            for (f in countries) drawPath(f.path(true), Color(0xFF66718A), style = Stroke(1.3f * dens * px))
            highlight?.let {
                drawPath(it.path(true), Color(0x4096AAC8), style = Stroke(7f * dens * px))
                drawPath(it.path(true), Color(0xFFEBF0F8), style = Stroke(2.2f * dens * px))
            }
        }
        // Wärmekarte fest mit der Grundkarte: so wandert sie beim Verschieben ruhig mit und zittert nicht
        val z = HeatLayer.zoomLevel(wPx / scale)
        val cell = 6f * dens
        val hb = heat.render(bw.toFloat(), bh.toFloat(), cell, HeatLayer.radiusDp(z) * dens, HeatLayer.intensity(z),
            { (it - cx) * scale + ox + wPx / 2f }, { (it - cy) * scale + oy + hPx * 0.42f })
        val off = heat.padCells * cell
        drawImage(
            hb.asImageBitmap(),
            dstOffset = IntOffset(-off.roundToInt(), -off.roundToInt()),
            dstSize = IntSize((heat.cellsW * cell).roundToInt(), (heat.cellsH * cell).roundToInt()),
            filterQuality = FilterQuality.Low,
        )
    }
    return BaseMap(img, cx, cy, scale, ox, oy)
}
