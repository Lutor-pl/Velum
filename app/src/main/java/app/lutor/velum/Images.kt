// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.isActive
import java.net.HttpURLConnection
import java.net.URL

/**
 * Lädt Bilder vom Server, verkleinert sie beim Dekodieren genau auf die gewünschte Breite
 * und hält sie in einem fest begrenzten Cache. Bilder, die aus dem Cache fallen und nirgends
 * mehr angezeigt werden, werden sofort freigegeben (Pixel und Grafikspeicher) – sonst wächst
 * der Speicher beim Blättern, bis schwache Fernseher (Philips, 2,8 GB) ins Stocken geraten.
 */
object Images {
    private class Entry(val bmp: Bitmap) {
        val img: ImageBitmap = bmp.asImageBitmap()
        var users = 0
        var evicted = false
    }

    private val lock = Any()
    private val main = Handler(Looper.getMainLooper())
    private var budget = 24 * 1024 * 1024
    private val byImage = HashMap<ImageBitmap, Entry>()
    private val cache = object : LruCache<String, Entry>(budget) {
        override fun sizeOf(key: String, value: Entry) = value.bmp.allocationByteCount
        override fun entryRemoved(evicted: Boolean, key: String, old: Entry, new: Entry?) {
            if (old === new) return
            old.evicted = true
            if (old.users == 0) free(old)
        }
    }
    private val gate = Semaphore(3)
    // dasselbe Bild nicht doppelt gleichzeitig laden: zweite Anfrage wartet auf die erste
    private val inflight = HashMap<String, kotlinx.coroutines.CompletableDeferred<Unit>>()

    /** Grenze nach Gerät: knapp auf schwachen Fernsehern, großzügiger auf starken Boxen. */
    fun init(ctx: Context) {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        // Mit „largeHeap“ darf Velum deutlich mehr belegen; Bildspeicher höchstens ein Drittel davon, maximal 128 MB
        val heapMb = (Runtime.getRuntime().maxMemory() shr 20).toInt()
        val mb = when {
            am.isLowRamDevice || mi.totalMem < (1_500L shl 20) -> 16
            else -> minOf(128, heapMb / 3).coerceAtLeast(24)
        }
        synchronized(lock) { budget = mb * 1024 * 1024; cache.resize(budget) }
    }

    /** Erst nach kurzer Pause freigeben – so hat der Grafik-Thread das Bild sicher fertig gezeichnet. */
    private fun free(e: Entry) {
        main.postDelayed({
            synchronized(lock) {
                if (e.users == 0 && e.evicted) {
                    byImage.remove(e.img)
                    if (!e.bmp.isRecycled) e.bmp.recycle()
                }
            }
        }, 1500)
    }

    /** Bild aus dem Cache holen und für die Anzeige reservieren; danach [release]. */
    fun acquire(url: String, width: Int): ImageBitmap? = synchronized(lock) {
        cache.get("$url#$width")?.takeIf { !it.bmp.isRecycled }?.let { it.users++; it.img }
    }

    fun release(img: ImageBitmap) = synchronized(lock) {
        val e = byImage[img] ?: return@synchronized
        if (e.users > 0) e.users--
        if (e.users == 0 && e.evicted) free(e)
    }

    private fun put(key: String, bmp: Bitmap) = synchronized(lock) {
        if (cache.get(key) != null) { bmp.recycle(); return@synchronized }
        val e = Entry(bmp)
        byImage[e.img] = e
        cache.put(key, e)
    }

    /** Lädt das Bild in den Cache (ohne es zu reservieren). */
    suspend fun load(url: String, headers: Map<String, String>, width: Int) {
        val key = "$url#$width"
        if (synchronized(lock) { cache.get(key) } != null) return
        val (mine, wait) = synchronized(lock) {
            inflight[key]?.let { null to it } ?: (kotlinx.coroutines.CompletableDeferred<Unit>().also { inflight[key] = it } to null)
        }
        if (wait != null) { wait.await(); return }
        try { loadNow(url, key, headers, width) } finally { synchronized(lock) { inflight.remove(key) }; mine!!.complete(Unit) }
    }

    private suspend fun loadNow(url: String, key: String, headers: Map<String, String>, width: Int) {
        gate.withPermit {
            if (synchronized(lock) { cache.get(key) } != null) return@withPermit
            withContext(Dispatchers.IO) {
                val t0 = System.currentTimeMillis()
                runCatching {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 10_000
                    c.readTimeout = 30_000
                    headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                    val bytes = try {
                        if (c.responseCode !in 200..299) null
                        else c.inputStream.use { inp ->
                            // abbrechbar: blättert man weiter, wird der Download sofort beendet
                            val out = java.io.ByteArrayOutputStream(c.contentLength.takeIf { it > 0 } ?: 65_536)
                            val buf = ByteArray(32_768)
                            while (true) {
                                if (!kotlinx.coroutines.currentCoroutineContext().isActive) { VLog.d("BILD", "abgebrochen · ${url.substringAfter("/assets/").substringBefore('/')}"); return@withContext }
                                val n = inp.read(buf); if (n < 0) break; out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                    } finally { c.disconnect() }
                    val bmp = bytes?.let { decode(it, width) }
                    bmp?.let { put(key, it) }
                    VLog.d("BILD", "${url.substringAfter("/assets/").substringBefore('/')} · Breite $width · ${System.currentTimeMillis() - t0} ms" +
                        if (bmp == null) " · !!! nicht geladen (HTTP ${runCatching { c.responseCode }.getOrNull()})" else " · ${bytes.size / 1024} KB")
                }.onFailure { VLog.d("BILD", "!!! ${url.substringAfter("/assets/").substringBefore('/')} · ${it.javaClass.simpleName} ${it.message?.take(100)}") }
            }
        }
    }

    private fun decode(bytes: ByteArray, width: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        val sampled = bounds.outWidth / sample
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
            // Rest der Verkleinerung gleich beim Dekodieren, nicht erst beim Zeichnen
            if (sampled > width * 1.1f) { inScaled = true; inDensity = sampled; inTargetDensity = width }
        }
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        return orient(bmp, bytes)
    }

    /**
     * Originale (volle Qualität) tragen die Drehung oft nur als EXIF-Angabe; BitmapFactory beachtet sie nicht,
     * dann stünde das Foto auf dem Kopf oder quer. Vorschaubilder vom Server sind schon richtig gedreht (Angabe 1).
     */
    private fun orient(bmp: Bitmap, bytes: ByteArray): Bitmap {
        if (android.os.Build.VERSION.SDK_INT < 24) return bmp
        val o = runCatching {
            android.media.ExifInterface(java.io.ByteArrayInputStream(bytes))
                .getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(1)
        if (o <= 1) return bmp
        val m = android.graphics.Matrix()
        when (o) {
            2 -> m.setScale(-1f, 1f)
            3 -> m.setRotate(180f)
            4 -> m.setScale(1f, -1f)
            5 -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            6 -> m.setRotate(90f)
            7 -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            8 -> m.setRotate(-90f)
            else -> return bmp
        }
        return runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true) }.getOrNull()
            ?.also { if (it !== bmp) bmp.recycle() } ?: bmp
    }

    /** Bei Speicherdruck: freigeben, was gerade nicht angezeigt wird. */
    fun stats(): String = synchronized(lock) { "Bildspeicher ${cache.size() / 1_048_576} von ${budget / 1_048_576} MB, ${cache.snapshot().size} Bilder" }

    fun trim(all: Boolean) = synchronized(lock) { if (all) cache.evictAll() else cache.trimToSize(budget / 2) }

    fun clear() = trim(true)

    /** Nur für Vorschau-Tests: großzügiger Speicher, damit keine Testbilder verdrängt werden. */
    fun budgetForTests(mb: Int) = synchronized(lock) { budget = mb shl 20; cache.resize(budget) }

    /** Nur für Vorschau-Tests: Bild ohne Server in den Cache legen. */
    fun prime(url: String, width: Int, bmp: Bitmap) = put("$url#$width", bmp)
}

/** Hält ein angezeigtes Bild fest und gibt es frei, sobald es nicht mehr angezeigt wird. */
private class Held(val url: String?, val width: Int) : RememberObserver {
    var img by mutableStateOf(url?.let { Images.acquire(it, width) })
    var gone = false
    fun set(i: ImageBitmap?) { if (gone || img != null) i?.let(Images::release) else img = i }
    private fun drop() { gone = true; img?.let(Images::release); img = null }
    override fun onRemembered() {}
    override fun onForgotten() = drop()
    override fun onAbandoned() = drop()
}

/** Bild vom Server; bis es da ist, eine dunkle Fläche. */
@Composable
fun NetImage(
    url: String?,
    modifier: Modifier = Modifier,
    width: Int = 480,
    contentScale: ContentScale = ContentScale.Crop,
    placeholder: Color = Color(0xFF1C1F26),
    fade: Boolean = false,   // weich einblenden, sobald das Bild da ist
) {
    val api = LocalApi.current
    val held = remember(url, width) { Held(url, width) }
    LaunchedEffect(held) {
        if (url != null && held.img == null) {
            Images.load(url, api?.headers.orEmpty(), width)
            held.set(Images.acquire(url, width))
        }
    }
    Box(modifier.background(placeholder)) {
        val a by androidx.compose.animation.core.animateFloatAsState(
            if (held.img != null || !fade) 1f else 0f, androidx.compose.animation.core.tween(if (fade) 600 else 0), label = "img")
        held.img?.let { Image(it, contentDescription = null, contentScale = contentScale, modifier = Modifier.matchParentSize(), alpha = if (fade) a else 1f) }
    }
}
