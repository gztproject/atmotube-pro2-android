package com.gztproject.airlibre

import com.gztproject.airlibre.core.CountPhrase
import com.gztproject.airlibre.core.EnglishPhrasebook
import com.gztproject.airlibre.core.Phrase
import com.gztproject.airlibre.ui.components.ChartWords
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * `core` names its text with [Phrase] and checks the English wording in its own tests; the app
 * shows the wording of the string resources. This keeps the two the same, so that what the tests
 * prove about the English text holds for what an English phone shows.
 */
class PhrasesTest {
    private val values: File = listOf(File("src/main/res/values"), File("app/src/main/res/values")).first { it.exists() }
    private val phraseFile = File(values, "phrases.xml")

    @Test
    fun everyPhraseHasAResourceOfItsNameWithItsEnglishText() {
        val resources = texts(phraseFile, "string")
        assertEquals("phrases.xml and Phrase list the same names", resources.keys, Phrase.entries.map { it.name.lowercase() }.toSet())
        for (phrase in Phrase.entries) {
            assertEquals("English text of ${phrase.name}", phrase.english, resources.getValue(phrase.name.lowercase()))
        }
    }

    @Test
    fun everyCountPhraseHasAPluralOfItsNameWithItsEnglishForms() {
        val plurals = elements(phraseFile, "plurals").associate { plural ->
            val items = plural.getElementsByTagName("item")
            plural.getAttribute("name") to (0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to shown(it.textContent) }
        }
        assertEquals("phrases.xml and CountPhrase list the same names", plurals.keys, CountPhrase.entries.map { it.name.lowercase() }.toSet())
        for (phrase in CountPhrase.entries) {
            assertEquals("English forms of ${phrase.name}", mapOf("one" to phrase.one, "other" to phrase.other), plurals.getValue(phrase.name.lowercase()))
        }
    }

    @Test
    fun everyPhrasePointsAtTheResourceOfItsName() {
        for (phrase in Phrase.entries) {
            assertEquals(phrase.name, R.string::class.java.getField(phrase.name.lowercase()).getInt(null), phrase.res())
        }
        for (phrase in CountPhrase.entries) {
            assertEquals(phrase.name, R.plurals::class.java.getField(phrase.name.lowercase()).getInt(null), phrase.res())
        }
    }

    @Test
    fun theEnglishPhrasebookFillsInArguments() {
        assertEquals("CO2 is 1,200 ppm.", EnglishPhrasebook.text(Phrase.SUMMARY_ONE, "CO2", "1,200", "ppm"))
        assertEquals("Every 5 minutes", EnglishPhrasebook.count(CountPhrase.PASSIVE_EVERY_MINUTES, 5))
        assertEquals("Every 1 minute", EnglishPhrasebook.count(CountPhrase.PASSIVE_EVERY_MINUTES, 1))
        // A phrase without arguments is not run through a formatter, so a percent sign is safe.
        assertEquals(Phrase.ABOUT_HUMIDITY.english, EnglishPhrasebook.text(Phrase.ABOUT_HUMIDITY))
    }

    @Test
    fun theChartWordsOfTheTestsAreTheOnesTheAppShows() {
        val screens = texts(File(values, "strings_screens.xml"), "string")
        val shown = ChartWords(
            description = screens.getValue("chart_description"),
            noData = screens.getValue("chart_no_data"),
            steady = screens.getValue("chart_steady"),
            highest = screens.getValue("chart_highest"),
            highestLowest = screens.getValue("chart_highest_lowest"),
            momentTime = screens.getValue("chart_moment_time"),
            momentDayTime = screens.getValue("chart_moment_day_time"),
            dayPattern = screens.getValue("date_weekday_day_month_long"),
        )
        assertEquals(ChartWords.English, shown)
    }

    private fun texts(file: File, tag: String): Map<String, String> =
        elements(file, tag).associate { it.getAttribute("name") to shown(it.textContent) }

    private fun elements(file: File, tag: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    /** The text as Android shows it: resource files write an apostrophe and a quote with a backslash. */
    private fun shown(raw: String): String = raw.replace("\\'", "'").replace("\\\"", "\"")
}
