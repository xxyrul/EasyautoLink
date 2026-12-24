package dev.caraalink.diagnostics

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when`
import java.io.File

class DiagnosticLoggerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `lines from concurrent writers all reach the exported file in per-writer order`() {
        val context = mock(Context::class.java)
        `when`(context.getExternalFilesDir(null)).thenReturn(tmp.root)
        DiagnosticLogger.clearAll(context)

        val writers = (0 until 4).map { t ->
            Thread { DiagnosticLogger(context, "t$t").let { log -> repeat(500) { log.log("line $it") } } }
        }
        writers.forEach { it.start() }
        writers.forEach { it.join() }

        val lines = DiagnosticLogger(context, "export").latestLogFile().readLines()
        for (t in 0 until 4) {
            val mine = lines.filter { "[t$t] " in it }.map { it.substringAfter("line ").toInt() }
            assertEquals((0 until 500).toList(), mine)
        }
    }

    @Test
    fun `pruneOldLogs deletes oldest log files, keeps current, and ignores non-log files`() {
        val dir = tmp.newFolder("logs")
        val f1 = File(dir, "a.log").apply { writeText("1"); setLastModified(1_000L) }
        val f2 = File(dir, "b.log").apply { writeText("2"); setLastModified(2_000L) }
        val f3 = File(dir, "c.log").apply { writeText("3"); setLastModified(3_000L) }
        val f4 = File(dir, "d.log").apply { writeText("4"); setLastModified(4_000L) }
        val f5 = File(dir, "e.log").apply { writeText("5"); setLastModified(5_000L) }
        val keepOld = File(dir, "keep.log").apply { writeText("k"); setLastModified(500L) }
        val other = File(dir, "notes.txt").apply { writeText("keep me") }

        DiagnosticLogger.pruneOldLogs(dir, keepFile = keepOld, maxFiles = 3)

        val remainingLogs = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }!!.map { it.name }.toSet()
        assertEquals(setOf(keepOld.name, f4.name, f5.name), remainingLogs)
        assertTrue(other.exists())
        assertTrue(!f1.exists() && !f2.exists() && !f3.exists())
    }
}
