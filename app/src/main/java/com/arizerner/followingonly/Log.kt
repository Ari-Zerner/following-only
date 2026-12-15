package com.arizerner.followingonly

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** A short local log (no X content beyond tab labels), shown in the app so misses can be read later. */
object AppLog {
    private const val MAX_LINES = 200
    private val fmt = DateTimeFormatter.ofPattern("MMM d HH:mm:ss")

    private fun file(c: Context) = File(c.filesDir, "log.txt")

    @Synchronized fun add(c: Context, line: String) {
        val f = file(c)
        val lines = (if (f.exists()) f.readLines() else emptyList()) + "${LocalDateTime.now().format(fmt)}  $line"
        f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
    }

    @Synchronized fun recent(c: Context, n: Int): List<String> =
        file(c).takeIf { it.exists() }?.readLines()?.takeLast(n)?.reversed() ?: emptyList()

    fun bumpSwitches(c: Context) {
        val p = c.getSharedPreferences("stats", Context.MODE_PRIVATE)
        p.edit().putInt("switches", p.getInt("switches", 0) + 1).apply()
    }

    fun switches(c: Context) = c.getSharedPreferences("stats", Context.MODE_PRIVATE).getInt("switches", 0)
}
