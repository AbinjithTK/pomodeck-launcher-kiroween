package com.ajstudio.pomodecklauncher.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.6 S0: the type scale is four sizes and two weights, and new screens do not add raw sp numbers. */
class TypeScaleTest {
    @Test fun scaleIsFourSizesAndNothingUnder13() {
        assertEquals(listOf(48, 24, 15, 13), Tokens.Type.all.map { it.sp })
        assertTrue(Tokens.Type.all.all { it.sp >= 13 })
        assertTrue(Tokens.Type.CAPTION.sp >= 13 && Tokens.Type.MICRO.sp >= 13)
    }

    // shortcut: this list is today's files with literal sp numbers. Each later slice (S1 to S6) removes its files.
    private val allowed = setOf(
        "ui/Insight.kt", "ui/Pause.kt",
        "ui/UsageScreen.kt", "ui/WidgetSheets.kt", "ui/StoreScreen.kt", "ui/DigestCard.kt",
    )
    private val always = setOf("ui/Tokens.kt", "ui/Type.kt", "ui/Theme.kt")
    private val literal = Regex("""\d\s*\.sp\b""")

    private fun sourceRoot(): File =
        listOf("src/main/java", "app/src/main/java").map(::File).first { it.isDirectory }

    @Test fun noNewSpLiteralsOutsideTokenFiles() {
        val root = sourceRoot()
        val offenders = root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it to it.relativeTo(root).path.replace('\\', '/').substringAfter("pomodecklauncher/") }
            .filter { (f, rel) -> rel !in always && rel !in allowed && literal.containsMatchIn(f.readText()) }
            .map { it.second }.toList()
        assertTrue("New .sp literals in $offenders. Use Tokens.Type or PomoText.", offenders.isEmpty())
    }

    @Test fun allowListHasNoStaleEntries() {
        val root = sourceRoot()
        val stale = allowed.filter { rel ->
            val f = root.walkTopDown().firstOrNull { it.isFile && it.path.replace('\\', '/').endsWith("pomodecklauncher/$rel") }
            f == null || !literal.containsMatchIn(f.readText())
        }
        assertTrue("Remove from allow-list: $stale", stale.isEmpty())
    }
}
