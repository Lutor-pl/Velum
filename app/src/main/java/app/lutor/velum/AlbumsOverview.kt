// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay

/** Alle Alben als Raster (Knopf mit den vier Quadraten auf „Alben“ und „Geteilte Alben“). */
@Composable
fun AlbumsOverview(state: AppState, ov: Overlay.Albums) {
    val api = LocalApi.current ?: return
    val albums = ov.albums
    if (albums.isEmpty()) return Centered("Keine Alben")
    var cur by remember(ov) { mutableIntStateOf(0) }
    val requesters = remember(ov) { HashMap<Int, FocusRequester>() }
    val grid = rememberLazyGridState()
    val isTop = state.overlays.lastOrNull() === ov
    // beim Öffnen und nach Zurück aus einem Album: Fokus auf die zuletzt gewählte Kachel
    LaunchedEffect(isTop) {
        if (!isTop) return@LaunchedEffect
        for (i in 0 until 10) { delay(if (i == 0) 120 else 60); if (runCatching { requesters.getOrPut(cur) { FocusRequester() }.requestFocus(); true }.getOrDefault(false)) break }
    }
    DisposableEffect(cur, isTop) { if (isTop) state.railRight = requesters.getOrPut(cur) { FocusRequester() }; onDispose { } }
    val a = albums[cur.coerceIn(0, albums.lastIndex)]
    Backdrop(a.coverId?.let { api.thumbUrl(it, true) })
    Column(Modifier.fillMaxSize()) {
        // Kopf: Name und Angaben des gewählten Albums – die Kacheln selbst bleiben ohne Beschriftung
        Column(Modifier.padding(start = 100.dp, top = 40.dp, bottom = 6.dp)) {
            Chip(ov.title)
            T(a.name, 24.sp, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp), translate = false)
            val who = if (a.shared) (if (a.ownedByMe) "geteilt mit ${a.members.joinToString(", ").ifBlank { "–" }}" else "von ${a.ownerName.ifBlank { "–" }}") else null
            T(listOfNotNull(fotos(a.count), range(a.start, a.end).ifBlank { null }, who).joinToString(" · "), 12.sp, C.text2, modifier = Modifier.padding(top = 3.dp))
            T("${cur + 1} / ${albums.size}", 10.sp, C.text3, modifier = Modifier.padding(top = 2.dp))
        }
        LazyVerticalGrid(
            GridCells.FixedSize(150.dp),
            state = grid,
            contentPadding = PaddingValues(start = 100.dp, end = 36.dp, top = 16.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(albums, key = { _, it -> it.id }) { i, al ->
                var focused by remember { mutableStateOf(false) }
                val s by animateFloatAsState(if (focused) 1.1f else 1f, tween(160), label = "album")
                val shape = RoundedCornerShape(8.dp)
                val railFr = LocalRailFr.current
                Box(
                    Modifier
                        .focusRequester(requesters.getOrPut(i) { FocusRequester() })
                        // erste Spalte: ◀ führt zum Häuschen
                        .then(if (i % 5 == 0) Modifier.focusJump(left = railFr) else Modifier)
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) { cur = i; VLog.d("FOKUS", "Übersicht: Kachel ${i + 1}") } }
                        .okKeys({ state.open(Overlay.Grid(al.name, TimelineFilter(albumId = al.id))) })
                        .focusable()
                        .zIndex(if (focused) 1f else 0f)
                        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (focused) 1f else 0.82f }
                        .floating(shape, focused)
                        .size(150.dp, 84.dp)
                        .clip(shape)
                        .then(if (focused) Modifier.border(2.5.dp, Color.White, shape) else Modifier)
                ) { NetImage(al.coverId?.let { api.thumbUrl(it) }, Modifier.fillMaxSize(), 320) }
            }
        }
    }
}

/** Alle Personen als Raster mit runden Kacheln (Knopf mit den vier Quadraten auf „Personen“). */
@Composable
fun PeopleOverview(state: AppState, ov: Overlay.People) {
    val api = LocalApi.current ?: return
    val people = ov.people
    if (people.isEmpty()) return Centered("Keine Personen")
    var cur by remember(ov) { mutableIntStateOf(0) }
    val requesters = remember(ov) { HashMap<Int, FocusRequester>() }
    val isTop = state.overlays.lastOrNull() === ov
    LaunchedEffect(isTop) {
        if (!isTop) return@LaunchedEffect
        for (i in 0 until 10) { delay(if (i == 0) 120 else 60); if (runCatching { requesters.getOrPut(cur) { FocusRequester() }.requestFocus(); true }.getOrDefault(false)) break }
    }
    DisposableEffect(cur, isTop) { if (isTop) state.railRight = requesters.getOrPut(cur) { FocusRequester() }; onDispose { } }
    val p = people[cur.coerceIn(0, people.lastIndex)]
    val name = p.name.ifBlank { tr("Unbenannt") }
    var cover by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(p.id) {
        delay(350)
        cover = runCatching { api.latest(TimelineFilter(personId = p.id), 1).firstOrNull()?.let { api.thumbUrl(it.id, true) } }.getOrNull()
    }
    Backdrop(cover)
    val cols = 7
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 100.dp, top = 40.dp, bottom = 6.dp)) {
            Chip("Personen")
            T(name, 24.sp, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp), translate = false)
            T("Alle Fotos mit ${if (p.name.isBlank()) "dieser Person" else p.name}", 12.sp, C.text2, modifier = Modifier.padding(top = 3.dp))
            T("${cur + 1} / ${people.size}", 10.sp, C.text3, modifier = Modifier.padding(top = 2.dp))
        }
        LazyVerticalGrid(
            GridCells.Fixed(cols),
            contentPadding = PaddingValues(start = 100.dp, end = 36.dp, top = 16.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(people, key = { _, it -> it.id }) { i, x ->
                var focused by remember { mutableStateOf(false) }
                val s by animateFloatAsState(if (focused) 1.12f else 1f, tween(160), label = "person")
                val railFr = LocalRailFr.current
                Box(contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Box(
                        Modifier
                            .focusRequester(requesters.getOrPut(i) { FocusRequester() })
                            .then(if (i % cols == 0) Modifier.focusJump(left = railFr) else Modifier)
                            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { cur = i; VLog.d("FOKUS", "Übersicht: Kachel ${i + 1}") } }
                            .okKeys({ state.open(Overlay.Grid(x.name.ifBlank { tr("Unbenannt") }, TimelineFilter(personId = x.id))) })
                            .focusable()
                            .zIndex(if (focused) 1f else 0f)
                            .graphicsLayer { scaleX = s; scaleY = s; alpha = if (focused) 1f else 0.82f }
                            .floating(CircleShape, focused)
                            .size(90.dp)
                            .clip(CircleShape)
                            .then(if (focused) Modifier.border(2.5.dp, Color.White, CircleShape) else Modifier)
                    ) { NetImage(api.personThumbUrl(x.id), Modifier.fillMaxSize(), 200) }
                }
            }
        }
    }
}

/** Alle Erinnerungen als Raster (Knopf mit den vier Quadraten auf der Startseite). */
@Composable
fun MemoriesOverview(state: AppState, ov: Overlay.Memories) {
    val api = LocalApi.current ?: return
    val list = ov.memories
    if (list.isEmpty()) return Centered("Keine Erinnerungen")
    var cur by remember(ov) { mutableIntStateOf(0) }
    val requesters = remember(ov) { HashMap<Int, FocusRequester>() }
    val isTop = state.overlays.lastOrNull() === ov
    LaunchedEffect(isTop) {
        if (!isTop) return@LaunchedEffect
        for (i in 0 until 10) { delay(if (i == 0) 120 else 60); if (runCatching { requesters.getOrPut(cur) { FocusRequester() }.requestFocus(); true }.getOrDefault(false)) break }
    }
    DisposableEffect(cur, isTop) { if (isTop) state.railRight = requesters.getOrPut(cur) { FocusRequester() }; onDispose { } }
    val m = list[cur.coerceIn(0, list.lastIndex)]
    Backdrop(api.thumbUrl(m.assets.first().id, true))
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 100.dp, top = 40.dp, bottom = 6.dp)) {
            Chip("Erinnerungen")
            T(yearsAgo(m.year), 24.sp, weight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            T(listOfNotNull(m.assets.first().takenAt?.long(), m.assets.firstNotNullOfOrNull { it.city }, fotos(m.assets.size)).joinToString(" · "), 12.sp, C.text2, modifier = Modifier.padding(top = 3.dp))
            T("${cur + 1} / ${list.size}", 10.sp, C.text3, modifier = Modifier.padding(top = 2.dp))
        }
        LazyVerticalGrid(
            GridCells.FixedSize(150.dp),
            contentPadding = PaddingValues(start = 100.dp, end = 36.dp, top = 16.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            itemsIndexed(list, key = { _, it -> it.id }) { i, mem ->
                var focused by remember { mutableStateOf(false) }
                val s by animateFloatAsState(if (focused) 1.1f else 1f, tween(160), label = "memory")
                val shape = RoundedCornerShape(8.dp)
                val railFr = LocalRailFr.current
                Box(
                    Modifier
                        .focusRequester(requesters.getOrPut(i) { FocusRequester() })
                        .then(if (i % 5 == 0) Modifier.focusJump(left = railFr) else Modifier)
                        .onFocusChanged { focused = it.isFocused; if (it.isFocused) { cur = i; VLog.d("FOKUS", "Übersicht: Kachel ${i + 1}") } }
                        .okKeys({ state.open(Overlay.Viewer(mem.assets, 0, false)) })
                        .focusable()
                        .zIndex(if (focused) 1f else 0f)
                        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (focused) 1f else 0.82f }
                        .floating(shape, focused)
                        .size(150.dp, 84.dp)
                        .clip(shape)
                        .then(if (focused) Modifier.border(2.5.dp, Color.White, shape) else Modifier)
                ) { NetImage(api.thumbUrl(mem.assets.first().id), Modifier.fillMaxSize(), 320) }
            }
        }
    }
}

