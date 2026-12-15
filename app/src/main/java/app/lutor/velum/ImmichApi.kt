// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.OffsetDateTime

/** Ein Foto oder Video auf dem Server. */
data class Asset(
    val id: String,
    val isVideo: Boolean,
    val takenAt: OffsetDateTime?,
    val ratio: Float = 1.5f,
    val city: String? = null,
    val country: String? = null,
    val duration: String? = null,
)

/** Erinnerung „Heute vor X Jahren“; [day] ist der Tag, für den Immich sie erzeugt hat. */
data class Memory(val id: String, val year: Int, val memoryAt: OffsetDateTime?, val assets: List<Asset>, val day: LocalDate? = null)

data class Album(
    val id: String,
    val name: String,
    val coverId: String?,
    val count: Int,
    val start: OffsetDateTime?,
    val end: OffsetDateTime?,
    val shared: Boolean,
    val ownerName: String,
    val ownedByMe: Boolean,
    val members: List<String>,
)

data class Person(val id: String, val name: String)

data class Marker(val id: String, val lat: Double, val lon: Double, val city: String?, val country: String?)

data class Bucket(val key: String, val count: Int) {
    val year: Int get() = key.take(4).toIntOrNull() ?: 0
    val month: Int get() = key.substring(5, 7).toIntOrNull() ?: 1
}

data class Me(val id: String, val name: String, val email: String)

/** Filter für die Zeitleiste: alle Fotos, ein Album oder eine Person. */
/** Feste Menge von Fotos (z. B. ein Ort auf der Karte); gleich ist sie, wenn [key] gleich ist. */
class LocalSet(val key: String, val ids: List<String>) {
    override fun equals(other: Any?) = other is LocalSet && other.key == key
    override fun hashCode() = key.hashCode()
}

data class TimelineFilter(val albumId: String? = null, val personId: String? = null, val local: LocalSet? = null) {
    fun query(): String = when {
        albumId != null -> "albumId=$albumId"
        personId != null -> "personId=$personId&visibility=timeline"
        else -> "visibility=timeline&withPartners=true&withStacked=true"
    }
}

class ApiException(val code: Int, message: String) : IOException(message)

/** Zugriff auf die Immich-REST-Schnittstelle (ab Server 2.x / 3.x). */
class ImmichApi(val base: String, @Volatile private var token: String, private val relogin: (suspend () -> String?)? = null) {

    val headers: Map<String, String> get() = mapOf("Authorization" to "Bearer $token")

    fun thumbUrl(id: String, big: Boolean = false) = "$base/api/assets/$id/thumbnail?size=${if (big) "preview" else "thumbnail"}"
    fun personThumbUrl(id: String) = "$base/api/people/$id/thumbnail"
    /** Volle Qualität: bei JPEG das Original, bei HEIC/RAW die Vollbild-Fassung des Servers (sonst die Vorschau). */
    fun fullUrl(id: String) = "$base/api/assets/$id/thumbnail?size=fullsize"
    fun videoUrl(id: String) = "$base/api/assets/$id/video/playback"

    private suspend fun request(path: String, method: String = "GET", body: JSONObject? = null): String =
        try { send(path, method, body) } catch (e: ApiException) {
            // Sitzung abgelaufen: mit den gespeicherten Zugangsdaten neu anmelden und einmal wiederholen
            val fresh = if (e.code == 401) relogin?.invoke() else null
            if (fresh == null) throw e
            token = fresh
            send(path, method, body)
        }

    private suspend fun send(path: String, method: String, body: JSONObject?): String =
        withContext(Dispatchers.IO) {
            val c = URL("$base/api/$path").openConnection() as HttpURLConnection
            val t0 = System.currentTimeMillis()
            val p = path.substringBefore('?')
            try {
                c.requestMethod = method
                c.connectTimeout = 10_000
                c.readTimeout = 30_000
                c.setRequestProperty("Authorization", "Bearer $token")
                c.setRequestProperty("Accept", "application/json")
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = c.responseCode
                if (code !in 200..299) {
                    val msg = runCatching { c.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                    VLog.d("SERVER", "!!! $method $p → HTTP $code nach ${System.currentTimeMillis() - t0} ms")
                    throw ApiException(code, "HTTP $code ${msg.take(200)}")
                }
                c.inputStream.bufferedReader().readText().also { VLog.d("SERVER", "$method $p · ${System.currentTimeMillis() - t0} ms · ${it.length / 1024} KB") }
            } catch (e: java.io.IOException) {
                if (e !is ApiException) VLog.d("SERVER", "!!! $method $p · Netzwerkfehler: ${e.javaClass.simpleName} ${e.message?.take(120)}")
                throw e
            } finally {
                c.disconnect()
            }
        }

    private suspend fun obj(path: String) = JSONObject(request(path))
    private suspend fun arr(path: String) = JSONArray(request(path))

    suspend fun me(): Me = obj("users/me").let { Me(it.getString("id"), it.optString("name"), it.optString("email")) }

    /** Erinnerungen eines Tages (eine pro Jahr mit Fotos an diesem Tag). */
    suspend fun memoriesFor(day: LocalDate): List<Memory> {
        val a = arr("memories?for=$day")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { m ->
            val assets = m.optJSONArray("assets")?.let { list -> (0 until list.length()).map { parseAsset(list.getJSONObject(it)) } }.orEmpty()
            if (assets.isEmpty()) null
            else Memory(m.getString("id"), m.optJSONObject("data")?.optInt("year") ?: 0, date(m.optString("memoryAt")), assets, day)
        }.sortedByDescending { it.year }
    }

    /**
     * Erinnerungen: für jedes frühere Jahr die Fotos derselben Woche (3 Tage vor bis 3 Tage nach dem heutigen Datum).
     * Immich selbst kennt nur den genauen Kalendertag – das ergibt an vielen Tagen kaum Erinnerungen.
     * Klappt die Suche nicht, gibt es die Erinnerungen des Servers.
     */
    suspend fun memories(today: LocalDate = LocalDate.now()): List<Memory> =
        runCatching { weekMemories(today) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: memoriesFor(today)

    private suspend fun weekMemories(today: LocalDate): List<Memory> {
        val zone = java.time.ZoneId.systemDefault()
        val gate = kotlinx.coroutines.sync.Semaphore(6)
        val years = kotlinx.coroutines.coroutineScope {
            (1..30).map { back ->
                async {
                    gate.withPermit {
                        val day = today.minusYears(back.toLong())
                        val from = day.minusDays(3).atStartOfDay(zone).toOffsetDateTime()
                        val to = day.plusDays(4).atStartOfDay(zone).toOffsetDateTime()
                        val body = JSONObject().put("takenAfter", from.toString()).put("takenBefore", to.toString())
                            .put("size", 250).put("order", "asc").put("visibility", "timeline")
                        val items = JSONObject(request("search/metadata", "POST", body)).optJSONObject("assets")?.optJSONArray("items")
                        val assets = items?.let { (0 until it.length()).map { i -> parseAsset(it.getJSONObject(i)) } }.orEmpty()
                            .sortedBy { it.takenAt }
                        if (assets.isEmpty()) null else Memory("week-${day.year}", day.year, from, assets, today)
                    }
                }
            }.awaitAll()
        }
        return years.filterNotNull().sortedByDescending { it.year }
    }

    suspend fun albums(me: Me): List<Album> {
        val own = arr("albums")
        val shared = runCatching { arr("albums?shared=true") }.getOrNull() ?: JSONArray()
        val seen = HashSet<String>()
        val out = ArrayList<Album>()
        for (list in listOf(own, shared)) for (i in 0 until list.length()) {
            val a = list.getJSONObject(i)
            if (seen.add(a.getString("id"))) out += parseAlbum(a, me)
        }
        return out.sortedByDescending { it.end ?: it.start }
    }

    suspend fun people(): List<Person> {
        val out = ArrayList<Person>()
        var page = 1
        while (page <= 20) {
            val o = obj("people?page=$page&size=200&withHidden=false")
            val list = o.optJSONArray("people") ?: break
            for (i in 0 until list.length()) {
                val p = list.getJSONObject(i)
                if (!p.optBoolean("isHidden")) out += Person(p.getString("id"), p.optString("name"))
            }
            if (!o.optBoolean("hasNextPage")) break
            page++
        }
        // Benannte Personen zuerst, unbenannte danach
        return out.sortedBy { it.name.isBlank() }
    }

    /** Einzelnes Foto mit Datum, Ort und Typ (für Bilder, von denen nur die Kennung bekannt ist, z. B. aus der Karte). */
    suspend fun asset(id: String): Asset = parseAsset(obj("assets/$id"))

    /** Alle Angaben für das Info-Fenster (Kamera, Ort mit Koordinaten, Belichtung, Datei). */
    suspend fun info(id: String): AssetInfo {
        val o = obj("assets/$id")
        val e = o.optJSONObject("exifInfo") ?: JSONObject()
        fun d(n: String) = if (e.isNull(n)) null else e.optDouble(n).takeIf { !it.isNaN() }
        return AssetInfo(
            make = e.str("make"), model = e.str("model"), lens = e.str("lensModel"),
            lat = d("latitude"), lon = d("longitude"),
            city = e.str("city"), state = e.str("state"), country = e.str("country"),
            fNumber = d("fNumber"), exposure = e.str("exposureTime"), iso = d("iso")?.toInt(), focal = d("focalLength"),
            width = d("exifImageWidth")?.toInt(), height = d("exifImageHeight")?.toInt(), bytes = d("fileSizeInByte")?.toLong(),
            fileName = o.str("originalFileName"),
        )
    }

    suspend fun markers(): List<Marker> {
        val a = arr("map/markers?isArchived=false")
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Marker(it.getString("id"), it.getDouble("lat"), it.getDouble("lon"), it.str("city"), it.str("country"))
        }
    }

    // Ortsfotos: Angaben je Foto holen (parallel), nach Monat sortieren – danach verhält sich alles wie „Alle Fotos“
    private val localSets = HashMap<String, Map<String, List<Asset>>>()
    private suspend fun local(set: LocalSet): Map<String, List<Asset>> {
        synchronized(localSets) { localSets[set.key] }?.let { return it }
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        val assets = kotlinx.coroutines.coroutineScope {
            set.ids.map { id -> async { gate.withPermit { runCatching { asset(id) }.getOrNull() } } }.awaitAll().filterNotNull()
        }
        val byMonth = assets.filter { it.takenAt != null }.sortedByDescending { it.takenAt }
            .groupBy { a -> "%04d-%02d-01T00:00:00.000Z".format(a.takenAt!!.year, a.takenAt.monthValue) }
        VLog.d("SERVER", "Ortsfotos geladen: ${assets.size} von ${set.ids.size}, ${byMonth.size} Monate")
        synchronized(localSets) { localSets[set.key] = byMonth }
        return byMonth
    }

    suspend fun buckets(f: TimelineFilter = TimelineFilter()): List<Bucket> {
        f.local?.let { s -> return local(s).map { (k, v) -> Bucket(k, v.size) } }
        val a = arr("timeline/buckets?${f.query()}")
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Bucket(it.getString("timeBucket"), it.getInt("count")) }
    }

    /** Inhalt eines Monats. Seit Immich 1.13x kommt er spaltenweise (je Feld eine Liste). */
    suspend fun bucket(key: String, f: TimelineFilter = TimelineFilter()): List<Asset> {
        f.local?.let { s -> return local(s)[key].orEmpty() }
        val raw = request("timeline/bucket?timeBucket=${enc(key)}&${f.query()}")
        if (raw.trimStart().startsWith("[")) {
            val a = JSONArray(raw)
            return (0 until a.length()).map { parseAsset(a.getJSONObject(it)) }
        }
        val o = JSONObject(raw)
        val ids = o.getJSONArray("id")
        val img = o.optJSONArray("isImage")
        val created = o.optJSONArray("fileCreatedAt")
        val ratio = o.optJSONArray("ratio")
        val city = o.optJSONArray("city")
        val country = o.optJSONArray("country")
        val dur = o.optJSONArray("duration")
        return (0 until ids.length()).map { i ->
            Asset(
                id = ids.getString(i),
                isVideo = img?.optBoolean(i, true) == false,
                takenAt = date(created?.optString(i)),
                ratio = ratio?.optDouble(i, 1.5)?.toFloat()?.takeIf { it > 0 } ?: 1.5f,
                city = city?.let { if (it.isNull(i)) null else it.optString(i) },
                country = country?.let { if (it.isNull(i)) null else it.optString(i) },
                duration = dur?.let { if (it.isNull(i)) null else it.optString(i) },
            )
        }
    }

    /** Die neuesten Fotos eines Filters, über mehrere Monate hinweg (für Reihen und Vorschauen). */
    suspend fun latest(f: TimelineFilter, limit: Int): List<Asset> {
        val out = ArrayList<Asset>()
        for (b in buckets(f)) {
            out += bucket(b.key, f)
            if (out.size >= limit) break
        }
        return out.take(limit)
    }

    suspend fun search(query: String): List<Asset> {
        val o = JSONObject(request("search/smart", "POST", JSONObject().put("query", query).put("size", 100)))
        val items = o.optJSONObject("assets")?.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).map { parseAsset(items.getJSONObject(it)) }
    }

    suspend fun ping(): Boolean = runCatching { JSONObject(request("server/ping")).optString("res") == "pong" }.getOrDefault(false)

    private fun parseAlbum(a: JSONObject, me: Me): Album {
        val users = a.optJSONArray("albumUsers") ?: JSONArray()
        var owner = ""
        var ownerId = ""
        val members = ArrayList<String>()
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            val user = u.optJSONObject("user") ?: continue
            val name = user.optString("name").ifBlank { user.optString("email") }
            if (u.optString("role") == "owner") { owner = name; ownerId = user.optString("id") } else members += name
        }
        // Ältere Server liefern den Besitzer separat
        a.optJSONObject("owner")?.let { owner = it.optString("name"); ownerId = it.optString("id") }
        if (ownerId.isEmpty()) ownerId = a.optString("ownerId")
        return Album(
            id = a.getString("id"),
            name = a.optString("albumName"),
            coverId = a.str("albumThumbnailAssetId"),
            count = a.optInt("assetCount"),
            start = date(a.optString("startDate")),
            end = date(a.optString("endDate")),
            shared = a.optBoolean("shared") || members.isNotEmpty(),
            ownerName = owner,
            ownedByMe = ownerId == me.id,
            members = members,
        )
    }

    private fun parseAsset(o: JSONObject): Asset {
        val exif = o.optJSONObject("exifInfo")
        val w = exif?.optDouble("exifImageWidth", 0.0) ?: 0.0
        val h = exif?.optDouble("exifImageHeight", 0.0) ?: 0.0
        return Asset(
            id = o.getString("id"),
            isVideo = o.optString("type") == "VIDEO",
            takenAt = date(o.optString("localDateTime").ifBlank { o.optString("fileCreatedAt") }),
            ratio = if (w > 0 && h > 0) (w / h).toFloat() else 1.5f,
            city = exif?.str("city"),
            country = exif?.str("country"),
            duration = o.str("duration"),
        )
    }

    companion object {
        fun date(s: String?): OffsetDateTime? =
            if (s.isNullOrBlank() || s == "null") null
            else runCatching { OffsetDateTime.parse(s) }.getOrNull()
                ?: runCatching { java.time.LocalDateTime.parse(s.removeSuffix("Z")).atOffset(java.time.ZoneOffset.UTC) }.getOrNull()
                ?: runCatching { java.time.Instant.parse(s).atOffset(java.time.ZoneOffset.UTC) }.getOrNull()

        fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}

private fun JSONObject.str(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() && it != "null" }
