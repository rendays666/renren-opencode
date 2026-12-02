package com.renren.opencode

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class MainActivity : Activity() {

    private lateinit var web: WebView

    private val prefs by lazy { getSharedPreferences("renren", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (prefs.getString("password", null) == null) {
            prefs.edit().putString("password", UUID.randomUUID().toString().replace("-", "")).apply()
        }
        if (prefs.getString("terminalKey", null) == null) {
            prefs.edit().putString("terminalKey", UUID.randomUUID().toString().replace("-", "")).apply()
        }
        if (checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), 7)
        }

        web = WebView(this)
        setContentView(web)
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        web.addJavascriptInterface(Bridge(), "Android")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val url = request.url
                if (url.host == "appassets.androidplatform.net") {
                    val path = url.path?.trimStart('/')?.ifEmpty { "index.html" } ?: "index.html"
                    return asset(path)
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        web.loadUrl("https://appassets.androidplatform.net/index.html")
    }

    private fun asset(path: String): WebResourceResponse = try {
        val bytes = assets.open(path).use { it.readBytes() }
        val mime = when {
            path.endsWith(".html") -> "text/html"
            path.endsWith(".js") -> "application/javascript"
            path.endsWith(".css") -> "text/css"
            path.endsWith(".svg") -> "image/svg+xml"
            else -> "application/octet-stream"
        }
        WebResourceResponse(mime, "utf-8", bytes.inputStream())
    } catch (e: Exception) {
        WebResourceResponse("text/plain", "utf-8", 404, "Not Found", HashMap<String, String>(), "not found: $path".byteInputStream())
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun b64(s: String): String = Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)

    private fun launchServer(): String {
        val pw = prefs.getString("password", "") ?: ""
        val tk = prefs.getString("terminalKey", "") ?: ""

        val inner = """
            export OPENCODE_PASSWORD=$pw
            nohup ttyd -p 7681 -i 127.0.0.1 -b /$tk -W bash >/tmp/renren-ttyd.log 2>&1 &
            exec /root/.opencode/bin/opencode serve --hostname 127.0.0.1 --port 4097 --cors https://appassets.androidplatform.net
        """.trimIndent()
        val innerB64 = b64(inner)

        val outer = """
            export PATH=/data/data/com.termux/files/usr/bin:${'$'}PATH
            termux-wake-lock 2>/dev/null
            command -v tmux >/dev/null 2>&1 || pkg install -y tmux >/dev/null 2>&1
            tmux kill-session -t renren 2>/dev/null
            tmux new-session -d -s renren 'proot-distro login ubuntu -- bash -lc "echo $innerB64 | base64 -d > /tmp/renren-inner.sh && bash /tmp/renren-inner.sh"'
        """.trimIndent()

        val cmd = "echo ${b64(outer)} | base64 -d | bash"

        return try {
            val intent = Intent().apply {
                action = "com.termux.RUN_COMMAND"
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", cmd))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            startService(intent)
            ""
        } catch (e: Exception) {
            "Tidak bisa menjalankan Termux: ${e.message}"
        }
    }

    private fun pick() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(i, 1001)
        } catch (e: Exception) {
            toast("File picker tidak tersedia")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1002 && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            copyRootfs(uri)
            return
        }
        if (requestCode != 1001 || resultCode != RESULT_OK) return
        val uri: Uri = data?.data ?: return

        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (bytes.size > 18 * 1024 * 1024) {
                    runOnUiThread { toast("File terlalu besar (maks 18 MB)") }
                    return@Thread
                }
                val mime = contentResolver.getType(uri) ?: "application/octet-stream"
                var name = "file"
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
                }
                val json = JSONObject()
                    .put("name", name)
                    .put("mime", mime)
                    .put("size", bytes.size)
                    .put("dataUrl", "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP))
                runOnUiThread {
                    web.evaluateJavascript("window.__picked(${JSONObject.quote(json.toString())})", null)
                }
            } catch (e: Exception) {
                runOnUiThread { toast("Gagal membaca file: ${e.message}") }
            }
        }.start()
    }

    private fun copyRootfs(uri: Uri) {
        Thread {
            try {
                val dst = File(Bootstrap.home(this), "rootfs.tar")
                dst.parentFile?.mkdirs()
                val total = contentResolver.openAssetFileDescriptor(uri, "r")?.length ?: -1L
                var copied = 0L
                var last = -1
                contentResolver.openInputStream(uri)!!.use { input ->
                    FileOutputStream(dst).use { out ->
                        val buf = ByteArray(1 shl 20)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            copied += n
                            if (total > 0) {
                                val pct = (copied * 100 / total).toInt()
                                if (pct != last) {
                                    last = pct
                                    RuntimeService.setProgress(10 + pct * 28 / 100, "Mengimpor rootfs $pct%")
                                }
                            }
                        }
                    }
                }
                RuntimeService.setProgress(40, "Rootfs siap diimpor")
                startForegroundService(Intent(this, RuntimeService::class.java))
            } catch (e: Exception) {
                runOnUiThread { toast("Gagal impor: ${e.message}") }
            }
        }.start()
    }

    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    inner class Bridge {
        @JavascriptInterface fun password(): String = prefs.getString("password", "") ?: ""

        @JavascriptInterface fun terminalKey(): String = prefs.getString("terminalKey", "") ?: ""

        @JavascriptInterface fun serverUrl(): String = prefs.getString("url", "http://127.0.0.1:4097") ?: ""

        @JavascriptInterface fun setServerUrl(url: String) {
            prefs.edit().putString("url", url).apply()
        }

        @JavascriptInterface fun startServer(): String = launchServer()

        @JavascriptInterface fun startRuntime(): String {
            return try {
                startForegroundService(Intent(this@MainActivity, RuntimeService::class.java))
                ""
            } catch (e: Exception) {
                "Gagal menyalakan runtime: ${e.message}"
            }
        }

        @JavascriptInterface fun runtimeProgress(): String =
            RuntimeService.progress.toString() + "|" + RuntimeService.progressMsg

        @JavascriptInterface fun hasImportFile(): Boolean =
            Bootstrap.findImport(this@MainActivity) != null

        @JavascriptInterface fun hasStoragePermission(): Boolean =
            checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        @JavascriptInterface fun pickRootfs() {
            runOnUiThread {
                try {
                    val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    startActivityForResult(i, 1002)
                } catch (e: Exception) {
                    toast("File picker tidak tersedia")
                }
            }
        }

        @JavascriptInterface fun runtimeLog(): String = RuntimeService.tail(this@MainActivity, 20000)

        @JavascriptInterface fun runtimeReady(): Boolean = Bootstrap.ready(this@MainActivity)

        @JavascriptInterface fun pickFile() {
            runOnUiThread { pick() }
        }

        @JavascriptInterface fun openTerminal() {
            val tk = prefs.getString("terminalKey", "") ?: ""
            runOnUiThread {
                startActivity(
                    Intent(this@MainActivity, TerminalActivity::class.java)
                        .putExtra("url", "http://127.0.0.1:7681/$tk/")
                )
            }
        }

        @JavascriptInterface fun toast(msg: String) {
            runOnUiThread { toast(msg) }
        }

        @JavascriptInterface fun timing(label: String, ms: Long) {
            RuntimeService.append(this@MainActivity, "[timing] $label ${ms}ms")
        }

        @JavascriptInterface fun requestBatteryExemption() {
            runOnUiThread {
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (e: Exception) {
                    try {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    } catch (e2: Exception) {
                        toast("Pengaturan baterai tidak tersedia")
                    }
                }
            }
        }

        @JavascriptInterface fun openReleases() {
            runOnUiThread {
                try {
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://github.com/rendays666/renren-opencode/releases/latest")
                        )
                    )
                } catch (e: Exception) {
                    toast("Browser tidak tersedia")
                }
            }
        }
    }
}
