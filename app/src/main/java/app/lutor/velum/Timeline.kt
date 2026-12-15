// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.focusProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Zoomstufen für „Alle Fotos“ – grob → fein, wie bei der Karte.
 * Jahr und Monat fassen Fotos zu Stapeln zusammen (je Monat bzw. je Tag), Woche und Tag zeigen einzelne Fotos.
 */
enum class TimeZoom(val label: String, val perRow: Int, val w: Dp, val h: Dp) {
    // Alle Stufen mit derselben Kachelgröße (6 pro Reihe) – nur der Inhalt ändert sich, nicht die Größe
    Year("Jahr", 7, 116.dp, 82.dp), Month("Monat", 7, 116.dp, 82.dp), Week("Woche", 7, 116.dp, 82.dp), Day("Tag", 7, 116.dp, 82.dp)
}

/** Eine Kachel: ein Foto oder ein Stapel (Tag bzw. Monat). */
private class Tile(
    val key: String,
    val bucket: String,
    val ids: List<String>,        // Fotos in diesem Stapel (bei noch nicht geladenen Monaten leer)
    val index: Int,               // Position des ersten Fotos im Monat
    val label: String? = null,
    val count: Int = 1,
    val video: Asset? = null,
) {
    val cover get() = ids.firstOrNull()
}

private sealed interface GridRow { val key: String }
private data class HeaderRow(override val key: String, val title: String, val big: Boolean, val year: Int) : GridRow
private class TileRow(override val key: String, val tiles: List<Tile>) : GridRow
private data class LoadingRow(override val key: String, val bucket: String) : GridRow

private val monthFmt = L10n.fmt("MMMM yyyy")
private val monthName = L10n.fmt("MMMM")
private val dayFmt = L10n.fmt("EEEE, d. MMMM")
private val dayShort = L10n.fmt("EE d.")
private val dm = L10n.fmt("d. MMM")

private fun dayTitle(d: LocalDate): String = when (ChronoUnit.DAYS.between(d, LocalDate.now())) {
    0L -> tr("Heute")
    1L -> tr("Gestern")
    else -> d.format(dayFmt)
}

private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

/** Fotoraster mit Zoomstufen Jahr / Monat / Woche / Tag: „Alle Fotos“, ein Album oder eine Person. */
@Composable
fun GridScreen(
    state: AppState, grid: Overlay.Grid,
    // nur für Vorschau-Tests: Daten ohne Server und Start-Zoomstufe
    preview: Pair<List<Bucket>, Map<String, List<Asset>>>? = null, startZoom: TimeZoom = TimeZoom.Day,
) {
    val api = LocalApi.current ?: return
    var buckets by remember(grid) { mutableStateOf(preview?.first) }
    val loaded = remember(grid) { mutableStateMapOf<String, List<Asset>>().apply { preview?.second?.let { putAll(it) } } }
    val scope = rememberCoroutineScope()
    LaunchedEffect(grid) {
        if (preview != null) return@LaunchedEffect
        buckets = runCatching { api.buckets(grid.filter) }.getOrDefault(emptyList())
        if (grid.autoPlay) {
            val all = runCatching { api.latest(grid.filter, 500) }.getOrDefault(emptyList())
            state.closeTop()
            if (all.isNotEmpty()) state.open(Overlay.Viewer(all, 0, true))
        }
    }
    val bs = buckets ?: return Centered("Lade Fotos …")
    if (grid.autoPlay) return Centered("Diashow wird vorbereitet …")
    if (bs.isEmpty()) return Centered("Keine Fotos")

    var zoom by remember(grid) { mutableStateOf(startZoom) }
    var zoomMode by remember { mutableStateOf(false) }
    var zoomPlus by remember { mutableStateOf(true) }
    var anchorId by remember(grid) { mutableStateOf<String?>(null) }      // Foto, auf dem man war
    var anchorBucket by remember(grid) { mutableStateOf(bs.first().key) } // sein Monat
    fun load(key: String) = scope.launch {
        if (loaded[key] == null) loaded[key] = runCatching { api.bucket(key, grid.filter) }.getOrDefault(emptyList())
    }

    val rows by remember(grid, zoom) { derivedStateOf { buildRows(bs, loaded, zoom) } }
    val listState = rememberLazyListState()
    val requesters = remember(grid) { HashMap<String, FocusRequester>() }
    val zoomFr = remember { FocusRequester() }
    val visibleYear by remember { derivedStateOf { rows.drop(listState.firstVisibleItemIndex).firstNotNullOfOrNull { (it as? HeaderRow)?.year } } }
    val years = remember(bs) { bs.map { it.year }.distinct() }
    val yearReq = remember(grid) { HashMap<Int, FocusRequester>() }
    fun yearFr(y: Int?): FocusRequester = yearReq.getOrPut((y?.takeIf { it in years.take(22) }) ?: years.first()) { FocusRequester() }

    fun matches(t: Tile) = (anchorId != null && anchorId in t.ids) || (t.ids.isEmpty() && t.bucket == anchorBucket) ||
        (zoom == TimeZoom.Year && t.bucket == anchorBucket) || (anchorId == null && t.bucket == anchorBucket)
    // zuletzt gewähltes Foto: Ziel für ◀ von der Jahresleiste und ▶ vom Häuschen (Fokus geht so nie verloren)
    var lastTile by remember(grid) { mutableStateOf<String?>(null) }
    // Kachel, von der aus das Einzelbild geöffnet wurde. Solange es offen ist (und kurz danach), zählen Fokuswechsel nicht:
    // Android setzt den Fokus beim Zurückkommen erst kurz auf irgendeine sichtbare Kachel – die soll nicht „gewählt“ werden.
    var openedTile by remember(grid) { mutableStateOf<String?>(null) }
    var restoring by remember(grid) { mutableStateOf(false) }
    fun lastFr(): FocusRequester? = lastTile?.let { requesters[it] }
    DisposableEffect(grid) { onDispose { state.railRight = null } }
    // Nach Zurück aus dem Einzelbild: Fokus wieder auf das Foto, von dem man kam (Zoomstufe bleibt erhalten)
    val isTop = state.overlays.lastOrNull().let { it == null || it == grid }
    LaunchedEffect(isTop) {
        if (!isTop) { restoring = true; return@LaunchedEffect }
        // Ziel: das Foto, bei dem man im Einzelbild aufgehört hat (sonst das, von dem aus man es geöffnet hat)
        val lastId = state.viewerLastId
        val target = lastId?.let { id -> rows.firstNotNullOfOrNull { r -> (r as? TileRow)?.tiles?.firstOrNull { id in it.ids }?.key } }
            ?: openedTile ?: lastTile
        rows.firstNotNullOfOrNull { r -> (r as? TileRow)?.tiles?.firstOrNull { it.key == target } }?.let { t ->
            anchorBucket = t.bucket; if (t.cover != null) anchorId = if (lastId != null && lastId in t.ids) lastId else t.cover
        }
        if (target == null) { restoring = false; return@LaunchedEffect }
        lastTile = target
        val at = rows.indexOfFirst { r -> r is TileRow && r.tiles.any { it.key == target } }
        if (at >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == at + 1 }) listState.scrollToItem(at.coerceAtLeast(0))
        // Kachel kann nach dem Rollen erst einen Moment später da sein: mehrmals versuchen
        for (i in 0 until 12) {
            delay(if (i == 0) 30 else 50)
            if (runCatching { requesters[target]!!.requestFocus(); true }.getOrDefault(false)) break
        }
        delay(60)
        restoring = false
        openedTile = null
    }
    var jump by remember(grid) { mutableIntStateOf(0) }
    var yearsShown by remember(grid) { mutableStateOf(false) }
    var yearPending by remember(grid) { mutableStateOf(false) }
    var yearHasFocus by remember(grid) { mutableStateOf(false) }      // Sprung über die Jahresleiste
    var jumped by remember(grid) { mutableIntStateOf(0) }
    // Nach jedem Zoom, Sprung (und am Anfang): zur gemerkten Stelle rollen und dort die Auswahl setzen
    LaunchedEffect(zoom, zoomMode, rows.size, jump) {
        if (zoomMode) { delay(60); runCatching { zoomFr.requestFocus() }; return@LaunchedEffect }
        val idx = rows.indexOfFirst { r -> r is TileRow && r.tiles.any(::matches) }
        if (idx < 0) {
            // Monat noch nicht geladen: hinrollen; sobald er da ist (rows.size ändert sich), geht es hier weiter
            val li = rows.indexOfFirst { it is LoadingRow && it.bucket == anchorBucket }
            if (li >= 0) { listState.scrollToItem(li.coerceAtLeast(0)); return@LaunchedEffect }
        }
        val row = if (idx >= 0) rows[idx] as TileRow else rows.firstOrNull { it is TileRow } as? TileRow ?: return@LaunchedEffect
        val t = row.tiles.firstOrNull(::matches) ?: row.tiles.first()
        val at = rows.indexOf(row)
        val force = jump != jumped
        jumped = jump
        // beim Sprung die Jahresüberschrift oben zeigen, sonst nur rollen, wenn die Reihe nicht zu sehen ist
        // beim Sprung: zu einem Monat die Monatsüberschrift oben zeigen, zu einem Tag die Tagesüberschrift
        val header = rows.subList(0, at).indexOfLast { it is HeaderRow && (it.big || anchorId != null) }.coerceAtLeast(0)
        if (force) listState.scrollToItem(header + 1)
        else if (listState.layoutInfo.visibleItemsInfo.none { it.index == at + 1 }) listState.scrollToItem(at.coerceAtLeast(0))
        delay(60)
        runCatching { requesters[t.key]?.requestFocus() }
    }
    DisposableEffect(Unit) { onDispose { state.railHidden = false } }
    LaunchedEffect(zoomMode) { state.railHidden = zoomMode }

    fun zoomTo(z: TimeZoom) { zoom = z }
    fun open(row: TileRow, t: Tile) {
        if (zoom == TimeZoom.Year || zoom == TimeZoom.Month) {
            // Ein Klick auf einen Monat (Jahresansicht) oder Tag (Monatsansicht) führt direkt in die Tagesansicht,
            // Fokus auf das erste Foto dieses Monats bzw. Tages
            anchorBucket = t.bucket
            anchorId = if (zoom == TimeZoom.Year) null else t.cover
            zoomTo(TimeZoom.Day)
            jump++
        } else {
            // Einzelbild über das ganze Album/alle Fotos: geladene Nachbarmonate gleich dazu, weitere beim Blättern
            val keys = bs.map { it.key }
            val pos = keys.indexOf(t.bucket)
            var lo = pos; while (lo > 0 && loaded[keys[lo - 1]] != null) lo--
            var hi = pos; while (hi < keys.lastIndex && loaded[keys[hi + 1]] != null) hi++
            val list = mutableStateListOf<Asset>()
            for (k in keys.subList(lo, pos)) list.addAll(loaded[k].orEmpty())
            val start = list.size + t.index
            for (k in keys.subList(pos, hi + 1)) list.addAll(loaded[k].orEmpty())
            suspend fun fetch(k: String) = loaded[k] ?: runCatching { api.bucket(k, grid.filter) }.getOrDefault(emptyList()).also { loaded[k] = it }
            val more: suspend () -> Int = {
                if (hi >= keys.lastIndex) 0 else { hi++; val a = fetch(keys[hi]); list.addAll(a); a.size }
            }
            val less: suspend () -> Int = {
                if (lo <= 0) 0 else { lo--; val a = fetch(keys[lo]); list.addAll(0, a); a.size }
            }
            openedTile = t.key; lastTile = t.key; restoring = true; state.viewerLastId = null
            state.open(Overlay.Viewer(list, start, false, more, less))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF14171E), C.bg))))
        LazyColumn(
            Modifier.fillMaxHeight(),
            state = listState,
            // Jahresleiste ist meist ausgeblendet: Platz für 7 Kacheln, etwas nach links gerückt
            contentPadding = PaddingValues(start = 72.dp, end = 24.dp, top = 30.dp, bottom = 80.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "title") {
                Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    T(if (grid.filter.albumId != null) "ALBUM" else if (grid.filter.personId != null) "PERSON" else "FOTOS", 8.5.sp, C.accent, FontWeight.Bold)
                    T(grid.title, 26.sp, weight = FontWeight.Bold, translate = grid.filter == TimelineFilter())
                }
            }
            items(rows, key = { it.key }) { row ->
                when (row) {
                    is HeaderRow -> T(row.title, if (row.big) 15.sp else 12.sp, if (row.big) Color.White else C.text2, if (row.big) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(top = if (row.big) 10.dp else 4.dp))
                    is LoadingRow -> {
                        LaunchedEffect(row.bucket) { load(row.bucket) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            repeat(zoom.perRow) { Box(Modifier.size(zoom.w, zoom.h).clip(RoundedCornerShape(6.dp)).background(Color(0xFF1C1F26))) }
                        }
                    }
                    is TileRow -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((i, t) in row.tiles.withIndex()) {
                            if (t.ids.isEmpty()) LaunchedEffect(t.bucket) { load(t.bucket) }   // Jahr: Titelbild des Monats nachladen
                            // Ränder: ganz links ◀ zum Häuschen, ganz rechts ▶ zur Jahresleiste – egal wie voll die Reihe ist
                            GridTile(t, zoom, requesters.getOrPut(t.key) { FocusRequester() },
                                left = if (i == 0) state.railFr else null,
                                onRightEdge = if (i == row.tiles.lastIndex) ({ yearsShown = true; yearPending = true }) else null,
                                onFocus = {
                                    if (!restoring || t.key == openedTile) {
                                        anchorBucket = t.bucket; if (t.cover != null) anchorId = t.cover
                                        lastTile = t.key; state.railRight = requesters[t.key]
                                    }
                                },
                                onClick = { open(row, t) },
                                onLong = { zoomMode = true; zoomPlus = zoom != TimeZoom.Day })
                        }
                    }
                }
            }
        }
        // Jahre am rechten Rand: erscheinen erst mit ▶ auf dem letzten Foto einer Reihe, OK springt zum Jahr,
        // verlässt man die Leiste, verschwindet sie wieder
        LaunchedEffect(yearsShown, yearPending) {
            if (yearsShown && yearPending) { delay(60); runCatching { yearFr(visibleYear).requestFocus() }; yearPending = false }
        }
        LaunchedEffect(yearsShown, yearHasFocus, yearPending) {
            if (yearsShown && !yearHasFocus && !yearPending) { delay(250); if (!yearHasFocus) yearsShown = false }
        }
        if (yearsShown) Column(
            Modifier.align(Alignment.TopEnd).padding(top = 70.dp, end = 28.dp).width(64.dp)
                .onFocusChanged { yearHasFocus = it.hasFocus }
                .floating(RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color(0xF21A1D24)).padding(vertical = 8.dp, horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            for (y in years.take(22)) YearTile(y, y == visibleYear, yearReq.getOrPut(y) { FocusRequester() }, left = lastFr()) {
                // erster Monat dieses Jahres: dorthin springen, ggf. nachladen, dann das erste Foto wählen
                bs.firstOrNull { it.year == y }?.let { b -> anchorBucket = b.key; anchorId = null; jump++ }
            }
        }
        Hint(
            if (zoomMode) "Zoom · ▲ ▼ wählen, OK zoomen · 1 s OK: zurück zu den Fotos" else "OK öffnen · 1 s OK: Zoom (${zoom.label})",
            Modifier.align(Alignment.TopCenter).padding(top = 20.dp),
        )
        // Zoom-Kacheln links, gleiche Bedienung wie auf der Karte
        if (zoomMode) Box(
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
                        if (next in TimeZoom.entries.indices) zoomTo(TimeZoom.entries[next])
                    },
                    onLongClick = { zoomMode = false },
                )
                .focusable()
        ) { ZoomControls(TimeZoom.entries.map { it.label }, zoom.ordinal, zoomPlus) }
    }
}

/** Zeilen je Zoomstufe. Monate, die noch nicht geladen sind, erscheinen als Platzhalter und laden beim Hinrollen. */
private fun buildRows(bs: List<Bucket>, loaded: Map<String, List<Asset>>, zoom: TimeZoom): List<GridRow> {
    val out = ArrayList<GridRow>()
    if (zoom == TimeZoom.Year) {
        for ((year, months) in bs.groupBy { it.year }) {
            out += HeaderRow("y$year", year.toString(), true, year)
            val tiles = months.map { b ->
                val list = loaded[b.key]
                Tile("Y${b.key}", b.key, list?.map { it.id }.orEmpty().take(3), 0, cap(LocalDate.of(b.year, b.month, 1).format(monthName)), b.count)
            }
            tiles.chunked(zoom.perRow).forEachIndexed { i, c -> out += TileRow("yr$year-$i", c) }
        }
        return out
    }
    for (b in bs) {
        out += HeaderRow("m${b.key}", cap(LocalDate.of(b.year, b.month, 1).format(monthFmt)), true, b.year)
        val list = loaded[b.key]
        if (list == null) { out += LoadingRow("l${b.key}", b.key); continue }
        val indexed = list.withIndex()
        when (zoom) {
            TimeZoom.Month -> {
                val tiles = indexed.groupBy { it.value.takenAt?.toLocalDate() }.map { (day, items) ->
                    Tile("M${b.key}$day", b.key, items.map { it.value.id }, items.first().index, day?.format(dayShort) ?: "–", items.size)
                }
                tiles.chunked(zoom.perRow).forEachIndexed { i, c -> out += TileRow("mr${b.key}$i", c) }
            }
            TimeZoom.Week -> {
                for ((week, items) in indexed.groupBy { it.value.takenAt?.toLocalDate()?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }) {
                    if (week != null) out += HeaderRow("w${b.key}$week", "Woche ${week.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)} · ${week.format(dm)} – ${week.plusDays(6).format(dm)}", false, b.year)
                    items.chunked(zoom.perRow).forEachIndexed { i, c ->
                        out += TileRow("wr${b.key}$week$i", c.map { Tile("P${it.value.id}${b.key}", b.key, listOf(it.value.id), it.index, video = it.value.takeIf { a -> a.isVideo }) })
                    }
                }
            }
            else -> {
                for ((day, items) in indexed.groupBy { it.value.takenAt?.toLocalDate() }) {
                    if (day != null) out += HeaderRow("d${b.key}$day", dayTitle(day), false, b.year)
                    items.chunked(zoom.perRow).forEachIndexed { i, c ->
                        out += TileRow("dr${b.key}$day$i", c.map { Tile("P${it.value.id}${b.key}", b.key, listOf(it.value.id), it.index, video = it.value.takeIf { a -> a.isVideo }) })
                    }
                }
            }
        }
    }
    return out
}

@Composable
private fun GridTile(t: Tile, zoom: TimeZoom, fr: FocusRequester, left: FocusRequester? = null, onRightEdge: (() -> Unit)? = null, onFocus: () -> Unit, onClick: () -> Unit, onLong: () -> Unit) {
    val api = LocalApi.current ?: return
    var focused by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) 1.08f else 1f, tween(140), label = "g")
    val shape = RoundedCornerShape(6.dp)
    val stack = zoom == TimeZoom.Year || zoom == TimeZoom.Month
    Column {
        Box(
            Modifier
                .focusRequester(fr)
                .focusJump(left = left)
                // letztes Foto der Reihe: ▶ holt die Jahresleiste hervor
                .onPreviewKeyEvent { e ->
                    if (onRightEdge != null && e.key == Key.DirectionRight && e.type == KeyEventType.KeyDown) { onRightEdge(); true } else false
                }
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) { VLog.d("FOKUS", "Raster ${zoom.name}: Kachel ${t.index + 1} · ${t.ids.firstOrNull()}"); onFocus() } }
                .okKeys(onClick, onLong)
                .focusable()
                .graphicsLayer { scaleX = s; scaleY = s }
                .size(zoom.w, zoom.h)
        ) {
            // Stapel: zwei dezent angedeutete Fotos knapp dahinter; das Vorschaubild selbst bleibt immer gleich groß
            if (stack && t.count > 1) {
                Box(Modifier.matchParentSize().graphicsLayer { translationX = 5f * density; translationY = -5f * density }
                    .clip(shape).background(Color(0xFF22252C)).border(0.5.dp, Color(0x1AFFFFFF), shape))
                Box(Modifier.matchParentSize().graphicsLayer { translationX = 2.5f * density; translationY = -2.5f * density }
                    .clip(shape).background(Color(0xFF2B2F37)).border(0.5.dp, Color(0x26FFFFFF), shape))
            }
            Box(
                Modifier.matchParentSize()
                    .floating(shape, focused).clip(shape)
                    .then(if (focused) Modifier.border(2.dp, Color.White, shape) else Modifier)
            ) {
                NetImage(t.cover?.let { api.thumbUrl(it) }, Modifier.fillMaxSize(), if (zoom == TimeZoom.Day) 300 else 200)
                t.video?.let { v ->
                    Row(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).clip(RoundedCornerShape(7.dp)).background(C.tile).padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.play, Color.White, 7.dp)
                        v.duration?.let { T(" " + shortDuration(it), 8.sp, weight = FontWeight.Medium) }
                    }
                }
                if (stack) Box(Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(7.dp)).background(C.tile).padding(horizontal = 5.dp, vertical = 1.dp)) {
                    T(t.count.toString(), 8.sp, weight = FontWeight.Bold)
                }
            }
        }
        if (t.label != null) T(t.label, 9.5.sp, if (focused) Color.White else C.text3, if (focused) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(top = 5.dp).width(zoom.w))
    }
}

@Composable
private fun YearTile(y: Int, current: Boolean, fr: FocusRequester, left: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .focusRequester(fr)
            .focusJump(left = left)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) VLog.d("FOKUS", "Jahresleiste: $y") }
            .okKeys(onClick)
            .focusable()
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) Color.White else Color.Transparent)
            .padding(vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        T(y.toString(), 10.sp, if (focused) Color(0xFF111111) else if (current) C.accent else C.text3, if (focused || current) FontWeight.Bold else FontWeight.Normal)
    }
}

/** „0:00:10.123“ → „0:10“ */
fun shortDuration(d: String): String {
    val p = d.substringBefore('.').split(':').mapNotNull { it.toIntOrNull() }
    if (p.size != 3) return d
    return if (p[0] > 0) "%d:%02d:%02d".format(p[0], p[1], p[2]) else "%d:%02d".format(p[1], p[2])
}
