package com.renren.opencode

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import java.io.File

class RuntimeService : Service() {

    companion object {
        @Volatile private var active = false

        @Volatile var progress = 0
        @Volatile var progressMsg = ""

        fun setProgress(p: Int, m: String) {
            progress = p.coerceIn(0, 100)
            progressMsg = m
        }

        fun logFile(ctx: Context): File = File(ctx.filesDir, "runtime.log")

        fun append(ctx: Context, line: String) {
            synchronized(RuntimeService::class.java) {
                logFile(ctx).appendText(line + "\n")
            }
        }

        fun tail(ctx: Context, max: Int): String {
            val f = logFile(ctx)
            if (!f.exists()) return ""
            val text = f.readText()
            return if (text.length > max) text.takeLast(max) else text
        }
    }

    private var wake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        append(this, "[timing] service start")
        startForeground(1, notification())
        if (active) return START_STICKY
        active = true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "renren:runtime")
        wake?.acquire()
        Thread { pipeline() }.start()
        return START_STICKY
    }

    override fun onDestroy() {
        try { wake?.release() } catch (e: Exception) {}
        active = false
        super.onDestroy()
    }

    private fun notification(): Notification {
        val id = "renren-runtime"
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (mgr.getNotificationChannel(id) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(id, "Runtime", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return Notification.Builder(this, id)
            .setContentTitle("Renren OpenCode")
            .setContentText("Runtime berjalan")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setOngoing(true)
            .build()
    }

    private fun pipeline() {
        val ctx = this
        val t0 = System.currentTimeMillis()
        val log = { s: String -> append(ctx, s) }
        val progress = { p: Int, m: String -> setProgress(p, m) }
        val elapsed = { System.currentTimeMillis() - t0 }
        try {
            log("[timing] pipeline start")
            if (!Bootstrap.ensure(ctx, log, progress)) {
                progress(0, "Runtime gagal disiapkan")
                return
            }
            log("[timing] bootstrap ready ${elapsed()}ms")

            val importSrc = if (!Bootstrap.rootfsDir(ctx).exists()) Bootstrap.findImport(ctx) else null
            if (importSrc != null) {
                progress(10, "Mengimpor rootfs")
                log("import dari ${importSrc.absolutePath}")
            }
            log("[timing] rootfs ready ${elapsed()}ms")

            val prefs = getSharedPreferences("renren", MODE_PRIVATE)
            val pw = prefs.getString("password", "") ?: ""
            val tk = prefs.getString("terminalKey", "") ?: ""

            val template = assets.open("pipeline.sh").bufferedReader().use { it.readText() }
            val script = File(filesDir, "pipeline.sh")
            script.writeText(template.replace("__PW__", pw).replace("__TK__", tk))
            script.setExecutable(true, false)

            val prefix = Bootstrap.prefix(ctx)
            val pb = ProcessBuilder(File(prefix, "bin/bash").absolutePath, script.absolutePath)
            pb.directory(Bootstrap.home(ctx))
            pb.redirectErrorStream(true)
            val env = pb.environment()
            env.clear()
            env["HOME"] = Bootstrap.home(ctx).absolutePath
            env["PREFIX"] = prefix.absolutePath
            env["TMPDIR"] = File(prefix, "tmp").absolutePath
            env["PATH"] = prefix.absolutePath + "/bin:/system/bin:/system/xbin"
            env["LD_LIBRARY_PATH"] = prefix.absolutePath + "/lib"
            env["ANDROID_DATA"] = "/data"
            env["ANDROID_ROOT"] = "/system"
            env["TERM"] = "xterm-256color"
            env["LANG"] = "en_US.UTF-8"
            // proot-distro hanya mengaktifkan --link2symlink/--sysvipc dan
            // memakai $PREFIX/var/lib bila mengenali dirinya sebagai Termux.
            env["TERMUX_APP__PACKAGE_NAME"] = "com.renren"
            env["TERMUX__PREFIX"] = prefix.absolutePath
            env["TERMUX__HOME"] = Bootstrap.home(ctx).absolutePath
            env["TERMUX_APP__DATA_DIR"] = applicationInfo.dataDir
            env["TERMUX_APP__APP_VERSION_NAME"] = "2.0"
            if (importSrc != null) env["ROOTFS_SRC"] = importSrc.absolutePath

            log("[timing] process start ${elapsed()}ms")
            val p = pb.start()
            p.inputStream.bufferedReader().forEachLine { line ->
                if (line.startsWith("@@P ")) {
                    val rest = line.substring(4).trim()
                    val idx = rest.indexOf(' ')
                    if (idx > 0) {
                        val num = rest.substring(0, idx).toIntOrNull() ?: 0
                        setProgress(num, rest.substring(idx + 1))
                    }
                } else {
                    log(line)
                }
            }
            val code = p.waitFor()
            log("[proses selesai kode=$code]")
            if (code != 0) {
                setProgress(0, "Gagal (kode $code) — buka Log")
            }
        } catch (e: Exception) {
            log("[error] ${e.message}")
            progress(0, "Error: ${e.message}")
        } finally {
            active = false
        }
    }
}
