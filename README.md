# Air Libre

The open (FOSS), unofficial companion app for the Atmotube PRO 2 air-quality monitor, for
Android. It shows every sensor live, keeps a local history with charts for all of them, stays
connected with the screen off, and reconnects by itself when the device comes back in range.
No account and no cloud.

Air Libre is not affiliated with or endorsed by Atmotube. Until 2.0.0-beta.3 it was called
Atmotube Air, with the app id `com.gztproject.atmotube`; it is now `com.gztproject.airlibre`.
Android treats that as a different app: export your readings from the old one (Device → Export
all as CSV), install Air Libre, then uninstall the old one.

It started as a fork of the vendor's BLE sample and a proof of concept. The protocol code has
since been rewritten from Atmotube's public API specification.

**Supported hardware:** the Atmotube PRO 2 only, the one device it has been developed and
tested with. The plan is for Air Libre to become a companion for Atmotube devices in general;
the older models will be looked at once there is hardware to test on.

## Features

* **Now**: air-quality score and a tile for every reading (CO₂, PM1, PM2.5, PM10, VOC index,
  TVOC, NOx index, temperature, humidity, pressure, particle counts and typical size, battery),
  each with its level and a one-hour sparkline.
* **Trends**: a chart for every metric over 1 h, 6 h, 24 h, 7 days or 30 days, with min, average
  and max. Tap or drag a chart to read a value; tap a card for a full-screen view with the
  level bands.
* **Insights**: your particle exposure as a time-weighted average against the WHO guidelines,
  an estimate of the PM2.5 you inhaled, time spent in stale air (CO₂ above 1,000 and 2,000 ppm),
  and each room's air change rate, measured from how fast CO₂ falls once the room empties.
* **Background link**: the connection lives in a `connectedDevice` foreground service, so it
  survives the screen turning off and the app being closed.
* **Low-power reconnect**: after a link loss Android's Bluetooth controller waits for the device
  with autoConnect (hardware filtering, no scanning). A short, address-filtered low-power scan
  runs only every few minutes as a fallback. Optionally restarts after the phone reboots.
* **Listen only**: instead of holding a connection, the phone can read the values the device
  broadcasts (firmware 3.1.0 and up), continuously or once every minute or five. Device
  settings, memory sync and calibration need a connection.
* **Device memory sync**: readings the device recorded while away are downloaded after each
  reconnect and merged into the charts. Files are only acknowledged on the device once they are
  stored on the phone.
* **Alerts** per pollutant from a chosen level, with a 10 % margin so a value hovering around a
  limit alerts once (CO₂ at 1,500 ppm alerts again only after dropping below 1,350).
* **Calibration**: a guided forced recalibration of the CO₂ sensor in fresh air (420 ppm by
  default, enabled only once the reading has been steady for 5 minutes), and temperature and
  humidity offsets stored on the device.
* **Advanced device settings**: reading interval and how it is combined, what the button shows,
  the VOC sensor on or off, how much detail the device's memory keeps, battery health and charge
  cycles, and the particle sensor's fan cleaning.
* **Firmware update** over Bluetooth, from Atmotube's update server or from a file. The device
  tries the new firmware once and keeps it only after it has started with it (MCUboot test, then
  confirm). Asking the server sends the device's MAC address and firmware version to
  `ota2.atmotube.com`; the app says so first and uses the internet for nothing else.
* **Home Assistant**: optionally publishes the readings to your MQTT broker, with discovery
  messages so Home Assistant adds the device and its sensors by itself.
* **Exposure map**: the path the device's GPS recorded, drawn with north up and coloured by the
  PM2.5 measured along it. No street map underneath; the path exports as GPX for a map app.
* Editable level bands, a home-screen widget,
  CSV export, sensor settings (PM interval, GNSS mode) and a shell console.
* Material 3 design with light, dark and wallpaper-color themes.

## Install

The app is in **beta**. Signed APKs are on the
[releases page](https://github.com/gztproject/atmotube-pro2-android/releases).

For automatic updates use [Obtainium](https://github.com/ImranR98/Obtainium):

1. On the phone, open **[this link to add Air Libre](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.gztproject.airlibre%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fgztproject%2Fatmotube-pro2-android%22%2C%22author%22%3A%22gztproject%22%2C%22name%22%3A%22Air%20Libre%22%2C%22additionalSettings%22%3A%22%7B%5C%22includePrereleases%5C%22%3Atrue%7D%22%7D)**.
2. Or add `https://github.com/gztproject/atmotube-pro2-android` by hand and turn on
   **Include prereleases**, since beta versions are published as pre-releases.

A debug build installed over USB is signed with a different key. Export your readings
(Device → Export all as CSV) and uninstall it once before installing a release.

The app is not on F-Droid yet; [docs/RELEASING.md](docs/RELEASING.md) says what is missing.

## Building

* Android Studio (recent), or the command line with JDK 21 and the Android SDK (platform 37,
  build-tools 36).
* `minSdk` 29 (Android 10).

```bash
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleRelease      # unsigned unless a key is configured
```

Run it on a physical phone; emulators have no Bluetooth LE.

On Android 12 and newer the app asks only for *Nearby devices* (no location) and, on Android 13+,
for notifications. Android 10 and 11 need location permission for Bluetooth scanning.

## Translating

The app is in English and Slovenian and follows the phone's language.
[docs/TRANSLATING.md](docs/TRANSLATING.md) says where the text is, how to correct a translation
and how to add a language.

## Layout

| Package | What it holds |
| --- | --- |
| `ble` | `AtmotubeBleManager` (GATT, notifications, McuMgr shell) and `HistorySync` |
| `service` | `DeviceController` (link state machine, recording, alerts, widget), `ConnectionService`, `BootReceiver` |
| `data` | `SampleStore` (SQLite history of every metric) and `AppSettings` |
| `core` | Packet parsing, metrics, bands and levels, device commands |
| `ui` | Compose screens, charts, theme |
| `widget` | Home-screen widget |

API reference: [Atmotube PRO 2 API](https://support.atmotube.com/en/articles/12714501-atmotube-pro-2-api-documentation).

## License

Copyright (C) 2026 gztproject

Air Libre is free software: you can redistribute it and/or modify it under the terms of the GNU
General Public License as published by the Free Software Foundation, either version 3 of the
License, or (at your option) any later version. It comes without any warranty. The full text is
in [LICENSE](LICENSE).

The libraries it uses keep their own licenses: AndroidX, Jetpack Compose and Kotlin (Apache-2.0),
and Nordic Semiconductor's Android BLE Library, Scanner Compat Library and nRF Connect Device
Manager (BSD-3-Clause).

Unofficial app, not affiliated with or endorsed by Atmotube.
