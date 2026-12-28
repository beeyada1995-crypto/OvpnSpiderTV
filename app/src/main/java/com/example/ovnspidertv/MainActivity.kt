package com.example.ovnspidertv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import java.io.File

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repository = VpnGateRepository()
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var country: Spinner
    private var servers = listOf<Server>()
    private var selected: Server? = null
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
        root.addView(label("무료 서버를 고르고 버튼 한 번으로 OpenVPN에 전달합니다.", 15f, Color.LTGRAY))
        status = label("서버 목록을 불러오는 중…", 16f, Color.rgb(125, 220, 180))
        root.addView(status)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("가장 좋은 서버 연결", accent) { connectRecommended() },
            LinearLayout.LayoutParams(0, 58, 1f).apply { rightMargin = 8 })
        actions.addView(actionButton("새로고침", panel) { loadServers() },
            LinearLayout.LayoutParams(0, 58, 1f))
        root.addView(actions)

        root.addView(label("국가 선택", 16f))
        country = Spinner(this).apply { isFocusable = true }
        root.addView(country, LinearLayout.LayoutParams(-1, 54))

        root.addView(label("서버 목록 · 선택하면 바로 연결할 수 있습니다", 17f))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { isFillViewport = false; addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadServers()
    }

    private fun actionButton(title: String, color: Int, action: () -> Unit) = Button(this).apply {
        text = title
        textSize = 17f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setBackgroundColor(color)
        isFocusable = true
        setOnClickListener { action() }
    }

    private fun loadServers() {
        status.text = "무료 서버 검색 중…"
        scope.launch {
            try {
                servers = withContext(Dispatchers.IO) { repository.load() }
                if (servers.isEmpty()) {
                    status.text = "현재 사용 가능한 서버가 없습니다. 새로고침을 눌러주세요."
                    return@launch
                }
                val countries = listOf("전체 국가") + servers.map { it.country }.distinct().filter { it.isNotBlank() }.sorted()
                country.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, countries)
                country.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        render(countries[position])
                    }
                }
                status.text = "서버 ${servers.size}개 검색됨 · 연결 전"
            } catch (e: Exception) {
                status.text = "서버 검색 실패: 인터넷 연결을 확인하고 새로고침하세요."
            }
        }
    }

    private fun currentRows(): List<Server> {
        val filter = country.selectedItem?.toString() ?: "전체 국가"
        return servers.filter { filter == "전체 국가" || it.country == filter }
            .sortedWith(compareByDescending<Server> { it.score })
    }

    private fun render(filter: String) {
        list.removeAllViews()
        val rows = servers.filter { filter == "전체 국가" || it.country == filter }
            .sortedByDescending { it.score }.take(100)
        rows.forEach { server ->
            val button = Button(this).apply {
                text = "${server.country}   ${server.ip}   ·   점수 ${server.score}\n선택 후 누르면 OpenVPN으로 연결"
                textSize = 15f
                isAllCaps = false
                isFocusable = true
                setTextColor(Color.WHITE)
                setBackgroundColor(if (selected == server) accent else panel)
                setOnClickListener { selected = server; openProfile(server) }
            }
            list.addView(button, LinearLayout.LayoutParams(-1, 62).apply { bottomMargin = 6 })
        }
    }

    private fun connectRecommended() {
        val server = currentRows().firstOrNull()
        if (server == null) {
            status.text = "먼저 서버 목록을 새로고침하세요."
            return
        }
        selected = server
        status.text = "추천 서버 ${server.country} · ${server.ip} 선택됨"
        openProfile(server)
    }

    private fun openProfile(server: Server) {
        try {
            if (packageManager.getLaunchIntentForPackage(openVpnPackage) == null) {
                status.text = "OpenVPN 앱을 먼저 설치해야 합니다. 설치 페이지를 엽니다."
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
            status.text = "${server.country} 서버를 OpenVPN으로 전달했습니다. OpenVPN에서 연결을 승인하세요."
        } catch (e: ActivityNotFoundException) {
            status.text = "OpenVPN 앱에서 프로필을 열지 못했습니다."
        } catch (e: Exception) {
            status.text = "프로필 전달 실패: ${e.message ?: "다시 시도하세요"}"
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
