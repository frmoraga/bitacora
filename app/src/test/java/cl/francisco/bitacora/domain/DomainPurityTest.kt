package cl.francisco.bitacora.domain

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** CLAUDE.md convention 2: the domain package imports nothing from Android. */
class DomainPurityTest {

    private val forbidden = listOf("import android.", "import androidx.", "import dagger.hilt.android")

    @Test
    fun `domain sources do not import Android`() {
        // Gradle runs unit tests with the module directory as the working directory.
        val domainDir = File("src/main/java/cl/francisco/bitacora/domain")
        assertTrue("Missing ${domainDir.absolutePath}", domainDir.isDirectory)

        val offenders = domainDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file ->
                file.readLines()
                    .filter { line -> forbidden.any { line.trim().startsWith(it) } }
                    .map { "${file.name}: ${it.trim()}" }
            }
            .toList()

        assertTrue("Android imports in domain:\n${offenders.joinToString("\n")}", offenders.isEmpty())
    }
}
