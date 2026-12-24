package com.gztproject.airlibre.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AirQualityTest {
    private val locale = Locale.US

    @Test
    fun livePacketExposesCo2VocAndNox() {
        val packet = le16(3043) +
            byteArrayOf(31) +
            byteArrayOf(0x57, 0x26, 0x00, 0x00) +
            le16(99) +
            le16(93) +
            le16(1) +
            le16(1100) +
            byteArrayOf(80) +
            le16(0xE000)

        val reading = AtmotubeReading.parse(packet, "AA:BB:CC:DD:EE:FF")!!

        assertEquals(1100, reading.co2Ppm)
        assertEquals(99, reading.vocIndex)
        assertEquals(93, reading.vocPpb)
        assertEquals(1, reading.noxIndex)
        assertEquals(31, reading.humidity)
        assertEquals(80, reading.batteryLevel)
        assertEquals(30.43, reading.temperature!!, 0.001)
        assertEquals(981.5, reading.pressure, 0.001)

        val summary = summarize(mapOf(Pollutant.PM25 to 7.0, Pollutant.PM10 to 7.0), EnglishPhrasebook, locale)
        assertEquals("Fair", summary.title)
        assertEquals(AirLevel.FAIR, summary.level)
        val co2 = co2Metric(reading.co2Ppm, EnglishPhrasebook, locale)
        assertEquals("1,100", co2.value)
        assertEquals("ppm", co2.unit)
        assertEquals("Moderate", co2.caption)
        assertEquals(AirLevel.MODERATE, co2.level)
        assertEquals("Fair · 93 ppb", vocMetric(reading.vocIndex, reading.vocPpb, EnglishPhrasebook, locale).caption)
        assertEquals(AirLevel.FAIR, vocMetric(reading.vocIndex, reading.vocPpb, EnglishPhrasebook, locale).level)
        assertEquals("Good", noxMetric(reading.noxIndex, EnglishPhrasebook, locale).caption)
        assertEquals(AirLevel.GOOD, noxMetric(reading.noxIndex, EnglishPhrasebook, locale).level)
        assertEquals("30.43°C", climateReadout(reading.temperature, reading.humidity, reading.pressure, reading.errorFlags, EnglishPhrasebook, locale).temperature)
        assertEquals("981.5", climateReadout(reading.temperature, reading.humidity, reading.pressure, reading.errorFlags, EnglishPhrasebook, locale).pressure)
        assertEquals("80% · Charging", batteryLabel(reading.batteryLevel, reading.errorFlags, EnglishPhrasebook))
        assertTrue(climateReadout(reading.temperature, reading.humidity, reading.pressure, reading.errorFlags, EnglishPhrasebook, locale).note!!.contains("charging"))
        assertEquals(listOf("Charging", "Recently charged", "PM enabled"), statusLabels(reading.errorFlags).map { it.english })
        assertTrue(errorLabels(reading.errorFlags).isEmpty())
    }

    @Test
    fun co2UsesIndoorBands() {
        assertEquals(AirLevel.GOOD, co2Metric(799, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, co2Metric(800, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, co2Metric(999, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, co2Metric(1_000, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, co2Metric(1_100, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, co2Metric(1_499, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, co2Metric(1_500, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, co2Metric(1_999, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, co2Metric(2_000, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, co2Metric(4_999, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.EXTREMELY_POOR, co2Metric(5_000, EnglishPhrasebook, locale).level)
        assertEquals("ppm", co2Metric(1_500, EnglishPhrasebook, locale).unit)
        assertEquals("Poor", co2Metric(1_500, EnglishPhrasebook, locale).caption)
        assertEquals("Heating", co2Metric(0xFFFE, EnglishPhrasebook, locale).value)
        assertEquals("Off", co2Metric(0xFFFF, EnglishPhrasebook, locale).value)
        assertEquals(AirLevel.UNKNOWN, co2Metric(0, EnglishPhrasebook, locale).level)
        assertEquals("No reading", co2Metric(0, EnglishPhrasebook, locale).caption)

        val tight = BandCuts(400.0, 600.0, 800.0, 1_000.0, 1_200.0)
        assertEquals(AirLevel.VERY_POOR, co2Metric(1_100, EnglishPhrasebook, locale, tight).level)
    }

    @Test
    fun pmUsesEaqiHourlyBands() {
        assertEquals(AirLevel.GOOD, pm25Metric(0.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.GOOD, pm25Metric(5.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.GOOD, pm25Metric(5.9, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, pm25Metric(6.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, pm25Metric(15.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, pm25Metric(16.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, pm25Metric(50.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, pm25Metric(51.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, pm25Metric(90.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, pm25Metric(91.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, pm25Metric(140.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.EXTREMELY_POOR, pm25Metric(141.0, EnglishPhrasebook, locale).level)
        assertEquals("Fair", pm25Metric(7.0, EnglishPhrasebook, locale).caption)
        assertEquals("µg/m³", pm25Metric(7.0, EnglishPhrasebook, locale).unit)

        assertEquals(AirLevel.GOOD, pm10Metric(15.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, pm10Metric(16.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, pm10Metric(45.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, pm10Metric(46.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.MODERATE, pm10Metric(120.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, pm10Metric(121.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.POOR, pm10Metric(195.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, pm10Metric(196.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.VERY_POOR, pm10Metric(270.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.EXTREMELY_POOR, pm10Metric(271.0, EnglishPhrasebook, locale).level)
        assertEquals(AirLevel.FAIR, pm1Metric(6.6, EnglishPhrasebook, locale).level)
        assertEquals("Fair", pm1Metric(6.6, EnglishPhrasebook, locale).caption)
        assertEquals("µg/m³", pm1Metric(6.6, EnglishPhrasebook, locale).unit)
    }

    @Test
    fun summaryUsesTheWorstReading() {
        assertEquals("Good", pmSummary(4.0, 4.0).title)
        assertEquals(AirLevel.GOOD, pmSummary(4.0, 4.0).level)
        assertEquals("Every reading is in the Good band.", pmSummary(4.0, 4.0).detail)
        assertEquals("Fair", pmSummary(7.0, 7.0).title)
        assertTrue(pmSummary(7.0, 7.0).detail.contains("PM2.5"))
        assertEquals("Fair", pmSummary(4.0, 20.0).title)
        assertTrue(pmSummary(4.0, 20.0).detail.startsWith("PM10"))
        assertEquals("Moderate", pmSummary(16.0, 10.0).title)
        assertEquals("Poor", pmSummary(60.0, 10.0).title)
        assertEquals("Extremely poor", pmSummary(141.0, 10.0).title)
        assertEquals("Good", pmSummary(4.0, null).title)
        assertEquals("Every reading is in the Good band.", pmSummary(4.0, null).detail)
        assertEquals("Good", pmSummary(65534.0, 7.0).title)
        assertEquals("Every reading is in the Good band.", pmSummary(65534.0, 7.0).detail)
        assertEquals("Fair", pmSummary(65534.0, 20.0).title)
        assertTrue(pmSummary(65534.0, 20.0).detail.startsWith("PM10"))
        assertEquals("Waiting for sensors", pmSummary(null, null).title)
        assertEquals("Sensors are warming up", pmSummary(65534.0, 65534.0).title)

        val withCo2 = summarize(
            mapOf(Pollutant.PM25 to 7.0, Pollutant.PM10 to 7.0, Pollutant.CO2 to 1_100.0),
            EnglishPhrasebook,
            locale,
        )
        assertEquals("Moderate", withCo2.title)
        assertEquals(AirLevel.MODERATE, withCo2.level)
        assertTrue(withCo2.detail.startsWith("CO2"))
    }

    @Test
    fun bandsRoundTripAndAlertsFireOnEntry() {
        assertEquals(1.5, parseCut("1,5")!!, 0.001)
        assertNull(parseCut("0"))
        assertNull(BandCuts(10.0, 9.0, 11.0, 12.0, 13.0).validated())

        val custom = defaultProfile().let { current ->
            current.copy(
                cuts = current.cuts + (Pollutant.CO2 to BandCuts(700.0, 900.0, 1_200.0, 1_800.0, 4_000.0)),
                alerts = current.alerts + (Pollutant.CO2 to PollutantAlert(enabled = true, from = AirLevel.FAIR)),
            )
        }
        val decoded = decodeProfile(encodeProfile(custom))
        assertEquals(700.0, decoded.cuts.getValue(Pollutant.CO2).goodBelow, 0.001)
        assertEquals(4_000.0, decoded.cuts.getValue(Pollutant.CO2).veryPoorBelow, 0.001)
        assertTrue(decoded.alerts.getValue(Pollutant.CO2).enabled)
        assertEquals(AirLevel.FAIR, decoded.alerts.getValue(Pollutant.CO2).from)
        assertEquals(defaultCuts(Pollutant.PM25), decoded.cuts.getValue(Pollutant.PM25))

        val rejected = decodeProfile("CO2,1,2,3,4,5,true,GOOD")
        assertFalse(rejected.alerts.getValue(Pollutant.CO2).enabled)
        assertEquals(800.0, rejected.cuts.getValue(Pollutant.CO2).goodBelow, 0.001)
        assertEquals(800.0, decodeProfile("not a profile").cuts.getValue(Pollutant.CO2).goodBelow, 0.001)

        assertTrue(shouldAlert(AirLevel.UNKNOWN, AirLevel.POOR, AirLevel.POOR, enabled = true))
        assertFalse(shouldAlert(AirLevel.POOR, AirLevel.POOR, AirLevel.POOR, enabled = true))
        assertTrue(shouldAlert(AirLevel.POOR, AirLevel.VERY_POOR, AirLevel.POOR, enabled = true))
        assertFalse(shouldAlert(AirLevel.GOOD, AirLevel.MODERATE, AirLevel.POOR, enabled = true))
        assertFalse(shouldAlert(AirLevel.UNKNOWN, AirLevel.POOR, AirLevel.POOR, enabled = false))
        assertFalse(shouldAlert(AirLevel.UNKNOWN, AirLevel.UNKNOWN, AirLevel.POOR, enabled = true))
        assertTrue(shouldClear(AirLevel.POOR, AirLevel.FAIR, AirLevel.POOR, enabled = true))
        assertTrue(shouldClear(AirLevel.POOR, AirLevel.POOR, AirLevel.POOR, enabled = false))
        assertFalse(shouldClear(AirLevel.GOOD, AirLevel.GOOD, AirLevel.POOR, enabled = true))

        val previous = mapOf(Pollutant.CO2 to AirLevel.FAIR)
        val current = mapOf(Pollutant.CO2 to AirLevel.MODERATE)
        val alerts = mapOf(Pollutant.CO2 to PollutantAlert(enabled = true, from = AirLevel.MODERATE))
        assertEquals(listOf(Pollutant.CO2), crossingAlerts(previous, current, alerts))
        assertTrue(recoveredAlerts(current, mapOf(Pollutant.CO2 to AirLevel.FAIR), alerts).contains(Pollutant.CO2))
    }

    /** Feeds readings through the alert logic the way the controller does; returns the values that notified. */
    private fun notifiedAt(
        pollutant: Pollutant,
        from: AirLevel,
        values: List<Double?>,
        cuts: BandCuts = defaultCuts(pollutant),
    ): List<Double?> {
        val alerts = mapOf(pollutant to PollutantAlert(enabled = true, from = from))
        var level = AirLevel.UNKNOWN
        return values.filter { value ->
            val next = alertLevel(pollutant, level, value, cuts)
            val fired = crossingAlerts(mapOf(pollutant to level), mapOf(pollutant to next), alerts).isNotEmpty()
            level = next
            fired
        }
    }

    @Test
    fun hoveringAroundALimitAlertsOnce() {
        val co2 = Pollutant.CO2
        val poor = AirLevel.POOR
        // The reported case: CO2 wobbles by about 10 ppm around 1,500.
        assertEquals(listOf<Double?>(1503.0), notifiedAt(co2, poor, listOf(1490.0, 1503.0, 1494.0, 1505.0, 1489.0, 1501.0)))
        // Still one alert down to the release point, a new one after a real recovery.
        assertEquals(listOf<Double?>(1500.0), notifiedAt(co2, poor, listOf(1500.0, 1350.0, 1510.0)))
        assertEquals(listOf<Double?>(1500.0, 1510.0), notifiedAt(co2, poor, listOf(1500.0, 1349.0, 1510.0)))
        // A sensor dropout is not a recovery.
        assertEquals(listOf<Double?>(1503.0), notifiedAt(co2, poor, listOf(1503.0, null, 1504.0)))
        // Getting worse still alerts right away, and the higher limit has the same margin.
        assertEquals(listOf<Double?>(1600.0, 2005.0), notifiedAt(co2, poor, listOf(1600.0, 2005.0, 1990.0, 2010.0)))
        // Falling through two limits at once releases both.
        assertEquals(AirLevel.GOOD, alertLevel(co2, AirLevel.VERY_POOR, 500.0, defaultCuts(co2)))
        assertEquals(poor, alertLevel(co2, AirLevel.VERY_POOR, 1400.0, defaultCuts(co2)))
    }

    @Test
    fun alertMarginFitsLowAndCloseLimits() {
        // PM2.5 from 6: the margin is 2, not 0.6.
        assertEquals(listOf<Double?>(6.5), notifiedAt(Pollutant.PM25, AirLevel.FAIR, listOf(6.5, 4.5, 6.2)))
        // NOx from 2 can still recover to its baseline of 1.
        assertEquals(AirLevel.GOOD, alertLevel(Pollutant.NOX, AirLevel.FAIR, 1.0, defaultCuts(Pollutant.NOX)))
        // Custom limits 40 ppm apart: the margin shrinks to 20.
        val close = BandCuts(1000.0, 1040.0, 1500.0, 2000.0, 5000.0)
        assertEquals(AirLevel.MODERATE, alertLevel(Pollutant.CO2, AirLevel.MODERATE, 1021.0, close))
        assertEquals(AirLevel.FAIR, alertLevel(Pollutant.CO2, AirLevel.MODERATE, 1019.0, close))
    }

    @Test
    fun historyPacketKeepsCo2() {
        val body = byteArrayOf(
            0x01,
            0x02,
            0x10, 0x20, 0x30, 0x00,
            0x00, 0x00,
            40,
            0x00, 0x00, 0x00, 0x00,
            50,
            0x00, 0x00,
            0x48, 0x03,
        )
        val packet = body + crc8(body).toByte()
        val parsed = parseHistory(packet)
        assertEquals(1, parsed.size)
        assertEquals(840, parsed[0].co2Ppm)
        assertTrue(parsed[0].crcValid)

        val withoutCo2 = body.copyOf()
        withoutCo2[1] = 0x00
        val trimmed = withoutCo2.copyOf(withoutCo2.size - 2)
        val bare = trimmed + crc8(trimmed).toByte()
        val parsedBare = parseHistory(bare)
        assertNull(parsedBare.single().co2Ppm)
    }

    @Test
    fun firmwareReplyParsesLeadingNoise() {
        assertEquals("3.1.0", parseFirmwareVersion("\nversion app 3.1.0\n"))
        assertEquals("3.0.17", parseFirmwareVersion("version app 3.0.17"))
        assertNull(parseFirmwareVersion("version app"))
    }

    @Test
    fun downsampleShrinksLongSeries() {
        val values = List(400) { it.toFloat() }
        assertEquals(4, downsample(values, maxPoints = 4).size)
        val short = values.take(4)
        assertEquals(short, downsample(short, maxPoints = 160))
    }

    @Test
    fun co2ErrorIsSeparateFromStatusFlags() {
        assertTrue(isCo2Error(1 shl 3))
        assertEquals(listOf("CO2 error"), errorLabels(1 shl 3).map { it.english })
        assertTrue(errorLabels((1 shl 14) or (1 shl 13)).isEmpty())
    }

    @Test
    fun anAlertTitleReadsAsASentence() {
        // The metric's name, with its subscript, and the level in lower case inside the sentence.
        assertEquals("CO₂ is poor", alertTitle(Pollutant.CO2, AirLevel.POOR, EnglishPhrasebook))
        assertEquals("PM2.5 is very poor", alertTitle(Pollutant.PM25, AirLevel.VERY_POOR, EnglishPhrasebook))
        assertEquals("NOx is moderate", alertTitle(Pollutant.NOX, AirLevel.MODERATE, EnglishPhrasebook))
    }

    @Test
    fun anAlertCarriesItsMetricByName() {
        // The notification's intent holds the name; the activity turns it back into the metric to open.
        Pollutant.entries.forEach { pollutant ->
            assertEquals(pollutant.metric(), metricNamed(pollutant.metric().name))
        }
        assertNull(metricNamed(null))
        assertNull(metricNamed("NOT_A_METRIC"))
    }

    @Test
    fun theSummaryNamesThePollutantThatSetsTheLevel() {
        // CO2 is Poor, PM2.5 is Good: the overall level is CO2's.
        val one = summarize(mapOf(Pollutant.CO2 to 1_600.0, Pollutant.PM25 to 3.0), EnglishPhrasebook, locale)
        assertEquals(AirLevel.POOR, one.level)
        assertEquals(Pollutant.CO2, one.worst)

        // Two share the level: the first of them, which the detail line also names first.
        val shared = summarize(mapOf(Pollutant.PM10 to 20.0, Pollutant.CO2 to 900.0, Pollutant.PM25 to 3.0), EnglishPhrasebook, locale)
        assertEquals(AirLevel.FAIR, shared.level)
        assertEquals(Pollutant.CO2, shared.worst)
        assertTrue(shared.detail.startsWith("CO2"))
    }

    @Test
    fun noPollutantStandsOutWhenAllAreGoodOrNoneIsMeasured() {
        val good = summarize(mapOf(Pollutant.CO2 to 500.0, Pollutant.PM25 to 3.0), EnglishPhrasebook, locale)
        assertEquals(AirLevel.GOOD, good.level)
        assertEquals(null, good.worst)
        assertEquals(null, summarize(emptyMap(), EnglishPhrasebook, locale).worst)
    }

    @Test
    fun everyPollutantHasTheMetricThatChartsIt() {
        Pollutant.entries.forEach { pollutant -> assertEquals(pollutant, pollutant.metric().pollutant) }
        assertEquals(Metric.CO2, Pollutant.CO2.metric())
        assertEquals(Metric.PM25, Pollutant.PM25.metric())
    }

    private fun pmSummary(pm25: Double?, pm10: Double?) = summarize(
        mapOf(Pollutant.PM25 to pm25, Pollutant.PM10 to pm10),
        EnglishPhrasebook,
        locale,
    )

    private fun le16(value: Int): ByteArray =
        byteArrayOf((value and 0xFF).toByte(), ((value ushr 8) and 0xFF).toByte())

    private fun crc8(data: ByteArray): Int {
        var crc = 0
        for (byte in data) {
            var current = crc xor (byte.toInt() and 0xFF)
            repeat(8) {
                current = if ((current and 0x80) != 0) ((current shl 1) xor 0x31) and 0xFF else (current shl 1) and 0xFF
            }
            crc = current
        }
        return crc and 0xFF
    }

    @Test
    fun errorBitsFollowApiSpecification15() {
        // Bit 1 is the clock, bit 2 is unused (it was labelled as PM laser and fan before).
        assertEquals(listOf("Clock (RTC) error"), errorLabels(1 shl 1).map { it.english })
        assertEquals(emptyList<String>(), errorLabels(1 shl 2).map { it.english })
        assertEquals(listOf("PM sensor error", "CO2 error"), errorLabels((1 shl 0) or (1 shl 3)).map { it.english })
    }
}
