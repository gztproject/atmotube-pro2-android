package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import java.util.TimeZone

class DeviceAndWidgetTest {
    @Test
    fun theCsvHeaderIsEnglishAndStaysAsItWas() {
        assertEquals(
            listOf(
                "timestamp", "time", "source",
                "CO₂ (ppm)", "PM2.5 (µg/m³)", "PM10 (µg/m³)", "PM1 (µg/m³)", "VOC (index)", "TVOC (ppb)", "NOx (index)",
                "Temperature (°C)", "Humidity (%)", "Pressure (hPa)",
                "PM0.5 count (#/cm³)", "PM1 count (#/cm³)", "PM2.5 count (#/cm³)", "PM10 count (#/cm³)", "Typical size (µm)",
                "Battery (%)",
                "flags", "latitude", "longitude",
            ),
            csvHeader(),
        )
    }

    private val locale = Locale.US

    @Test
    fun pmAndGpsStatusMatchTheOfficialShell() {
        val pm = parsePmStatus("1 2 1 0")
        assertEquals(PmSensorState.ON, pm!!.state)
        assertEquals(PmMode.MIN_15, pm.mode)
        assertTrue(pm.charging)
        assertEquals("0", pm.timer)
        assertEquals(PmMode.MIN_15, parsePmStatus("\npm status 1 2 1 0\n")!!.mode)

        val gps = parseGnssStatus("0 1 10")
        assertEquals(GnssSensorState.OFF, gps!!.state)
        assertEquals(GnssMode.TIMER, gps.mode)
        assertEquals(10, gps.timerMinutes)
        assertEquals(listOf("1", "1"), pmModeArgs(PmMode.ALWAYS_ON, charging = true).toList())
        assertEquals(listOf("1"), gnssModeArg(GnssMode.TIMER).toList())
        assertEquals(listOf("10"), gnssTimerArg(10).toList())
        assertEquals(10, gnssTimerEditor(GnssStatus(GnssSensorState.ON, GnssMode.TIMER, 0)))
        assertEquals(15, gnssTimerEditor(GnssStatus(GnssSensorState.ON, GnssMode.TIMER, 15)))
        assertNull(parsePmStatus("nope"))
        assertNull(parseGnssStatus("1 9"))
    }

    @Test
    fun pmDecodingDoesNotDependOnTheFirmwareVersion() {
        // Bit 15 set: whole µg/m³. Clear: tenths. Same result before the firmware version is known.
        assertEquals(25.0, AtmotubePmReading.decodeMass(0x8000 or 25), 0.0)
        assertEquals(12.3, AtmotubePmReading.decodeMass(123), 0.0001)
        // Sentinels still map to "off" and "heating" values.
        assertTrue(AtmotubePmReading.decodeMass(0xFFFF) in AtmotubeReading.offValues)
        assertTrue(AtmotubePmReading.decodeMass(0xFFFE) in AtmotubeReading.heatingValues)
    }

    @Test
    fun shortPacketsAreRejectedInsteadOfCrashingOrReadingAsZero() {
        assertNull(AtmotubeReading.parse(ByteArray(10), "AA:BB:CC:DD:EE:FF"))
        assertNull(AtmotubePmReading.parse(ByteArray(8)))
        assertNull(AtmotubeGpsReading.parse(ByteArray(5)))
    }

    @Test
    fun historyFileListPutsNewFilesFirst() {
        assertEquals(
            listOf("h_new_2", "h_active"),
            parseHistoryFileList("history get h_active,512;h_new_2,1024;config,10"),
        )
        assertTrue(parseHistoryFileList("history get").isEmpty())
    }

    @Test
    fun everyMetricHasALevelOrComfortReading() {
        val cuts = defaultProfile().cuts
        assertEquals(AirLevel.GOOD, metricLevel(Metric.CO2, 600.0, cuts))
        assertEquals(AirLevel.POOR, metricLevel(Metric.CO2, 1_800.0, cuts))
        assertEquals(AirLevel.GOOD, metricLevel(Metric.HUMIDITY, 45.0, cuts))
        assertEquals(AirLevel.MODERATE, metricLevel(Metric.HUMIDITY, 15.0, cuts))
        assertEquals(AirLevel.GOOD, metricLevel(Metric.TEMPERATURE, 21.0, cuts))
        assertEquals(AirLevel.UNKNOWN, metricLevel(Metric.PRESSURE, 1013.0, cuts))
        assertEquals(AirLevel.UNKNOWN, metricLevel(Metric.CO2, null, cuts))
        assertEquals("Dry", metricCaption(Metric.HUMIDITY, 20.0, cuts)?.english)
        assertEquals("Normal", metricCaption(Metric.PRESSURE, 1013.0, cuts)?.english)
        // Database columns must stay unique.
        assertEquals(Metric.entries.size, Metric.entries.map { it.column }.toSet().size)
        assertEquals(Metric.HUMIDITY, Metric.byColumn("hum"))
    }

    @Test
    fun randomStaticAddressesAreRecognised() {
        assertTrue(isRandomStaticAddress("C4:11:22:33:44:55"))
        assertTrue(!isRandomStaticAddress("00:11:22:33:44:55"))
        assertTrue(!isRandomStaticAddress("garbage"))
    }

    @Test
    fun aboutNamesTheBuildAndItsSource() {
        assertEquals("Beta", preReleaseLabel("2.0.0-beta.1"))
        assertEquals("Rc", preReleaseLabel("2.0.0-rc1"))
        assertNull(preReleaseLabel("2.0.0"))
        assertEquals("Obtainium", installSourceLabel("dev.imranr.obtainium.fdroid", null, EnglishPhrasebook))
        assertEquals("Computer (adb)", installSourceLabel("com.android.shell", "Shell", EnglishPhrasebook))
        assertEquals("File or computer", installSourceLabel(null, null, EnglishPhrasebook))
        assertEquals("My Files", installSourceLabel("com.sec.android.app.myfiles", "My Files", EnglishPhrasebook))
        assertEquals("some.store", installSourceLabel("some.store", null, EnglishPhrasebook))
    }

    @Test
    fun versionMatchesItsChangelog() {
        // The release workflow and F-Droid both look the changelog up by version code.
        val gradle = sourceFile("build.gradle.kts").readText()
        val code = checkNotNull(Regex("versionCode = (\\d+)").find(gradle)).groupValues[1]
        val changelog = listOf("../", "").map { File("${it}fastlane/metadata/android/en-US/changelogs/$code.txt") }.firstOrNull { it.exists() }
        assertTrue("changelog for version code $code", changelog != null && changelog.readText().length in 1..500)
    }

    @Test
    fun currentPmShowsBeforeTheHourlyAverage() {
        assertEquals("Live", pmCardFootnote(7.0, null, EnglishPhrasebook, locale))
        assertEquals("This hour 4.0", pmCardFootnote(7.0, 4.0, EnglishPhrasebook, locale))
        assertNull(pmCardFootnote(65534.0, 4.0, EnglishPhrasebook, locale))

        val pm = AtmotubePmReading(
            pm1 = 6.6,
            pm25 = 7.0,
            pm10 = 7.0,
            pm05Particles = 0,
            pm1Particles = 0,
            pm25Particles = 0,
            pm10Particles = 0,
            typicalParticleSize = 0.6,
        )
        val live = widgetLines(setOf(Pollutant.PM25), null, pm, defaultProfile().cuts, hourly = null, phrases = EnglishPhrasebook, locale = locale)
        assertEquals("7.0 µg/m³", live.single().value)
        assertTrue(live.single().detail.contains("live"))
        assertTrue(!live.single().detail.contains("this hour"))

        val settled = widgetLines(
            setOf(Pollutant.PM25),
            null,
            pm,
            defaultProfile().cuts,
            HourlyPm(pm1 = null, pm25 = 4.0, pm10 = null),
            phrases = EnglishPhrasebook,
            locale = locale,
        )
        assertEquals("7.0 µg/m³", settled.single().value)
        assertTrue(settled.single().detail.contains("this hour 4.0"))

        assertEquals(setOf(Pollutant.PM25, Pollutant.CO2), decodeWidgetSelection(null))
        assertTrue(decodeWidgetSelection("").isEmpty())
        assertEquals(setOf(Pollutant.CO2), decodeWidgetSelection(encodeWidgetSelection(setOf(Pollutant.CO2))))
    }

    @Test
    fun theWidgetSaysLiveOnlyWhileTheReadingIsCurrent() {
        val utc = TimeZone.getTimeZone("UTC")
        val read = 1_700_000_000_000L // 14 November 2023, 22:13:20 UTC
        assertEquals("Connect to show live readings", widgetFreshness(null, read, current = false, EnglishPhrasebook, locale, utc))
        assertEquals("Live", widgetFreshness(read, read + 1_000L, current = true, EnglishPhrasebook, locale, utc))
        // Ten seconds old, but the link has dropped: no longer live.
        assertEquals("Updated 22:13", widgetFreshness(read, read + 10_000L, current = false, EnglishPhrasebook, locale, utc))
        // After midnight the time alone would read as today's.
        assertEquals("Updated 14 Nov, 22:13", widgetFreshness(read, read + 2 * 3_600_000L, current = false, EnglishPhrasebook, locale, utc))
    }

    @Test
    fun theWidgetFollowsThePhonesClockSetting() {
        val utc = TimeZone.getTimeZone("UTC")
        val read = 1_700_000_000_000L // 14 November 2023, 22:13:20 UTC
        assertEquals("HH:mm", clockPattern(use24Hour = true))
        assertEquals("h:mm a", clockPattern(use24Hour = false))
        assertEquals("Updated 10:13 PM", widgetFreshness(read, read + 10_000L, current = false, EnglishPhrasebook, Locale.US, utc, use24Hour = false))
        assertEquals("Updated 14 Nov, 10:13 PM", widgetFreshness(read, read + 2 * 3_600_000L, current = false, EnglishPhrasebook, Locale.US, utc, use24Hour = false))
        assertEquals("Updated 22:13", widgetFreshness(read, read + 10_000L, current = false, EnglishPhrasebook, Locale.US, utc, use24Hour = true))
    }

    @Test
    fun aReadingIsCurrentOnlyWhileLinkedAndRecent() {
        val now = 1_700_000_000_000L
        val minute = 60_000L
        assertTrue(readingIsCurrent(connected = true, listening = false, updatedAt = now - minute, now = now))
        assertTrue(!readingIsCurrent(connected = true, listening = false, updatedAt = now - 4 * minute, now = now))
        // Listen-only mode looks as rarely as every five minutes, so it is given longer.
        assertTrue(readingIsCurrent(connected = false, listening = true, updatedAt = now - 9 * minute, now = now))
        assertTrue(!readingIsCurrent(connected = false, listening = true, updatedAt = now - 11 * minute, now = now))
        // A second after the link dropped the reading is already a past one.
        assertTrue(!readingIsCurrent(connected = false, listening = false, updatedAt = now - 1_000L, now = now))
        assertTrue(!readingIsCurrent(connected = true, listening = false, updatedAt = 0L, now = now))
    }

    @Test
    fun pmHoldsTheBurstAverageWhileTheSensorIsOff() {
        val first = pm(6.0, 10.0, 12.0, particles = 40)
        val second = pm(8.0, 20.0, 16.0, particles = 60)
        val off = pm(6553.5, 6553.5, 6553.5, particles = 65535)
        val burst = PmTracker().accept(first).accept(second)
        val held = burst.accept(off)
        val frozen = checkNotNull(held.held)
        assertEquals(15.0, frozen.pm25, 0.001)
        assertEquals(50, frozen.pm05Particles)
        val view = held.display(off)
        assertTrue(view.held)
        assertEquals(15.0, view.reading!!.pm25, 0.001)
        val liveAgain = held.accept(pm(1.0, 4.0, 5.0, particles = 10)).display(pm(1.0, 4.0, 5.0, particles = 10))
        assertEquals(false, liveAgain.held)
        assertEquals(4.0, liveAgain.reading!!.pm25, 0.001)
        assertEquals("Last read · tap", pmCardFootnote(15.0, null, EnglishPhrasebook, locale, held = true, canMeasure = true))
        assertEquals("Tap to measure", pmCardFootnote(6553.5, null, EnglishPhrasebook, locale, canMeasure = true))
        val restored = PmTracker.decode(held.encode())
        assertEquals(15.0, restored.display(off).reading!!.pm25, 0.001)
    }

    @Test
    fun theLinkLivesInAForegroundServiceNotInTheActivity() {
        val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
        val service = manifest.substringAfter("<service").substringBefore("/>")
        assertTrue(service.contains("android:name=\".service.ConnectionService\""))
        assertTrue(service.contains("android:foregroundServiceType=\"connectedDevice\""))
        assertTrue(manifest.contains("android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"))
        assertTrue(manifest.contains("android:name=\".AirApp\""))
        val activity = sourceFile("src/main/java/com/gztproject/airlibre/MainActivity.kt").readText()
        assertTrue("the activity must not close the link", !activity.contains("disconnect"))
    }

    @Test
    fun theWidgetHasAReadableColorForLightAndForDark() {
        fun colors(folder: String): Map<String, String> =
            Regex("<color name=\"(widget_\\w+)\">#FF([0-9A-Fa-f]{6})</color>")
                .findAll(sourceFile("src/main/res/$folder/colors.xml").readText())
                .associate { it.groupValues[1] to it.groupValues[2] }

        fun luminance(hex: String): Double {
            val (r, g, b) = listOf(0, 2, 4).map { hex.substring(it, it + 2).toInt(16) / 255.0 }
                .map { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun contrast(a: String, b: String): Double {
            val (low, high) = listOf(luminance(a), luminance(b)).sorted()
            return (high + 0.05) / (low + 0.05)
        }

        val light = colors("values")
        val dark = colors("values-night")
        // A color with no dark value would fall back to the light one: dark text on a dark widget.
        assertEquals(light.keys, dark.keys)
        assertEquals(9, light.size)
        for ((mode, set) in listOf("light" to light, "dark" to dark)) {
            val background = set.getValue("widget_background")
            for ((name, color) in set - "widget_background") {
                // 4.5:1 is the WCAG AA minimum for small text; the widget's lines are 11 to 14 sp.
                assertTrue("$name in $mode: ${contrast(color, background)}", contrast(color, background) >= 4.5)
            }
        }
        // Nothing in the widget may bring a fixed color of its own.
        listOf("src/main/res/layout/air_widget.xml", "src/main/res/drawable/widget_background.xml").forEach { path ->
            assertTrue(path, Regex("=\"#[0-9A-Fa-f]{3,8}\"").find(sourceFile(path).readText()) == null)
        }
    }

    private fun sourceFile(relative: String): File =
        listOf(File(relative), File("app/$relative")).first { it.exists() }

    private fun pm(pm1: Double, pm25: Double, pm10: Double, particles: Int) = AtmotubePmReading(
        pm1 = pm1,
        pm25 = pm25,
        pm10 = pm10,
        pm05Particles = particles,
        pm1Particles = particles,
        pm25Particles = particles,
        pm10Particles = particles,
        typicalParticleSize = 0.6,
    )
}
