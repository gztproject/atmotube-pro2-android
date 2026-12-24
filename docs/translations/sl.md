# Slovenian (sl)

Notes for the Slovenian translation. The general rules are in [TRANSLATING.md](../TRANSLATING.md).

## Address and style

* The reader is addressed formally (vikanje): "Dotaknite se", "Izberite", "Preverite".
* Quotation marks are »…«.
* Numbers written inside a sentence use the Slovenian form: "2,5 µm", "1.000 ppm". Numbers the
  app fills in are formatted by the app.
* A space stands before the ellipsis when it ends a status: "Povezovanje …".

## Air-quality levels

The names are those the Slovenian Environment Agency (ARSO) uses for the six classes of the
European Air Quality Index, on its page
[Indeks kakovosti zraka – razlaga pojmov in priporočila](https://www.arso.gov.si/zrak/kakovost%20zraka/podatki/amp/razlaga_pojmov.html).
The page gives the same PM2.5 and PM10 ranges as the app's default bands. The maintainer chose
this wording on 24 December 2026.

| English | Slovenian |
| --- | --- |
| Good | Zelo dobra |
| Fair | Dobra |
| Moderate | Sprejemljiva |
| Poor | Slaba |
| Very poor | Zelo slaba |
| Extremely poor | Izredno slaba |
| Unavailable | Ni na voljo |

They are not word-for-word translations: the best class is "zelo dobra", not "dobra". The names
are feminine because they describe "kakovost zraka". A sentence that names a level is built
around that noun ("Zelo dobra kakovost zraka"), not around "zrak".

## Glossary

| English | Slovenian | Note |
| --- | --- | --- |
| air quality | kakovost zraka | |
| band, level (as a class) | razred | "Bands and alerts" is "Razredi in opozorila" |
| limit of a band | meja | |
| alert | opozorilo | |
| pollutant | onesnaževalo | |
| reading | meritev | not "odčitek" |
| sensor | senzor | not "tipalo" |
| device | naprava | |
| particles | delci | "particle count" is "število delcev" |
| temperature, humidity, pressure | temperatura, vlažnost, tlak | |
| climate (the group of metrics) | mikroklima | |
| battery | baterija | |
| charging | polnjenje | "unplug it" is "izključite jo iz polnilnika" |
| firmware | programska oprema | the full term "vdelana programska oprema" is used in the store listing and once, in the note on the update screen; it is too long for titles and buttons |
| update | posodobitev | |
| calibration, to calibrate | umerjanje, umeriti | not "kalibracija" |
| offset | popravek | |
| steady (reading) | stabilna | |
| history (the device's memory) | zgodovina | a stored entry is "zapis" |
| widget | pripomoček | |
| home screen | začetni zaslon | |
| notification | obvestilo | |
| MQTT broker | posrednik MQTT | |
| connect, connected, disconnect | povezati, povezano, prekiniti povezavo | "not connected" is "ni povezano" |
| in range | v dosegu | |
| settings | nastavitve | |
| export | izvoz | |
| chart | graf | |
| ventilation | prezračevanje | air change rate is "izmenjava zraka" |
| exposure | izpostavljenost | |
| on, off (state) | vklopljeno, izklopljeno | "always on" for a sensor is "vedno vklopljen" |
| tap | dotaknite se | |
| live | v živo | |
| Bluetooth | Bluetooth | declined: "prek Bluetootha" |

## Counts

Slovenian has four plural forms, and a `<plurals>` entry needs all of them:

| Form | Numbers | Example |
| --- | --- | --- |
| `one` | 1, 101, 201 | Vsako 1 minuto |
| `two` | 2, 102, 202 | Vsaki 2 minuti |
| `few` | 3, 4, 103, 104 | Vsake 3 minute |
| `other` | 0, 5 to 100, 105 | Vsakih 5 minut |

A log line with several counts names each count instead: "Zgodovina: zapisov: 12, datotek: 2".

## Symbols

PM2.5 is written with a point, as in English and on the device, although Slovenian texts often
write "PM2,5". The word "index" that stands where a unit would (VOC, NOx) is left as it is.
