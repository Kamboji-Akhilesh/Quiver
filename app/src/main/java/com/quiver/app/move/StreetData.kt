package com.quiver.app.move

import android.content.Context
import android.location.Geocoder
import com.quiver.app.move.data.MoveDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.floor

/**
 * Streets from OpenStreetMap, a ~2 km square at a time, cached on the phone for a month. Only the
 * square's corners are sent, and only once the person has switched exploring on.
 */
object StreetData {
    private const val DEG = 0.02

    /** A square of the grid. */
    data class Area(val y: Int, val x: Int) {
        val south get() = y * DEG
        val west get() = x * DEG
        val north get() = south + DEG
        val east get() = west + DEG
        val centre get() = LL(south + DEG / 2, west + DEG / 2)
        fun contains(p: LL) = p.lat >= south && p.lat < north && p.lon >= west && p.lon < east

        companion object {
            fun of(lat: Double, lon: Double) = Area(floor(lat / DEG).toInt(), floor(lon / DEG).toInt())
        }
    }

    /** The streets of [area]; null if they aren't cached and can't be fetched. */
    suspend fun ways(context: Context, area: Area): List<List<LL>>? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, "streets/${area.y}_${area.x}.json")
        val stale = !file.exists() || System.currentTimeMillis() - file.lastModified() > 30L * 24 * 3600_000
        if (stale) runCatching { fetch(area) }.onSuccess { file.parentFile?.mkdirs(); file.writeText(it) }
            .onFailure { android.util.Log.w("Streets", "couldn't fetch streets", it) }
        if (!file.exists()) return@withContext null
        runCatching { parse(file.readText()) }.getOrNull()
    }

    private fun fetch(a: Area): String {
        // Footways and roads people can walk; not motorways or private ground.
        val query = "[out:json][timeout:25];way[\"highway\"][\"highway\"!~\"motorway|motorway_link|trunk|trunk_link|construction|proposed\"]" +
            "[\"access\"!~\"private|no\"](%.4f,%.4f,%.4f,%.4f);out geom;".format(java.util.Locale.ROOT, a.south, a.west, a.north, a.east)
        val c = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 10_000
            c.readTimeout = 30_000
            c.doOutput = true
            c.setRequestProperty("User-Agent", "Quiver Android app")
            c.outputStream.use { it.write("data=${URLEncoder.encode(query, "UTF-8")}".toByteArray()) }
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun parse(json: String): List<List<LL>> {
        val elements = JSONObject(json).getJSONArray("elements")
        return (0 until elements.length()).mapNotNull { i ->
            val g = elements.getJSONObject(i).optJSONArray("geometry") ?: return@mapNotNull null
            (0 until g.length()).map { g.getJSONObject(it).let { p -> LL(p.getDouble("lat"), p.getDouble("lon")) } }
        }
    }

    /** The neighbourhood or village the square is in, or null. */
    @Suppress("DEPRECATION")
    suspend fun name(context: Context, area: Area): String? = withContext(Dispatchers.IO) {
        // Kept out of Android's backup (unlike preferences): the names say where someone has been.
        val file = File(context.noBackupFilesDir, "street_names/${area.y}_${area.x}")
        runCatching { file.readText() }.getOrNull() ?: runCatching {
            Geocoder(context).getFromLocation(area.centre.lat, area.centre.lon, 1)?.firstOrNull()
                ?.let { it.subLocality ?: it.locality ?: it.subAdminArea }
        }.getOrNull()?.also { runCatching { file.parentFile?.mkdirs(); file.writeText(it) } }
    }

    /** Everything covered by every recorded activity. */
    suspend fun visited(context: Context): Pair<Set<Long>, List<LL>> = withContext(Dispatchers.IO) {
        val dao = MoveDatabase.get(context).dao()
        val cells = HashSet<Long>()
        val starts = ArrayList<LL>()
        dao.allFinished().filter { !it.auto }.forEach { m ->
            val track = dao.points(m.id).map { it.toFix() }
            cells += NewGround.cells(track)
            // Where it went, a point every so often: which squares to show.
            track.filterIndexed { i, _ -> i % 20 == 0 }.forEach { starts += LL(it.lat, it.lon) }
        }
        cells to starts
    }
}
