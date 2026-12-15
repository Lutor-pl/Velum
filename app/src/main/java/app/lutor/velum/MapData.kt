// Velum
// Copyright © 2026 Lutor (https://github.com/Lutor-pl)

package app.lutor.velum

import android.content.res.AssetManager
import androidx.compose.ui.graphics.Path
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.tan

/**
 * Offline-Kartendaten (Natural Earth, GeoNames), erzeugt mit tools/build_map_data.py.
 * Koordinaten sind Grad × 1000; Flächen werden einmalig in Weltkoordinaten (Mercator, 0…1) umgerechnet.
 */
class MapFeature(val name: String, val code: String, val bbox: IntArray, val parts: List<IntArray>) {
    /** Weltkoordinaten-Rahmen: minX, minY, maxX, maxY */
    val world: FloatArray = floatArrayOf(Geo.x(bbox[0] / 1000.0), Geo.y(bbox[3] / 1000.0), Geo.x(bbox[2] / 1000.0), Geo.y(bbox[1] / 1000.0))
    private var cached: Path? = null

    fun path(closed: Boolean): Path = cached ?: Path().also { p ->
        for (part in parts) {
            var i = 0
            while (i < part.size) {
                val x = Geo.x(part[i] / 1000.0); val y = Geo.y(part[i + 1] / 1000.0)
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                i += 2
            }
            if (closed) p.close()
        }
        cached = p
    }

    fun contains(lon: Double, lat: Double): Boolean {
        val x = (lon * 1000).toInt(); val y = (lat * 1000).toInt()
        if (x < bbox[0] || x > bbox[2] || y < bbox[1] || y > bbox[3]) return false
        var inside = false
        for (p in parts) {
            var j = p.size - 2
            var i = 0
            while (i < p.size) {
                val xi = p[i]; val yi = p[i + 1]; val xj = p[j]; val yj = p[j + 1]
                if ((yi > y) != (yj > y) && x < (xj - xi).toLong() * (y - yi) / (yj - yi).toDouble() + xi) inside = !inside
                j = i; i += 2
            }
        }
        return inside
    }
}

class MapLayer(val features: List<MapFeature>) {
    fun find(lon: Double, lat: Double): MapFeature? = features.firstOrNull { it.contains(lon, lat) }
}

class Places(val names: Array<String>, val lon: FloatArray, val lat: FloatArray, val pop: IntArray)

object Geo {
    fun x(lon: Double): Float = ((lon + 180.0) / 360.0).toFloat()
    fun y(lat: Double): Float {
        val l = lat.coerceIn(-85.0, 85.0) * PI / 180.0
        return ((1.0 - ln(tan(l) + 1.0 / kotlin.math.cos(l)) / PI) / 2.0).toFloat()
    }
    fun lat(y: Float): Double = atan(kotlin.math.sinh(PI * (1 - 2 * y))) * 180.0 / PI
    fun lon(x: Float): Double = x * 360.0 - 180.0
    @Suppress("unused") private fun unusedExp() = exp(0.0)
}

class MapData(
    val countriesLow: MapLayer, val countries: MapLayer, val regions: MapLayer,
    val lakesLow: MapLayer, val lakes: MapLayer, val rivers: MapLayer, val places: Places,
) {
    companion object {
        @Volatile private var instance: MapData? = null

        fun get(assets: AssetManager): MapData = instance ?: synchronized(this) {
            instance ?: MapData(
                layer(assets, "countries_low"), layer(assets, "countries"), layer(assets, "regions"),
                layer(assets, "lakes_low"), layer(assets, "lakes"), layer(assets, "rivers"), places(assets),
            ).also { instance = it }
        }

        private fun open(assets: AssetManager, name: String) = Reader(BufferedInputStream(assets.open("map/$name.bin"), 1 shl 16))

        private fun layer(assets: AssetManager, name: String): MapLayer = open(assets, name).use { r ->
            r.header()
            val n = r.varint()
            val out = ArrayList<MapFeature>(n)
            repeat(n) {
                val fname = r.str(); val code = r.str()
                val bbox = IntArray(4) { r.zz() }
                val parts = List(r.varint()) {
                    val pts = r.varint()
                    val a = IntArray(pts * 2)
                    var x = 0; var y = 0
                    for (i in 0 until pts) { x += r.zz(); y += r.zz(); a[2 * i] = x; a[2 * i + 1] = y }
                    a
                }
                out += MapFeature(fname, code, bbox, parts)
            }
            MapLayer(out)
        }

        private fun places(assets: AssetManager): Places = open(assets, "places").use { r ->
            r.header()
            val n = r.varint()
            val names = Array(n) { "" }; val lon = FloatArray(n); val lat = FloatArray(n); val pop = IntArray(n)
            for (i in 0 until n) {
                names[i] = r.str(); r.str()
                lon[i] = r.int32() / 10000f; lat[i] = r.int32() / 10000f; pop[i] = r.int32()
            }
            Places(names, lon, lat, pop)
        }
    }
}

private class Reader(input: InputStream) : AutoCloseable {
    private val d = DataInputStream(input)
    fun header() { val m = ByteArray(4); d.readFully(m); d.readUnsignedByte(); d.readUnsignedByte() }
    fun varint(): Int {
        var shift = 0; var r = 0L
        while (true) {
            val b = d.readUnsignedByte()
            r = r or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return r.toInt()
            shift += 7
        }
    }
    fun zz(): Int {
        var shift = 0; var r = 0L
        while (true) {
            val b = d.readUnsignedByte()
            r = r or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
        }
        return ((r ushr 1) xor -(r and 1)).toInt()
    }
    fun str(): String {
        val len = d.readUnsignedByte() or (d.readUnsignedByte() shl 8)
        if (len == 0) return ""
        val b = ByteArray(len); d.readFully(b); return String(b, Charsets.UTF_8)
    }
    fun int32(): Int {
        val a = d.readUnsignedByte(); val b = d.readUnsignedByte(); val c = d.readUnsignedByte(); val e = d.readUnsignedByte()
        return a or (b shl 8) or (c shl 16) or (e shl 24)
    }
    override fun close() = d.close()
}
