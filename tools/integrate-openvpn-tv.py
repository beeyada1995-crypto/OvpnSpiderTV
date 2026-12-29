#!/usr/bin/env python3
from pathlib import Path

root = Path(".")
up = root / "ics-openvpn"
src = root / "app/src/main/java/com/example/ovnspidertv"
dest = up / "main/src/main/java/de/blinkt/openvpn"
dest.mkdir(parents=True, exist_ok=True)

# Android's bionic libc provides basename() since API 23. The OpenVPN
# compatibility shim has an older mutable-char signature, which conflicts
# with the NDK declaration. Exclude only that redundant shim on Android.
compat_h = up / "main/src/main/cpp/openvpn/src/compat/compat.h"
compat_c = up / "main/src/main/cpp/openvpn/src/compat/compat-basename.c"
for path in (compat_h, compat_c):
    data = path.read_text()
    data = data.replace("#ifndef HAVE_BASENAME", "#if !defined(HAVE_BASENAME) && !defined(__ANDROID__)")
    path.write_text(data)

for name in ("Server.kt", "VpnGateRepository.kt"):
    text = (src / name).read_text().replace("package com.example.ovnspidertv", "package de.blinkt.openvpn", 1)
    (dest / name).write_text(text)

activity = (src / "MainActivity.kt").read_text()
activity = activity.replace("package com.example.ovnspidertv", "package de.blinkt.openvpn", 1)
activity = activity.replace("class MainActivity : Activity()", "class SpiderTVActivity : Activity()", 1)
activity = activity.replace("this@MainActivity", "this@SpiderTVActivity")
for line in ("import android.content.ActivityNotFoundException\n", "import android.net.Uri\n", "import androidx.core.content.FileProvider\n", "import java.io.File\n"):
    activity = activity.replace(line, "")
activity = activity.replace("import java.net.URL\n", "import java.net.URL\nimport android.net.VpnService\nimport de.blinkt.openvpn.core.ConfigParser\nimport de.blinkt.openvpn.core.ProfileManager\nimport de.blinkt.openvpn.core.VPNLaunchHelper\nimport java.io.StringReader\n")
activity = activity.replace("class SpiderTVActivity : Activity() {\n", "class SpiderTVActivity : Activity() {\n    private var pendingConfig: String? = null\n    private val vpnPermissionRequest = 7401\n", 1)
start = activity.index("    private fun openProfile(server: Server) {")
end = activity.index("\n    override fun onDestroy()", start)
replacement = r'''    private fun openProfile(server: Server) {
        pendingConfig = server.config
        val permissionIntent = VpnService.prepare(this)
        if (permissionIntent != null) {
            status.text = "Android VPN 연결 권한을 요청합니다…"
            startActivityForResult(permissionIntent, vpnPermissionRequest)
        } else {
            startEmbeddedProfile(server.config)
        }
    }

    private fun startEmbeddedProfile(config: String) {
        try {
            val parser = ConfigParser()
            parser.parseConfig(StringReader(config))
            val profile = parser.convertProfile()
            profile.mName = "VPNGate - " + (selected?.country ?: "Selected")
            ProfileManager.setTemporaryProfile(this, profile)
            VPNLaunchHelper.startOpenVpn(profile, this, "OpenVPN Spider TV embedded engine", true)
            status.text = "내장 OpenVPN 엔진에 연결 요청을 보냈습니다. 상태 알림을 확인하세요."
        } catch (e: Exception) {
            status.text = "OpenVPN 프로필 처리 실패: " + (e.message ?: e.javaClass.simpleName)
        } finally {
            pendingConfig = null
        }
    }

    @Deprecated("Deprecated in Android API; retained for VPN permission result compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == vpnPermissionRequest) {
            val config = pendingConfig
            if (resultCode == RESULT_OK && config != null) {
                startEmbeddedProfile(config)
            } else {
                pendingConfig = null
                status.text = "VPN 권한이 승인되지 않았습니다."
            }
        }
    }
'''
activity = activity[:start] + replacement + activity[end:]
(dest / "SpiderTVActivity.kt").write_text(activity)

manifest = up / "main/src/main/AndroidManifest.xml"
m = manifest.read_text()
tv = '''        <activity
            android:name=".SpiderTVActivity"
            android:exported="true"
            android:label="OpenVPN Spider TV">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
                <category android:name="android.intent.category.LEANBACK_LAUNCHER" />
            </intent-filter>
        </activity>

'''
needle = '        <activity\n            android:name=".activities.DisconnectVPN"'
if "android:name=\".SpiderTVActivity\"" not in m:
    m = m.replace(needle, tv + needle, 1)
if 'android:name="android.software.leanback"' not in m:
    m = m.replace('    <uses-permission android:name="android.permission.INTERNET" />', '    <uses-feature android:name="android.software.leanback" android:required="false" />\n    <uses-feature android:name="android.hardware.touchscreen" android:required="false" />\n    <uses-permission android:name="android.permission.INTERNET" />', 1)
manifest.write_text(m)

# The actual launcher intent-filter lives in the upstream "ui" source set.
# Replace its launcher activity so Android TV opens SpiderTVActivity, not
# OpenVPN's stock activities.MainActivity profile screen.
ui_manifest = up / "main/src/ui/AndroidManifest.xml"
ui = ui_manifest.read_text()
ui = ui.replace('android:name=".activities.MainActivity"', 'android:name=".SpiderTVActivity"', 1)
ui_manifest.write_text(ui)

gradle = up / "main/build.gradle.kts"
g = gradle.read_text().replace("minSdk = 21", "minSdk = 26", 1)
g = g.replace('include("x86", "x86_64", "armeabi-v7a", "arm64-v8a")', 'include("arm64-v8a")')
gradle.write_text(g)
print("TV UI merged; VPNGate profiles now use official in-process OpenVPN APIs; ARM64-only.")
