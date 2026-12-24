package com.gztproject.airlibre

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Checks the string resources against each other, read straight from the files.
 *
 * Android lint already reports a missing or an extra translation. This also catches a translation
 * that takes other arguments than the English text, which would crash or show the wrong value in
 * that language only, and a plural that lacks a form its language needs.
 */
class TranslationsTest {
    private sealed interface Entry {
        data class Text(val value: String, val translatable: Boolean, val formatted: Boolean) : Entry
        data class Plural(val forms: Map<String, String>) : Entry
    }

    private val res: File = listOf(File("src/main/res"), File("app/src/main/res")).first { it.exists() }
    private val english: Map<String, Entry> = load(File(res, "values"))

    /** Language tag, as in `locales_config.xml`, to its strings. */
    private val translations: Map<String, Map<String, Entry>> =
        res.listFiles { dir -> dir.isDirectory && dir.name.startsWith("values-") && STRING_FILES.any { File(dir, it).exists() } }!!
            .associate { it.name.removePrefix("values-").replace("-r", "-") to load(it) }

    @Test
    fun everyLanguageHasEveryString() {
        assertTrue("there is at least one translation", translations.isNotEmpty())
        val wanted = english.filterValues { it !is Entry.Text || it.translatable }.keys
        for ((language, strings) in translations) {
            assertEquals("strings missing in $language", emptySet<String>(), wanted - strings.keys)
            assertEquals("strings in $language that English does not have, or marks as not translatable", emptySet<String>(), strings.keys - wanted)
        }
    }

    @Test
    fun translationsTakeTheSameArguments() {
        for ((language, strings) in translations) {
            for ((name, translated) in strings) {
                when (val original = english[name]) {
                    is Entry.Text -> {
                        translated as Entry.Text
                        assertEquals("formatted attribute of $name in $language", original.formatted, translated.formatted)
                        if (original.formatted) assertEquals("arguments of $name in $language", arguments(original.value), arguments(translated.value))
                    }
                    is Entry.Plural -> for ((quantity, text) in (translated as Entry.Plural).forms) {
                        assertEquals("arguments of $name ($quantity) in $language", arguments(original.forms.getValue("other")), arguments(text))
                    }
                    null -> Unit // reported by everyLanguageHasEveryString
                }
            }
        }
    }

    @Test
    fun pluralsHaveTheFormsTheirLanguageNeeds() {
        fun check(language: String, strings: Map<String, Entry>) {
            val needed = PLURAL_FORMS[language.substringBefore('-')]
                ?: error("Add the plural forms of \"$language\" to PLURAL_FORMS in this test")
            for ((name, entry) in strings) {
                if (entry is Entry.Plural) assertEquals("plural forms of $name in $language", needed, entry.forms.keys)
            }
        }
        check("en", english)
        translations.forEach(::check)
    }

    @Test
    fun androidIsToldWhichLanguagesThereAre() {
        val config = File(res, "xml/locales_config.xml")
        assertTrue("res/xml/locales_config.xml exists", config.exists())
        val listed = elements(config, "locale").map { it.getAttribute("android:name") }.toSet()
        assertEquals(setOf("en") + translations.keys, listed)
        val manifest = File(res.parentFile, "AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:localeConfig=\"@xml/locales_config\""))
    }

    private fun load(directory: File): Map<String, Entry> {
        val entries = LinkedHashMap<String, Entry>()
        for (file in STRING_FILES.map { File(directory, it) }.filter { it.exists() }) {
            for (element in elements(file, "string") + elements(file, "plurals")) {
                val name = element.getAttribute("name")
                val entry = if (element.tagName == "plurals") {
                    val items = element.getElementsByTagName("item")
                    Entry.Plural((0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent })
                } else {
                    Entry.Text(
                        value = element.textContent,
                        translatable = element.getAttribute("translatable") != "false",
                        formatted = element.getAttribute("formatted") != "false",
                    )
                }
                assertTrue("$name is defined twice in ${directory.name}", entries.put(name, entry) == null)
            }
        }
        return entries
    }

    private fun elements(file: File, tag: String): List<Element> {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    /** The format arguments of a string, as "position and type", in order: `%2$d` gives `2d`. */
    private fun arguments(text: String): List<String> {
        val found = ARGUMENT.findAll(text.replace("%%", "")).toList()
        return found.mapIndexed { i, match ->
            val position = match.groupValues[1].ifEmpty { (i + 1).toString() }
            position + match.groupValues[2]
        }.sorted()
    }

    private companion object {
        val STRING_FILES = listOf("strings.xml", "phrases.xml")
        val ARGUMENT = Regex("""%(?:(\d+)\$)?[-#+0,(]*\d*(?:\.\d+)?([a-zA-Z])""")

        /** The CLDR plural categories Android asks for, by language. */
        val PLURAL_FORMS = mapOf(
            "en" to setOf("one", "other"),
            "sl" to setOf("one", "two", "few", "other"),
        )
    }
}
