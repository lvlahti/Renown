package io.nekohasekai.sagernet.utils

import java.io.File

/** One bounded, private report per process role; no database or Android dependencies. */
object CrashReportStore {
    private val slots = listOf("main", "bg", "other")
    private const val MAX_CHARS = 64 * 1024

    fun write(filesDir: File, slot: String, report: String) {
        require(slot in slots)
        val dir = File(filesDir, "crash-reports")
        check(dir.isDirectory || dir.mkdirs() || dir.isDirectory)
        val target = File(dir, "$slot.txt")
        // Fixed slots prevent unbounded accumulation across repeated crashes.
        val text = if (report.length <= MAX_CHARS) report
            else report.take(MAX_CHARS) + "\n[report truncated]\n"
        val temporary = File.createTempFile("$slot-", ".tmp", dir)
        try {
            temporary.writeText(text)
            check(temporary.renameTo(target)) { "Could not replace crash report" }
        } finally {
            temporary.delete()
        }
    }

    fun reports(filesDir: File): List<File> =
        slots.map { File(File(filesDir, "crash-reports"), "$it.txt") }
            .filter { it.isFile }
}
