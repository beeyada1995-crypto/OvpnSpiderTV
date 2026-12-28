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
    private val repo = VpnGateRepository()
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var country: Spinner
    private var servers = listOf<Server>()
    private var selected: Server? = null
    private val openVpnPackage = "de.blinkt.openvpn"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(Color.rgb(18, 24, 36))
        val root = LinearLayout(this).apply { orientation = 1; setPadding(32, 24, 32, 24) }
        fun text(s: String, size: Float = 20f) = TextView(this).apply {
            text = s; textSize = size; setTextColor(Color.WHITE); setPadding(8, 12, 8, 12)
        }
        root.addView(text("OpenVPN Spider TV", 30f))
        status = text("VPNGate 서버를 불러오는 중…")
        root.addView(status)
        country = Spinner(this)
        root.addView(country)
        root.addView(Button(this).apply {
            text = "무료 서버 새로고침"
            setOnClickListener { loadServers() }
        })
        root.addView(Button(this).apply {
            text = "선택한 서버를 OpenVPN으로 열기"
            setOnClickListener { openSelectedServer() }
        })
        root.addView(Button(this).apply {
            text = "공인 IP 확인"
            setOnClickListener { checkIp() }
        })
        list = LinearLayout(this).apply { orientation = 1 }
        val scroll = ScrollView(this).apply { isFocusable = false; addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadServers()
    }

    private fun loadServers() {
        status.text = "VPNGate 서버 목록을 가져오는 중…"
        scope.launch {
            try {
                servers = withContext(Dispatchers.IO) { repo.load() }
                val opts = listOf("전체 국가") + servers.map { it.country }.distinct().sorted()
                country.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opts)
                country.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        render(opts[position])
                    }
                }
                status.text = "서버 ${servers.size}개 · 연결 전"
            } catch (e: Exception) {
                status.text = "서버 목록 오류: ${e.message ?: "네트워크 확인 필요"}"
            }
        }
    }

    private fun render(filter: String) {
        list.removeAllViews()
        val rows = servers.filter { filter == "전체 국가" || it.country == filter }
            .sortedByDescending { it.score }.take(150)
        rows.forEach { server ->
            list.addView(Button(this).apply {
                text = "${server.country} · ${server.ip} · 점수 ${server.score}"
                isFocusable = true
                setOnClickListener {
                    selected = server
                    status.text = "${server.country} / ${server.ip} 선택됨"
                }
            })
        }
    }

    private fun openSelectedServer() {
        val server = selected
        if (server == null) {
            status.text = "먼저 서버를 선택하세요."
            return
        }
        try {
            val launch = packageManager.getLaunchIntentForPackage(openVpnPackage)
            if (launch == null) {
                status.text = "OpenVPN for Android 앱이 필요합니다. 앱 설치 후 다시 시도하세요."
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/schwabe/ics-openvpn/releases")))
                return
            }
            val folder = File(cacheDir, "profiles").apply { mkdirs() }
            val profile = File(folder, "VPNGate-${server.country}-${server.ip.replace('.', '-')}.ovpn")
            profile.writeText(server.config)
            val uri = FileProvider.getUriForFile(this, "${packageName}.files", profile)
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/x-openvpn-profile")
                setPackage(openVpnPackage)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(view)
            status.text = "OpenVPN으로 설정 파일을 보냈습니다. OpenVPN 앱에서 프로필 저장 후 연결하세요."
        } catch (e: ActivityNotFoundException) {
            status.text = "OpenVPN 앱에서 프로필을 열 수 없습니다. OpenVPN for Android 설치 여부를 확인하세요."
        } catch (e: Exception) {
            status.text = "프로필 전달 오류: ${e.message}"
        }
    }

    private fun checkIp() {
        status.text = "공인 IP 확인 중…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try { java.net.URL("https://api.ipify.org").readText() }
                catch (_: Exception) { "확인할 수 없음" }
            }
            status.text = "현재 공인 IP: $result (VPN 연결 여부는 OpenVPN 앱에서 확인)"
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
