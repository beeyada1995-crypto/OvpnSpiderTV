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
        root.addView(label("무료 서버를 검색하고 원하는 국가를 선택하세요.", 15f, Color.LTGRAY))
        status = label("서버 검색 준비 중…", 16f, Color.rgb(125, 220, 180))
        root.addView(status)

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(actionButton("추천 서버", accent) { connectRecommended() },
            LinearLayout.LayoutParams(0, 58, 1f).apply { rightMargin = 8 })
        actions.addView(actionButton("서버 검색 / 새로고침", panel) { loadServers() },
            LinearLayout.LayoutParams(0, 58, 1f))
        root.addView(actions)

        root.addView(label("국가 선택", 16f))
        country = Spinner(this).apply { isFocusable = true }
        root.addView(country, LinearLayout.LayoutParams(-1, 54))
        root.addView(label("서버 목록", 18f))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(label("서버 검색을 시작합니다.", 16f, Color.LTGRAY))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isFocusable = true
            addView(list)
        }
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
        status.text = "VPNGate 서버 검색 중…"
        list.removeAllViews()
        list.addView(TextView(this).apply {
            text = "서버 데이터를 받는 중입니다. 잠시 기다려 주세요."
            textSize = 17f
            setTextColor(Color.LTGRAY)
            setPadding(12, 18, 12, 18)
        })
        country.isEnabled = false
        scope.launch {
            try {
                val loaded = repository.load()
                servers = loaded
                list.removeAllViews()
                if (servers.isEmpty()) {
                    status.text = "검색 완료: 표시할 서버가 없습니다."
                    list.addView(TextView(this@MainActivity).apply {
                        text = "VPNGate에서 현재 OpenVPN 서버를 보내지 않았습니다. 새로고침을 눌러 다시 검색하세요."
                        textSize = 17f
                        setTextColor(Color.WHITE)
                        setPadding(12, 18, 12, 18)
                    })
                    country.adapter = ArrayAdapter(this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item, listOf("전체 국가"))
                    country.isEnabled = false
                    return@launch
                }
                val countries = listOf("전체 국가") + servers.map { it.country }
                    .distinct().filter { it.isNotBlank() && it != "Unknown" }.sorted()
                country.adapter = ArrayAdapter(this@MainActivity,
                    android.R.layout.simple_spinner_dropdown_item, countries)
                country.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: AdapterView<*>?) {}
                    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                        render(countries.getOrElse(position) { "전체 국가" })
                    }
                }
                country.isEnabled = true
                status.text = "서버 ${servers.size}개 검색됨"
                // Spinner callbacks are not guaranteed to fire immediately on TV launch.
                render("전체 국가")
            } catch (e: Exception) {
                servers = emptyList()
                status.text = "서버 검색 실패: ${e.message ?: e.javaClass.simpleName}"
                list.removeAllViews()
                list.addView(TextView(this@MainActivity).apply {
                    text = "서버 목록을 가져오지 못했습니다.\n\n오류: ${e.message ?: e.javaClass.simpleName}\n\nTV의 인터넷 연결을 확인한 뒤 다시 검색하세요."
                    textSize = 17f
                    setTextColor(Color.WHITE)
                    setPadding(12, 18, 12, 18)
                })
                country.isEnabled = false
            }
        }
    }

    private fun render(filter: String) {
        list.removeAllViews()
        val rows = servers.filter { filter == "전체 국가" || it.country == filter }
            .sortedByDescending { it.score }.take(100)
        if (rows.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "선택한 국가에 표시할 서버가 없습니다."
                textSize = 17f
                setTextColor(Color.WHITE)
                setPadding(12, 18, 12, 18)
            })
            return
        }
        rows.forEach { server ->
            // Use a custom two-line card instead of a platform Button. Button backgrounds
            // and font padding vary by Android TV/OEM and were clipping the server labels.
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(18, 12, 18, 12)
                minimumHeight = (88 * resources.displayMetrics.density).toInt()
                isFocusable = true
                isClickable = true
                setBackgroundColor(if (selected == server) accent else panel)
                contentDescription = "${server.country}, ${server.ip}, score ${server.score}"
                setOnClickListener { selected = server; render(country.selectedItem?.toString() ?: "전체 국가"); openProfile(server) }
            }
            val primary = TextView(this).apply {
                text = "${server.country}   ·   ${server.ip}"
                textSize = 18f
                setTextColor(Color.WHITE)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = true
            }
            val secondary = TextView(this).apply {
                text = "서버 점수 ${server.score}   |   선택하여 연결"
                textSize = 14f
                setTextColor(Color.LTGRAY)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = true
            }
            card.addView(primary, LinearLayout.LayoutParams(-1, -2))
            card.addView(secondary, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (4 * resources.displayMetrics.density).toInt() })
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = (8 * resources.displayMetrics.density).toInt()
            })
        }
    }

    private fun connectRecommended() {
        val server = servers.sortedByDescending { it.score }.firstOrNull()
        if (server == null) {
            status.text = "먼저 서버 검색을 완료해 주세요."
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
