# Translating

Air Libre is written in English and translated into Slovenian. The app follows the phone's
language; on Android 13 and later it can also be set for this app alone (Settings → Apps →
Air Libre → Language).

This page is for anyone who adds a language, corrects a translation or adds text to the app,
whether a person or a coding agent.

## Where the text is

| Path | What it holds |
| --- | --- |
| `app/src/main/res/values/strings.xml` | The app's name and the widget's description in the widget picker |
| `app/src/main/res/values/strings_screens.xml` | English text of the screens, the notifications and the console |
| `app/src/main/res/values/phrases.xml` | English text that the app's core composes: names of levels, metrics and modes, and sentences built from readings |
| `app/src/main/res/values-<language>/` | The same three files for one language, for example `values-sl` |
| `app/src/main/res/xml/locales_config.xml` | The languages Android offers in its per-app language setting |
| `fastlane/metadata/android/<locale>/` | The store listing: `title.txt`, `short_description.txt`, `full_description.txt` |
| `docs/translations/<language>.md` | Glossary and decisions for one language |

The English files are the reference. Each string has a name, and a comment above it where the
text alone does not say what it is or what its arguments are.

## Rules for every language

**Leave these as they are**

* Names: Air Libre, Atmotube PRO 2, Home Assistant, MQTT, Sensirion, Obtainium, F-Droid.
* Symbols and units: CO₂, PM1, PM2.5, PM10, VOC, TVOC, NOx, ppm, ppb, µg/m³, °C, hPa, %.
* Strings marked `translatable="false"`. They do not go into a translation at all.
* Anything that is not in the string files: CSV column headers, the GPX file, MQTT topics and
  discovery messages, shell commands and the device's own replies in the console.

**Say what the English says**

* Translate whole sentences. A sentence is never put together from translated pieces in code,
  because word order and endings differ between languages. If one English string cannot be
  translated without knowing a count, a gender or a case, split the English string first.
* Keep the statement that the app is unofficial and not affiliated with or endorsed by Atmotube,
  in the app and in the store listing.
* Do not change the English text while translating. A change of wording in English is a change
  to the app and is made separately.

**Air-quality levels**

The six levels (Good, Fair, Moderate, Poor, Very poor, Extremely poor) are those of the European
Air Quality Index. Use the wording the index has officially in the language, from the European
Environment Agency or the national environment agency, and name the source in the language's
notes. Do not translate the English words one by one if an official wording exists.

**Arguments**

* `%1$s`, `%2$d` and the like are filled in by the app. A translation must have the same ones,
  with the same number and letter; it may put them in another order.
* A percent sign next to an argument is written `%%`.
* Write an apostrophe as `\'` and a straight quotation mark as `\"`.

**Counts**

Text that changes with a number is a `<plurals>` entry. Give every form the language has
(`one`, `two`, `few`, `many`, `other` as it applies), each with the `%d`. A log line with several
counts is not a plural; write it so that no word depends on a count, for example
"records: 12, files: 2".

**Length**

Nothing checks whether a translation fits on the screen. These places have the least room, so
keep them as short as the English and look at them on a phone:

* the five labels of the bottom bar,
* segmented buttons and chips (chart period, particle and location mode, alert levels),
* the word under a value on a tile, and "Off" or "Heating" in place of a value,
* the widget's lines,
* notification titles,
* titles of the top bar.

**Style**

Plain words, short sentences, the same word for the same thing every time. Keep a glossary in
`docs/translations/<language>.md` and follow it; add to it when you settle a new term.

## Changing a translation

Edit the string in its file under `values-<language>/`, then run the checks below.

## Adding text to the app

1. Add the string to `values/strings_screens.xml`, near the others of its screen, with a comment
   if it has arguments.
2. Add its translation to `strings_screens.xml` in every `values-<language>` folder in the same
   change. A string without a translation fails the build's lint check and the unit tests.
3. Read it in code with `stringResource(R.string.…)` or `pluralStringResource(…)` in Compose, and
   with `context.getString(R.string.…)` elsewhere.

Do not write text that a person sees directly in Kotlin or in a layout.

### Text the core composes

The code under `core/` is plain Kotlin without Android, tested on a computer, and cannot read a
string resource. It names its text instead: every text it uses is an entry of the `Phrase` enum
in `core/Phrase.kt`, which also carries the English wording for the tests, and a function that
builds a sentence takes a `Phrasebook` that turns a phrase into text. The app passes a
`ResourcePhrasebook`, which reads `phrases.xml`; tests pass `EnglishPhrasebook`.

To add such a text, change these together:

1. `Phrase` in `core/Phrase.kt`: a new entry with its English text. A text that depends on a
   count is a `CountPhrase` with its `one` and `other` form.
2. `values/phrases.xml` and every `values-<language>/phrases.xml`: a string with the entry's name
   in lower case and the same English text. A `CountPhrase` is a `<plurals>` entry.
3. `Phrase.res()` in `ResourcePhrasebook.kt`: the line that maps the entry to its resource. The
   compiler refuses a `when` that lacks one.

`PhrasesTest` fails when the three disagree. In a screen, show a phrase with `phrase(…)` and get
the phrasebook for a core function with `phrases()`, both in `ui/components/Common.kt`.

Where a file format or a protocol needs a name (the CSV header, the GPX file, the names sent to
Home Assistant), the code reads `.english` on purpose. Do not route those through a phrasebook.

### Sentences with a level, a period or a name in them

A sentence that names a level or a period has one string per case, for example
`hero_is_good` … `hero_is_extremely_poor` and `trends_empty_1h` … `trends_empty_30d`, picked by a
`when` in code. Add the whole set when you add such a sentence, and do not build it from the
level's name: "Good air" and "Air quality is good" need different forms of the word in most
languages. Code never changes the case of translated text, with one exception: the first letter
of a chart's period is made a capital where it starts a spoken label.

### Text that is kept

Some text is written once and kept: the widget's lines, the ongoing notification, the last
message from the device on a screen and the lines of the console log. After a change of language
the widget, the notification and the names of the notification channels are written again at
once; a message or a log line that is already on the screen stays in the language it was
written in.

## Adding a language

1. Copy `strings.xml`, `strings_screens.xml` and `phrases.xml` from `values/` to
   `values-<language>/` (`values-de`, `values-pt-rBR`), remove the strings marked
   `translatable="false"` and translate the rest. The app's name stays "Air Libre".
2. Add the language to `res/xml/locales_config.xml`.
3. Add the plural forms of the language to `PLURAL_FORMS` in
   `app/src/test/java/com/gztproject/airlibre/TranslationsTest.kt`.
4. Translate the store listing into `fastlane/metadata/android/<locale>/`: `title.txt` stays
   "Air Libre", `short_description.txt` has at most 80 characters, `full_description.txt` at most
   4,000. Changelogs are written in English only; F-Droid falls back to `en-US` for them.
5. Write `docs/translations/<language>.md`: the source of the level names, the glossary, and how
   the reader is addressed.
6. Add the language to the first paragraph of this page and to the README.

## Checks

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintDebug
```

`TranslationsTest` reads the string files and fails when a language lacks a string, has one that
English does not have, takes other arguments than the English text, lacks a plural form, or is
missing from `locales_config.xml`. Lint reports missing and extra translations and text written
directly in a layout.

Neither can tell whether a translation is right or fits. Before calling a translation done:

* read it once from top to bottom for consistent terms,
* compare the arguments' meaning with the comments in the English file,
* look at the tight places listed above on a phone, or say plainly that this was not done.

## Languages

| Language | Folder | Notes |
| --- | --- | --- |
| Slovenian | `values-sl`, `fastlane/metadata/android/sl` | [translations/sl.md](translations/sl.md) |
