package com.nuvio.app.features.updater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class RevealInExplorerCommandTest {

    @Test
    fun keepsSelectFlagSeparateFromQuotedPathWithSpaces() {
        val archive = File("""C:\Users\John Doe\AppData\Local\NuvioHTPC\updates\Nuvio-1.17.0.zip""")

        assertEquals(
            listOf(
                "explorer.exe",
                "/select,",
                "\"${archive.absolutePath}\"",
            ),
            revealInExplorerCommand(archive),
        )
    }

    @Test
    fun quotesPathContainingCommasWithoutSpaces() {
        val archive = File("""C:\Users\Doe,John\AppData\Local\NuvioHTPC\updates\Nuvio-1.17.0.zip""")

        assertEquals(
            listOf(
                "explorer.exe",
                "/select,",
                "\"${archive.absolutePath}\"",
            ),
            revealInExplorerCommand(archive),
        )
    }
}
