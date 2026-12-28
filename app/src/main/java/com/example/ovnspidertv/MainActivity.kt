package com.example.ovnspidertv
import android.app.Activity
import android.net.VpnService
import android.os.Bundle
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlinx.coroutines.*

class MainActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val repo = VpnGateRepository()
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var country: Spinner
    private var servers = listOf<Server>()
    private var selected: Server? = null
    private val countries = mutableListOf("All countries")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(Color.rgb(18, 24, 36))
        val root = LinearLayout(this).apply { orientation = 1; setPadding(32,24,32,24) }
        fun text(s:String, size:Float=20f) = TextView(this).apply { text=s; textSize=size; setTextColor(Color.WHITE); setPadding(8,12,8,12) }
        root.addView(text("OpenVPN Spider TV", 30f))
        status = text("VPN disconnected · Load public servers")
        root.addView(status)
        country = Spinner(this)
        root.addView(country)
        val reload = Button(this).apply { text="Refresh VPNGate servers"; setOnClickListener { loadServers() } }
        root.addView(reload)
        val connect = Button(this).apply { text="Connect selected server"; setOnClickListener {
            val s = selected ?: return@setOnClickListener
            val prepare = VpnService.prepare(this@MainActivity)
            if (prepare != null) startActivityForResult(prepare, 100)
            else status.text = "OpenVPN core is not bundled in this initial build; connection disabled."
        } }
        root.addView(connect)
        val ip = Button(this).apply { text="Check public IP"; setOnClickListener { checkIp() } }
        root.addView(ip)
        list = LinearLayout(this).apply { orientation=1 }
        val scroll = ScrollView(this).apply { isFocusable=false; addView(list) }
        root.addView(scroll, LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        loadServers()
    }
    private fun loadServers() {
        status.text = "Loading VPNGate CSV…"
        scope.launch {
            try {
                servers = withContext(Dispatchers.IO) { repo.load() }
                val opts = listOf("All countries") + servers.map { it.country }.distinct().sorted()
                country.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, opts)
                country.onItemSelectedListener = object: android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
                    override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos:Int, id:Long) = render(opts[pos])
                }
                status.text = "Loaded ${servers.size} public configurations · Not connected"
            } catch (e:Exception) { status.text = "Server list error: ${e.message}" }
        }
    }
    private fun render(filter:String) {
        list.removeAllViews()
        val rows = servers.filter { filter=="All countries" || it.country==filter }.sortedByDescending { it.score }.take(150)
        rows.forEach { s ->
            val b = Button(this).apply {
                text = "${s.country}  ·  ${s.ip}  ·  score ${s.score}"
                isFocusable = true
                setOnClickListener { selected=s; status.text="Selected ${s.country} / ${s.ip}. OpenVPN engine integration required." }
            }
            list.addView(b)
        }
    }
    private fun checkIp() {
        status.text = "Checking public IP…"
        scope.launch {
            val result = withContext(Dispatchers.IO) { try { java.net.URL("https://api.ipify.org").readText() } catch (_:Exception) { "Unavailable" } }
            status.text = "Public IP: $result · VPN disconnected"
        }
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
