package com.gztproject.airlibre

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import com.gztproject.airlibre.core.CountPhrase
import com.gztproject.airlibre.core.Phrase
import com.gztproject.airlibre.core.Phrasebook

/** The words for the text `core` composes, read from the string resources in the user's language. */
class ResourcePhrasebook(private val resources: Resources) : Phrasebook {
    override fun text(phrase: Phrase, vararg args: Any): String =
        if (args.isEmpty()) resources.getString(phrase.res()) else resources.getString(phrase.res(), *args)

    override fun count(phrase: CountPhrase, count: Int, vararg args: Any): String =
        resources.getQuantityString(phrase.res(), count, count, *args)
}

/**
 * The resource of a phrase: the one in `phrases.xml` with the phrase's name in lower case. Written
 * out, not looked up by name, so a phrase without a resource does not compile and the release
 * build's resource shrinker sees every use.
 */
@StringRes
fun Phrase.res(): Int = when (this) {
    Phrase.LEVEL_UNKNOWN -> R.string.level_unknown
    Phrase.LEVEL_GOOD -> R.string.level_good
    Phrase.LEVEL_FAIR -> R.string.level_fair
    Phrase.LEVEL_MODERATE -> R.string.level_moderate
    Phrase.LEVEL_POOR -> R.string.level_poor
    Phrase.LEVEL_VERY_POOR -> R.string.level_very_poor
    Phrase.LEVEL_EXTREMELY_POOR -> R.string.level_extremely_poor
    Phrase.VALUE_OFF -> R.string.value_off
    Phrase.VALUE_HEATING -> R.string.value_heating
    Phrase.CAPTION_SENSOR_OFF -> R.string.caption_sensor_off
    Phrase.CAPTION_WARMING_UP -> R.string.caption_warming_up
    Phrase.CAPTION_NO_READING -> R.string.caption_no_reading
    Phrase.CAPTION_WAITING -> R.string.caption_waiting
    Phrase.SUMMARY_WARMING_TITLE -> R.string.summary_warming_title
    Phrase.SUMMARY_WAITING_TITLE -> R.string.summary_waiting_title
    Phrase.SUMMARY_WARMING_DETAIL -> R.string.summary_warming_detail
    Phrase.SUMMARY_OFF_DETAIL -> R.string.summary_off_detail
    Phrase.SUMMARY_WAITING_DETAIL -> R.string.summary_waiting_detail
    Phrase.SUMMARY_ALL_GOOD -> R.string.summary_all_good
    Phrase.SUMMARY_ONE -> R.string.summary_one
    Phrase.CLIMATE_NOTE_CHARGING -> R.string.climate_note_charging
    Phrase.CLIMATE_NOTE_RECENTLY_CHARGED -> R.string.climate_note_recently_charged
    Phrase.STATUS_CHARGING -> R.string.status_charging
    Phrase.STATUS_RECENTLY_CHARGED -> R.string.status_recently_charged
    Phrase.STATUS_MOTION -> R.string.status_motion
    Phrase.STATUS_PM_ENABLED -> R.string.status_pm_enabled
    Phrase.ERROR_PM_SENSOR -> R.string.error_pm_sensor
    Phrase.ERROR_CLOCK -> R.string.error_clock
    Phrase.ERROR_CO2 -> R.string.error_co2
    Phrase.ERROR_VOC_NOX -> R.string.error_voc_nox
    Phrase.ERROR_PRESSURE -> R.string.error_pressure
    Phrase.ERROR_ACCELEROMETER -> R.string.error_accelerometer
    Phrase.ERROR_CHARGER -> R.string.error_charger
    Phrase.ERROR_FLASH -> R.string.error_flash
    Phrase.ERROR_GPS -> R.string.error_gps
    Phrase.ERROR_EXTERNAL_MODULE -> R.string.error_external_module
    Phrase.PM_TAP_TO_MEASURE -> R.string.pm_tap_to_measure
    Phrase.PM_LAST_READ -> R.string.pm_last_read
    Phrase.PM_LAST_READ_TAP -> R.string.pm_last_read_tap
    Phrase.PM_THIS_HOUR -> R.string.pm_this_hour
    Phrase.PM_THIS_HOUR_AFTER -> R.string.pm_this_hour_after
    Phrase.PM_LIVE -> R.string.pm_live
    Phrase.WIDGET_NONE_LABEL -> R.string.widget_none_label
    Phrase.WIDGET_NONE_DETAIL -> R.string.widget_none_detail
    Phrase.WIDGET_LAST_READ_AFTER -> R.string.widget_last_read_after
    Phrase.WIDGET_LIVE_AFTER -> R.string.widget_live_after
    Phrase.WIDGET_CONNECT -> R.string.widget_connect
    Phrase.WIDGET_UPDATED -> R.string.widget_updated
    Phrase.DATE_DAY_MONTH -> R.string.date_day_month
    Phrase.GROUP_AIR_QUALITY -> R.string.group_air_quality
    Phrase.GROUP_CLIMATE -> R.string.group_climate
    Phrase.GROUP_PARTICLES -> R.string.group_particles
    Phrase.GROUP_DEVICE -> R.string.group_device
    Phrase.METRIC_CO2 -> R.string.metric_co2
    Phrase.METRIC_PM25 -> R.string.metric_pm25
    Phrase.METRIC_PM10 -> R.string.metric_pm10
    Phrase.METRIC_PM1 -> R.string.metric_pm1
    Phrase.METRIC_VOC -> R.string.metric_voc
    Phrase.METRIC_TVOC -> R.string.metric_tvoc
    Phrase.METRIC_NOX -> R.string.metric_nox
    Phrase.METRIC_TEMPERATURE -> R.string.metric_temperature
    Phrase.METRIC_HUMIDITY -> R.string.metric_humidity
    Phrase.METRIC_PRESSURE -> R.string.metric_pressure
    Phrase.METRIC_PM05_COUNT -> R.string.metric_pm05_count
    Phrase.METRIC_PM1_COUNT -> R.string.metric_pm1_count
    Phrase.METRIC_PM25_COUNT -> R.string.metric_pm25_count
    Phrase.METRIC_PM10_COUNT -> R.string.metric_pm10_count
    Phrase.METRIC_PARTICLE_SIZE -> R.string.metric_particle_size
    Phrase.METRIC_BATTERY -> R.string.metric_battery
    Phrase.ABOUT_CO2 -> R.string.about_co2
    Phrase.ABOUT_PM25 -> R.string.about_pm25
    Phrase.ABOUT_PM10 -> R.string.about_pm10
    Phrase.ABOUT_PM1 -> R.string.about_pm1
    Phrase.ABOUT_VOC -> R.string.about_voc
    Phrase.ABOUT_TVOC -> R.string.about_tvoc
    Phrase.ABOUT_NOX -> R.string.about_nox
    Phrase.ABOUT_TEMPERATURE -> R.string.about_temperature
    Phrase.ABOUT_HUMIDITY -> R.string.about_humidity
    Phrase.ABOUT_PRESSURE -> R.string.about_pressure
    Phrase.ABOUT_PM05_COUNT -> R.string.about_pm05_count
    Phrase.ABOUT_PM1_COUNT -> R.string.about_pm1_count
    Phrase.ABOUT_PM25_COUNT -> R.string.about_pm25_count
    Phrase.ABOUT_PM10_COUNT -> R.string.about_pm10_count
    Phrase.ABOUT_PARTICLE_SIZE -> R.string.about_particle_size
    Phrase.ABOUT_BATTERY -> R.string.about_battery
    Phrase.COMFORT_DRY -> R.string.comfort_dry
    Phrase.COMFORT_HUMID -> R.string.comfort_humid
    Phrase.COMFORT_COMFORTABLE -> R.string.comfort_comfortable
    Phrase.COMFORT_COOL -> R.string.comfort_cool
    Phrase.COMFORT_WARM -> R.string.comfort_warm
    Phrase.PRESSURE_LOW -> R.string.pressure_low
    Phrase.PRESSURE_HIGH -> R.string.pressure_high
    Phrase.PRESSURE_NORMAL -> R.string.pressure_normal
    Phrase.DEFAULT_NOTE_EAQI -> R.string.default_note_eaqi
    Phrase.DEFAULT_NOTE_PM1 -> R.string.default_note_pm1
    Phrase.DEFAULT_NOTE_CO2 -> R.string.default_note_co2
    Phrase.DEFAULT_NOTE_VOC -> R.string.default_note_voc
    Phrase.DEFAULT_NOTE_NOX -> R.string.default_note_nox
    Phrase.PM_MODE_ON_DEMAND -> R.string.pm_mode_on_demand
    Phrase.PM_MODE_ALWAYS_ON -> R.string.pm_mode_always_on
    Phrase.PM_MODE_15_MINUTES -> R.string.pm_mode_15_minutes
    Phrase.PM_MODE_10_MINUTES -> R.string.pm_mode_10_minutes
    Phrase.PM_MODE_5_MINUTES -> R.string.pm_mode_5_minutes
    Phrase.GNSS_MODE_ALWAYS_OFF -> R.string.gnss_mode_always_off
    Phrase.GNSS_MODE_TIMER -> R.string.gnss_mode_timer
    Phrase.GNSS_MODE_ALWAYS_ON -> R.string.gnss_mode_always_on
    Phrase.INTERVAL_MODE_AVERAGE -> R.string.interval_mode_average
    Phrase.INTERVAL_MODE_MEDIAN -> R.string.interval_mode_median
    Phrase.INTERVAL_MODE_LOWEST -> R.string.interval_mode_lowest
    Phrase.INTERVAL_MODE_HIGHEST -> R.string.interval_mode_highest
    Phrase.BUTTON_MODE_OFF -> R.string.button_mode_off
    Phrase.BUTTON_MODE_SCORE -> R.string.button_mode_score
    Phrase.BUTTON_MODE_PARTICLES -> R.string.button_mode_particles
    Phrase.HISTORY_MODE_STANDARD -> R.string.history_mode_standard
    Phrase.HISTORY_MODE_PARTICLES -> R.string.history_mode_particles
    Phrase.HISTORY_MODE_GPS -> R.string.history_mode_gps
    Phrase.HISTORY_MODE_BOTH -> R.string.history_mode_both
    Phrase.PASSIVE_CONTINUOUSLY -> R.string.passive_continuously
    Phrase.PASSIVE_EVERY_MINUTE -> R.string.passive_every_minute
    Phrase.VENTILATION_VERY_LOW -> R.string.ventilation_very_low
    Phrase.VENTILATION_LOW -> R.string.ventilation_low
    Phrase.VENTILATION_ADEQUATE -> R.string.ventilation_adequate
    Phrase.VENTILATION_GOOD -> R.string.ventilation_good
    Phrase.VENTILATION_HIGH -> R.string.ventilation_high
    Phrase.INSTALL_FILE_OR_COMPUTER -> R.string.install_file_or_computer
    Phrase.INSTALL_COMPUTER_ADB -> R.string.install_computer_adb
    Phrase.INSTALL_FILE -> R.string.install_file
    Phrase.MQTT_NOT_A_BROKER -> R.string.mqtt_not_a_broker
    Phrase.MQTT_VERSION_REFUSED -> R.string.mqtt_version_refused
    Phrase.MQTT_CLIENT_NAME_REFUSED -> R.string.mqtt_client_name_refused
    Phrase.MQTT_UNAVAILABLE -> R.string.mqtt_unavailable
    Phrase.MQTT_WRONG_LOGIN -> R.string.mqtt_wrong_login
    Phrase.MQTT_NOT_AUTHORISED -> R.string.mqtt_not_authorised
    Phrase.MQTT_REFUSED_CODE -> R.string.mqtt_refused_code
    Phrase.ALERT_TITLE_GOOD -> R.string.alert_title_good
    Phrase.ALERT_TITLE_FAIR -> R.string.alert_title_fair
    Phrase.ALERT_TITLE_MODERATE -> R.string.alert_title_moderate
    Phrase.ALERT_TITLE_POOR -> R.string.alert_title_poor
    Phrase.ALERT_TITLE_VERY_POOR -> R.string.alert_title_very_poor
    Phrase.ALERT_TITLE_EXTREMELY_POOR -> R.string.alert_title_extremely_poor
    Phrase.ALERT_TITLE_UNKNOWN -> R.string.alert_title_unknown
}

@PluralsRes
fun CountPhrase.res(): Int = when (this) {
    CountPhrase.PASSIVE_EVERY_MINUTES -> R.plurals.passive_every_minutes
}
