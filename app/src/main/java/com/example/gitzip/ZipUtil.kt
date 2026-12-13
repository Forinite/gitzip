package com.example.gitzip

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

object ZipUtil {
    data class Result(val written: Int, val skipped: Int)

    /**
     * Extracts the zip over [target]: matching files are overwritten, new files created.
     * Skips .git entries, macOS junk, and blocks zip-slip paths.
     * If [stripTop] is true, the first path segment (a wrapper folder) is removed.
     */
    fun overlay(context: Context, uri: Uri, target: File, stripTop: Boolean): Result {
        val root = target.canonicalPath
        var written = 0
        var skipped = 0
        val input = context.contentResolver.openInputStream(uri) ?: error("Cannot open zip")
        ZipInputStream(input.buffered()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                var name = entry.name.replace('\\', '/')
                if (stripTop) name = name.substringAfter('/', "")
                val segs = name.split('/')
                val junk = name.isEmpty() || ".git" in segs || segs.first() == "__MACOSX" ||
                        segs.last() == ".DS_Store"
                if (junk) {
                    skipped++
                } else {
                    val out = File(target, name)
                    if (!out.canonicalPath.startsWith(root + File.separator)) {
                        throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { zip.copyTo(it) }
                        written++
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return Result(written, skipped)
    }
}
