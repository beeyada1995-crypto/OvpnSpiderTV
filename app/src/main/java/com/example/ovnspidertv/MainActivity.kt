package com.example.ovnspidertv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import de.blinkt.openvpn.core.ConnectionStatus
import de.blinkt.openvpn.core.VpnStatus
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import kotlin.math.max

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repository = VpnGateRepository()
    private lateinit var status: TextView
    private lateinit var vpnConnection: TextView
    private lateinit var list: LinearLayout
    private lateinit var country: Spinner
    private var servers = listOf<Server>()
    private var selected: Server? = null
    private var downloadMbps: Double? = null
    private var uploadMbps: Double? = null
    private var measuring = false
    private val openVpnPackage = "de.blinkt.openvpn"
    private val bg = Color.rgb(13, 20, 33)
    private val panel = Color.rgb(27, 39, 57)
    private val accent = Color.rgb(52, 180, 130)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(bg)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(30, 20, 30, 20)
            isFocusableInTouchMode = true
        }
        fun label(value: String, size: Float, color: Int = Color.WHITE) =
            TextView(this).apply { text = value; textSize = size; setTextColor(color); setPadding(8, 8, 8, 8) }

        root.addView(label("OpenVPN Spider TV", 28f))
        root.addView(label("서버 점수·Ping·속도를 확인해 IPTV용 서버를 추천합니다.", 15f, Color.LTGRAY))
        status = label("서버 검색 준비 중…", 16f, Color.rgb(125, 220, 180))
        root.addView(status)
        vpnConnection = label("● VPN 연결 상태 확인 중", 22f, Color.WHITE).apply {
            setPadding(20, 16, 20, 16)
            minHeight = (76 * resources.displayMetrics.density).toInt()
            gravity = android.view.Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(75, 78, 88))
                cornerRadius = 14f * resources.displayMetrics.density
            }
            isFocusable = false
        }
        root.addView(vpnConnection, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8; bottomMargin = 10 })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("IPTV 성능 측정", accent) { measurePerformance() },
            LinearLayout.LayoutParams(0, 58, 1f).apply { rightMargin = 8 })
        actions.addView(actionButton("추천 서버 연결", panel) { connectRecommended() },
            LinearLayout.LayoutParams(0, 58, 1f))
        root.addView(actions)
        root.addView(actionButton("서버 검색 / 새로고침", panel) { loadServers() },
            LinearLayout.LayoutParams(-1, 54).apply { topMargin = 6 })

        root.addView(label("국가 선택", 16f))
        country = Spinner(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            minimumHeight = (68 * resources.displayMetrics.density).toInt()
            setPadding(18, 8, 18, 8)
            setBackgroundColor(Color.rgb(45, 66, 91))
            contentDescription = "국가 선택. 확인 버튼을 눌러 국가 목록을 열고 방향키로 선택하세요."
            setOnFocusChangeListener { view, hasFocus ->
                view.background = GradientDrawable().apply {
                    setColor(if (hasFocus) Color.rgb(55, 92, 130) else Color.rgb(45, 66, 91))
                    cornerRadius = 10f * resources.displayMetrics.density
                    setStroke((if (hasFocus) 3 else 1) * resources.displayMetrics.density.toInt().coerceAtLeast(1),
                        if (hasFocus) Color.rgb(255, 205, 70) else Color.rgb(90, 115, 145))
                }
            }
        }
        root.addView(country, LinearLayout.LayoutParams(-1, 68))
        root.addView(label("서버 목록 (점수·Ping 순)", 18f))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(label("서버 검색을 시작합니다.", 16f, Color.LTGRAY))
        val scroll = ScrollView(this).apply { isFillViewport = true; isFocusable = true; addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        VpnStatus.addStateListener(vpnStateListener)
        refreshVpnState()
        loadServers()
    }

    private fun actionButton(title: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = title
        textSize = 16f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundColor(color)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun loadServers() {
        status.text = "VPNGate 서버 검색 중…"
        list.removeAllViews()
        list.addView(TextView(this).apply { text = "서버 데이터를 받는 중입니다."; textSize = 17f; setTextColor(Color.LTGRAY); setPadding(12,18,12,18) })
        country.isEnabled = false
        scope.launch {
            try {
                servers = repository.load()
                list.removeAllViews()
                if (servers.isEmpty()) {
                    status.text = "검색 완료: 표시할 서버가 없습니다."
                    list.addView(TextView(this@MainActivity).apply { text = "VPNGate에서 현재 서버를 보내지 않았습니다. 새로고침하세요."; textSize = 17f; setTextColor(Color.WHITE); setPadding(12,18,12,18) })
                    country.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("전체 국가"))
                    country.isEnabled = false
                    return@launch
                }
                val countries = listOf("전체 국가") + servers.map { it.country }.distinct().filter { it.isNotBlank() && it != "Unknown" }.sorted()
                country.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, countries)
                country.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        render(countries.getOrElse(position) { "전체 국가" })
                    }
                }
                country.isEnabled = true
                status.text = "서버 ${servers.size}개 검색됨 · VPNGate 제공 Ping 자동 표시"
                render("전체 국가")
            } catch (e: Exception) {
                servers = emptyList()
                status.text = "서버 검색 실패: ${e.message ?: e.javaClass.simpleName}"
                list.removeAllViews()
                list.addView(TextView(this@MainActivity).apply { text = "서버 목록을 가져오지 못했습니다.\n오류: ${e.message ?: e.javaClass.simpleName}"; textSize = 17f; setTextColor(Color.WHITE); setPadding(12,18,12,18) })
                country.isEnabled = false
            }
        }
    }

    private fun render(filter: String) {
        list.removeAllViews()
        val rows = servers.filter { filter == "전체 국가" || it.country == filter }
            .sortedWith(compareBy<Server> { if (it.measuredPingMs < 0) 1 else 0 }.thenBy { if (it.measuredPingMs < 0) 99999 else it.measuredPingMs }.thenByDescending { it.score })
            .take(100)
        if (rows.isEmpty()) {
            list.addView(TextView(this).apply { text = "선택한 국가에 표시할 서버가 없습니다."; textSize = 17f; setTextColor(Color.WHITE); setPadding(12,18,12,18) })
            return
        }
        rows.forEach { server ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(18, 12, 18, 12)
                minimumHeight = (94 * resources.displayMetrics.density).toInt()
                isFocusable = true
                isClickable = true
                background = GradientDrawable().apply {
                    setColor(if (selected?.ip == server.ip) Color.rgb(30, 105, 88) else panel)
                    cornerRadius = 12f * resources.displayMetrics.density
                    setStroke((if (selected?.ip == server.ip) 3 else 1) * resources.displayMetrics.density.toInt().coerceAtLeast(1),
                        if (selected?.ip == server.ip) Color.rgb(80, 235, 175) else Color.rgb(65, 83, 108))
                }
                setOnFocusChangeListener { view, hasFocus ->
                    view.background = GradientDrawable().apply {
                        setColor(if (selected?.ip == server.ip) Color.rgb(30, 105, 88) else if (hasFocus) Color.rgb(48, 72, 101) else panel)
                        cornerRadius = 12f * resources.displayMetrics.density
                        setStroke((if (hasFocus || selected?.ip == server.ip) 3 else 1) * resources.displayMetrics.density.toInt().coerceAtLeast(1),
                            if (hasFocus) Color.rgb(255, 205, 70) else if (selected?.ip == server.ip) Color.rgb(80, 235, 175) else Color.rgb(65, 83, 108))
                    }
                }
                contentDescription = "${server.country}, ${server.ip}, score ${server.score}, ping ${server.measuredPingMs}"
                setOnClickListener { selected = server; render(country.selectedItem?.toString() ?: "전체 국가"); openProfile(server) }
            }
            val primary = TextView(this).apply { text = "${server.country}   ·   ${server.ip}"; textSize = 18f; setTextColor(Color.WHITE); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            val pingText = if (server.measuredPingMs >= 0) "${server.measuredPingMs} ms" else "정보 없음"
            val secondary = TextView(this).apply {
                text = "VPNGate 점수 ${server.score}  |  Ping ${pingText}  |  ${iptvLabel(server)}"
                textSize = 14f; setTextColor(Color.LTGRAY); maxLines = 2
            }
            card.addView(primary)
            card.addView(secondary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 4 })
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 8 })
        }
    }

    private fun iptvLabel(server: Server): String = when {
        server.measuredPingMs < 0 -> "Ping 정보 없음"
        server.measuredPingMs <= 80 && server.score >= 5000 -> "IPTV 추천"
        server.measuredPingMs <= 150 -> "보통"
        else -> "지연 높음"
    }

    private fun measurePerformance() {
        if (measuring) return
        if (servers.isEmpty()) { status.text = "먼저 서버 검색을 완료해 주세요."; return }
        measuring = true
        status.text = "Ping 측정 중… 상위 서버 최대 15개를 검사합니다."
        scope.launch {
            try {
                val targets = servers.sortedByDescending { it.score }.take(15)
                val measured = withContext(Dispatchers.IO) {
                    targets.map { server -> server.copy(measuredPingMs = tcpPing(server)) }
                }
                val pingMap = measured.associate { it.ip to it.measuredPingMs }
                servers = servers.map { it.copy(measuredPingMs = pingMap[it.ip] ?: it.measuredPingMs) }
                render(country.selectedItem?.toString() ?: "전체 국가")
                status.text = "Ping 측정 완료 · 인터넷 속도 측정 중…"
                val speed = withContext(Dispatchers.IO) { measureInternetSpeed() }
                downloadMbps = speed.first
                uploadMbps = speed.second
                status.text = "측정 완료 · 다운로드 ${formatSpeed(downloadMbps)} Mbps / 업로드 ${formatSpeed(uploadMbps)} Mbps · IPTV 추천 서버를 선택할 수 있습니다."
            } catch (e: Exception) {
                status.text = "측정 일부 실패: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                measuring = false
                render(country.selectedItem?.toString() ?: "전체 국가")
            }
        }
    }

    private fun tcpPing(server: Server): Int {
        val port = Regex("(?m)^\\s*remote\\s+\\S+\\s+(\\d+)").find(server.config)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1194
        val samples = ArrayList<Long>()
        repeat(2) {
            try {
                Socket().use { socket ->
                    val start = System.nanoTime()
                    socket.connect(InetSocketAddress(server.ip, port), 1800)
                    samples.add((System.nanoTime() - start) / 1_000_000)
                }
            } catch (_: Exception) { }
        }
        return if (samples.isEmpty()) -1 else samples.average().toInt()
    }

    private fun measureInternetSpeed(): Pair<Double, Double> {
        val downloadBytes = 2 * 1024 * 1024
        val downStart = System.nanoTime()
        val down = (URL("https://speed.cloudflare.com/__down?bytes=$downloadBytes").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 20000; useCaches = false
        }
        val total = try { down.inputStream.use { input -> val buffer = ByteArray(16384); var count = 0L; while (true) { val n = input.read(buffer); if (n < 0) break; count += n }; count } } finally { down.disconnect() }
        val downSeconds = max(0.001, (System.nanoTime() - downStart) / 1_000_000_000.0)
        val downMbps = total * 8.0 / downSeconds / 1_000_000.0

        val payload = ByteArray(512 * 1024)
        val upStart = System.nanoTime()
        val up = (URL("https://speed.cloudflare.com/__up").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 10000; readTimeout = 20000
            setRequestProperty("Content-Type", "application/octet-stream")
            setFixedLengthStreamingMode(payload.size)
        }
        try { up.outputStream.use { it.write(payload) }; up.inputStream.use { while (it.read() != -1) { } } } finally { up.disconnect() }
        val upSeconds = max(0.001, (System.nanoTime() - upStart) / 1_000_000_000.0)
        val upMbps = payload.size * 8.0 / upSeconds / 1_000_000.0
        return Pair(downMbps, upMbps)
    }

    private fun formatSpeed(value: Double?): String = value?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—"

    private fun connectRecommended() {
        val server = servers.filter { it.measuredPingMs >= 0 }
            .maxByOrNull { iptvRank(it) }
            ?: servers.maxByOrNull { it.score }
        if (server == null) { status.text = "먼저 서버 검색을 완료해 주세요."; return }
        selected = server
        status.text = "IPTV 추천: ${server.country} · ${server.ip} · Ping ${if (server.measuredPingMs >= 0) "${server.measuredPingMs} ms" else "미측정"}"
        render(country.selectedItem?.toString() ?: "전체 국가")
        openProfile(server)
    }

    private fun iptvRank(server: Server): Double {
        val scorePart = server.score.coerceAtLeast(0).toDouble()
        val pingPart = if (server.measuredPingMs >= 0) (2000.0 / (server.measuredPingMs + 20.0)) else 0.0
        val speedPart = (downloadMbps ?: 0.0).coerceAtMost(100.0) / 10.0
        return scorePart / 100.0 + pingPart * 2.0 + speedPart
    }

    private val vpnStateListener = object : VpnStatus.StateListener {
        override fun updateState(state: String, logmessage: String, localizedResId: Int, level: ConnectionStatus, intent: Intent?) {
            runOnUiThread {
                val connected = level == ConnectionStatus.LEVEL_CONNECTED
                val (caption, color) = when (level) {
                    ConnectionStatus.LEVEL_CONNECTED -> Pair("● VPN 연결 완료", Color.rgb(20, 145, 85))
                    ConnectionStatus.LEVEL_START,
                    ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET,
                    ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED -> Pair("◌ VPN 연결 중…", Color.rgb(175, 112, 20))
                    ConnectionStatus.LEVEL_AUTH_FAILED -> Pair("● 인증 실패 — 서버를 변경해 주세요", Color.rgb(170, 45, 45))
                    ConnectionStatus.LEVEL_NONETWORK -> Pair("● 네트워크 없음 — 연결 대기", Color.rgb(150, 90, 20))
                    ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT -> Pair("● 추가 인증이 필요합니다", Color.rgb(150, 90, 20))
                    else -> Pair("● VPN 연결 안 됨", Color.rgb(75, 78, 88))
                }
                val serverLine = selected?.let { "\\n국가: ${it.country}    서버: ${it.ip}" } ?: ""
                vpnConnection.text = caption + serverLine
                (vpnConnection.background as? GradientDrawable)?.setColor(color)
                vpnConnection.contentDescription = caption + serverLine
                if (connected) status.text = "VPN 연결 완료 · ${selected?.country ?: "서버"}"
                else if (level == ConnectionStatus.LEVEL_AUTH_FAILED) status.text = "VPN 인증 실패 · 다른 서버를 선택하세요."
            }
        }
        override fun setConnectedVPN(uuid: String?) { }
    }

    private fun refreshVpnState() {
        val active = VpnStatus.isVPNActive()
        if (!active) {
            vpnConnection.text = "● VPN 연결 안 됨"
            (vpnConnection.background as? GradientDrawable)?.setColor(Color.rgb(75, 78, 88))
        }
    }

    private fun openProfile(server: Server) {
        try {
            if (packageManager.getLaunchIntentForPackage(openVpnPackage) == null) {
                status.text = "OpenVPN 앱이 설치되어 있지 않습니다. 설치 페이지를 엽니다."
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/schwabe/ics-openvpn/releases")))
                return
            }
            val folder = File(cacheDir, "profiles").apply { mkdirs() }
            val profile = File(folder, "VPNGate-${server.country}-${server.ip.replace('.', '-')}.ovpn")
            profile.writeText(server.config)
            val uri = FileProvider.getUriForFile(this, "${packageName}.files", profile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/x-openvpn-profile")
                setPackage(openVpnPackage)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            status.text = "${server.country} 서버 프로필을 OpenVPN으로 전달했습니다."
        } catch (e: ActivityNotFoundException) {
            status.text = "OpenVPN 앱에서 프로필을 열지 못했습니다."
        } catch (e: Exception) {
            status.text = "프로필 전달 실패: ${e.message ?: "다시 시도하세요"}"
        }
    }

    override fun onDestroy() {
        VpnStatus.removeStateListener(vpnStateListener)
        scope.cancel()
        super.onDestroy()
    }
}
