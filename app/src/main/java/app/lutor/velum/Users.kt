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
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun rememberFirstFocus(): FocusRequester {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { repeat(20) { delay(100); if (runCatching { fr.requestFocus() }.isSuccess) return@LaunchedEffect } }
    return fr
}

// ---------- Einrichten: Serveradressen und Hauptnutzer ----------

/**
 * Erster Start (oder „Zugangsdaten ändern“): lokale Adresse und Internetadresse, dazu E-Mail und Passwort.
 * Der erste Benutzer wird Hauptnutzer; eine PIN ist für ihn freiwillig.
 */
@Composable
fun SetupScreen(state: AppState, previewName: String? = null) {
    val acc = state.accounts
    val editing = acc.list.isNotEmpty()
    var local by remember { mutableStateOf(acc.localUrl.ifBlank { "http://" }) }
    var external by remember { mutableStateOf(acc.externalUrl.ifBlank { "https://" }) }
    var email by remember { mutableStateOf(acc.main?.email.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var pinFor by remember { mutableStateOf<Account?>(null) }
    // Erst den Benutzer anlegen, dann meldet er sich an seinem Immich-Server an
    var userName by remember { mutableStateOf(previewName ?: acc.main?.name.orEmpty()) }
    var named by remember { mutableStateOf(editing || previewName != null) }
    val scope = rememberCoroutineScope()

    pinFor?.let { a ->
        PinChoice(
            title = "PIN für ${a.firstName}?",
            text = "Als Hauptnutzer brauchst du keine PIN. Sobald weitere Benutzer dazukommen, hat jeder eine PIN.",
            required = false,
            onDone = { pin -> if (pin != null) acc.setPin(a.id, pin); pinFor = null; state.start() },
        )
        return
    }

    if (!named) {
        val nameFocus = rememberFirstFocus()
        var nameMsg by remember { mutableStateOf<String?>(null) }
        TopForm(440.dp) {
            Chip("Velum")
            T("Benutzer anlegen", 21.sp, weight = FontWeight.Bold)
            T("Wie heißt du? Danach meldest du dich an deinem Immich-Server an.", 10.5.sp, C.text3, maxLines = 2,
                modifier = Modifier.padding(bottom = 4.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label("Name"); Field("z. B. Slawek", userName, { userName = it }, KeyboardType.Text, Modifier.focusRequester(nameFocus))
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton("Weiter") { if (userName.isBlank()) nameMsg = "Bitte einen Namen eingeben." else named = true }
            }
            nameMsg?.let { T(it, 10.5.sp, Color(0xFFFFB07A), maxLines = 2) }
        }
        return
    }
    val first = rememberFirstFocus()

    TopForm(760.dp) {
        Chip(if (editing) "Velum" else userName.trim())
        T(if (editing) "Server und Zugang ändern" else "Hallo ${userName.trim().substringBefore(' ')}, verbinde dich mit deinem Immich-Server", 21.sp, weight = FontWeight.Bold, maxLines = 2)
        T("Zuerst wird die lokale Adresse (Heimnetz) versucht, sonst die Internetadresse – so klappt es auch unterwegs.", 10.5.sp, C.text3, maxLines = 1,
            modifier = Modifier.padding(bottom = 4.dp))
        // zweispaltig, damit alles über der Bildschirmtastatur Platz hat
        @Composable fun Cell(label: String, m: Modifier, f: @Composable () -> Unit) =
            Column(m, verticalArrangement = Arrangement.spacedBy(5.dp)) { Label(label); f() }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Cell("Lokale Adresse", Modifier.weight(1f)) { Field("z. B. http://192.168.1.10:2283", local, { local = it }, KeyboardType.Uri, Modifier.focusRequester(first)) }
                Cell("Internetadresse (freiwillig)", Modifier.weight(1f)) { Field("z. B. https://fotos.meine-domain.de", external, { external = it }, KeyboardType.Uri) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Cell("E-Mail", Modifier.weight(1f)) { Field("E-Mail deines Immich-Kontos", email, { email = it }, KeyboardType.Email) }
                Cell("Passwort", Modifier.weight(1f)) { Field("Passwort", password, { password = it }, KeyboardType.Password, secret = true) }
            }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(if (busy) "Verbinde …" else "Verbinden") {
                if (busy) return@TextButton
                if (email.isBlank() || password.isBlank()) { msg = "Bitte E-Mail und Passwort eingeben."; return@TextButton }
                busy = true; msg = null
                scope.launch {
                    val l = ServerUrl.normalize(local); val e = ServerUrl.normalize(external)
                    val base = ServerUrl.resolve(l, e)
                    if (base == null) {
                        busy = false
                        msg = if (e.isBlank()) "Die lokale Adresse ist nicht erreichbar, und es ist keine Internetadresse eingetragen."
                        else "Weder die lokale Adresse noch die Internetadresse antwortet."
                        return@launch
                    }
                    runCatching { ServerUrl.login(base, email, password) }
                        .onSuccess { (token, id, name) ->
                            acc.setServer(l, e)
                            val old = acc.list.firstOrNull { it.id == id }
                            val a = Account(id, userName.trim().ifBlank { old?.name ?: name }, email.trim(), main = old?.main ?: acc.list.isEmpty(), pinHash = old?.pinHash, token = token, password = password)
                            acc.put(a)
                            busy = false
                            if (!editing) pinFor = a else state.start()
                        }
                        .onFailure { busy = false; msg = errorText(it) }
                }
            }
            if (editing) TextButton("Abbrechen") { state.start() } else TextButton("Zurück") { named = false }
        }
        msg?.let { T(it, 10.5.sp, Color(0xFFFFB07A), maxLines = 2) }
    }
}

@Composable
private fun Label(text: String) = T(text, 10.sp, C.text3, FontWeight.Medium)

// ---------- Wer schaut gerade? ----------

@Composable
fun PickerScreen(state: AppState) {
    val acc = state.accounts
    var pinFor by remember { mutableStateOf<Account?>(null) }
    val first = rememberFirstFocus()
    pinFor?.let { a ->
        PinDialog("PIN für ${a.firstName}", confirm = false, onCancel = { pinFor = null }, check = { acc.checkPin(a, it) }) {
            pinFor = null; state.phase = Phase.Connecting(a)
        }
        return
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        T("Wer schaut gerade?", 26.sp, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 30.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            val focusId = acc.lastUserId?.takeIf { id -> acc.list.any { it.id == id } } ?: acc.list.firstOrNull()?.id
            for (a in acc.list) PickerTile(a, if (a.id == focusId) first else null) {
                if (a.hasPin) pinFor = a else state.phase = Phase.Connecting(a)
            }
        }
    }
}

@Composable
private fun PickerTile(a: Account, fr: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val s by animateFloatAsState(if (focused) 1.1f else 1f, tween(150), label = "pick")
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
                .onFocusChanged { focused = it.isFocused }
                .okKeys(onClick)
                .focusable()
                .scale(s).floating(CircleShape, focused).size(84.dp).clip(CircleShape).background(if (a.main) C.avatar else Color(0xFF3B6EA8))
                .then(if (focused) Modifier.border(3.dp, Color.White, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) { T(a.initial, 34.sp, weight = FontWeight.Medium) }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            T(a.firstName, 13.sp, if (focused) Color.White else C.text3, if (focused) FontWeight.Bold else FontWeight.Normal)
            if (a.hasPin) Icon(Icons.lock, C.text3, 10.dp, Modifier.padding(start = 4.dp))
        }
    }
}

// ---------- PIN ----------

/** PIN-Eingabe (4 Ziffern) mit Zahlenfeld; Zifferntasten der Fernbedienung gehen auch. Wie im Amoenus Launcher. */
@Composable
fun PinDialog(title: String, confirm: Boolean, onCancel: () -> Unit, check: ((String) -> Boolean)? = null, onDone: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val firstKey = rememberFirstFocus()
    fun complete(p: String) {
        when {
            check != null -> if (check(p)) onDone(p) else { message = "Falsche PIN"; pin = "" }
            confirm && firstPin == null -> { firstPin = p; pin = ""; message = "PIN zur Bestätigung wiederholen" }
            confirm && firstPin != p -> { firstPin = null; pin = ""; message = "PINs stimmen nicht überein – bitte neu eingeben" }
            else -> onDone(p)
        }
    }
    fun type(d: Char) { if (pin.length < 4) { pin += d; if (pin.length == 4) complete(pin) } }
    Box(Modifier.fillMaxSize().background(Color(0x3305070A)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.floating(RoundedCornerShape(16.dp), true).clip(RoundedCornerShape(16.dp)).background(Color(0xE62A2C30))
                .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x4DFFFFFF), Color(0x12FFFFFF))), RoundedCornerShape(16.dp)).padding(22.dp)
                .onPreviewKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    if (code in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9) {
                        if (e.type == KeyEventType.KeyDown) type('0' + (code - android.view.KeyEvent.KEYCODE_0))
                        true
                    } else false
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            T(title, 15.sp, weight = FontWeight.Bold)
            Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(4) { i -> Box(Modifier.size(13.dp).clip(CircleShape).background(if (i < pin.length) Color.White else Color(0x33FFFFFF))) }
            }
            message?.let { T(it, 10.sp, Color(0xFFFFC37A), modifier = Modifier.padding(bottom = 8.dp)) }
            for ((r, digits) in listOf("123", "456", "789").withIndex()) Row(Modifier.padding(bottom = 7.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                digits.forEachIndexed { c, d -> KeyTile(d.toString(), if (r == 0 && c == 0) firstKey else null) { type(d) } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                KeyTile("✕", null, onCancel)
                KeyTile("0", null) { type('0') }
                KeyTile("⌫", null) { pin = pin.dropLast(1) }
            }
        }
    }
}

@Composable
private fun KeyTile(label: String, fr: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(9.dp)
    Box(
        Modifier
            .then(if (fr != null) Modifier.focusRequester(fr) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .okKeys(onClick)
            .focusable()
            .scale(if (focused) 1.08f else 1f)
            .floating(shape, focused).size(54.dp, 36.dp).clip(shape).background(if (focused) Color.White else C.tile),
        contentAlignment = Alignment.Center,
    ) { T(label, 15.sp, if (focused) Color(0xFF111111) else Color.White, FontWeight.Medium) }
}

/** PIN festlegen oder (beim Hauptnutzer allein) überspringen. */
@Composable
fun PinChoice(title: String, text: String, required: Boolean, onDone: (String?) -> Unit) {
    var entering by remember { mutableStateOf(required) }
    if (entering) {
        PinDialog("PIN festlegen", confirm = true, onCancel = { if (required) onDone(null) else entering = false }) { onDone(it) }
        return
    }
    val first = rememberFirstFocus()
    CenterWindow(440.dp) {
        T(title, 20.sp, weight = FontWeight.Bold)
        T(text, 11.sp, C.text3, maxLines = 3, modifier = Modifier.padding(bottom = 10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("PIN festlegen", first) { entering = true }
            TextButton("Ohne PIN") { onDone(null) }
        }
    }
}

// ---------- Menü am Benutzerkreis ----------

@Composable
fun UserMenu(state: AppState) {
    val a = state.account ?: return
    val first = rememberFirstFocus()
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.TopStart) {
        Column(
            Modifier.padding(start = 56.dp, top = 20.dp).floating(RoundedCornerShape(14.dp), true).clip(RoundedCornerShape(14.dp))
                .background(Color(0xF216181E)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            T(a.name.ifBlank { a.email }, 14.sp, weight = FontWeight.Bold, translate = false)
            T(a.email, 10.sp, C.text3)
            TextButton("Benutzer wechseln", first) { state.signOut() }
            TextButton("Abmelden") { state.signOut() }
        }
    }
}

// ---------- Einstellungen: Benutzer, Server, Diashow ----------

@Composable
fun SettingsScreen(state: AppState) {
    val acc = state.accounts
    var secs by remember { mutableIntStateOf(acc.slideSeconds) }
    var adding by remember { mutableStateOf(false) }
    var pinStep by remember { mutableStateOf<Account?>(null) }   // neuer Benutzer: PIN Pflicht
    var mainPin by remember { mutableStateOf(false) }             // Hauptnutzer braucht jetzt auch eine PIN
    var ownPin by remember { mutableStateOf(false) }

    if (pinStep != null || mainPin || ownPin || adding) Box(Modifier.fillMaxSize().glacier())
    pinStep?.let { a ->
        PinChoice("PIN für ${a.firstName}", "Bei mehreren Benutzern braucht jeder eine PIN.", required = true) { pin ->
            if (pin == null) acc.remove(a.id) else acc.setPin(a.id, pin)
            pinStep = null
            if (pin != null && acc.main?.hasPin == false) mainPin = true
        }
        return
    }
    if (mainPin) {
        val m = acc.main!!
        PinDialog("PIN für ${m.firstName} (Hauptnutzer)", confirm = true, onCancel = { mainPin = false }) { acc.setPin(m.id, it); mainPin = false }
        return
    }
    if (ownPin) {
        val me = state.account!!
        PinDialog("Neue PIN für ${me.firstName}", confirm = true, onCancel = { ownPin = false }) { acc.setPin(me.id, it); ownPin = false }
        return
    }
    if (adding) { AddUser(state, onCancel = { adding = false }) { a -> adding = false; pinStep = a }; return }

    val first = rememberFirstFocus()
    Column(Modifier.fillMaxSize().padding(start = 100.dp, top = 56.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Chip("Einstellungen")
        T("Einstellungen", 28.sp, weight = FontWeight.Bold)
        T("Verbunden über ${state.api?.base ?: "–"}", 12.sp, C.text2)
        T("Lokal: ${acc.localUrl.ifBlank { "–" }}   ·   Internet: ${acc.externalUrl.ifBlank { "–" }}", 11.sp, C.text3)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Diashow: $secs s je Foto", 12.sp, modifier = Modifier.width(170.dp))
            TextButton("−", first) { secs = (secs - 1).coerceAtLeast(2); acc.slideSeconds = secs }
            TextButton("+") { secs = (secs + 1).coerceAtMost(60); acc.slideSeconds = secs }
        }
        var logOn by remember { mutableStateOf(VLog.enabled) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Protokoll aufzeichnen: ${if (logOn) "an" else "aus"}", 12.sp, modifier = Modifier.width(170.dp))
            TextButton(if (logOn) "Ausschalten" else "Einschalten") { logOn = !logOn; VLog.setEnabled(logOn) }
            T("Zur Fehlersuche: Tasten, Fokus, Ladezeiten – keine Bildinhalte", 10.sp, C.text3)
        }
        T("Benutzer", 14.sp, weight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp))
        for (a in acc.list) Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            T("${a.name.ifBlank { a.email }}${if (a.main) " · " + tr("Hauptnutzer") else ""}${if (a.hasPin) " · " + tr("mit PIN") else ""}", 12.sp, modifier = Modifier.width(300.dp))
            if (!a.main && state.account?.main == true) TextButton("Entfernen") { acc.remove(a.id) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("Benutzer hinzufügen") { adding = true }
            TextButton(if (state.account?.hasPin == true) "Meine PIN ändern" else "PIN festlegen") { ownPin = true }
            if (state.account?.main == true) TextButton("Server und Zugang ändern") { state.signOut(); state.phase = Phase.Setup }
        }
        Spacer(Modifier.height(8.dp))
        T("Kartendaten: Natural Earth (gemeinfrei) · Ortsnamen: GeoNames (CC BY 4.0, geonames.org)", 9.sp, C.text3)
        T("Velum ${BuildConfigInfo.version} · Lutor · für Immich-Server, kein offizielles Immich-Produkt", 9.sp, C.text3)
    }
}

/** Weiteren Benutzer anmelden (E-Mail, Passwort); danach ist eine PIN Pflicht. */
@Composable
private fun AddUser(state: AppState, onCancel: () -> Unit, onAdded: (Account) -> Unit) {
    var userName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val first = rememberFirstFocus()
    CenterWindow(440.dp) {
        Chip("Benutzer hinzufügen")
        T("Neuer Benutzer", 21.sp, weight = FontWeight.Bold)
        T("Jeder Benutzer sieht seine eigenen Fotos. Bei mehreren Benutzern fragt die App beim Start „Wer schaut gerade?“.", 10.5.sp, C.text3, maxLines = 2,
            modifier = Modifier.padding(bottom = 4.dp))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label("Name"); Field("Name", userName, { userName = it }, KeyboardType.Text, Modifier.focusRequester(first))
            Label("E-Mail seines Immich-Kontos"); Field("E-Mail", email, { email = it }, KeyboardType.Email)
            Label("Passwort"); Field("Passwort", password, { password = it }, KeyboardType.Password, secret = true)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(if (busy) "Prüfe …" else "Anmelden") {
                val base = state.api?.base ?: return@TextButton
                if (busy) return@TextButton
                if (userName.isBlank() || email.isBlank() || password.isBlank()) { msg = "Bitte Name, E-Mail und Passwort eingeben."; return@TextButton }
                busy = true; msg = null
                scope.launch {
                    runCatching { ServerUrl.login(base, email, password) }
                        .onSuccess { (token, id, name) ->
                            busy = false
                            if (state.accounts.list.any { it.id == id }) { msg = "Dieser Benutzer ist schon eingetragen."; return@onSuccess }
                            val a = Account(id, userName.trim(), email.trim(), main = false, pinHash = null, token = token, password = password)
                            state.accounts.put(a); onAdded(a)
                        }
                        .onFailure { busy = false; msg = errorText(it) }
                }
            }
            TextButton("Abbrechen", onClick = onCancel)
        }
        msg?.let { T(it, 10.5.sp, Color(0xFFFFB07A), maxLines = 2) }
    }
}
