package com.renren.opencode

import android.content.Context
import android.os.Environment
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object Bootstrap {

    fun prefix(ctx: Context): File = File(ctx.filesDir, "usr")

    fun home(ctx: Context): File = File(ctx.filesDir, "home")

    fun ready(ctx: Context): Boolean = File(prefix(ctx), "bin/bash").exists()

    fun ensure(ctx: Context, log: (String) -> Unit, progress: (Int, String) -> Unit): Boolean {
        val prefix = prefix(ctx)
        if (ready(ctx)) return true

        progress(1, "Menyiapkan runtime")
        if (prefix.exists()) prefix.deleteRecursively()
        prefix.mkdirs()
        home(ctx).mkdirs()

        var count = 0
        ctx.assets.open("bootstrap.zip").use { input ->
            ZipInputStream(input.buffered(1 shl 16)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val out = File(prefix, entry.name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { fos -> zip.copyTo(fos, 1 shl 16) }
                        out.setExecutable(true, false)
                        out.setReadable(true, false)
                        count++
                        if (count % 300 == 0) {
                            progress(1 + count * 7 / 3781, "Mengekstrak komponen")
                        }
                    }
                    zip.closeEntry()
                }
            }
        }
        log("ekstrak $count file")
        progress(8, "Menyiapkan symlink")

        val links = File(prefix, "SYMLINKS.txt")
        if (links.exists()) {
            links.readLines().forEach { line ->
                val parts = line.split("\u2190")
                if (parts.size == 2) {
                    val target = File(prefix, parts[1])
                    try {
                        target.parentFile?.mkdirs()
                        if (target.exists()) target.delete()
                        Os.symlink(parts[0], target.absolutePath)
                    } catch (e: Exception) {
                        log("symlink gagal ${parts[1]}: ${e.message}")
                    }
                }
            }
            links.delete()
        }

        File(prefix, "tmp").mkdirs()
        File(prefix, "var").mkdirs()
        progress(9, "Runtime siap")
        return ready(ctx)
    }

    fun rootfsDir(ctx: Context): File =
        File(prefix(ctx), "var/lib/proot-distro/containers/ubuntu")

    fun findImport(ctx: Context): File? {
        val names = listOf("renren-rootfs.tar", "renren-rootfs.tar.gz")
        val dirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            File("/storage/emulated/0/Download"),
            File("/sdcard/Download")
        )
        for (dir in dirs) {
            for (name in names) {
                val f = File(dir, name)
                if (f.exists() && f.isFile && f.length() > 0 && f.canRead()) return f
            }
        }
        return null
    }

    fun copyWithProgress(src: File, dst: File, onProgress: (Int) -> Unit): Boolean {
        val total = src.length()
        var copied = 0L
        var last = -1
        src.inputStream().use { input ->
            FileOutputStream(dst).use { out ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    copied += n
                    val pct = if (total > 0) (copied * 100 / total).toInt() else 0
                    if (pct != last) {
                        last = pct
                        onProgress(pct)
                    }
                }
            }
        }
        return dst.length() > 0
    }
}
