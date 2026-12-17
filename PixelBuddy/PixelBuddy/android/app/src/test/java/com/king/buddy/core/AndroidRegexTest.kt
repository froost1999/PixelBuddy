package com.king.buddy.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Desktop Java accepts a bare "}" in a regex; Android's engine (ICU) throws at start-up.
 * These tests run on the JVM, so they can't see that by compiling the patterns. Instead
 * this scans every Regex("…") literal in the app for braces that aren't escaped and
 * aren't a {n}, {n,} or {n,m} quantifier. (v2.2 crashed on launch because of exactly this.)
 */
class AndroidRegexTest {
    private val literal = Regex("Regex\\(\"((?:[^\"\\\\]|\\\\.)*)\"")

    /** Problems ICU would reject, or an empty list. */
    private fun iCuProblems(pattern: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i++ // skip the escaped char
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '{' -> {
                    val q = Regex("^\\{\\d+(,\\d*)?\\}").find(pattern.substring(i))
                    if (q == null) out += "bare '{' at $i" else i += q.value.length - 1
                }
                c == '}' -> out += "bare '}' at $i"
            }
            i++
        }
        return out
    }

    /** Kotlin source text of a "…" literal → the regex the program actually sees. */
    private fun unescapeKotlin(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    '\\' -> append('\\')
                    'n' -> append('\n')
                    't' -> append('\t')
                    '"', '$', '\'' -> append(n)
                    else -> append('\\').append(n)
                }
                i += 2
            } else {
                append(s[i]); i++
            }
        }
    }

    @Test
    fun checkerCatchesTheV22Crash() {
        assertEquals(listOf("bare '}' at 7"), iCuProblems("\\{(\\w+)}"))
        assertTrue(iCuProblems("\\{(\\w+)\\}").isEmpty())
        assertTrue(iCuProblems("^[0-9a-f]{64}$").isEmpty())
        assertTrue(iCuProblems("^[A-Za-z0-9_-]{4,64}$").isEmpty())
        assertTrue(iCuProblems("[{}]").isEmpty()) // braces inside a class are fine
    }

    @Test
    fun everyRegexInTheAppIsSafeOnAndroid() {
        val sources = File("src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("found the app's sources", sources.size > 20)
        val problems = sources.flatMap { f ->
            literal.findAll(f.readText()).flatMap { m ->
                iCuProblems(unescapeKotlin(m.groupValues[1])).map { "${f.name}: ${m.value} → $it" }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
