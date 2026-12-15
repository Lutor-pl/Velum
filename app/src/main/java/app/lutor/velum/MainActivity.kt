// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Images.init(this)
        val accounts = Accounts(this)
        BuildConfigInfo.version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
        VLog.init(this)
        VLog.d("START", "Velum ${BuildConfigInfo.version} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}")
        setContent { App(accounts) { VLog.d("ENDE", "Velum verlassen"); Images.trim(all = true); finish() } }
    }

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        VLog.key(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        VLog.d("SPEICHER", "System verlangt Freigabe (Stufe $level)")
        when {
            level >= TRIM_MEMORY_UI_HIDDEN -> Images.trim(all = true)
            level >= TRIM_MEMORY_RUNNING_LOW -> Images.trim(all = false)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Images.trim(all = true)
    }
}

/** Was gerade über der Seite liegt: Einzelbild/Diashow oder ein Fotoraster (Album, Person). */
/** Kurzname fürs Protokoll (ohne Album- oder Personennamen). */
fun Overlay.logName(): String = when (this) {
    is Overlay.Viewer -> "Einzelbild (${assets.size} Elemente${if (slideshow) ", Diashow" else ""})"
    is Overlay.Albums -> "Übersicht Alben (${albums.size})"
    is Overlay.People -> "Übersicht Personen (${people.size})"
    is Overlay.Memories -> "Übersicht Erinnerungen (${memories.size})"
    else -> this::class.simpleName ?: "Ebene"
}

sealed interface Overlay {
    /**
     * Einzelbild. [more]/[less] laden bei Bedarf den nächsten bzw. vorherigen Monat nach (hängen an die Liste an
     * bzw. stellen voran und geben die Zahl der neuen Fotos zurück) – so lässt sich ein ganzes Album durchblättern.
     */
    data class Viewer(
        val assets: List<Asset>, val start: Int, val slideshow: Boolean,
        val more: (suspend () -> Int)? = null, val less: (suspend () -> Int)? = null,
    ) : Overlay
    data class Grid(val title: String, val filter: TimelineFilter, val autoPlay: Boolean = false) : Overlay
    /** Alle Alben als Raster („Alben“ bzw. „Geteilte Alben“). */
    data class Albums(val title: String, val albums: List<Album>) : Overlay
    /** Alle Erinnerungen als Raster. */
    data class Memories(val memories: List<Memory>) : Overlay
    /** Alle Personen als Raster. */
    data class People(val people: List<Person>) : Overlay
}

/** Ablauf beim Start: Einrichten → (Wer schaut gerade? → PIN) → Verbinden → App. */
sealed interface Phase {
    data object Setup : Phase
    data object Picker : Phase
    data class Connecting(val account: Account) : Phase
    data class Offline(val account: Account, val message: String) : Phase
    data object Ready : Phase
}

class AppState(val accounts: Accounts) {
    var phase by mutableStateOf<Phase>(Phase.Setup)
    var account by mutableStateOf<Account?>(null)
    var api by mutableStateOf<ImmichApi?>(null)
    var me by mutableStateOf<Me?>(null)
    var page by mutableStateOf(Page.Start)
    var overlays by mutableStateOf(listOf<Overlay>())
    var railHidden by mutableStateOf(false)
    /** Das Häuschen links – von überall per Fokus erreichbar (◀ am Rand, ▲ im Einzelbild). */
    val railFr = FocusRequester()
    /** Wohin ▶ vom Häuschen führt (z. B. erste Erinnerungskachel); null = nächstes Element rechts. */
    var railRight: FocusRequester? = null
    var railFallback: FocusRequester? = null
    /** Zuletzt im Einzelbild angezeigtes Foto: nach Zurück steht der Fokus im Raster genau dort. */
    var viewerLastId: String? = null
    /** ▶ vom Häuschen auf der Startseite: erste Erinnerungskachel. */
    var homeRight: FocusRequester? = null
    /** Im Einzelbild ist das Häuschen versteckt; ▲ vom Filmstreifen holt es hervor. */
    var viewerRail by mutableStateOf(false)
    var userMenu by mutableStateOf(false)
    val data = DataCache()

    fun open(o: Overlay) { overlays = overlays + o }
    fun closeTop() { overlays = overlays.dropLast(1) }

    fun start() {
        phase = when {
            !accounts.hasServer || accounts.list.isEmpty() -> Phase.Setup
            accounts.needsPicker -> Phase.Picker
            else -> Phase.Connecting(accounts.main!!)
        }
    }

    /** Abmelden bzw. Benutzer wechseln: zurück zu „Wer schaut gerade?“. */
    fun signOut() {
        api = null; me = null; account = null; data.clear(); Images.clear()
        overlays = emptyList(); page = Page.Start; userMenu = false; railHidden = false
        start()
    }

    suspend fun connect(a: Account) {
        val base = ServerUrl.resolve(accounts.localUrl, accounts.externalUrl)
        if (base == null) { phase = Phase.Offline(a, "Weder die lokale Adresse noch die Internetadresse antwortet."); return }
        val client = ImmichApi(base, a.token) {
            // Neu anmelden mit dem gespeicherten Passwort, falls die Sitzung abgelaufen ist
            runCatching { ServerUrl.login(base, a.email, a.password).first }.getOrNull()?.also { accounts.updateToken(a.id, it) }
        }
        runCatching { client.me() }
            .onSuccess { m ->
                api = client; me = m; account = a; accounts.lastUserId = a.id
                data.clear(); Images.clear(); page = Page.Start; overlays = emptyList()
                phase = Phase.Ready
            }
            .onFailure { phase = Phase.Offline(a, errorText(it)) }
    }
}

/** Einmal geladene Listen bleiben erhalten, solange die App läuft. */
class DataCache {
    var memories by mutableStateOf<List<Memory>?>(null)
    /** Tag, für den [memories] geladen wurden – am nächsten Tag neu laden. */
    var memoriesDay: java.time.LocalDate? = null
    var albums by mutableStateOf<List<Album>?>(null)
    var people by mutableStateOf<List<Person>?>(null)
    var markers by mutableStateOf<List<Marker>?>(null)
    var recent by mutableStateOf<List<Asset>?>(null)
    fun clear() { memories = null; albums = null; people = null; markers = null; recent = null }
}

@Composable
fun App(accounts: Accounts, onExit: () -> Unit) {
    val state = remember { AppState(accounts).also { it.start() } }
    val ph0 = state.phase
    Box(Modifier.fillMaxSize().then(if (ph0 is Phase.Ready) Modifier.background(C.bg) else Modifier.glacier())) {
        when (val ph = state.phase) {
            Phase.Setup -> SetupScreen(state)
            Phase.Picker -> PickerScreen(state)
            is Phase.Connecting -> {
                LaunchedEffect(ph) { state.connect(ph.account) }
                Centered("Verbinde mit dem Server …", "Zuerst im Heimnetz, sonst über die Internetadresse.")
            }
            is Phase.Offline -> ConnectionError(ph.message,
                onRetry = { state.phase = Phase.Connecting(ph.account) },
                onSettings = { state.phase = Phase.Setup })
            Phase.Ready -> Main(state, onExit)
        }
    }
}

@Composable
private fun Main(state: AppState, onExit: () -> Unit) {
    val api = state.api ?: return
    CompositionLocalProvider(LocalApi provides api, LocalRailFr provides state.railFr) {
        val top = state.overlays.lastOrNull()
        LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow { Triple(state.page, state.overlays.map { it.logName() }, state.viewerRail) }
                .collect { (p, o, r) -> VLog.d("SEITE", "${p.label}${if (o.isEmpty()) "" else " › " + o.joinToString(" › ")}${if (r) " · Häuschen im Einzelbild" else ""}") }
        }
        LaunchedEffect(Unit) { while (true) { VLog.memory(); kotlinx.coroutines.delay(60_000) } }
        Box(Modifier.fillMaxSize().onFocusChanged { VLog.rootFocus(it.hasFocus) }) {
            // Alle Ebenen bleiben erhalten (Seite → Fotoraster → Einzelbild), damit nach Zurück Zoomstufe und
            // gewähltes Foto noch stimmen. Verdeckte Ebenen sind für den Fokus gesperrt.
            Box(Modifier.focusBlockedIf(state.overlays.isNotEmpty())) { PageHost(state) }
            val albumsOv = state.overlays.lastOrNull { it is Overlay.Albums } as? Overlay.Albums
            if (albumsOv != null) Box(Modifier.fillMaxSize().background(C.bg).focusBlockedIf(top !== albumsOv)) { AlbumsOverview(state, albumsOv) }
            val memOv = state.overlays.lastOrNull { it is Overlay.Memories } as? Overlay.Memories
            if (memOv != null) Box(Modifier.fillMaxSize().background(C.bg).focusBlockedIf(top !== memOv)) { MemoriesOverview(state, memOv) }
            val peopleOv = state.overlays.lastOrNull { it is Overlay.People } as? Overlay.People
            if (peopleOv != null) Box(Modifier.fillMaxSize().background(C.bg).focusBlockedIf(top !== peopleOv)) { PeopleOverview(state, peopleOv) }
            val grid = state.overlays.lastOrNull { it is Overlay.Grid } as? Overlay.Grid
            if (grid != null) Box(Modifier.fillMaxSize().background(C.bg).focusBlockedIf(top !== grid)) { GridScreen(state, grid) }
            if (top is Overlay.Viewer) ViewerScreen(state, top, state.accounts.slideSeconds)
            // Häuschen links auf jeder Ebene (Seiten, Alben, Fotoraster, Einzelbild); OK öffnet das Menü
            if (!state.railHidden && (top !is Overlay.Viewer || state.viewerRail)) Rail(
                state.page, state.account?.initial ?: "•",
                onSelect = { state.page = it; state.overlays = emptyList() },
                // Der Benutzerkreis ist nur bei mehreren Benutzern eine Kachel: Benutzer wechseln, abmelden
                onAvatar = if (state.accounts.list.size > 1) ({ state.userMenu = true }) else null,
                entry = state.railFr,
                rightOf = { if (state.overlays.isEmpty() && state.page == Page.Start) state.homeRight else state.railRight },
                showAvatar = top == null && state.page == Page.Start,
                onLeave = { state.viewerRail = false },
                fallbackRight = { state.railFallback },
            )
            if (state.userMenu) UserMenu(state)
        }
        var askExit by remember { mutableStateOf(false) }
        BackHandler {
            when {
                state.userMenu -> state.userMenu = false
                state.overlays.isNotEmpty() -> state.closeTop()
                state.page != Page.Start -> state.page = Page.Start
                else -> askExit = true      // nicht gleich rausfliegen: erst nachfragen
            }
        }
        if (askExit) ExitDialog(onStay = { askExit = false }, onExit = onExit)
        // Testversion: kleiner Hinweis oben mittig
        if (VLog.isTest) Box(Modifier.fillMaxSize().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.background(Color(0x99000000), androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                T("TEST · Protokoll ${if (VLog.enabled) "läuft" else "aus"}", 8.sp, C.accent, androidx.compose.ui.text.font.FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PageHost(state: AppState) {
    val acc = state.account
    Box(Modifier.fillMaxSize()) {
        when (state.page) {
            Page.Start -> HomeScreen(state)
            Page.Photos -> GridScreen(state, Overlay.Grid("Alle Fotos", TimelineFilter()))
            Page.Albums -> AlbumsScreen(state)
            Page.People -> PeopleScreen(state)
            Page.Places -> PlacesScreen(state)
            Page.Shared -> SharedScreen(state)
            Page.Search -> SearchScreen(state)
            Page.Settings -> SettingsScreen(state)
        }
        Clock(Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 36.dp))
    }
}

fun errorText(t: Throwable): String = when (t) {
    is ApiException -> when (t.code) {
        401 -> "Die Anmeldung wurde abgelehnt – E-Mail oder Passwort stimmen nicht."
        403 -> "Diesem Konto fehlen Rechte auf dem Server."
        404 -> "Unter dieser Adresse antwortet kein Immich-Server."
        else -> "Der Server meldet einen Fehler (${t.code})."
    }
    is java.net.UnknownHostException -> "Der Server wurde nicht gefunden."
    is java.net.ConnectException, is java.net.SocketTimeoutException -> "Der Server ist nicht erreichbar."
    else -> t.message ?: "Unbekannter Fehler"
}

/** Fenster „Velum verlassen?“ – mittig, Fokus bleibt im Fenster, Zurück schließt es wieder. */
@Composable
private fun ExitDialog(onStay: () -> Unit, onExit: () -> Unit) {
    val stay = remember { FocusRequester() }
    val leave = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(20) { kotlinx.coroutines.delay(60); if (runCatching { stay.requestFocus() }.isSuccess) return@LaunchedEffect } }
    BackHandler { onStay() }
    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000))
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { runCatching { stay.requestFocus() }; true }
                    Key.DirectionRight -> { runCatching { leave.requestFocus() }; true }
                    Key.DirectionUp, Key.DirectionDown -> true
                    else -> false
                }
            },
    ) {
        CenterWindow(420.dp) {
            Chip("Velum")
            T("Velum verlassen?", 21.sp, weight = FontWeight.Bold)
            T("Mit „Bleiben“ geht es zurück zur Startseite.", 10.5.sp, C.text3)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton("Bleiben", stay, onStay)
                TextButton("Verlassen", leave, onExit)
            }
        }
    }
}
