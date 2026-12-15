// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Eingabefeld für die Fernbedienung: erst eine normale Kachel (▲/▼ gehen weiter), OK öffnet die Tastatur.
 * So springt die Tastatur nicht schon beim Darüberfahren auf, und der Fokus bleibt nie im Feld hängen.
 */
@Composable
fun Field(hint: String, value: String, onChange: (String) -> Unit, type: KeyboardType, modifier: Modifier = Modifier, secret: Boolean = false, width: androidx.compose.ui.unit.Dp? = null) {
    var outer by remember { mutableStateOf(false) }
    var inner by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val innerFr = remember { FocusRequester() }
    val outerFr = remember { FocusRequester() }
    val focused = outer || inner
    val shape = RoundedCornerShape(9.dp)
    LaunchedEffect(editing) {
        if (editing) { runCatching { innerFr.requestFocus() }; keyboard?.show() }
    }
    fun leave(dir: androidx.compose.ui.focus.FocusDirection?) {
        keyboard?.hide(); editing = false
        if (dir != null) focusManager.moveFocus(dir) else runCatching { outerFr.requestFocus() }
    }
    Box(
        modifier
            .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
            .focusRequester(outerFr)
            .onFocusChanged { outer = it.isFocused }
            .okKeys({ editing = true })
            .focusable()
            .clip(shape)
            .background(if (focused) Color(0x38FFFFFF) else Color(0x14FFFFFF))
            .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color(0x33FFFFFF), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) T(hint, 13.sp, C.text3)
        BasicTextField(
            value, onChange,
            Modifier.fillMaxWidth()
                .focusRequester(innerFr)
                .focusProperties { canFocus = editing }
                .onFocusChanged { inner = it.isFocused; if (!it.isFocused && editing) editing = false }
                .onPreviewKeyEvent { e ->
                    if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.key) {
                        androidx.compose.ui.input.key.Key.DirectionDown -> { leave(androidx.compose.ui.focus.FocusDirection.Down); true }
                        androidx.compose.ui.input.key.Key.DirectionUp -> { leave(androidx.compose.ui.focus.FocusDirection.Up); true }
                        androidx.compose.ui.input.key.Key.DirectionCenter, androidx.compose.ui.input.key.Key.Enter -> { keyboard?.show(); true }
                        else -> false
                    }
                },
            singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
            cursorBrush = SolidColor(C.accent),
            keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next),
            // „Weiter“ auf der Tastatur: Tastatur zu und zum nächsten Feld
            keyboardActions = KeyboardActions(onNext = { leave(androidx.compose.ui.focus.FocusDirection.Next) }, onDone = { leave(androidx.compose.ui.focus.FocusDirection.Down) }),
            visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        )
    }
}

@Composable
fun TextButton(text: String, fr: FocusRequester? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) { VLog.rootFocus(true); VLog.d("FOKUS", "Knopf „$text“") } }
            .okKeys(onClick)
            .focusable()
            .floating(shape, focused)
            .clip(shape)
            .background(if (focused) Color.White else C.tile)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) { T(text, 13.sp, if (focused) Color(0xFF111111) else Color.White, FontWeight.Bold) }
}

@Composable
fun ConnectionError(msg: String, onRetry: () -> Unit, onSettings: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    CenterWindow(460.dp) {
        T("Keine Verbindung zum Server", 20.sp, weight = FontWeight.Bold)
        T(msg, 11.sp, C.text3, modifier = Modifier.padding(bottom = 10.dp), maxLines = 3)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("Erneut versuchen", first, onRetry)
            TextButton("Zugangsdaten ändern", onClick = onSettings)
        }
    }
}

// ---------- Startseite: nur Erinnerungen ----------

@Composable
fun HomeScreen(state: AppState) {
    val api = LocalApi.current ?: return
    val data = state.data
    // Datum jede Minute prüfen: bleibt die App über Nacht offen (Standby), kommen morgens die neuen Erinnerungen
    var today by remember { mutableStateOf(java.time.LocalDate.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); today = java.time.LocalDate.now() } }
    LaunchedEffect(api, today) {
        if (data.memories == null || data.memoriesDay != today) {
            data.memoriesDay = today
            data.memories = runCatching { api.memories(today) }.getOrDefault(emptyList())
            data.recent = null
        }
        if (data.memories.isNullOrEmpty() && data.recent == null) data.recent = runCatching { api.latest(TimelineFilter(), 30) }.getOrDefault(emptyList())
    }
    val memories = data.memories ?: return Centered("Lade Erinnerungen …")
    var cur by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(memories.isNotEmpty()) { delay(150); runCatching { first.requestFocus() } }
    val mem = remember { RowMemory() }
    RefocusWhenTop(state, first, mem)   // nach Zurück: wieder auf der zuletzt gewählten Kachel
    // ▶ vom Häuschen führt zur ersten Erinnerungskachel unten, nicht zu Play; Play erst mit ▲
    DisposableEffect(first) { state.homeRight = first; onDispose { if (state.homeRight === first) state.homeRight = null } }

    if (memories.isEmpty()) {
        val recent = data.recent ?: return Centered("Lade Fotos …")
        var i by remember { mutableIntStateOf(0) }
        val a = recent.getOrNull(i)
        Backdrop(a?.let { api.thumbUrl(it.id, true) })
        Box(Modifier.padding(start = 100.dp, top = 76.dp)) {
            Hero("Heute", "Keine Erinnerungen", "Für heute gibt es keine Erinnerungen – hier sind deine neuesten Fotos.")
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
            Carousel(recent, { it.id }, 150.dp, 84.dp, Modifier.padding(bottom = 20.dp), firstFocus = first, memory = mem,
                onFocus = { idx, _ -> i = idx }, onClick = { idx, _ -> state.open(Overlay.Viewer(recent, idx, false)) }) {
                NetImage(api.thumbUrl(it.id), Modifier.fillMaxSize(), 420)
            }
        }
        return
    }
    val m = memories[cur.coerceIn(0, memories.lastIndex)]
    val playFr = remember { FocusRequester() }
    Backdrop(api.thumbUrl(m.assets.first().id, true))
    Box(Modifier.padding(start = 100.dp, top = 76.dp)) {
        val place = m.assets.firstNotNullOfOrNull { it.city }
        Hero(
            chip = if (m.day == null || m.day == today) "Erinnerung · Heute" else "Erinnerung · ${m.day.format(L10n.fmt("d. MMMM"))}",
            title = yearsAgo(m.year),
            meta = listOfNotNull(m.assets.first().takenAt?.long(), place, fotos(m.assets.size)).joinToString(" · "),
            desc = "Was an diesem Tag passiert ist – als Diashow mit sanftem Überblenden oder Bild für Bild.",
            buttons = {
                RoundButton(Icons.play, primary = true, fr = playFr) { state.open(Overlay.Viewer(m.assets, 0, true)) }
                RoundButton(Icons.grid) { state.open(Overlay.Memories(memories)) }   // alle Erinnerungen als Raster
            },
            footer = { Box(Modifier.padding(top = 4.dp)) { Dots(memories.size, cur) } },
        )
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Carousel(memories, { it.id }, 150.dp, 84.dp,   // gleiche Größe wie Alben und Geteilte Alben
            Modifier.padding(bottom = 22.dp), firstFocus = first, memory = mem, up = playFr,
            onFocus = { i, _ -> cur = i }, onClick = { _, it -> state.open(Overlay.Viewer(it.assets, 0, false)) }) {   // Kachel: durchblättern, keine Diashow
            NetImage(api.thumbUrl(it.assets.first().id), Modifier.fillMaxSize(), 420)
        }
    }
}

// ---------- Alben ----------

@Composable
fun AlbumsScreen(state: AppState) {
    val api = LocalApi.current ?: return
    val me = state.me ?: return
    LaunchedEffect(api) { if (state.data.albums == null) state.data.albums = runCatching { api.albums(me) }.getOrDefault(emptyList()) }
    val albums = state.data.albums ?: return Centered("Lade Alben …")
    if (albums.isEmpty()) return Centered("Noch keine Alben", "Alben legst du in Immich an.")
    CollectionPage(state, "Album", "Alben", albums, { it.id }, { it.coverId?.let { c -> api.thumbUrl(c, true) } },
        title = { it.name }, meta = { listOf(fotos(it.count), range(it.start, it.end)).filter(String::isNotBlank).joinToString(" · ") },
        thumb = { it.coverId?.let { c -> api.thumbUrl(c) } },
        sub = { fotos(it.count) },
        open = { state.open(Overlay.Grid(it.name, TimelineFilter(albumId = it.id))) },
        play = { a -> state.open(Overlay.Grid(a.name, TimelineFilter(albumId = a.id), autoPlay = true)) },
        overview = { state.open(Overlay.Albums("Alben", albums)) })
}

/** Seite mit großem Banner und Karussell darunter (Alben, Personen …). */
@Composable
fun <T> CollectionPage(
    state: AppState, chip: String, rowTitle: String, items: List<T>, key: (T) -> Any, backdrop: (T) -> String?,
    title: (T) -> String, meta: (T) -> String, thumb: (T) -> String?, sub: (T) -> String?,
    open: (T) -> Unit, play: (T) -> Unit,
    overview: (() -> Unit)? = null,   // Knopf mit den vier Quadraten: alle Einträge als Raster
) {
    var cur by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    val mem = remember { RowMemory() }
    RefocusWhenTop(state, first, mem)   // nach Zurück: wieder auf der zuletzt gewählten Kachel
    val it = items[cur.coerceIn(0, items.lastIndex)]
    val playFr = remember { FocusRequester() }
    Backdrop(backdrop(it))
    Box(Modifier.padding(start = 100.dp, top = 76.dp)) {
        Hero(chip, title(it), meta(it), buttons = {
            RoundButton(Icons.play, primary = true, fr = playFr) { play(it) }
            RoundButton(Icons.grid) { if (overview != null) overview() else open(it) }
        })
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        RowTitle(rowTitle)
        Carousel(items, key, 150.dp, 84.dp, Modifier.padding(bottom = 8.dp), firstFocus = first, memory = mem, up = playFr,   // gleiche Größe wie Geteilte Alben
            onFocus = { i, _ -> cur = i }, onClick = { _, x -> open(x) },
        ) { x -> NetImage(thumb(x), Modifier.fillMaxSize(), 420) }   // ohne Beschriftung: der Name steht groß im Banner
    }
}

// ---------- Personen ----------

@Composable
fun PeopleScreen(state: AppState) {
    val api = LocalApi.current ?: return
    LaunchedEffect(api) { if (state.data.people == null) state.data.people = runCatching { api.people() }.getOrDefault(emptyList()) }
    val people = state.data.people ?: return Centered("Lade Personen …")
    if (people.isEmpty()) return Centered("Keine Personen erkannt", "Die Gesichtserkennung läuft in Immich auf dem Server.")
    var cur by remember { mutableIntStateOf(0) }
    val p = people[cur.coerceIn(0, people.lastIndex)]
    var cover by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(p.id) {
        delay(350) // erst laden, wenn die Auswahl kurz stehen bleibt
        cover = runCatching { api.latest(TimelineFilter(personId = p.id), 1).firstOrNull()?.let { api.thumbUrl(it.id, true) } }.getOrNull()
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    val mem = remember { RowMemory() }
    RefocusWhenTop(state, first, mem)   // nach Zurück: wieder auf der zuletzt gewählten Kachel
    Backdrop(cover)
    val playFr = remember { FocusRequester() }
    val name = p.name.ifBlank { tr("Unbenannt") }
    Box(Modifier.padding(start = 100.dp, top = 76.dp)) {
        Hero("Person", name, "Alle Fotos mit ${if (p.name.isBlank()) "dieser Person" else p.name}", buttons = {
            RoundButton(Icons.play, primary = true, fr = playFr) { state.open(Overlay.Grid(name, TimelineFilter(personId = p.id), autoPlay = true)) }
            RoundButton(Icons.grid) { state.open(Overlay.People(people)) }   // alle Personen als Raster
        })
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        RowTitle("Personen")
        Carousel(people, { it.id }, 90.dp, 90.dp, Modifier.padding(bottom = 10.dp), shape = CircleShape, firstFocus = first, memory = mem, up = playFr,
            onFocus = { i, _ -> cur = i }, onClick = { _, x -> state.open(Overlay.Grid(x.name.ifBlank { tr("Unbenannt") }, TimelineFilter(personId = x.id))) },
        ) { x -> NetImage(api.personThumbUrl(x.id), Modifier.fillMaxSize(), 200) }   // ohne Namen darunter: der Name steht groß im Banner
    }
}

// ---------- Geteilte Alben ----------

@Composable
fun SharedScreen(state: AppState) {
    val api = LocalApi.current ?: return
    val me = state.me ?: return
    LaunchedEffect(api) { if (state.data.albums == null) state.data.albums = runCatching { api.albums(me) }.getOrDefault(emptyList()) }
    val all = state.data.albums ?: return Centered("Lade Alben …")
    val withMe = all.filter { it.shared && !it.ownedByMe }
    val byMe = all.filter { it.shared && it.ownedByMe }
    if (withMe.isEmpty() && byMe.isEmpty()) return Centered("Keine geteilten Alben", "Hier erscheinen Alben, die du teilst oder die mit dir geteilt wurden.")
    var cur by remember { mutableStateOf((withMe + byMe).first()) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    val mem = remember { RowMemory() }
    RefocusWhenTop(state, first, mem)   // nach Zurück: wieder auf der zuletzt gewählten Kachel
    Backdrop(cur.coverId?.let { api.thumbUrl(it, true) })
    val playFr = remember { FocusRequester() }
    fun who(a: Album) = if (a.ownedByMe) "geteilt mit ${a.members.joinToString(", ").ifBlank { "–" }}" else "von ${a.ownerName.ifBlank { "–" }}"
    Box(Modifier.padding(start = 100.dp, top = 56.dp)) {
        Hero(if (cur.ownedByMe) "Von mir geteilt" else "Mit mir geteilt", cur.name, "${who(cur)} · ${fotos(cur.count)}", buttons = {
            RoundButton(Icons.play, primary = true, fr = playFr) { state.open(Overlay.Grid(cur.name, TimelineFilter(albumId = cur.id), autoPlay = true)) }
            RoundButton(Icons.grid) { state.open(Overlay.Albums("Geteilte Alben", withMe + byMe)) }
        })
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
        for ((title, list) in listOf("Mit mir geteilt" to withMe, "Von mir geteilt" to byMe)) {
            if (list.isEmpty()) continue
            RowTitle(title)
            // nur die obere Reihe springt mit ▲ zum Play-Knopf; die untere geht normal nach oben in die erste Reihe
            Carousel(list, { it.id }, 150.dp, 84.dp, firstFocus = if (list === (if (withMe.isNotEmpty()) withMe else byMe)) first else null, memory = mem,
                up = if (list === (if (withMe.isNotEmpty()) withMe else byMe)) playFr else null,
                onFocus = { _, a -> cur = a }, onClick = { _, a -> state.open(Overlay.Grid(a.name, TimelineFilter(albumId = a.id))) },
            ) { a -> NetImage(a.coverId?.let { api.thumbUrl(it) }, Modifier.fillMaxSize(), 320) }
        }
        Spacer(Modifier.height(6.dp))
    }
}

// ---------- Suche ----------

@Composable
fun SearchScreen(state: AppState) {
    val api = LocalApi.current ?: return
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Asset>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
    val mem = remember { RowMemory() }
    RefocusWhenTop(state, first, mem)   // nach Zurück: wieder auf der zuletzt gewählten Kachel
    Column(Modifier.fillMaxSize().padding(top = 70.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.padding(start = 100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Suche")
            T("Was suchst du?", 30.sp, weight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Field("z. B. Sonnenuntergang am Strand", q, { q = it }, KeyboardType.Text, Modifier.focusRequester(first), width = 520.dp)
                TextButton(if (busy) "Suche …" else "Suchen") {
                    if (q.isBlank() || busy) return@TextButton
                    busy = true
                    scope.launch { results = runCatching { api.search(q) }.getOrDefault(emptyList()); busy = false }
                }
            }
        }
        val r = results
        if (r != null) {
            if (r.isEmpty()) T("Nichts gefunden.", 13.sp, C.text3, modifier = Modifier.padding(start = 100.dp))
            else Carousel(r, { it.id }, 210.dp, 118.dp, onClick = { i, _ -> state.open(Overlay.Viewer(r, i, false)) }) {
                NetImage(api.thumbUrl(it.id), Modifier.fillMaxSize(), 420)
            }
        }
    }
}

object BuildConfigInfo { var version = "" }
