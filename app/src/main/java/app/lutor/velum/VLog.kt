// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.content.Context
import android.util.Log
import android.view.KeyEvent
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Protokoll zur Fehlersuche (Einstellungen › „Protokoll aufzeichnen“, standardmäßig aus).
 * Schreibt in Android/data/app.lutor.velum/files/velum.log (max. 2 × 2,5 MB, ältere Einträge fallen heraus).
 * Keine Bildinhalte, Dateinamen oder Orte – nur Tasten, Fokus, Seiten, Immich-Kennungen, Zeiten und Fehler.
 */
object VLog {
    private const val MAX = 2_500_000L
    private var file: File? = null
    private var prefs: android.content.SharedPreferences? = null
    private val io = Executors.newSingleThreadExecutor { Thread(it, "velum-log").apply { isDaemon = true } }
    private val fmt = SimpleDateFormat("dd.MM. HH:mm:ss.SSS", Locale.GERMAN)

    /** Testversion („…-test“): Protokoll von Anfang an eingeschaltet, Hinweis auf dem Bildschirm */
    val isTest get() = BuildConfigInfo.version.contains("test")

    @Volatile var enabled = false
        private set

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("debug", Context.MODE_PRIVATE)
        enabled = prefs!!.getBoolean("log", isTest)
        file = (ctx.getExternalFilesDir(null) ?: ctx.filesDir).let { File(it, "velum.log") }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            // Absturz immer festhalten (auch bei ausgeschaltetem Protokoll), synchron, bevor der Prozess endet
            runCatching { writeNow("ABSTURZ", "Thread ${t.name}\n" + StringWriter().also { e.printStackTrace(PrintWriter(it)) }) }
            previous?.uncaughtException(t, e)
        }
    }

    fun setEnabled(on: Boolean) {
        enabled = on
        prefs?.edit()?.putBoolean("log", on)?.apply()
        writeNow("PROTOKOLL", if (on) "eingeschaltet · Velum ${BuildConfigInfo.version}" else "ausgeschaltet")
    }

    /** Ein Eintrag; [what] ist ein kurzer Bereich wie TASTE, FOKUS, SEITE, BILD, SERVER. */
    fun d(what: String, msg: String) {
        if (!enabled) return
        val line = "${fmt.format(Date())}  ${what.padEnd(9)} $msg"
        Log.d("Velum", "$what $msg")
        io.execute { append(line) }
    }

    fun key(e: KeyEvent) {
        if (!enabled || e.action != KeyEvent.ACTION_DOWN) return
        val name = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")
        d("TASTE", if (e.repeatCount > 0) "$name (gehalten ×${e.repeatCount})" else name)
    }

    // Fokus verloren: nur melden, wenn nach einer halben Sekunde immer noch nichts gewählt ist (Wechsel sind kurz „leer“)
    @Volatile private var hasFocus = true
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    fun rootFocus(has: Boolean) {
        hasFocus = has
        if (!has && enabled) main.postDelayed({ if (!hasFocus) d("FOKUS", "!!! Fokus verloren – nichts ist mehr ausgewählt (hängt)") }, 500)
    }

    fun memory() {
        val rt = Runtime.getRuntime()
        d("SPEICHER", "Java ${(rt.totalMemory() - rt.freeMemory()) / 1_048_576} MB von ${rt.maxMemory() / 1_048_576} MB · ${Images.stats()}")
    }

    private fun writeNow(what: String, msg: String) = append("${fmt.format(Date())}  ${what.padEnd(9)} $msg")

    @Synchronized private fun append(line: String) {
        val f = file ?: return
        runCatching {
            if (f.length() > MAX) { val old = File(f.parentFile, "velum.1.log"); old.delete(); f.renameTo(old) }
            FileWriter(f, true).use { it.appendLine(line) }
        }
    }
}
