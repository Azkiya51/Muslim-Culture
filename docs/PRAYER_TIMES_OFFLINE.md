# Offline prayer times — implementation & handoff

## Dependencies
Keep the existing com.batoulapps.adhan:adhan:1.2.1. No new dependency, network or location permission is necessary.

## Calculation configuration (candidate, NOT certified Kemenag)
- Subuh: solar depression angle 20 degrees.
- Isya: solar depression angle 18 degrees.
- Ashar: Shafi.
- High-latitude rule: middle of the night, configurable.
- Offsets (minutes): Subuh +2, Terbit -2, Dzuhur +2, Ashar +2, Maghrib +2, Isya +2.
- The offset/sunrise rounding, coordinates, reference point/elevation and method have to be agreed with the team. Adhan's astronomical model and minute rounding can differ from SIHAT; there is no altitude adjustment in this version.
- Offset limits [-30, 30] and angle limits [1, 30] are app guard rails, not an official government rule.
- Indonesia is the target region. If the calculation produces no time or a timestamp outside the requested local date, the UI shows unavailable instead of fake times. Extreme latitudes and out-of-region timezone/coordinate combinations are not guaranteed.

References:
- Official schedules: https://bimasislam.kemenag.go.id/jadwal-sholat
- Subuh criterion: https://kemenag.go.id/nasional/kriteria-waktu-subuh-20-derajat-benar-secara-fikih-dan-sains-qq3pfh
- Hisab and ihtiyath context: https://jurnalbimasislam.kemenag.go.id/jbi/article/download/35/34
- Adhan dependency: https://central.sonatype.com/artifact/com.batoulapps.adhan/adhan/1.2.1

## API
- `PrayerTimeCalculator.calculateDay(location, date, config)`: 5 starts, date, zone, location key, sunrise, epoch milliseconds.
- `PrayerTimeCalculator.calculate(location, date, config)`: backwards-compatible list only.
- `PrayerTimeCalculator.timelineAt(location, nowMillis, config)`: yesterday, today, tomorrow using local date.
- `timeline.statusAt(nowMillis)`: active, next, countdown; regenerate timeline when the local date changes.
- `PrayerScheduleStore(repository).save(profileId, timeline)`: bridge to the existing Room schema. Use the real profile ID; persist all three days before using the existing check-in use case. Use `timeline.locationKey` for queries. The key includes method/config and location. Do not transmit it to Circle; a hash is not anonymization.
- Alarm: use next.schedule.timeMillis together with next.date/type, reconcile/reschedule on date, location or method change.
- Widget: display next.schedule.formattedTime and remainingMillis; recalculate offline when needed.
- Check-in: use active.date, active.schedule.type and locationKey. The operational active window ends Subuh at Terbit, and treats Isya as active until the next Subuh. Confirm the Isya boundary and check-in policy with PIC A; the existing CheckInUseCase uses next prayer start as end for Subuh and does not yet use sunrise. The HomeScreen check-in/streak controls remain temporary in-memory UI until the team connects its real ViewModel, auth profile, and use cases. This patch does not implement alarm, widget, authentication or full check-in integration.

## Before release — pending
Use actual city/subdistrict reference schedules from SIHAT/Bimas Islam. Record date, coordinates or official representative point, zone and source. Agree the allowed deviation and calculation configuration with team before reporting PASS. Wherever possible use several dates and locations across WIB, WITA and WIT.

| Location / official point | Latitude | Longitude | Zone | Local date | Subuh | Dzuhur | Ashar | Maghrib | Isya | Source |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| TEAM TO FILL | | | | | | | | | | |

Agreed tolerance (minutes): **pending**.
Agreed method + offsets: **pending**.
Official comparison: **not run**.

When testing is requested, construct KemenagReferenceSample objects with real data, then call:

```kotlin
val report = PrayerReferenceValidator.compare(
    samples = approvedSamples,
    toleranceMinutes = approvedToleranceMinutes,
    config = approvedConfig
)
val passed = report.allPass
```

Each report row exposes expected and calculated local times, signed delta in seconds/minutes and pass/fail. Never mark official validation complete until agreement and comparison are actually recorded.

## Deferred regression checks
- Five timestamps strictly increasing; local dates and zones correct.
- Today/tomorrow UI; after Isya next is tomorrow's Subuh; after midnight last active Isya belongs to yesterday; after Terbit before Dzuhur no active prayer.
- Recalculate when location, local date or configuration changes; offline persistence still works.
- Invalid angle/offset/sample rejects clearly; unsupported calculations do not return dummy schedules.
- Full check-in and Room integration with real profile, plus comparison with approved official samples.
- Android build and test suite; no tests were executed for this patch by request.
