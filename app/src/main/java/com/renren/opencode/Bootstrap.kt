package com.renren.opencode

import android.content.Context
import android.system.Os
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object Bootstrap {

    fun prefix(ctx: Context): File = File(ctx.filesDir, "usr")

    fun home(ctx: Context): File = File(ctx.filesDir, "home")

    fun ready(ctx: Context): Boolean = File(prefix(ctx), "bin/bash").exists()

    fun ensure(ctx: Context, log: (String) -> Unit): Boolean {
        val prefix = prefix(ctx)
        if (ready(ctx)) return true

        log("Menyiapkan runtime (sekali saja)...")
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
                    }
                    zip.closeEntry()
                }
            }
        }
        log("Ekstrak $count file.")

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
                        log("gap symlink ${parts[1]}: ${e.message}")
                    }
                }
            }
            links.delete()
            log("Symlink dibuat.")
        }

        File(prefix, "tmp").mkdirs()
        File(prefix, "var").mkdirs()
        return ready(ctx)
    }
}
