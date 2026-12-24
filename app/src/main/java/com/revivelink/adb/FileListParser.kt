package com.revivelink.adb

/**
 * Parses `ls -lA` output from the target device (toybox/toolbox format) into
 * filesystem entries. Pure Kotlin so it is unit-testable.
 *
 * Expected line shape:
 * `-rw-rw---- 1 root root  1234 2026-01-01 10:00 file name with spaces.mp4`
 * `drwxrwx--x  2 root root  4096 2026-01-01 10:00 folder`
 * `lrwxrwxrwx  1 root root    21 2026-01-01 10:00 link -> /data/local/tmp`
 */
object FileListParser {

    data class FsEntry(
        val name: String,
        val isDirectory: Boolean,
        val isSymlink: Boolean,
        val sizeBytes: Long
    )

    fun isSafePath(path: String): Boolean {
        val p = path.trim()
        if (p.isEmpty() || p.length > 1024) return false
        if (!p.startsWith("/")) return false
        val forbidden = charArrayOf(';', '|', '&', '`', '"', '\'', '\n', '\r', '<', '>', '$', '(', ')')
        return forbidden.none { p.contains(it) }
    }

    fun parse(output: String): List<FsEntry> {
        val entries = mutableListOf<FsEntry>()
        output.lines().forEach { rawLine ->
            val line = rawLine.trimEnd()
            if (line.isBlank()) return@forEach
            val first = line.firstOrNull() ?: return@forEach
            // Skip headers ("total 128") and anything that is not a permission string
            // (perms start with - d l b c p s followed by 9 permission chars)
            if (first !in "-dlbcps" || line.length < 20 || !line.take(10).any { it in "rwxsStT-" }) return@forEach

            // Split into at most 8 fixed columns; the 8th field onward is the name
            val parts = line.split(Regex("\\s+"), limit = 8)
            if (parts.size < 8) return@forEach

            val perms = parts[0]
            if (perms.length < 10) return@forEach
            val typeChar = perms.first()
            val isDir = typeChar == 'd'
            val isSymlink = typeChar == 'l'

            var name = parts[7].trim()
            if (name.isEmpty()) return@forEach
            if (isSymlink && name.contains(" -> ")) {
                name = name.substringBefore(" -> ").trim()
            }

            val size = parts[4].toLongOrNull() ?: 0L
            entries.add(FsEntry(name = name, isDirectory = isDir, isSymlink = isSymlink, sizeBytes = size))
        }
        return entries
    }
}
