package com.king.buddy.core

import java.io.File

/** Gradle runs unit tests with the app module as working directory. */
object TestFiles {
    private val app = File(".").absoluteFile
    fun asset(name: String): String = File(app, "src/main/assets/buddy/$name").readText()
    fun protocol(name: String): File = File(app, "../../protocol/fixtures/$name")
}
