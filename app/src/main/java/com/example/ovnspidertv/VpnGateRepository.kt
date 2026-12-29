package com.example.ovnspidertv

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class VpnGateRepository {
    suspend fun load(): List<Server> = withContext(Dispatchers.IO) {
        val url = URL("https://www.vpngate.net/api/iphone/")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            requestMethod = "GET"
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 OpenVPNSpiderTV/1.3")
            setRequestProperty("Accept", "text/csv,text/plain,*/*")
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("VPNGate HTTP $code")
            }
            parseResponse(body)
        } finally {
            connection.disconnect()
        }
    }

    internal fun parseResponse(response: String): List<Server> {
        val lines = response.removePrefix("\uFEFF").lineSequence().toList()
        val headerIndex = lines.indexOfFirst { line ->
            val normalized = line.trim().removePrefix("\uFEFF")
            normalized.contains("#HostName", ignoreCase = true) &&
                normalized.contains("OpenVPN_ConfigData_Base64", ignoreCase = true)
        }
        if (headerIndex < 0) {
            val preview = lines.firstOrNull { it.isNotBlank() }?.take(90) ?: "빈 응답"
            throw IllegalStateException("VPNGate 데이터 형식 오류: $preview")
        }

        val headers = parseCsv(lines[headerIndex].trim().removePrefix("#"))
            .mapIndexed { index, value -> if (index == 0) value.removePrefix("#").trim() else value.trim() }
        fun column(name: String): Int = headers.indexOfFirst { it.equals(name, ignoreCase = true) }
        val ipIndex = column("IP")
        val scoreIndex = column("Score")
        val pingIndex = column("Ping")
        val countryIndex = column("CountryLong").let { if (it >= 0) it else column("CountryShort") }
        val configIndex = column("OpenVPN_ConfigData_Base64")
        if (ipIndex < 0 || configIndex < 0) {
            throw IllegalStateException("VPNGate CSV 필수 열을 찾지 못했습니다.")
        }

        val result = ArrayList<Server>()
        for (raw in lines.drop(headerIndex + 1)) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isBlank() || line.startsWith("*") || line.startsWith("#")) continue
            val fields = parseCsv(line)
            if (fields.size <= listOf(ipIndex, configIndex, countryIndex, scoreIndex, pingIndex).maxOrNull()!!) continue
            val ip = fields[ipIndex].trim()
            val encoded = fields[configIndex].trim()
            if (ip.isBlank() || encoded.isBlank()) continue
            try {
                val config = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                if (config.contains("client", ignoreCase = true) &&
                    Regex("(?m)^\\s*remote\\s+").containsMatchIn(config)) {
                    val country = if (countryIndex >= 0) fields[countryIndex].trim() else "Unknown"
                    val score = if (scoreIndex >= 0) fields[scoreIndex].trim().toIntOrNull() ?: 0 else 0
                    val ping = if (pingIndex >= 0) fields[pingIndex].trim().toIntOrNull() ?: -1 else -1
                    result.add(Server(country.ifBlank { "Unknown" }, ip, score, ping, config, ping))
                }
            } catch (_: IllegalArgumentException) {
                // Ignore a malformed server row and continue parsing.
            }
        }
        return result.distinctBy { it.ip }.sortedByDescending { it.score }
    }

    private fun parseCsv(line: String): List<String> {
        val values = ArrayList<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> {
                    field.append('"')
                    i++
                }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> {
                    values.add(field.toString())
                    field.setLength(0)
                }
                else -> field.append(ch)
            }
            i++
        }
        values.add(field.toString())
        return values
    }
}
