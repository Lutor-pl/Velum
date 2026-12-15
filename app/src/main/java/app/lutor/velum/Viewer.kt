// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.VideoSize
import android.view.TextureView
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout

private val THUMB_W = 100.dp
private val THUMB_H = 64.dp

/** Einzelbild mit Filmstreifen: Auswahl bleibt mittig, das gewählte Bild schwebt vergrößert. Dazu Diashow und Videos. */
@Composable
fun ViewerScreen(state: AppState, v: Overlay.Viewer, slideSeconds: Int, infoInit: Boolean = false) {
    val api = LocalApi.current ?: return
    val assets = v.assets
    // Am Rand weitere Monate nachladen (vorn voranstellen und die Position mitschieben)
    var loadingMore by remember(v) { mutableStateOf(false) }
    var index by remember(v) { mutableIntStateOf(v.start.coerceIn(0, assets.lastIndex)) }
    var playing by remember(v) { mutableStateOf(v.slideshow) }
    var ui by remember(v) { mutableStateOf(!v.slideshow) }
    // Info-Fenster rechts: bleibt offen, bis die Info-Taste wieder gedrückt wird, auch beim Blättern
    var info by remember { mutableStateOf(infoInit) }
    val infos = remember { mutableStateMapOf<String, AssetInfo>() }
    var lastKey by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(index, assets.size) {
        if (loadingMore) return@LaunchedEffect
        loadingMore = true
        try {
            if (index >= assets.size - 6) v.more?.invoke()
            if (index < 5) { val n = v.less?.invoke() ?: 0; if (n > 0) index += n }
        } finally { loadingMore = false }
    }
    // Fehlende Angaben (Datum, Ort, Video) vom Server nachladen – z. B. bei Bildern aus der Karte
    val details = remember(v) { mutableStateMapOf<String, Asset>() }
    LaunchedEffect(index) {
        val a = assets[index]
        if (a.takenAt == null && a.id !in details) runCatching { api.asset(a.id) }.getOrNull()?.let { details[a.id] = it }
    }
    val current = details[assets[index].id] ?: assets[index]
    LaunchedEffect(index, info) {
        if (!info) return@LaunchedEffect
        val id = assets[index].id
        AssetInfos.cache[id]?.let { infos[id] = it; return@LaunchedEffect }
        delay(150)   // beim schnellen Blättern nicht jedes Bild abfragen
        runCatching { api.info(id) }.getOrNull()?.let { AssetInfos.cache[id] = it; infos[id] = it }
    }
    val panelW by animateDpAsState(if (info) 324.dp else 0.dp, tween(300), label = "panel")
    var videoOn by remember(index) { mutableStateOf(playing && current.isVideo) }
    var videoPaused by remember(index) { mutableStateOf(false) }

    // Diashow: Fotos nach [slideSeconds], Videos bis zum Ende
    LaunchedEffect(playing, index, videoOn) {
        if (!playing || current.isVideo) return@LaunchedEffect
        delay(slideSeconds * 1000L)
        if (index < assets.lastIndex) index++ else playing = false
    }
    // Kacheln und Knöpfe nach 2 s ohne Tastendruck ausblenden – dann ist nur das Bild zu sehen
    val playFr = remember { FocusRequester() }
    var playFocused by remember { mutableStateOf(false) }
    LaunchedEffect(index) { state.viewerLastId = assets.getOrNull(index)?.id }
    // Protokoll: Zustand des Einzelbilds bei jeder Änderung
    LaunchedEffect(v) {
        androidx.compose.runtime.snapshotFlow { listOf(index, assets.size, ui, playFocused, info, videoOn, playing, state.viewerRail) }.collect {
            VLog.d("BILDANS", "${index + 1}/${assets.size} · ${assets.getOrNull(index)?.let { a -> (if (a.isVideo) "Video " else "Foto ") + a.id } ?: "?"}" +
                (if (ui) " · Leiste sichtbar" else " · Vollbild") + (if (playFocused) " · Play-Knopf gewählt" else "") +
                (if (info) " · Info offen" else "") + (if (videoOn) " · Video läuft" else "") + (if (playing) " · Diashow" else "") +
                (if (state.viewerRail) " · Häuschen" else ""))
        }
    }
    LaunchedEffect(lastKey, ui, playFocused) {
        // nicht ausblenden, solange der Play-Knopf eines Videos gewählt ist
        if (ui && !playFocused) { delay(2000); if (System.currentTimeMillis() - lastKey >= 1950 && !playFocused) ui = false }
    }

    // Filmstreifen gleich beim gewählten Foto beginnen – sonst gibt es dessen Kachel noch nicht, wenn der Fokus hin soll
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = (v.start - 3).coerceAtLeast(0))
    val density = LocalDensity.current
    val thumbPx = with(density) { THUMB_W.toPx() }
    LaunchedEffect(index) {
        val vw = strip.layoutInfo.viewportSize.width.takeIf { it > 0 } ?: with(density) { 960.dp.toPx() }.toInt()
        strip.animateScrollToItem(index, -((vw - thumbPx) / 2f).toInt())
    }
    val requesters = remember(v) { HashMap<Int, FocusRequester>() }
    // Beim Öffnen (auch als Diashow ohne Filmstreifen) den Fokus ins Bild holen – sonst landet er auf dem Häuschen
    // und ▼/◀/▶ kommen hier nie an
    val selfFr = remember { FocusRequester() }
    LaunchedEffect(v) { delay(60); if (!ui) runCatching { selfFr.requestFocus() } }
    var toRail by remember { mutableStateOf(false) }   // ▲ zum Häuschen
    // kleiner Pfeil beim Blättern im Vollbild (-1 links, 1 rechts)
    var flash by remember { mutableStateOf<Int?>(null) }
    var flashTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(flashTick) { if (flash != null) { delay(700); flash = null } }
    val slideFr = remember { FocusRequester() }
    LaunchedEffect(ui) {
        if (ui && !toRail) {
            // Kachel kann noch fehlen (Streifen rollt noch): mehrmals versuchen, sonst Fokus ins Bild statt ins Leere
            var done = false
            for (i in 0 until 12) { delay(if (i == 0) 80 else 60); done = runCatching { requesters[index]!!.requestFocus(); true }.getOrDefault(false); if (done) break }
            if (!done) runCatching { selfFr.requestFocus() }
        }
        // Filmstreifen blendet aus: Fokus ins Bild, nicht aufs Häuschen fallen lassen
        if (!ui && !state.viewerRail) runCatching { selfFr.requestFocus() }
    }
    LaunchedEffect(state.viewerRail, toRail) {
        if (state.viewerRail && toRail) { delay(80); runCatching { state.railFr.requestFocus() }; toRail = false }
    }
    // ▶ vom Häuschen führt zurück zum aktuellen Foto im Filmstreifen; beim Verlassen das Häuschen wieder verstecken
    // ▶ vom Häuschen: mit Filmstreifen zur aktuellen Kachel, ohne (Diashow) zurück ins Bild – nie ins Leere
    DisposableEffect(index, ui) {
        state.railRight = if (ui) requesters.getOrPut(index) { FocusRequester() } else selfFr
        onDispose { }
    }
    DisposableEffect(Unit) { state.railFallback = selfFr; onDispose { state.viewerRail = false; state.railRight = null; if (state.railFallback === selfFr) state.railFallback = null } }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onPreviewKeyEvent { e ->
                // Zurück immer durchlassen: ein Druck schließt das Einzelbild
                if (e.key == Key.Back || e.key == Key.Escape) return@onPreviewKeyEvent false
                lastKey = System.currentTimeMillis()
                // ▲ führt zum Häuschen links oben
                // ▲ vom Filmstreifen holt das Häuschen hervor (sonst ist es im Einzelbild versteckt)
                if (e.key == Key.DirectionUp && e.type == KeyEventType.KeyDown && ui) {
                    // bei einem Video zuerst auf den Play-Knopf, von dort weiter zum Häuschen; bei Fotos gleich zum Häuschen
                    if (current.isVideo && !videoOn && !playFocused) { runCatching { playFr.requestFocus() }; return@onPreviewKeyEvent true }
                    toRail = true; state.viewerRail = true; return@onPreviewKeyEvent true
                }
                // Tasten der Fernbedienung: Stop/Pause hält Diashow und Video an, Play setzt fort, Play/Pause wechselt
                if (e.type == KeyEventType.KeyDown) when (e.key) {
                    Key.Info -> { info = !info; return@onPreviewKeyEvent true }
                    Key.MediaStop, Key.MediaPause -> { playing = false; videoPaused = true; ui = true; return@onPreviewKeyEvent true }
                    Key.MediaPlay -> { if (videoOn) videoPaused = false else playing = true; return@onPreviewKeyEvent true }
                    Key.MediaPlayPause -> {
                        if (videoOn) videoPaused = !videoPaused else { playing = !playing; if (playing && current.isVideo) videoOn = true }
                        return@onPreviewKeyEvent true
                    }
                    else -> {}
                }
                // ▼ in der Diashow: anhalten und Filmstreifen zeigen, damit man selbst blättern kann
                if (e.key == Key.DirectionDown && e.type == KeyEventType.KeyDown && playing) {
                    playing = false; ui = true; return@onPreviewKeyEvent true
                }
                // Play-Knopf eines Videos gewählt: OK gehört ihm (startet das Video)
                if (playFocused && isOk(e.key)) return@onPreviewKeyEvent false
                // ▼ vom Play-Knopf: immer zur Kachel des aktuellen Videos – nicht zur Kachel, die zufällig unter der
                // Bildmitte liegt (am Anfang des Streifens wäre das einige Fotos weiter)
                if (playFocused && e.key == Key.DirectionDown) {
                    if (e.type == KeyEventType.KeyDown) { if (ui) runCatching { requesters[index]?.requestFocus() } else ui = true }
                    return@onPreviewKeyEvent true
                }
                if (!ui && e.type == KeyEventType.KeyDown) {
                    // OK bei laufendem Video: anhalten bzw. weiter
                    if (videoOn && isOk(e.key)) { videoPaused = !videoPaused; return@onPreviewKeyEvent true }
                    // Blättern im Vollbild: nur das Bild wechseln, kleiner Pfeil am Rand – der Filmstreifen kommt erst mit ▼
                    when (e.key) {
                        Key.DirectionLeft -> { if (index > 0) { index--; videoOn = false; flash = -1; flashTick++ }; return@onPreviewKeyEvent true }
                        Key.DirectionRight -> { if (index < assets.lastIndex) { index++; videoOn = false; flash = 1; flashTick++ }; return@onPreviewKeyEvent true }
                        // ▲ im Vollbild: bei einem Video zuerst auf den Play-Knopf, sonst (und von dort) zum Häuschen
                        Key.DirectionUp -> {
                            if (current.isVideo && !videoOn && !playFocused) runCatching { playFr.requestFocus() }
                            else { toRail = true; state.viewerRail = true }
                            return@onPreviewKeyEvent true
                        }
                        else -> {}
                    }
                    ui = true; return@onPreviewKeyEvent true
                }
                false
            }
            .focusRequester(selfFr)
            .focusable()
    ) {
        val screenW = LocalContext.current.resources.displayMetrics.widthPixels.coerceIn(1280, 3840)
        // Weicher Übergang: das alte Bild bleibt stehen, bis das neue geladen ist, dann wird überblendet
        // (sonst ginge die Blende ins Schwarze und das neue Bild ploppt danach auf)
        var shownId by remember(v) { mutableStateOf(current.id) }
        // Info-Fenster wechselt erst, wenn das neue Foto steht und seine Angaben geladen sind – dann weich überblenden
        var panelId by remember(v) { mutableStateOf(current.id) }
        LaunchedEffect(shownId, infos[shownId] != null, info) {
            if (infos[shownId] == null && info) delay(700)   // Angaben kommen nicht: trotzdem wechseln
            panelId = shownId
        }
        Box(Modifier.fillMaxSize()) {   // Foto bleibt in voller Größe, das Info-Fenster liegt darüber
        LaunchedEffect(current.id) {
            runCatching { withTimeout(2500) { Images.load(api.thumbUrl(current.id, true), api.headers, 1920) } }
            shownId = current.id
        }
        Crossfade(shownId, animationSpec = tween(800), label = "photo") { id ->
            Box(Modifier.fillMaxSize()) {
                NetImage(api.thumbUrl(id, true), Modifier.fillMaxSize(), 1920, ContentScale.Fit, Color.Black)
                // Originalqualität erst, wenn man gut eine Sekunde auf dem Foto bleibt (beim schnellen Blättern reicht die
                // scharfe Vorschau); blättert man vorher weiter, wird der Download abgebrochen
                var full by remember(id) { mutableStateOf(false) }
                LaunchedEffect(id) { delay(1000); full = true }
                if (full && !(assets.firstOrNull { it.id == id }?.isVideo ?: false))
                    NetImage(api.fullUrl(id), Modifier.fillMaxSize(), screenW, ContentScale.Fit, Color.Transparent, fade = true)
            }
        }
        if (current.isVideo && videoOn) VideoPlayer(api.videoUrl(current.id), api.headers, videoPaused) {
            videoOn = false
            if (playing && index < assets.lastIndex) index++ else playing = false
        }
        // Video: Play-Knopf in der Mitte – nur er startet das Video (beim Durchblättern läuft nichts von selbst)
        if (current.isVideo && !videoOn) {
            val ps by animateFloatAsState(if (playFocused) 1.12f else 1f, tween(140), label = "play")
            Box(
                Modifier.align(Alignment.Center)
                    .focusRequester(playFr)
                    .onFocusChanged { playFocused = it.isFocused }
                    .okKeys({ videoOn = true; ui = false })
                    .focusable()
                    .graphicsLayer { scaleX = ps; scaleY = ps }
                    .size(56.dp).clip(RoundedCornerShape(28.dp))
                    .background(if (playFocused) Color.White else C.glass)
                    .then(if (playFocused) Modifier.border(2.dp, Color.White, RoundedCornerShape(28.dp)) else Modifier),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.play, if (playFocused) Color(0xFF111111) else Color.White, 22.dp) }
        }
        }   // Bildfläche

        AnimatedVisibility(info, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 24.dp),
            enter = fadeIn(tween(250)) + slideInHorizontally(tween(300)) { it / 3 }, exit = fadeOut(tween(200)) + slideOutHorizontally(tween(250)) { it / 3 }) {
            AnimatedContent(
                panelId,
                transitionSpec = {
                    (fadeIn(tween(380, delayMillis = 120)) togetherWith fadeOut(tween(220)))
                        .using(SizeTransform(clip = false) { _, _ -> tween(350) })
                },
                contentAlignment = Alignment.TopEnd,
                label = "info",
            ) { id ->
                val a = details[id] ?: assets.firstOrNull { it.id == id } ?: current
                InfoPanel(a, infos[id], Modifier.width(290.dp))
            }
        }

        AnimatedVisibility(flash != null, Modifier.align(if ((flash ?: 1) < 0) Alignment.CenterStart else Alignment.CenterEnd),
            enter = fadeIn(tween(120)), exit = fadeOut(tween(300))) {
            Box(Modifier.padding(horizontal = 28.dp).size(44.dp).clip(RoundedCornerShape(22.dp)).background(C.glass), contentAlignment = Alignment.Center) {
                Icon(if ((flash ?: 1) < 0) Icons.left else Icons.right, Color.White, 16.dp)
            }
        }
        AnimatedVisibility(ui, enter = fadeIn(tween(200)), exit = fadeOut(tween(400))) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(230.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC0000000)))))
                // Oben links: Datum und Ort
                if (!info) Column(Modifier.padding(start = 100.dp, top = 24.dp).floating(RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp)).background(C.glass).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    T(current.takenAt?.long() ?: "Ohne Datum", 13.sp, weight = FontWeight.Bold)
                    val place = listOfNotNull(current.city, current.country).joinToString(", ")
                    T(listOfNotNull(current.takenAt?.toLocalTime()?.toString()?.take(5), place.ifBlank { null }).joinToString(" · "), 10.sp, C.text2)
                }
                Box(Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 32.dp + panelW).floating(RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp)).background(C.glass).padding(horizontal = 11.dp, vertical = 7.dp)) {
                    T("${index + 1} / ${assets.size}", 12.sp, weight = FontWeight.Medium)
                }
                Column(Modifier.align(Alignment.BottomStart).padding(bottom = 22.dp, end = panelW), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    LazyRow(
                        Modifier.fillMaxWidth(),
                        state = strip,
                        contentPadding = PaddingValues(horizontal = 36.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        itemsIndexed(assets, key = { _, a -> a.id }) { i, a ->
                            val fr = requesters.getOrPut(i) { FocusRequester() }
                            StripTile(a, i == index, fr, down = slideFr, onFocus = { if (index != i) { index = i; videoOn = false } },
                                onClick = { ui = false })   // Video startet nur über den Play-Knopf (▲)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(if (info) 90.dp else 260.dp)) {
                            T(if (current.isVideo) "VIDEO" else "FOTO", 8.5.sp, C.accent, FontWeight.Bold)
                        }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                            RoundButton(if (playing) Icons.pause else Icons.play, primary = true, fr = slideFr) {
                                playing = !playing
                                if (playing && current.isVideo) videoOn = true
                                if (playing) ui = false
                            }
                        }
                        Row(Modifier.width(if (info) 90.dp else 260.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            RoundButton(Icons.info, primary = info) { info = !info }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StripTile(a: Asset, selected: Boolean, fr: FocusRequester, down: FocusRequester? = null, onFocus: () -> Unit, onClick: () -> Unit) {
    val api = LocalApi.current ?: return
    var focused by remember { mutableStateOf(false) }
    val big = focused || selected
    val s by animateFloatAsState(if (big) 1.3f else 1f, tween(160), label = "strip")
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier
            .focusRequester(fr)
            .focusJump(down = down)   // ▼ immer auf den Play-Knopf der Diashow
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { VLog.d("FOKUS", "Vorschauleiste: ${a.id}"); onFocus() } }
            .okKeys(onClick)
            .focusable()
            .zIndex(if (big) 1f else 0f)   // gewählte Kachel liegt über beiden Nachbarn
            .graphicsLayer { scaleX = s; scaleY = s; alpha = if (big) 1f else 0.75f }
            .floating(shape, big)
            .size(THUMB_W, THUMB_H)
            .clip(shape)
            .then(if (big) Modifier.border(2.dp, Color.White, shape) else Modifier)
    ) {
        NetImage(api.thumbUrl(a.id), Modifier.fillMaxSize(), 220)
        if (a.isVideo) Icon(Icons.play, Color.White, 10.dp, Modifier.align(Alignment.Center))
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoPlayer(url: String, headers: Map<String, String>, paused: Boolean, onEnd: () -> Unit) {
    val ctx = LocalContext.current
    val end by rememberUpdatedState(onEnd)
    var ended by remember(url) { mutableStateOf(false) }   // am Ende Videofläche sofort weg – kein Verrutschen des letzten Bilds
    val player = remember(url) {
        val http = DefaultHttpDataSource.Factory().setDefaultRequestProperties(headers).setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(http)).build().apply {
            setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true
        }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(s: Int) { if (s == Player.STATE_ENDED) { ended = true; end() } }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    // TextureView statt SurfaceView: Die Videoschicht vieler TV-Chips (z. B. MediaTek) ignoriert die
    // Drehangabe von Handyvideos; über die Grafik gezeichnet wird die Drehung immer richtig angewandt.
    LaunchedEffect(player, paused) { player.playWhenReady = !paused }
    var size by remember(player) { mutableStateOf(player.videoSize) }
    DisposableEffect(player) {
        // nur echte Größen übernehmen: beim Ende meldet der Player 0 × 0, dann würde die Fläche ins Querformat springen
        val l = object : Player.Listener { override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0 && v.height > 0) size = v } }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    val ratio = if (size.width > 0 && size.height > 0) {
        val r = size.width * size.pixelWidthHeightRatio / size.height
        if (size.unappliedRotationDegrees % 180 != 0) 1f / r else r
    } else 16f / 9f
    Box(
        Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (!ended) AndroidView(
            factory = { TextureView(it).also { tv ->
                player.setVideoTextureView(tv)
                if (size.unappliedRotationDegrees != 0) tv.rotation = size.unappliedRotationDegrees.toFloat()
            } },
            update = { tv -> tv.rotation = size.unappliedRotationDegrees.toFloat() },
            modifier = Modifier.aspectRatio(ratio),
        )
    }
}
