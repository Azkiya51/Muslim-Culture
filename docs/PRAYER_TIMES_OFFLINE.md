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
- `PrayerScheduleStore(repository).save(profileId, timeline)`: bridge to the existing Room schema. Use the real profile ID; persist today and tomorrow, and seed yesterday only if it does not already exist. The current MC-02 primary key permits one location per profile/date/prayer; changes to the same date replace its timetable. Existing historical dates are preserved. Use `timeline.locationKey` for queries. The key includes method/config and location. Do not transmit it to Circle; a hash is not anonymization.
- Alarm: use next.schedule.timeMillis together with next.date/type, reconcile/reschedule on date, location or method change.
- Widget: display next.schedule.formattedTime and remainingMillis; recalculate offline when needed.
- Check-in: use active.date, active.schedule.type and locationKey. The operational active window ends Subuh at Terbit, and treats Isya as active until the next Subuh. Confirm the Isya boundary and check-in policy with PIC A; the existing CheckInUseCase uses next prayer start as end for Subuh and does not yet use sunrise. MainActivity passes the resolved real profile ID from UserViewModel to HomeScreen. HomeScreen saves the timeline to Room via the existing PrayerRepository when the profile, calculation date, or location changes and offers retry if saving fails. The check-in/streak controls remain temporary in-memory UI until the team connects the existing worship use cases. This revision does not implement alarm or widget.

## Official Kemenag reference — first comparison

Source: official Directorate schedule for DKI Jakarta and surrounding area, Ramadan 1447 H / 2026:
https://dki.kemenag.go.id/storage/files/Jadwal%20Imsakiyah%202026%20%281%29.pdf

Kemenag established 1 Ramadan 1447 H = 19 February 2026:
https://bimasislam.kemenag.go.id/artikel/pemerintah-tetapkan-1-ramadan-1447-h-jatuh-pada-kamis-19-februari-2026

Sample coordinate: Jakarta historical markaz -06°10' and 106°49' E
(-6.1666667, 106.8166667), Asia/Jakarta. This is a documented reference
point described in the Almanak Hisab Rukyat discussion in
[Describing prayer time calculations in Indonesia (p. 88)](https://repository.iainlhokseumawe.ac.id/id/eprint/43/1/Buku%20Dinamika%20Jadwal%20Waktu%20Salat%20Di%20Indonesia.pdf#page=107).
The modern official DKI PDF does not identify its calculation coordinates
or elevation; the markaz is an explicit approximation, not a claim of
exactly matching the official calculation point.

| Date (WIB) | Subuh | Dzuhur | Ashar | Maghrib | Isya |
| --- | --- | --- | --- | --- | --- |
| 2026-02-19 | 04:41 | 12:10 | 15:20 | 18:18 | 19:28 |
| 2026-02-20 | 04:42 | 12:10 | 15:19 | 18:18 | 19:28 |
| 2026-02-21 | 04:42 | 12:10 | 15:19 | 18:17 | 19:27 |

Review target: absolute deviation <= 3 minutes for every prayer.
The 3-minute threshold is the proposed project acceptance criterion, not
a Kemenag regulation or a claim that the configuration is certified. The
team must confirm the threshold and coordinates, and expand coverage to
WITA/WIT before release. Times are from actual official reference data;
no calculated output is fabricated.

Run `KemenagReferenceComparisonTest` using the actual Adhan dependency:
```powershell
.\gradlew.bat testDebugUnitTest --tests "*KemenagReferenceComparisonTest"
```

The test prints each reference time, calculated time, delta in seconds,
pass/fail, and largest absolute deviation, and fails if any of the 15
rows exceeds the proposed threshold. Results are in
`app/build/test-results/testDebugUnitTest/` and
`app/build/reports/tests/testDebugUnitTest/index.html`.

## Validation Results

- Android build: SUCCESS
- Unit tests: 82 passed, 0 failed
- Reference: Official Kemenag RI, DKI Jakarta
- Sample dates: 19–21 February 2026
- Total comparisons: 15
- Proposed tolerance: 3 minutes
- Maximum absolute deviation: 2 minutes
- Mean absolute deviation: 48 seconds
- Comparisons within tolerance: 15/15 (100%)
- Validation status: PASS
- Instrumentation and physical device testing: Pending
Do not report PASS merely because the reference data is available.

## Regression checks and reviewer verification
- Five timestamps strictly increasing; local dates and zones correct.
- Today/tomorrow UI; after Isya next is tomorrow's Subuh; after midnight last active Isya belongs to yesterday; after Terbit before Dzuhur no active prayer.
- Recalculate when location, local date or configuration changes; offline persistence still works.
- Invalid angle/offset/sample rejects clearly; unsupported calculations do not return dummy schedules.
- Full check-in and Room integration with real profile, plus comparison with approved official samples.
- Run unit tests: `.\gradlew.bat assembleDebug testDebugUnitTest`.
- Run instrumentation tests with a connected emulator/device:
  `.\gradlew.bat connectedDebugAndroidTest`. Added tests:
  `UserLocationTest`, `PrayerTimeCalculatorTest`, `KemenagReferenceComparisonTest`,
  `LocationPreferencesPersistenceTest`, and `PrayerScheduleStoreTest`.
- Device permission denial, GPS disabled, no initial location, GPS obtain,
  location changed, offline restart: manual testing still required.
- No build, unit test, or connected device test was executed in the patch
  environment; record actual PASS/FAIL output before marking review complete.
- Verify `git diff origin/develop...HEAD -- .idea` is empty after the merge.
  Restore tracked IDE settings from develop; do not commit incidental IDE edits.

## Follow-up verification: PrayerScheduleStore and WorshipCoordinator

PR #29 and PR #36 are integrated into develop. The calculator and Room
schedule bridge remain unchanged in this follow-up. Added
`PrayerScheduleWorshipIntegrationTest` exercises the actual coordinator with
calculated schedules, an isolated in-memory Room database, temporary DataStore
and a fixed clock (no network or physical-location dependency):

- Successful check-in uses the persisted date, timestamp and zone for the
  real profile and calculated location key; another profile and mismatched
  location key are rejected; repeated check-in is rejected.
- After relocation, a stale key for the current date is rejected and the new
  key succeeds; the previously stored historical timetable is retained.
- Isya after midnight, for an unchanged location, uses the previous local
  date and the stored next-day Subuh boundary.

Run from the repository root on Windows:

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=lat.pam.muslimculture.domain.prayer.PrayerScheduleWorshipIntegrationTest,lat.pam.muslimculture.domain.prayer.PrayerScheduleStoreTest,lat.pam.muslimculture.data.local.LocationPreferencesPersistenceTest"
```

Expected count: five instrumentation tests (three new integration scenarios,
one existing store test and one existing location persistence test). Actual
follow-up results are pending execution on the developer's device; do not
mark the new scenarios PASS before running them.

The prior Jakarta official comparison (15/15 within the proposed three-minute
threshold; maximum deviation two minutes) is already documented above.
The threshold, reference point and any expanded WITA/WIT samples still
require team agreement. The developer also reported the existing location and
schedule instrumentation tests passing during the alarm merge regression;
rerun them on this follow-up branch for its own evidence.

## Follow-up Regression Testing Results

### Test Environment
- Device: Samsung SM-A566B
- Android: 17
- API Level: 37

### Automated Testing
- assembleDebug: PASSED
- testDebugUnitTest: PASSED
- Instrumentation tests: 5/5 PASSED

### Integration Testing
- Check-in using calculated prayer schedule: PASSED
- Profile and location key validation: PASSED
- Duplicate check-in prevention: PASSED
- Location change and historical schedule protection: PASSED
- Cross-midnight Isya check-in: PASSED
- Local location persistence: PASSED

### Kemenag Reference Validation
- Reference: Official Kemenag RI, DKI Jakarta
- Sample dates: 19–21 February 2026
- Total comparisons: 15
- Proposed tolerance: 3 minutes
- Maximum absolute deviation: 2 minutes
- Mean absolute deviation: 48 seconds
- Comparisons within tolerance: 15/15 (100%)
- Result: PASSED against proposed tolerance

### Pending Coordination
- Team approval of Kemenag validation tolerance.
- Subuh cutoff consistency with CheckInUseCase.
- Persistent HomeScreen integration with the responsible PIC.

### Outstanding coordination before release

- PIC A: agree on the Subuh cutoff. The calculated timeline ends Subuh at
  sunrise, but the current persisted check-in use case validates until the
  next prayer start (Dzuhur). The five-row schedule does not persist the
  sunrise boundary. Do not claim this mismatch resolved by the integration
  tests. Coordinate the check-in contract, persistence/migration if needed,
  and boundary tests before changing the behavior.
- PIC C / HomeScreen: connect persisted check-in and streak UI through
  WorshipCoordinator, using the resolved profile ID and the active
  occurrence's date, type and location key. Wait for the responsible PIC's
  integration agreement before changing their screen.
- Travel across midnight with different location keys requires an agreed
  lookup/recovery policy; the unchanged-location Isya scenario does not
  establish correctness for that special case.
