// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.OffsetDateTime

/** Vorschaubilder der wichtigsten Seiten mit Beispielbildern (ohne Server). Ergebnis im Ordner build/previews */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
class PreviewTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val api = ImmichApi("http://vorschau", "x")
    private val samples = listOf("winter", "see", "wald", "sonnenuntergang", "berge", "kueste", "herbst", "stadt", "fruehling", "nacht")

    private fun prime() {
        Images.budgetForTests(512)
        for ((i, s) in samples.withIndex()) {
            val full = javaClass.getResourceAsStream("/sample/$s.jpg")!!.use { BitmapFactory.decodeStream(it) }
            val bmp = Bitmap.createScaledBitmap(full, 480, 300, true)
            val id = "id$i"
            for (w in listOf(160, 200, 220, 300, 320, 420, 1280, 1920)) {
                Images.prime(api.thumbUrl(id), w, bmp); Images.prime(api.thumbUrl(id, true), w, bmp)
            }
        }
    }

    private fun shot(name: String, realWaitMs: Long = 0) {
        rule.mainClock.advanceTimeBy(1500)
        if (realWaitMs > 0) { Thread.sleep(realWaitMs); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle(); Thread.sleep(realWaitMs / 2); rule.mainClock.advanceTimeBy(1500) }
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(Canvas(bmp)) }
        File("build/previews").mkdirs()
        File("build/previews/$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun state(): AppState {
        val s = AppState(Accounts(ApplicationProvider.getApplicationContext()))
        s.api = api
        s.account = Account("u1", "Slawek", "s@example.org", true, null, "", "")
        s.me = Me("u1", "Slawek", "s@example.org")
        return s
    }

    private fun asset(i: Int) = Asset("id${i % 10}", false, OffsetDateTime.parse("2023-12-10T10:00:00+01:00"), city = "Berlin")

    @Test fun start() {
        prime()
        val s = state()
        s.data.memories = (0 until 6).map { m -> Memory("m$m", 2023 - m, null, (0 until 8).map { asset(m + it) }) }; s.data.memoriesDay = java.time.LocalDate.now()
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { HomeScreen(s); Rail(Page.Start, "S", {}) } } }
        shot("01-start")
    }

    @Test fun albums() {
        prime()
        val s = state()
        s.data.albums = (0 until 9).map { Album("a$it", listOf("Ausflüge", "Fotos mit Franz", "Camera", "Urlaub", "Garten")[it % 5], "id$it", 120 + it, null, null, false, "Slawek", true, emptyList()) }
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { AlbumsScreen(s); Rail(Page.Albums, "S", {}) } } }
        shot("02-alben")
    }

    @Test fun map() {
        prime()
        val s = state()
        val spots = listOf(13.40 to 52.52, 13.45 to 52.50, 13.10 to 54.30, 10.60 to 51.80, 14.10 to 50.92, 7.10 to 50.00, 4.90 to 52.37, 9.99 to 53.55, 11.57 to 48.14, 8.68 to 50.11)
        MapData.get(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        // Verteilung ähnlich einer echten Fotosammlung: wenige Schwerpunkte mit vielen Fotos, viele mit wenigen
        val rnd = java.util.Random(7)
        val hot = listOf(
            doubleArrayOf(7.3, 50.2, 0.45, 1500.0), doubleArrayOf(8.6, 50.0, 0.35, 600.0), doubleArrayOf(9.4, 51.9, 0.3, 350.0),
            doubleArrayOf(7.6, 48.7, 0.4, 500.0), doubleArrayOf(11.3, 46.6, 0.35, 600.0), doubleArrayOf(14.3, 47.4, 0.4, 300.0),
            doubleArrayOf(16.3, 48.2, 0.2, 320.0), doubleArrayOf(11.58, 48.14, 0.06, 260.0), doubleArrayOf(19.9, 50.05, 0.12, 260.0),
            doubleArrayOf(14.42, 50.08, 0.1, 140.0), doubleArrayOf(13.4, 52.5, 0.1, 60.0), doubleArrayOf(12.0, 49.1, 0.3, 90.0),
            doubleArrayOf(9.9, 49.8, 0.3, 140.0), doubleArrayOf(10.0, 53.55, 0.1, 40.0),
        )
        var n = 0
        s.data.markers = hot.flatMap { h ->
            (0 until h[3].toInt()).map {
                n++
                Marker("id${n % 10}", h[1] + rnd.nextGaussian() * h[2] * 0.7, h[0] + rnd.nextGaussian() * h[2], "Ort ${n % 40}", "Deutschland")
            }
        }
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { PlacesScreen(s); if (!s.railHidden) Rail(Page.Places, "S", {}) } } }
        shot("03-orte-karte", 3000)
    }

    @Test fun viewer() {
        prime()
        val s = state()
        val list = (0 until 20).map { asset(it) }
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize()) { ViewerScreen(s, Overlay.Viewer(list, 6, false), 6); Rail(Page.Start, "S", {}) } } }
        rule.mainClock.advanceTimeBy(500)
        shot("07-einzelbild")
    }

    @Test fun albumsOverview() {
        prime()
        val s = state()
        val names = listOf("Ausflüge mit Victor", "Fotos mit Franz", "Camera", "Urlaub Ostsee", "Garten", "Weihnachten", "Geburtstag Mama", "Skiurlaub", "Hochzeit", "Wandern", "Herbst", "Zoo")
        val list = names.mapIndexed { i, n -> Album("a$i", n, "id${i % 10}", 40 + i * 13, OffsetDateTime.parse("2025-0${1 + i % 9}-10T10:00:00+01:00"), null, false, "Slawek", true, emptyList()) }
        val ov = Overlay.Albums("Alben", list)
        s.overlays = listOf(ov)
        rule.setContent { CompositionLocalProvider(LocalApi provides api, LocalRailFr provides s.railFr) { Box(Modifier.fillMaxSize().background(C.bg)) { AlbumsOverview(s, ov); Rail(Page.Albums, "S", {}, showAvatar = false) } } }
        shot("15-alle-alben", 800)
    }

    @Test fun viewerInfo() {
        prime()
        val s = state()
        MapData.get(ApplicationProvider.getApplicationContext<android.content.Context>().assets)
        AssetInfos.cache["id6"] = AssetInfo("Apple", "iPhone 15 Pro", "iPhone 15 Pro back triple camera 6.86mm f/1.78", 50.3569, 7.5890,
            "Koblenz", "Rheinland-Pfalz", "Germany", 1.78, "1/120", 80, 6.86, 4032, 3024, 3_412_000, "IMG_4821.HEIC")
        val list = (0 until 20).map { Asset("id${it % 10}", false, OffsetDateTime.parse("2026-09-19T16:42:00+02:00"), city = "Koblenz", country = "Germany") }
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize()) { ViewerScreen(s, Overlay.Viewer(list, 6, true), 6, infoInit = true) } } }
        rule.mainClock.advanceTimeBy(500)
        shot("13-info-mit-karte", 2500)
    }

    @Test fun viewerInfoNoGps() {
        prime()
        val s = state()
        AssetInfos.cache["id3"] = AssetInfo("samsung", "SM-S918B", null, null, null, null, null, null, 2.4, "1/50", 200, 2.2, 4000, 3000, 2_850_000, "20260919_164200.jpg")
        val list = (0 until 20).map { Asset("id${it % 10}", false, OffsetDateTime.parse("2026-09-19T16:42:00+02:00")) }
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize()) { ViewerScreen(s, Overlay.Viewer(list, 3, false), 6, infoInit = true) } } }
        rule.mainClock.advanceTimeBy(500)
        shot("14-info-ohne-gps", 800)
    }

    @Test fun peopleOverview() {
        prime(); val s = state()
        val names = listOf("Victor", "Franz", "Anna", "Marek", "Ola", "Kasia", "Tomek", "Ewa", "Jan", "Lena", "Piotr", "Maria", "")
        for (i in names.indices) {
            val b = javaClass.getResourceAsStream("/sample/${samples[i % 10]}.jpg")!!.use { BitmapFactory.decodeStream(it) }
            Images.prime(api.personThumbUrl("p$i"), 200, Bitmap.createScaledBitmap(b, 200, 200, true))
        }
        val ov = Overlay.People(names.mapIndexed { i, n -> Person("p$i", n) }); s.open(ov)
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { PeopleOverview(s, ov); Rail(Page.People, "S", {}, showAvatar = false) } } }
        shot("16-alle-personen")
    }

    @Test fun sprachen() {
        for ((code, name) in listOf("en" to "englisch", "pl" to "polnisch", "tr" to "tuerkisch")) {
            L10n.use(java.util.Locale(code))
            prime(); val s = state()
            AssetInfos.cache["id6"] = AssetInfo("Apple", "iPhone 15 Pro", null, 50.3569, 7.5890, "Koblenz", "Rheinland-Pfalz", "Germany", 1.78, "1/120", 80, 6.86, 4032, 3024, 3_412_000, "IMG_4821.HEIC")
            val list = (0 until 20).map { Asset("id${it % 10}", false, OffsetDateTime.parse("2026-09-19T16:42:00+02:00"), city = "Koblenz", country = "Germany") }
            val ov = Overlay.Viewer(list, 6, false)
            rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize()) { ViewerScreen(s, ov, 6, infoInit = true); Rail(Page.Start, "S", {}) } } }
            rule.mainClock.advanceTimeBy(500)
            shot("20-sprache-$name", 2500)
            break
        }
        L10n.use(java.util.Locale.GERMANY)
    }

    @Test fun menu() {
        prime()
        val s = state()
        s.data.memories = (0 until 6).map { m -> Memory("m$m", 2023 - m, null, (0 until 8).map { asset(m + it) }) }; s.data.memoriesDay = java.time.LocalDate.now()
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { Backdrop(api.thumbUrl("a0", true)); Rail(Page.Start, "S", {}, initiallyOpen = true) } } }
        shot("01b-menue-offen")
    }

    @Test fun grid() {
        prime()
        val s = state()
        rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { PeopleScreen(s.also { it.data.people = (0 until 8).map { i -> Person("p$i", listOf("Anna", "Franz", "", "Slawek")[i % 4]) } }); Rail(Page.People, "S", {}) } } }
        shot("08-personen")
    }

    private fun timeline(): Pair<List<Bucket>, Map<String, List<Asset>>> {
        val months = (0 until 14).map { java.time.LocalDate.of(2026, 12, 1).minusMonths(it.toLong()) }
        val bs = months.map { Bucket("${it}T00:00:00.000Z", 20 + it.monthValue) }
        val data = bs.associate { b ->
            val m = java.time.LocalDate.of(b.year, b.month, 1)
            b.key to (0 until b.count).map { i -> Asset("id${(i + b.month) % 10}", i % 9 == 4, OffsetDateTime.of(m.plusDays((i / 3).toLong()).atTime(10, i % 60), java.time.ZoneOffset.ofHours(1)), duration = "0:00:12.000") }
                .sortedByDescending { it.takenAt }
        }
        return bs to data
    }

    @Test fun gridYear() { prime(); val s = state(); rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { GridScreen(s, Overlay.Grid("Alle Fotos", TimelineFilter()), timeline(), TimeZoom.Year); Rail(Page.Photos, "S", {}) } } }; shot("09-alle-fotos-jahr") }
    @Test fun gridMonth() { prime(); val s = state(); rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { GridScreen(s, Overlay.Grid("Alle Fotos", TimelineFilter()), timeline(), TimeZoom.Month); Rail(Page.Photos, "S", {}) } } }; shot("10-alle-fotos-monat") }
    @Test fun gridWeek() { prime(); val s = state(); rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { GridScreen(s, Overlay.Grid("Alle Fotos", TimelineFilter()), timeline(), TimeZoom.Week); Rail(Page.Photos, "S", {}) } } }; shot("11-alle-fotos-woche") }
    @Test fun gridDay() { prime(); val s = state(); rule.setContent { CompositionLocalProvider(LocalApi provides api) { Box(Modifier.fillMaxSize().background(C.bg)) { GridScreen(s, Overlay.Grid("Alle Fotos", TimelineFilter()), timeline(), TimeZoom.Day); Rail(Page.Photos, "S", {}) } } }; shot("12-alle-fotos-tag") }

    @Test fun picker() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val acc = Accounts(ctx)
        acc.put(Account("u1", "Slawek", "s@example.org", true, null, "", ""))
        acc.put(Account("u2", "Anna", "a@example.org", false, null, "", ""))
        acc.setPin("u1", "1234"); acc.setPin("u2", "1234")
        val s = AppState(acc)
        rule.setContent { Box(Modifier.fillMaxSize().glacier()) { PickerScreen(s) } }
        shot("04-wer-schaut")
    }

    @Test fun pin() {
        rule.setContent { Box(Modifier.fillMaxSize().glacier()) { PinDialog("PIN für Anna", false, {}, { false }) {} } }
        shot("05-pin")
    }

    @Test fun setup() {
        val s = AppState(Accounts(ApplicationProvider.getApplicationContext()))
        rule.setContent { Box(Modifier.fillMaxSize().glacier()) { SetupScreen(s) } }
        shot("06-einrichten")
    }

    @Test fun setupServer() {
        val s = AppState(Accounts(ApplicationProvider.getApplicationContext()))
        rule.setContent { Box(Modifier.fillMaxSize().glacier()) { SetupScreen(s, previewName = "Slawek") } }
        shot("06b-server-anmelden")
    }
}
