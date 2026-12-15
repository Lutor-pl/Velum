// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Schlichte Strich-Symbole (24er Raster), damit die App ohne große Symbol-Bibliothek auskommt. */
object Icons {
    private fun stroke(vararg paths: String) = build(false, *paths)
    private fun fill(vararg paths: String) = build(true, *paths)
    private fun build(filled: Boolean, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (p in paths) {
            val nodes = PathParser().parsePathString(p).toNodes()
            if (filled) b.addPath(nodes, fill = SolidColor(Color.White))
            else b.addPath(nodes, stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
        }
        return b.build()
    }

    // Zweifarbig: der orange Teil steht in [accents] und wird beim Zeichnen darübergelegt
    private val acc = HashMap<ImageVector, ImageVector>()
    private fun two(base: Array<String>, accent: Array<String>): ImageVector = stroke(*base).also { acc[it] = stroke(*accent) }
    fun accentOf(v: ImageVector): ImageVector? = acc[v]
    fun nameOf(v: ImageVector): String = when (v) {
        play -> "Play"; pause -> "Pause"; grid -> "Übersicht"; info -> "Info"; left -> "Zurück"; right -> "Weiter"
        plus -> "Plus"; minus -> "Minus"; more -> "Mehr"; else -> "Symbol"
    }

    val home = two(arrayOf("M3 11l9-7 9 7v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1z"), arrayOf("M9.5 21v-5.5h5V21"))
    val photos = two(arrayOf("M6 3h12a3 3 0 0 1 3 3v12a3 3 0 0 1-3 3H6a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3z", "M21 15l-5-5L5 21"), arrayOf("M9 7a2 2 0 1 1 0 4a2 2 0 1 1 0-4z"))
    val albums = two(arrayOf("M5 7h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z"), arrayOf("M6 4h12"))
    val people = two(arrayOf("M9 4.5a3.5 3.5 0 1 1 0 7a3.5 3.5 0 1 1 0-7z", "M2.5 20c.8-3.5 3.4-5.5 6.5-5.5s5.7 2 6.5 5.5"), arrayOf("M16 4.5a3.5 3.5 0 0 1 0 7", "M18.5 14.8c1.6.8 2.6 2.6 3 5.2"))
    val place = two(arrayOf("M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21z"), arrayOf("M12 7a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z"))
    val share = two(arrayOf("M6 9.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z", "M18 16.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z", "M8.2 10.8l7.6-4.4M8.2 13.2l7.6 4.4"), arrayOf("M18 2.5a2.5 2.5 0 1 1 0 5a2.5 2.5 0 1 1 0-5z"))
    val search = two(arrayOf("M11 4a7 7 0 1 1 0 14a7 7 0 1 1 0-14z"), arrayOf("M20 20l-3.5-3.5"))
    val settings = two(arrayOf("M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M4.9 19.1L7 17M17 7l2.1-2.1"), arrayOf("M12 9a3 3 0 1 1 0 6a3 3 0 1 1 0-6z"))
    val play = fill("M7 4.5v15l13-7.5z")
    val grid = two(arrayOf("M14 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z", "M5 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z", "M14 13h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1h-5a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1z"), arrayOf("M5 4h5a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1z"))
    val more = fill("M5 10.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0-3.6z", "M12 10.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0-3.6z", "M19 10.2a1.8 1.8 0 1 1 0 3.6a1.8 1.8 0 1 1 0-3.6z")
    val plus = stroke("M12 5v14M5 12h14")
    val minus = stroke("M5 12h14")
    val left = stroke("M15 5l-7 7 7 7")
    val right = stroke("M9 5l7 7-7 7")
    val info = two(arrayOf("M12 3a9 9 0 1 1 0 18a9 9 0 1 1 0-18z", "M12 11v6"), arrayOf("M12 7.5v.2"))
    val sliders = two(arrayOf("M4 7h10M18 7h2M4 17h4M12 17h8"), arrayOf("M16 5a2 2 0 1 1 0 4a2 2 0 1 1 0-4z", "M10 15a2 2 0 1 1 0 4a2 2 0 1 1 0-4z"))
    val pause = fill("M6 4h4v16H6zM14 4h4v16h-4z")
    val lock = two(arrayOf("M6 11h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z"), arrayOf("M8 11V8a4 4 0 0 1 8 0v3"))
    val map = two(arrayOf("M9 4L3 6v14l6-2 6 2 6-2V4l-6 2-6-2z", "M9 4v14"), arrayOf("M15 6v14"))
}

@Composable
fun Icon(v: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier, accent: Boolean = true) {
    val a = if (accent) Icons.accentOf(v) else null
    if (a == null) Image(v, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = modifier.size(size))
    // orangener Akzent über dem Grundsymbol (bei sehr blasser Schrift ebenso abgeschwächt)
    else androidx.compose.foundation.layout.Box(modifier.size(size)) {
        Image(v, contentDescription = null, colorFilter = ColorFilter.tint(tint), modifier = Modifier.size(size))
        Image(a, contentDescription = null, colorFilter = ColorFilter.tint(C.accent.copy(alpha = C.accent.alpha * (0.55f + 0.45f * tint.alpha))), modifier = Modifier.size(size))
    }
}

/** Fokus, der in eine Gruppe hineinkommt, landet auf [target] (z. B. der Seite, auf der man gerade ist). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Suppress("DEPRECATION")
fun Modifier.focusGroupEnter(target: FocusRequester): Modifier =
    focusProperties { enter = { target } }.focusGroup()

/** Gesperrt: Fokus von außen kommt nicht in diese Gruppe (z. B. die Seite unter einem offenen Album). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Suppress("DEPRECATION")
fun Modifier.focusBlockedIf(blocked: Boolean): Modifier =
    if (!blocked) this else focusProperties { enter = { FocusRequester.Cancel } }.focusGroup()

/**
 * Absturzsicherer Fokussprung: Bei ◀/▶/▲/▼ auf das Ziel springen, wenn es gerade auf dem Bildschirm ist.
 * Ist es nicht da (weggerollt, ausgeblendet), greift die normale Navigation – statt eines Absturzes,
 * wie ihn focusProperties bei einem nicht angebundenen Ziel auslöst.
 */
fun Modifier.focusJump(
    left: FocusRequester? = null, right: FocusRequester? = null,
    up: FocusRequester? = null, down: FocusRequester? = null,
): Modifier = if (left == null && right == null && up == null && down == null) this else
    onPreviewKeyEvent { e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val t = when (e.key) {
            androidx.compose.ui.input.key.Key.DirectionLeft -> left
            androidx.compose.ui.input.key.Key.DirectionRight -> right
            androidx.compose.ui.input.key.Key.DirectionUp -> up
            androidx.compose.ui.input.key.Key.DirectionDown -> down
            else -> null
        } ?: return@onPreviewKeyEvent false
        runCatching { t.requestFocus(); true }.getOrDefault(false)
    }
