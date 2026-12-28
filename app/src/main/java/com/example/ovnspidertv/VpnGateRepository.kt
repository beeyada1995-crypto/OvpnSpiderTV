package com.example.ovnspidertv

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class VpnGateRepository {
    suspend fun load(): List<Server> = withContext(Dispatchers.IO) {
        val connection = (URL("https://www.vpngate.net/api/iphone/").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 25000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "OpenVPNSpiderTV/1.2 Android")
            setRequestProperty("Accept", "text/plain,*/*")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("VPNGate HTTP $code")
            val lines = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readLines() }
            // VPNGate marks its CSV header with #HostName, not with an asterisk.
            val headerIndex = lines.indexOfFirst {
                it.trimStart().removePrefix("\uFEFF").startsWith("#HostName,", ignoreCase = true)
            }
            if (headerIndex < 0) throw IllegalStateException("VPNGate CSV header not found")
            val result = ArrayList<Server>()
            for (raw in lines.drop(headerIndex + 1)) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("*") || line.startsWith("#")) continue
                val fields = parseCsv(line)
                if (fields.size < 15) continue
                val ip = fields[1].trim()
                val score = fields[2].trim().toIntOrNull() ?: 0
                val country = fields[5].trim().ifBlank { fields[6].trim() }
                val encoded = fields[14].trim()
                if (ip.isBlank() || encoded.isBlank()) continue
                try {
                    val config = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                    if (config.contains("client") && Regex("(?m)^\\s*remote\\s+").containsMatchIn(config)) {
                        result.add(Server(country, ip, score, -1, config))
                    }
                } catch (_: IllegalArgumentException) {
                    // Ignore malformed profile rows and keep parsing the remaining servers.
                }
            }
            result.distinctBy { it.ip }.sortedByDescending { it.score }
        } finally {
            connection.disconnect()
        }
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
                    field.append('"'); i++
                }
                ch == '"' -> quoted = !quoted
                ch == ',' && !quoted -> {
                    values.add(field.toString()); field.setLength(0)
                }
                else -> field.append(ch)
            }
            i++
        }
        values.add(field.toString())
        return values
    }
}
