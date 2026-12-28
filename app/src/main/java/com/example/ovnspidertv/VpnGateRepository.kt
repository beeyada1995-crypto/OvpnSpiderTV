package com.example.ovnspidertv
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class VpnGateRepository {
    suspend fun load(): List<Server> = withContext(Dispatchers.IO) {
        val c = URL("https://www.vpngate.net/api/iphone/").openConnection() as HttpURLConnection
        c.connectTimeout = 12000; c.readTimeout = 20000
        try {
            val lines = c.inputStream.bufferedReader().readLines()
            val headerIndex = lines.indexOfFirst { it.startsWith("*") }
            if (headerIndex < 0) return@withContext emptyList()
            lines.drop(headerIndex + 1).filter { it.isNotBlank() && !it.startsWith("*") }.mapNotNull { line ->
                val p = line.split(",")
                if (p.size < 15) null else try {
                    val cfg = String(Base64.decode(p[14].trim('"'), Base64.DEFAULT))
                    if (!cfg.contains("client") || !cfg.contains("remote")) return@mapNotNull null
                    Server(p[5].trim('"'), p[1].trim('"'), p[2].toIntOrNull() ?: 0, -1, cfg)
                } catch (_: Exception) { null }
            }
        } finally { c.disconnect() }
    }
}
