# MC-05 Quality Assurance Report

## 1. Project Information

- Project: Muslim Culture
- Backlog: MC-05
- Related Issue: #7
- Branch: feat/mc-05-navigation-theme
- PIC: Fahad Alfarizi
- Test Date: 2026-12-27
- Status: Ready for review, subject to documented limitations

## 2. Implementation Summary

- Senja Theme with Material 3.
- Light and dark system theme support.
- Bottom navigation with four main destinations.
- Guest access without mandatory authentication.
- Offline prayer schedule integration.
- Persistent manual and GPS location.
- Optional Firebase authentication.
- Local and authenticated profile separation.
- Prayer alarm support for guest and authenticated profiles.
- Persistent Udzur preference integration.
- Separation of alarm readiness from application identity readiness.

## 3. Testing Environment

### Android Emulator

- Device: Pixel 7 AVD
- Android: 14
- API Level: 34
- Execution: Headless emulator
- Gradle: 9.5.0
- Authentication: Firebase Emulator
- Database: Local Room and Firestore Emulator

### Physical Android Device

- Device: Samsung Galaxy A55
- Android: 17, as reported by the tester
- Authentication: Firebase Emulator, as reported
- Testing Method: Manual functional testing
- Tester: Fahad Alfarizi

## 4. Automated Testing Results

| Test | Passed | Failed | Skipped |
|---|---:|---:|---:|
| Previous unit test run | 86 | 0 | 0 |
| Full instrumentation regression | 161 | 0 | 0 |
| NavigationTest subset | 3 | 0 | 0 |

NavigationTest is included in the 161 instrumentation tests.

Instrumentation regression:
- Total classes: 23
- Total packages: 14
- Test duration: 11m 0.94s
- Gradle duration: 14m 33s
- Gradle exit code: 0
- Result: BUILD SUCCESSFUL

### NavigationTest

| Test | Result | Duration |
|---|---|---:|
| alarmReturnsToSettingsAndHome | PASS | 37.540s |
| tabsDisplayDistinctRoutes | PASS | 21.389s |
| circleAuthReturnsToCircle | PASS | 18.167s |

## 5. Physical Device Functional Testing

The following results are based on manual testing
reported by the tester.

### A. Installation and Guest Mode

- [x] APK installation.
- [x] Application launch without crash.
- [x] Guest access to Home.
- [x] No mandatory registration.

Result: 4/4 PASS.

### B. Material 3 Navigation

- [x] Home navigation.
- [x] Qibla navigation.
- [x] Circle navigation.
- [x] Statistics navigation.
- [x] Settings navigation.
- [x] Android back navigation.
- [x] Alarm settings back navigation.

Result: 7/7 PASS.

### C. Location and Prayer Schedule

- [x] Location settings.
- [x] GPS location.
- [x] Manual location.
- [x] Five daily prayer schedules.
- [x] Today and tomorrow selection.
- [x] Next prayer countdown.
- [x] Location persistence.

Result: 7/7 PASS.

### D. Guest Alarm and Udzur

- [x] Guest alarm settings.
- [x] Notification permission.
- [x] Alarm preference persistence.
- [x] Guest alarm scheduling.
- [x] Enable Udzur.
- [x] Udzur persistence after reopening.
- [x] Disable Udzur.

Result: 7/7 PASS.

### E. User Interface

- [x] Light mode.
- [x] Dark mode.
- [x] No clipped text or controls on tested device.
- [x] Senja image rendering.
- [x] Responsive scrolling and navigation.

Result: 5/5 PASS.

### F. Authentication and Profile Isolation

- [x] Login screen.
- [x] Registration screen.
- [x] Test account A registration.
- [x] Account A login.
- [x] Authenticated alarm settings.
- [x] Logout to guest mode.
- [x] Account B login.
- [x] Udzur and alarm profile isolation.
- [x] Account A preference restoration.

Result: 9/9 PASS.

### G. Offline-first and Stability

- [x] Guest access without internet.
- [x] Offline prayer schedule.
- [x] Offline local preferences.
- [x] Offline application reopening.
- [x] No crash observed during physical testing.
- [x] Responsive startup by visual observation.

Result: 6/6 PASS by manual observation.

The formal SKPL cold-start target of 2 seconds
has not been verified through objective measurement.

## 6. Functional Test Summary

| Category | Passed | Total |
|---|---:|---:|
| Installation and guest mode | 4 | 4 |
| Navigation | 7 | 7 |
| Location and prayer schedule | 7 | 7 |
| Guest alarm and Udzur | 7 | 7 |
| User interface | 5 | 5 |
| Authentication | 9 | 9 |
| Offline-first and stability | 6 | 6 |
| Total | 45 | 45 |

Reported functional test result: 100% PASS.

## 7. Reviewer Feedback Resolution

| Reviewer Request | Resolution |
|---|---|
| Preserve guest mode | Implemented and manually tested |
| Preserve local and authenticated alarms | Implemented and manually tested |
| Restore persistent UdzurModeToggle | Implemented and tested |
| Run NavigationTest | 3/3 PASS |
| Run instrumentation tests | 161/161 PASS |
| Verify navigation and back navigation | PASS |
| Verify login, logout and account switching | Reported PASS |
| Verify light and dark mode | PASS |
| Verify offline access | Reported PASS |
| Document Senja image provenance | See ASSET_LICENSES.md |

## 8. Known Limitations

- Android emulator experienced system-level ANR dialogs.
- No Muslim Culture ANR or crash was found in the
  diagnostic logs inspected during that session.
- Emulator cold-start measurement was 13054 ms.
- Physical startup was assessed by visual observation.
- Formal performance benchmarking remains pending.
- Compatibility across all supported Android versions
  has not been established by this test run.
- Physical Android version and manual results are
  recorded as reported by the tester.
- Senja asset usage terms require final confirmation.

## 9. Scope Boundaries

The following features remain assigned to their
respective backlogs:

- Issue #12: Home integration and persistent check-in.
- Issue #18: Worship calendar.
- Issue #22: Statistics.
- Issue #24: Performance optimization.
- Issue #25: Release QA.
- Issue #41: Store listing and release preparation.

Navigation tests do not establish completeness of
features assigned to other backlogs.

## 10. Test Evidence

Local QA evidence directory:

D:/PAM/MC05-QA-Reports/

Available evidence includes:

- NavigationTest Gradle log.
- NavigationTest XML and HTML reports.
- Full regression Gradle log.
- Full regression XML, HTML and CSV reports.
- Light and dark mode screenshots.
- Emulator diagnostic logs.

Selected sanitized evidence may be attached to the
pull request.

## 11. Conclusion

MC-05 implementation has passed the recorded
instrumentation regression and reported manual
functional testing.

The revision is submitted for reviewer verification.
Final approval and merge remain subject to the
repository review process.