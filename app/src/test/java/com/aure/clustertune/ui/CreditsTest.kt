package com.aure.clustertune.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditsTest {
    private fun licenseFile(name: String): File {
        val candidates = listOf(File("../licenses/$name"), File("licenses/$name"), File("../$name"))
        return candidates.first { it.exists() }
    }

    @Test
    fun requiredCreditMatchesTheAttributionFile() {
        val attribution = licenseFile("FusionHUD-ATTRIBUTION.md").readText()
        Credits.FUSIONHUD_CREDIT.lines().forEach { line ->
            assertTrue("missing from attribution file: $line", attribution.contains(line))
        }
    }

    @Test
    fun creditLinksPointAtTheAuthorAndProject() {
        assertTrue(Credits.FUSIONHUD_CREDIT.contains(Credits.FUSIONHUD_URL))
        assertTrue(Credits.FUSIONHUD_URL.startsWith(Credits.FUSIONHUD_AUTHOR_URL))
    }

    @Test
    fun everyListedDocumentExistsInTheRepository() {
        Credits.documents.forEach { (fileName, _) -> licenseFile(fileName) }
    }

    @Test
    fun readmeCarriesTheRequiredCredit() {
        val readme = licenseFile("README.md").readText()
        Credits.FUSIONHUD_CREDIT.lines().forEach { assertTrue(readme.contains(it)) }
    }
}
