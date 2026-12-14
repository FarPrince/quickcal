package dev.quickcal

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A place Google Maps suggests for what is being typed: the whole [address], and its [name] and [area] to show. */
data class PlaceHit(val address: String, val name: String, val area: String)

/** The request the Google Maps search box makes as you type. It needs no key, cookie or location. */
fun suggestUrl(text: String): String {
    fun q(s: String) = URLEncoder.encode(s, "UTF-8")
    val pb = "!2i${text.length}!7i10!10b1"
    return "https://www.google.com/s?tbm=map&gs_ri=maps&suggest=p&authuser=0&hl=en&pb=${q(pb)}&q=${q(text)}"
}

private fun Any?.at(vararg path: Int): Any? = path.fold(this) { node, i -> (node as? JSONArray)?.opt(i)?.takeIf { it != JSONObject.NULL } }

/** Places only: the answer also lists searches ("pizza near me"), which have no area and are no use as an address. */
fun parseSuggestions(answer: String): List<PlaceHit> {
    val rows = JSONArray(answer.substring(answer.indexOf('['))).at(0, 1) as? JSONArray ?: return emptyList()
    return (0 until rows.length()).mapNotNull { i ->
        val place = rows.opt(i).at(22) ?: return@mapNotNull null
        val address = place.at(0, 0) as? String ?: return@mapNotNull null
        val area = place.at(2, 0) as? String ?: return@mapNotNull null
        PlaceHit(address, place.at(1, 0) as? String ?: address, area)
    }.distinctBy { it.address }
}

/** Blocks; call it off the main thread. */
fun fetchSuggestions(text: String): List<PlaceHit> {
    val c = URL(suggestUrl(text)).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 5_000
        c.readTimeout = 5_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/150.0.0.0 Safari/537.36")
        if (c.responseCode != 200) return emptyList()
        return parseSuggestions(c.inputStream.bufferedReader().readText())
    } finally {
        c.disconnect()
    }
}
