// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

// ---------- Farben und Grundbausteine ----------

object C {
    val bg = Color(0xFF0B0D12)
    val tile = Color(0xE016181E)
    val glass = Color(0xE6000000)          // schwarzes Rauchglas, 10 % durchsichtig
    val glassEdge = Color(0x1AFFFFFF)
    val tileOn = Color(0xF22C303A)
    val accent = Color(0xFFF5A524)
    val avatar = Color(0xFFE8622C)
    val text2 = Color(0xD9FFFFFF)
    val text3 = Color(0xA6FFFFFF)
}

val LocalApi = compositionLocalOf<ImmichApi?> { null }

@Composable
fun T(
    text: String,
    size: TextUnit = 13.sp,
    color: Color = Color.White,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    lineHeight: TextUnit = TextUnit.Unspecified,
    translate: Boolean = true,   // false bei Namen aus Immich (Alben, Personen), die nie übersetzt werden dürfen
) = BasicText(
    if (translate) L10n.tr(text) else text, modifier,
    style = TextStyle(color = color, fontSize = size, fontWeight = weight, lineHeight = lineHeight),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

/** Uhr oben rechts wie im Amoenus Launcher. */
@Composable
fun Clock(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000); now = LocalDateTime.now() } }
    val f = remember { L10n.fmt("EEEE d   HH:mm") }
    T(now.format(f), 15.sp, C.text2, FontWeight.Medium, modifier)
}

// ---------- Tasten: kurzes und langes OK (1 s) ----------

private const val LONG_PRESS_MS = 1_000L

fun isOk(k: Key) = k == Key.DirectionCenter || k == Key.Enter || k == Key.NumPadEnter

/** Kurzer und langer OK-Druck, selbst gemessen (Fernbedienungen schicken nicht immer Wiederholungen). */
fun Modifier.okKeys(onClick: () -> Unit, onLongClick: (() -> Unit)? = null): Modifier = composed {
    val scope = rememberCoroutineScope()
    val click by rememberUpdatedState(onClick)
    val long by rememberUpdatedState(onLongClick)
    var timer by remember { mutableStateOf<Job?>(null) }
    var down by remember { mutableStateOf(false) }
    var fired by remember { mutableStateOf(false) }
    onPreviewKeyEvent { e ->
        if (!isOk(e.key)) return@onPreviewKeyEvent false
        when (e.type) {
            KeyEventType.KeyDown -> if (e.nativeKeyEvent.repeatCount == 0) {
                down = true; fired = false
                timer?.cancel()
                val l = long
                if (l != null) timer = scope.launch { delay(LONG_PRESS_MS); fired = true; l() }
            }
            KeyEventType.KeyUp -> {
                timer?.cancel(); timer = null
                if (down && !fired) click()
                down = false; fired = false
            }
        }
        true
    }
}

/** Schwebender Schatten wie bei den Kacheln im Launcher. */
fun Modifier.floating(shape: Shape, strong: Boolean = false) =
    shadow(if (strong) 18.dp else 10.dp, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)

// ---------- Leiste links: schwebende Kacheln ----------

enum class Page(val label: String, val icon: ImageVector) {
    Start("Start", Icons.home), Photos("Alle Fotos", Icons.photos), Albums("Alben", Icons.albums),
    People("Personen", Icons.people), Places("Orte", Icons.place), Shared("Geteilte Alben", Icons.share),
    Search("Suche", Icons.search), Settings("Einstellungen", Icons.settings)
}

@Composable
fun Rail(
    current: Page, initial: String, onSelect: (Page) -> Unit, modifier: Modifier = Modifier, onAvatar: (() -> Unit)? = null,
    entry: FocusRequester = remember { FocusRequester() }, rightOf: () -> FocusRequester? = { null },
    initiallyOpen: Boolean = false,   // nur für Vorschau-Tests
    showAvatar: Boolean = true,       // Benutzerkreis nur auf der Startseite
    onLeave: () -> Unit = {},         // Fokus hat die Leiste verlassen (z. B. Häuschen im Einzelbild wieder verstecken)
    fallbackRight: () -> FocusRequester? = { null },   // falls das Ziel rechts gerade nicht da ist (z. B. Vorschauleiste ausgeblendet)
) {
    val requesters = remember { Page.entries.associateWith { FocusRequester() } }
    var inRail by remember { mutableStateOf(false) }
    var avatarFocused by remember { mutableStateOf(false) }
    Column(modifier.padding(start = 14.dp, top = 20.dp)) {
        val s by animateFloatAsState(if (avatarFocused) 1.12f else 1f, tween(140), label = "avatar")
        if (showAvatar) Box(
            Modifier
                .then(if (onAvatar != null) Modifier.onFocusChanged { avatarFocused = it.isFocused }.okKeys(onAvatar).focusable() else Modifier)
                .scale(s).floating(CircleShape, avatarFocused).size(32.dp).clip(CircleShape).background(C.avatar)
                .then(if (avatarFocused) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            T(initial, 14.sp, weight = FontWeight.Medium)
        }
        Spacer(Modifier.height(if (showAvatar) 100.dp else 132.dp))
        // Zugeklappt nur das Häuschen; OK klappt das ganze Menü auf. Auswahl, Zurück oder Verlassen der Leiste klappt es zu.
        var open by remember { mutableStateOf(initiallyOpen) }
        // Zuklappen erst, wenn der Fokus wirklich draußen ist – beim Aufklappen ist er kurz weg (Kachel wird ersetzt)
        LaunchedEffect(open, inRail) { if (open && !inRail) { kotlinx.coroutines.delay(250); if (!inRail) open = false } }
        var wasIn by remember { mutableStateOf(false) }
        LaunchedEffect(inRail) {
            if (inRail) wasIn = true
            else if (wasIn) { kotlinx.coroutines.delay(300); if (!inRail) { wasIn = false; onLeave() } }
        }
        LaunchedEffect(open) {
            kotlinx.coroutines.delay(30)
            runCatching { if (open) requesters[Page.Start]!!.requestFocus() else if (inRail) entry.requestFocus() }   // aufgeklappt: Fokus oben auf Start
        }
        Column(
            Modifier
                // zugeklappt steht das Häuschen links mittig (an der Stelle der Personen-Kachel)
                .padding(top = if (open) 0.dp else (32.dp + 6.dp) * Page.People.ordinal)
                .focusGroupEnter(if (open) requesters[Page.Start]!! else entry)
                .onFocusChanged { inRail = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    if (open && e.key == Key.Back && e.type == KeyEventType.KeyDown) { open = false; true } else false
                },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (open) for (p in Page.entries) RailTile(p, p == current, inRail, requesters[p]!!, showLabel = false) { open = false; onSelect(p) }   // nur Symbole, ohne Beschriftung
            else RailTile(Page.Start, current == Page.Start, inRail, entry, showLabel = false, rightOf = rightOf, fallback = fallbackRight) { open = true }
        }
    }
}

@Composable
private fun RailTile(
    p: Page, isCurrent: Boolean, inRail: Boolean, fr: FocusRequester, showLabel: Boolean = true,
    rightOf: (() -> FocusRequester?)? = null, fallback: () -> FocusRequester? = { null }, onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)   // rund (mit Beschriftung: Pille)
    val s by animateFloatAsState(if (focused) 1.06f else 1f, tween(140), label = "rail")
    Row(
        Modifier
            .focusRequester(fr)
            // ▶/▼: Ziel erst beim Druck nachschlagen (es kann sich geändert haben), sonst Ersatzziel – nie hängen bleiben
            .then(if (rightOf == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || (e.key != Key.DirectionRight && e.key != Key.DirectionDown)) return@onPreviewKeyEvent false
                val ok = runCatching { rightOf()!!.requestFocus(); true }.getOrDefault(false) ||
                    runCatching { fallback()!!.requestFocus(); true }.getOrDefault(false)
                ok
            })
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) VLog.d("FOKUS", "Menü: ${p.label}") }
            .okKeys(onClick)
            .focusable()
            .graphicsLayer { scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
            .floating(shape, focused)
            .clip(shape)
            .background(if (focused) Color.White else if (isCurrent && !inRail) Color(0xF0101114) else C.glass)
            .then(if (focused) Modifier else Modifier.border(1.dp, C.glassEdge, shape))
            .height(32.dp)
            .padding(horizontal = if (focused && showLabel) 9.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (focused && showLabel) 14.dp else 32.dp), contentAlignment = Alignment.Center) {
            Icon(p.icon, if (focused) Color(0xFF111111) else if (isCurrent) Color.White else Color(0xB3FFFFFF), 13.dp)
            if (isCurrent && !inRail && !focused) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp).size(3.dp).clip(CircleShape).background(C.accent))
        }
        if (focused && showLabel) {
            Spacer(Modifier.width(8.dp))
            T(p.label, 11.sp, Color(0xFF111111), FontWeight.Bold)
            Spacer(Modifier.width(5.dp))
        }
    }
}

// ---------- Knöpfe, Chips, Banner ----------

@Composable
fun RoundButton(icon: ImageVector, primary: Boolean = false, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) 1.12f else 1f, tween(140), label = "btn")
    val bg = when { focused -> Color.White; primary -> Color(0xE6FFFFFF); else -> C.glass }
    Box(
        Modifier
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) VLog.d("FOKUS", "Knopf ${Icons.nameOf(icon)}") }
            .okKeys(onClick)
            .focusable()
            .scale(s)
            .floating(CircleShape, focused)
            .size(32.dp).clip(CircleShape).background(bg)
            .then(if (focused || primary) Modifier else Modifier.border(1.dp, C.glassEdge, CircleShape)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, if (focused || primary) Color(0xFF111111) else Color.White, 13.dp) }
}

@Composable
fun Chip(text: String) {
    Row(
        Modifier.floating(RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)).background(C.tile).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(4.dp).clip(CircleShape).background(C.accent))
        Spacer(Modifier.width(5.dp))
        T(L10n.tr(text).uppercase(L10n.locale), 8.5.sp, weight = FontWeight.Bold)
    }
}

/** Punkte unter dem Banner; die Zahl folgt der Zahl der Einträge, höchstens [max]. */
@Composable
fun Dots(count: Int, current: Int, max: Int = 30) {
    val n = count.coerceAtMost(max)
    if (n <= 1) return
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until n) Box(
            Modifier.height(4.dp).width(if (i == current.coerceAtMost(n - 1)) 17.dp else 4.dp).clip(CircleShape)
                .background(if (i == current.coerceAtMost(n - 1)) Color.White else Color(0x66FFFFFF))
        )
    }
}

/** Großes Banner links oben: Chip, Titel, Zeile darunter, Beschreibung, Knöpfe. */
@Composable
fun Hero(chip: String, title: String, meta: String, desc: String? = null, buttons: @Composable () -> Unit = {}, footer: @Composable () -> Unit = {}) {
    Column(Modifier.width(490.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Chip(chip)
        T(title, 38.sp, weight = FontWeight.Bold, maxLines = 2, lineHeight = 40.sp, translate = false)
        T(meta, 13.sp, C.text2)
        if (desc != null) T(desc, 12.sp, Color(0xA6FFFFFF), maxLines = 2, lineHeight = 18.sp, modifier = Modifier.width(380.dp))
        Row(Modifier.padding(top = 9.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
        footer()
    }
}

/** Ganzflächiges Hintergrundbild mit Abdunklung links und unten, sanft überblendet. */
@Composable
fun Backdrop(url: String?) {
    Crossfade(url, animationSpec = tween(450), label = "bg") { u ->
        NetImage(u, Modifier.fillMaxSize(), width = 1280, placeholder = C.bg)
    }
    Box(
        Modifier.fillMaxSize().background(
            Brush.horizontalGradient(0f to Color(0xD1080A0E), 0.4f to Color(0x8C080A0E), 0.75f to Color(0x0D080A0E))
        )
    )
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xEB080A0E))))
}

// ---------- Karussell: Auswahl bleibt in der Mitte ----------

/**
 * Hält das gewählte Element in der Mitte. Am Anfang und Ende der Reihe kann die Liste nicht weiter
 * rollen – dann wandert die Auswahl bis an den Rand, genau wie gewünscht.
 */
@OptIn(ExperimentalFoundationApi::class)
private val CenterSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - (containerSize - size) / 2f
}

/** Wird diese Seite wieder die oberste (z. B. nach Zurück aus einem Album), den Fokus auf [fr] setzen. */
@Composable
fun RefocusWhenTop(state: AppState, fr: FocusRequester, memory: RowMemory? = null) {
    val isTop = state.overlays.isEmpty()
    // Ziel beim Öffnen festhalten: beim Zurückkommen setzt Android den Fokus erst kurz woandershin
    var saved by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(isTop) {
        if (!isTop) { saved = memory?.fr; memory?.locked = true; return@LaunchedEffect }
        val target = saved ?: fr
        for (i in 0 until 12) {
            kotlinx.coroutines.delay(if (i == 0) 120 else 50)
            if (runCatching { target.requestFocus(); true }.getOrDefault(false)) break
            if (i == 11) runCatching { fr.requestFocus() }
        }
        kotlinx.coroutines.delay(60)
        memory?.locked = false
    }
}

/** Merkt sich die zuletzt gewählte Kachel einer Seite (nach Zurück wieder dort statt auf der ersten). */
class RowMemory { var fr: FocusRequester? = null; var locked = false }

/** Das Häuschen links – Ziel für ◀ von der ersten Kachel einer Reihe. */
val LocalRailFr = androidx.compose.runtime.staticCompositionLocalOf<FocusRequester?> { null }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> Carousel(
    items: List<T>,
    key: (T) -> Any,
    itemWidth: Dp,
    itemHeight: Dp,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    shape: Shape = RoundedCornerShape(8.dp),
    focusScale: Float = 1.16f,
    startPadding: Dp = 100.dp,
    firstFocus: FocusRequester? = null,
    memory: RowMemory? = null,
    up: FocusRequester? = null,           // ▲ von jeder Kachel: direkt auf den Play-Knopf im Banner (nicht zum Häuschen)
    onFocus: (Int, T) -> Unit = { _, _ -> },
    onClick: (Int, T) -> Unit = { _, _ -> },
    onLongClick: ((Int, T) -> Unit)? = null,
    label: (@Composable (T, Boolean) -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    val railFr = LocalRailFr.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides CenterSpec) {
        LazyRow(
            modifier,
            state = state,
            contentPadding = PaddingValues(start = startPadding, end = 36.dp, top = 18.dp, bottom = 18.dp),
            // Platz, damit die vergrößerte Kachel die Nachbarn nicht überdeckt
            horizontalArrangement = Arrangement.spacedBy(itemWidth * (focusScale - 1f) / 2f + 6.dp),
        ) {
            itemsIndexed(items, key = { _, it -> key(it) }) { i, item ->
                var focused by remember { mutableStateOf(false) }
                val ownFr = remember { FocusRequester() }
                val s by animateFloatAsState(if (focused) focusScale else 1f, tween(160), label = "tile")
                Column(Modifier.width(itemWidth)) {
                    Box(
                        Modifier
                            .then(if (i == 0 && firstFocus != null) Modifier.focusRequester(firstFocus) else Modifier)
                            .then(if (memory != null) Modifier.focusRequester(ownFr) else Modifier)
                            // erste Kachel: ◀ führt immer zum Häuschen, nicht zu Knöpfen darüber
                            .then(if (i == 0) Modifier.focusJump(left = railFr) else Modifier)
                            .focusJump(up = up)
                            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { VLog.d("FOKUS", "Reihe: Kachel ${i + 1} von ${items.size}"); if (memory != null && !memory.locked) memory.fr = ownFr; onFocus(i, item) } }
                            .okKeys({ onClick(i, item) }, onLongClick?.let { l -> { l(i, item) } })
                            .focusable()
                            .zIndex(if (focused) 1f else 0f)   // gewählte Kachel liegt über den Nachbarn
                            .graphicsLayer { scaleX = s; scaleY = s; alpha = if (focused) 1f else 0.82f }
                            .floating(shape, focused)
                            .size(itemWidth, itemHeight)
                            .clip(shape)
                            .then(if (focused) Modifier.border(2.5.dp, Color.White, shape) else Modifier)
                    ) { content(item) }
                    if (label != null) Box(Modifier.padding(top = if (focused) 14.dp else 7.dp)) { label(item, focused) }
                }
            }
        }
    }
}

@Composable
fun RowTitle(text: String) = T(text, 14.sp, weight = FontWeight.Medium, modifier = Modifier.padding(start = 100.dp))

@Composable
fun Centered(text: String, sub: String? = null) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        T(text, 18.sp, weight = FontWeight.Medium)
        if (sub != null) T(sub, 12.sp, C.text3, modifier = Modifier.padding(top = 6.dp), maxLines = 3)
    }
}

fun Modifier.fullWidth() = fillMaxWidth()

/** Wie lange etwas her ist, für Erinnerungen. */
fun yearsAgo(year: Int): String {
    val d = LocalDateTime.now().year - year
    return tr(if (d == 1) "Vor 1 Jahr" else "Vor ${abs(d)} Jahren")
}

private val dateFmt = L10n.fmt("EEEE, d. MMMM yyyy")
private val shortFmt = L10n.fmt("d. MMMM yyyy")
fun java.time.OffsetDateTime.long(): String = format(dateFmt)
fun java.time.OffsetDateTime.short(): String = format(shortFmt)
fun range(a: java.time.OffsetDateTime?, b: java.time.OffsetDateTime?): String = when {
    a == null && b == null -> ""
    a == null || b == null || a.toLocalDate() == b.toLocalDate() -> (a ?: b)!!.short()
    else -> "${a.short()} – ${b.short()}"
}
/** Zeitraum einer Erinnerung: „11. Dezember – 16. Dezember 2024“ bzw. ein einzelner Tag. */
fun memoryDates(m: Memory): String? {
    val a = m.assets.firstNotNullOfOrNull { it.takenAt }?.toLocalDate() ?: return null
    val b = m.assets.lastOrNull { it.takenAt != null }?.takenAt?.toLocalDate() ?: a
    return if (a == b) m.assets.first { it.takenAt != null }.takenAt!!.long()
    else "${a.format(L10n.fmt("d. MMMM"))} – ${b.format(L10n.fmt("d. MMMM yyyy"))}"
}

fun fotos(n: Int) = tr(if (n == 1) "1 Foto" else "${String.format(L10n.locale, "%,d", n)} Fotos")

// ---------- Zoom-Kacheln (Karte und Alle Fotos) ----------

/** Schwebende + / − Kacheln mit Stufenanzeige. [levels] grob → fein; oben steht die feinste Stufe. */
@Composable
fun ZoomControls(levels: List<String>, current: Int, plus: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        ZoomTile(Icons.plus, plus)
        Column(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            for (i in levels.indices.reversed()) Row(Modifier.height(13.dp), verticalAlignment = Alignment.CenterVertically) {
                val on = i == current
                Box(Modifier.height(4.dp).width(if (on) 14.dp else 5.dp).clip(CircleShape).background(if (on) Color.White else Color(0x59FFFFFF)))
                Spacer(Modifier.width(5.dp))
                T(levels[i], 8.5.sp, if (on) Color.White else Color(0x8CFFFFFF), if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
        ZoomTile(Icons.minus, !plus)
    }
}

@Composable
private fun ZoomTile(icon: ImageVector, on: Boolean) {
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier.scale(if (on) 1.12f else 1f).floating(shape, on).size(32.dp).clip(shape).background(if (on) Color.White else C.tile),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, if (on) Color(0xFF111111) else Color(0xCCFFFFFF), 13.dp) }
}

/** Hinweis oben in der Mitte, z. B. für den Zoom-Modus. */
@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Box(modifier.floating(RoundedCornerShape(11.dp)).clip(RoundedCornerShape(11.dp)).background(C.tile).padding(horizontal = 11.dp, vertical = 5.dp)) {
        T(text, 10.sp, weight = FontWeight.Medium)
    }
}

// ---------- Hintergrund „Gletscher“ (wie im Amoenus Launcher) ----------

private fun glow(x: Float, y: Float, radius: Float, color: Color, alpha: Float): Brush = object : androidx.compose.ui.graphics.ShaderBrush() {
    override fun createShader(size: androidx.compose.ui.geometry.Size): androidx.compose.ui.graphics.Shader {
        val stops = List(8) { it / 7f }
        return androidx.compose.ui.graphics.RadialGradientShader(
            center = androidx.compose.ui.geometry.Offset(x * size.width, y * size.height),
            radius = radius * size.width,
            colors = stops.map { t -> color.copy(alpha = alpha * (kotlin.math.exp(-4f * t * t) * (1f - t * t))) },
            colorStops = stops,
        )
    }
}

private val GlacierLayers = listOf(
    Brush.verticalGradient(listOf(Color(0xFF0A1820), Color(0xFF12303A))),
    glow(0.75f, 0.10f, 0.55f, Color(0xFF8ED8E8), 0.40f),
    glow(0.15f, 0.95f, 0.50f, Color(0xFF4FA8C8), 0.40f),
    glow(0.95f, 0.85f, 0.30f, Color(0xFFDDF4FA), 0.18f),
)

/** Hintergrund für Anmeldung, „Wer schaut gerade?“ und Benutzer anlegen. */
fun Modifier.glacier(): Modifier = GlacierLayers.fold(this) { m, b -> m.background(b) }

// ---------- Fenster in der Mitte (wie im Amoenus Launcher auf festem Hintergrund) ----------

private val WindowShape = RoundedCornerShape(16.dp)

/** Formular ohne Fenster: oben mittig, so hoch, dass die Felder über der Bildschirmtastatur sichtbar bleiben. */
@Composable
fun TopForm(width: Dp, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.padding(top = 30.dp).width(width),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** Dunkles Graphit-Fenster mit feiner heller Kante, mittig auf dem Bildschirm. */
@Composable
fun CenterWindow(width: Dp, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(width).floating(WindowShape, true).clip(WindowShape).background(Color(0xE62A2C30))
                .border(1.dp, Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x12FFFFFF))), WindowShape)
                .padding(horizontal = 26.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = content,
        )
    }
}
