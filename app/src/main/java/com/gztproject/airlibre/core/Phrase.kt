package com.gztproject.airlibre.core

import java.util.Locale

/**
 * Every piece of text this package puts in front of the user. The package knows no Android, so
 * it names its text with these keys and a [Phrasebook] supplies the words in the user's language.
 *
 * [english] is the wording the unit tests check, and the text that goes into files other programs
 * read (the CSV header, the Home Assistant sensor names), which stay English in every language.
 * `res/values/phrases.xml` holds the same wording under the same name in lower case; a test
 * compares the two, so change both. Arguments are written `%1$s`, as in Android resources.
 */
enum class Phrase(val english: String) {
    // Air-quality levels, after the European Air Quality Index.
    LEVEL_UNKNOWN("Unavailable"),
    LEVEL_GOOD("Good"),
    LEVEL_FAIR("Fair"),
    LEVEL_MODERATE("Moderate"),
    LEVEL_POOR("Poor"),
    LEVEL_VERY_POOR("Very poor"),
    LEVEL_EXTREMELY_POOR("Extremely poor"),

    // What stands in place of a value, and the word under it.
    VALUE_OFF("Off"),
    VALUE_HEATING("Heating"),
    CAPTION_SENSOR_OFF("Sensor off"),
    CAPTION_WARMING_UP("Warming up"),
    CAPTION_NO_READING("No reading"),
    CAPTION_WAITING("Waiting"),

    // Headline of the Now screen and of the notification.
    SUMMARY_WARMING_TITLE("Sensors are warming up"),
    SUMMARY_WAITING_TITLE("Waiting for sensors"),
    SUMMARY_WARMING_DETAIL("Readings will appear once the sensors are warm."),
    SUMMARY_OFF_DETAIL("A sensor is off."),
    SUMMARY_WAITING_DETAIL("Air quality needs a live sample."),
    SUMMARY_ALL_GOOD("Every reading is in the Good band."),

    // 1: pollutant, 2: value, 3: unit, for example "CO2 is 1,200 ppm."
    SUMMARY_ONE("%1\$s is %2\$s %3\$s."),
    CLIMATE_NOTE_CHARGING("Temperature and humidity are unreliable while charging."),
    CLIMATE_NOTE_RECENTLY_CHARGED("Temperature and humidity can run high just after charging."),

    // Device status and error flags.
    STATUS_CHARGING("Charging"),
    STATUS_RECENTLY_CHARGED("Recently charged"),
    STATUS_MOTION("Motion"),
    STATUS_PM_ENABLED("PM enabled"),
    ERROR_PM_SENSOR("PM sensor error"),
    ERROR_CLOCK("Clock (RTC) error"),
    ERROR_CO2("CO2 error"),
    ERROR_VOC_NOX("VOC/NOx error"),
    ERROR_PRESSURE("Pressure error"),
    ERROR_ACCELEROMETER("Accelerometer error"),
    ERROR_CHARGER("Charger error"),
    ERROR_FLASH("Flash error"),
    ERROR_GPS("GPS error"),
    ERROR_EXTERNAL_MODULE("External module error"),

    // Footnote of a particle tile, and the same words in the widget.
    PM_TAP_TO_MEASURE("Tap to measure"),
    PM_LAST_READ("Last read"),
    PM_LAST_READ_TAP("Last read · tap"),

    // 1: the hour's mean, for example "This hour 4.0".
    PM_THIS_HOUR("This hour %1\$s"),

    // The same after other words: "Fair · this hour 4.0".
    PM_THIS_HOUR_AFTER("this hour %1\$s"),

    // Also the widget's status line while readings arrive.
    PM_LIVE("Live"),

    // Home-screen widget.
    WIDGET_NONE_LABEL("Widget"),
    WIDGET_NONE_DETAIL("Pick pollutants in Bands and alerts"),

    // After the level: "Fair · last read", "Fair · live".
    WIDGET_LAST_READ_AFTER("last read"),
    WIDGET_LIVE_AFTER("live"),
    WIDGET_CONNECT("Connect to show live readings"),

    // 1: time of day, or day and time for an older reading: "Updated 14:05", "Updated 3 Dec, 14:05".
    WIDGET_UPDATED("Updated %1\$s"),

    // Day and month as a pattern of java.text.SimpleDateFormat: d day, MMM short month. Change the order and punctuation, not the letters.
    DATE_DAY_MONTH("d MMM"),

    // Groups of metrics.
    GROUP_AIR_QUALITY("Air quality"),
    GROUP_CLIMATE("Climate"),
    GROUP_PARTICLES("Particles"),
    GROUP_DEVICE("Device"),

    // Metric names. The first seven are symbols and are the same in every language.
    METRIC_CO2("CO₂"),
    METRIC_PM25("PM2.5"),
    METRIC_PM10("PM10"),
    METRIC_PM1("PM1"),
    METRIC_VOC("VOC"),
    METRIC_TVOC("TVOC"),
    METRIC_NOX("NOx"),
    METRIC_TEMPERATURE("Temperature"),
    METRIC_HUMIDITY("Humidity"),
    METRIC_PRESSURE("Pressure"),
    METRIC_PM05_COUNT("PM0.5 count"),
    METRIC_PM1_COUNT("PM1 count"),
    METRIC_PM25_COUNT("PM2.5 count"),
    METRIC_PM10_COUNT("PM10 count"),
    METRIC_PARTICLE_SIZE("Typical size"),
    METRIC_BATTERY("Battery"),

    // What each metric is, on its detail screen.
    ABOUT_CO2("Carbon dioxide from breathing and combustion. Indoors it is the best sign of how well a room is ventilated."),
    ABOUT_PM25("Fine particles up to 2.5 µm: smoke, traffic, cooking. Small enough to reach deep into the lungs."),
    ABOUT_PM10("Coarse particles up to 10 µm: dust, pollen, mould spores."),
    ABOUT_PM1("Ultrafine particles up to 1 µm, mostly from combustion."),
    ABOUT_VOC("Sensirion VOC index. 100 is the typical level of the last 24 hours; higher means more volatile organic compounds than usual."),
    ABOUT_TVOC("Total volatile organic compounds, estimated in parts per billion."),
    ABOUT_NOX("Sensirion NOx index. 1 is clean air; it rises with nitrogen oxides from gas stoves and traffic."),
    ABOUT_TEMPERATURE("Air temperature at the device. It reads high while the device charges."),
    ABOUT_HUMIDITY("Relative humidity. 40–60 % is comfortable; below 30 % feels dry, above 60 % helps mould grow."),
    ABOUT_PRESSURE("Barometric pressure. Falling pressure often comes before bad weather."),
    ABOUT_PM05_COUNT("Number of particles of 0.5 µm and larger in each cubic centimetre."),
    ABOUT_PM1_COUNT("Number of particles of 1 µm and larger in each cubic centimetre."),
    ABOUT_PM25_COUNT("Number of particles of 2.5 µm and larger in each cubic centimetre."),
    ABOUT_PM10_COUNT("Number of particles of 10 µm and larger in each cubic centimetre."),
    ABOUT_PARTICLE_SIZE("Typical diameter of the particles the sensor counted."),
    ABOUT_BATTERY("Battery charge of the Atmotube."),

    // Word under a climate value.
    COMFORT_DRY("Dry"),
    COMFORT_HUMID("Humid"),
    COMFORT_COMFORTABLE("Comfortable"),
    COMFORT_COOL("Cool"),
    COMFORT_WARM("Warm"),
    PRESSURE_LOW("Low"),
    PRESSURE_HIGH("High"),
    PRESSURE_NORMAL("Normal"),

    // Where a pollutant's default bands come from.
    DEFAULT_NOTE_EAQI("Default is the EU EAQI hourly scale, in µg/m³."),
    DEFAULT_NOTE_PM1("Default matches the PM2.5 EU scale. PM1 has no separate EU index."),
    DEFAULT_NOTE_CO2("Default is indoor guidance: 800, 1,000, 1,500, 2,000, and 5,000 ppm."),
    DEFAULT_NOTE_VOC("Default follows the Sensirion index, where 100 is typical."),
    DEFAULT_NOTE_NOX("Default follows the Sensirion index, where 1 is the clean-air baseline."),

    // Device settings: particle sensor, location, reading interval, button, memory.
    PM_MODE_ON_DEMAND("On demand"),
    PM_MODE_ALWAYS_ON("Always on"),
    PM_MODE_15_MINUTES("Every 15 minutes"),
    PM_MODE_10_MINUTES("Every 10 minutes"),
    PM_MODE_5_MINUTES("Every 5 minutes"),
    GNSS_MODE_ALWAYS_OFF("Always off"),
    GNSS_MODE_TIMER("Timer"),
    GNSS_MODE_ALWAYS_ON("Always on"),
    INTERVAL_MODE_AVERAGE("Average"),
    INTERVAL_MODE_MEDIAN("Median"),
    INTERVAL_MODE_LOWEST("Lowest"),
    INTERVAL_MODE_HIGHEST("Highest"),
    BUTTON_MODE_OFF("Off"),
    BUTTON_MODE_SCORE("Air quality score"),
    BUTTON_MODE_PARTICLES("Particles"),
    HISTORY_MODE_STANDARD("Standard"),
    HISTORY_MODE_PARTICLES("With particle counts"),
    HISTORY_MODE_GPS("With GPS details"),
    HISTORY_MODE_BOTH("With both"),

    // How often the device broadcasts while the app only listens.
    PASSIVE_CONTINUOUSLY("Continuously"),
    PASSIVE_EVERY_MINUTE("Every minute"),

    // Air change rate of a room.
    VENTILATION_VERY_LOW("Very low"),
    VENTILATION_LOW("Low"),
    VENTILATION_ADEQUATE("Adequate"),
    VENTILATION_GOOD("Good"),
    VENTILATION_HIGH("High, as with open windows"),

    // Where this copy of the app was installed from.
    INSTALL_FILE_OR_COMPUTER("File or computer"),
    INSTALL_COMPUTER_ADB("Computer (adb)"),
    INSTALL_FILE("File"),

    // Why an MQTT broker turned the app away.
    MQTT_NOT_A_BROKER("The server did not answer like an MQTT broker"),
    MQTT_VERSION_REFUSED("The broker does not accept this MQTT version"),
    MQTT_CLIENT_NAME_REFUSED("The broker rejected the client name"),
    MQTT_UNAVAILABLE("The broker is not available"),
    MQTT_WRONG_LOGIN("Wrong user name or password"),
    MQTT_NOT_AUTHORISED("Not authorised. Check the user name and password"),

    // 1: the broker's return code.
    MQTT_REFUSED_CODE("The broker refused the connection (code %1\$d)"),

    // Title of an alert notification: "CO₂ is poor". 1: the name of what was measured. One line per level, because the level's word changes with the sentence in many languages.
    ALERT_TITLE_GOOD("%1\$s is good"),
    ALERT_TITLE_FAIR("%1\$s is fair"),
    ALERT_TITLE_MODERATE("%1\$s is moderate"),
    ALERT_TITLE_POOR("%1\$s is poor"),
    ALERT_TITLE_VERY_POOR("%1\$s is very poor"),
    ALERT_TITLE_EXTREMELY_POOR("%1\$s is extremely poor"),
    ALERT_TITLE_UNKNOWN("%1\$s is unavailable"),
    ;

    /** A phrase that slips into a string unformatted reads as English, not as its code name. */
    override fun toString(): String = english
}

/** Text whose wording follows a number. Languages differ in how many forms they need; English has two. */
enum class CountPhrase(val one: String, val other: String) {
    PASSIVE_EVERY_MINUTES("Every %d minute", "Every %d minutes"),
    ;

    override fun toString(): String = other
}

/** Supplies the words for a [Phrase] in one language. */
interface Phrasebook {
    fun text(phrase: Phrase, vararg args: Any): String

    /** [count] picks the form and is the phrase's first argument; [args] follow it. */
    fun count(phrase: CountPhrase, count: Int, vararg args: Any): String
}

/** The English wording, without Android. For the unit tests and for text that stays English. */
object EnglishPhrasebook : Phrasebook {
    override fun text(phrase: Phrase, vararg args: Any): String =
        if (args.isEmpty()) phrase.english else String.format(Locale.ROOT, phrase.english, *args)

    override fun count(phrase: CountPhrase, count: Int, vararg args: Any): String =
        String.format(Locale.ROOT, if (count == 1) phrase.one else phrase.other, count, *args)
}
