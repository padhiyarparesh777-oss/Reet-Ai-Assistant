package com.reet.assistant.plugins

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.sqrt

object SafeMathEvaluator {
    private val CLEANUP_KA_PERCENT = Regex("""(\d+(?:\.\d+)?)\s*(?:ka|of)\s*(\d+(?:\.\d+)?)\s*%""", RegexOption.IGNORE_CASE)

    fun evaluate(rawInput: String): Double? {
        var expr = rawInput.trim()
        if (expr.isEmpty()) return null

        expr = CLEANUP_KA_PERCENT.replace(expr) { m ->
            val base = m.groupValues[1]
            val pct = m.groupValues[2]
            "($base*($pct/100))"
        }
        expr = expr.replace(Regex("""(\d+(?:\.\d+)?)%""")) { m ->
            "(${m.groupValues[1]}/100)"
        }
        expr = expr
            .replace("×", "*")
            .replace("÷", "/")
            .replace(" ", "")

        return try {
            val parser = Parser(expr)
            val result = parser.parseExpression()
            if (parser.pos == expr.length && result.isFinite()) result else null
        } catch (_: Exception) {
            null
        }
    }

    fun formatResult(rawInput: String): String? {
        val value = evaluate(rawInput) ?: return null
        val formatted = if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e12) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
        }
        return "Result: $formatted"
    }

    private class Parser(private val s: String) {
        var pos = 0

        fun parseExpression(): Double {
            var x = parseTerm()
            while (pos < s.length) {
                when (s[pos]) {
                    '+' -> { pos++; x += parseTerm() }
                    '-' -> { pos++; x -= parseTerm() }
                    else -> break
                }
            }
            return x
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (pos < s.length) {
                when (s[pos]) {
                    '*' -> { pos++; x *= parseFactor() }
                    '/' -> {
                        pos++
                        val denom = parseFactor()
                        if (denom == 0.0) throw ArithmeticException("Division by zero")
                        x /= denom
                    }
                    else -> break
                }
            }
            return x
        }

        private fun parseFactor(): Double {
            if (pos < s.length && s[pos] == '+') {
                pos++
                return parseFactor()
            }
            if (pos < s.length && s[pos] == '-') {
                pos++
                return -parseFactor()
            }
            val x: Double
            val start = pos
            when {
                pos < s.length && s[pos] == '(' -> {
                    pos++
                    x = parseExpression()
                    if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Missing ')'")
                    pos++
                }
                pos < s.length && (s[pos].isDigit() || s[pos] == '.') -> {
                    while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                    x = s.substring(start, pos).toDouble()
                }
                s.startsWith("sqrt(", pos, ignoreCase = true) -> {
                    pos += 5
                    val inner = parseExpression()
                    if (pos >= s.length || s[pos] != ')') throw IllegalArgumentException("Missing ')'")
                    pos++
                    x = sqrt(inner)
                }
                else -> throw IllegalArgumentException("Unexpected token at $pos")
            }
            return x
        }
    }
}

object PublicKnowledgePlugin {
    suspend fun getWeather(city: String): String = withContext(Dispatchers.IO) {
        val cleanCity = city.trim().ifBlank { "Delhi" }
        val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(cleanCity, "UTF-8")}&count=1"
        val geoJson = JSONObject(fetchGetText(geoUrl))
        val results = geoJson.optJSONArray("results")
        val first = results?.optJSONObject(0)
            ?: return@withContext "Weather ke liye city '$cleanCity' nahi mili."

        val name = first.optString("name", cleanCity)
        val region = first.optString("admin1", "")
        val country = first.optString("country", "")
        val lat = first.getDouble("latitude")
        val lon = first.getDouble("longitude")

        val forecastUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,precipitation,wind_speed_10m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2"
        val weatherJson = JSONObject(fetchGetText(forecastUrl))
        val cur = weatherJson.getJSONObject("current")
        val temp = cur.optDouble("temperature_2m")
        val feels = cur.optDouble("apparent_temperature")
        val humidity = cur.optInt("relative_humidity_2m")
        val wind = cur.optDouble("wind_speed_10m")
        val code = cur.optInt("weather_code", 0)
        val cond = wmoLabel(code)

        val daily = weatherJson.optJSONObject("daily")
        val todayMax = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)
        val todayMin = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)
        val rainProb = daily?.optJSONArray("precipitation_probability_max")?.optInt(0)

        val place = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
        buildString {
            append("$place: $temp°C ($cond, feels like $feels°C)")
            append("\nHumidity: $humidity% | Wind: $wind km/h")
            if (todayMax != null && todayMin != null) {
                append(" | Today: $todayMin°C – $todayMax°C")
            }
            if (rainProb != null) {
                append(" | Rain chance: $rainProb%")
            }
        }
    }

    suspend fun convertCurrency(amount: Double, fromCode: String, toCode: String): String = withContext(Dispatchers.IO) {
        val cleanAmt = if (amount > 0.0) amount else 1.0
        val from = fromCode.trim().uppercase(Locale.US).ifBlank { "USD" }
        val to = toCode.trim().uppercase(Locale.US).ifBlank { "INR" }
        if (from == to) {
            return@withContext String.format(Locale.US, "%.2f %s = %.2f %s", cleanAmt, from, cleanAmt, to)
        }
        val url = "https://api.frankfurter.dev/v1/latest?amount=$cleanAmt&from=${URLEncoder.encode(from, "UTF-8")}&to=${URLEncoder.encode(to, "UTF-8")}"
        val root = JSONObject(fetchGetText(url))
        val rates = root.optJSONObject("rates")
        if (rates == null || !rates.has(to)) {
            return@withContext "Currency rate not available for $from -> $to."
        }
        val converted = rates.optDouble(to)
        val date = root.optString("date", "")
        String.format(Locale.US, "%.2f %s = %.2f %s (Rate date: %s)", cleanAmt, from, converted, to, date)
    }

    suspend fun defineWord(word: String): String = withContext(Dispatchers.IO) {
        val clean = word.trim().lowercase(Locale.US)
        if (clean.isEmpty()) return@withContext "Please provide an English word to define."
        val url = "https://api.dictionaryapi.dev/api/v2/entries/en/${URLEncoder.encode(clean, "UTF-8")}"
        val raw = fetchGetText(url)
        val first = org.json.JSONArray(raw).optJSONObject(0)
            ?: return@withContext "No definition found for '$clean'."
        val phonetic = first.optString("phonetic", "")
        val meanings = first.optJSONArray("meanings")
        val lines = mutableListOf<String>()
        if (meanings != null) {
            for (i in 0 until minOf(2, meanings.length())) {
                val m = meanings.optJSONObject(i) ?: continue
                val pos = m.optString("partOfSpeech", "")
                val defs = m.optJSONArray("definitions")
                val d = defs?.optJSONObject(0) ?: continue
                val defText = d.optString("definition", "")
                val example = d.optString("example", "")
                if (defText.isNotBlank()) {
                    val exPart = if (example.isNotBlank()) " (e.g., \"$example\")" else ""
                    lines.add("[$pos] $defText$exPart")
                }
            }
        }
        val header = if (phonetic.isNotBlank()) "$clean ($phonetic)" else clean
        "$header:\n" + lines.joinToString("\n").ifBlank { "No definitions available." }
    }

    suspend fun wikiSummary(topic: String): String = withContext(Dispatchers.IO) {
        val clean = topic.trim().replace(" ", "_")
        if (clean.isEmpty()) return@withContext "Please provide a topic for Wikipedia summary."
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/${URLEncoder.encode(clean, "UTF-8").replace("+", "_")}"
        val root = JSONObject(fetchGetText(url))
        val title = root.optString("title", topic)
        val extract = root.optString("extract", "").trim()
        if (extract.isBlank()) {
            "No Wikipedia summary found for '$topic'."
        } else {
            val link = root.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page", "").orEmpty()
            if (link.isNotBlank()) "$title: $extract\nSource: $link" else "$title: $extract"
        }
    }

    private fun fetchGetText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Reet-AI-Android/1.0")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IllegalStateException("API error $code: ${err.take(120)}")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun wmoLabel(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Mixed conditions"
    }
}
