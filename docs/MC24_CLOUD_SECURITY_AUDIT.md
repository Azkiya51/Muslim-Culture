# MC-24 Cloud Security and Privacy Audit

**Audit date:** 2026-12-28

**Repository baseline:** `develop` at `e49be75` (MC-26 PR #50 merged)

**Scope:** Firestore access rules, Circle data minimization, network transport, app permissions, Android backup, and checked source/release artifact.
**Data handling:** All tests use synthetic accounts and emulator data. No production user data was accessed or copied into this report.

## Findings and controls

### Firestore access and Circle minimization

- `/users/{uid}`, check-ins, streaks, and device documents are readable only by the matching authenticated UID. Client writes are also UID-scoped; profile and Circle writes are field-validated.
- Circle documents are readable by the owner and active members. Member records are readable by the member, owner, or active members only when the document contains the small membership field set (`uid`, name, role, status, and optional timestamps).
- Circle progress is readable by active members only and is limited to `dailyOrangeStreak`, `onTimeBlueStreak`, `hasPrayedCurrentTime`, and `updatedAt`. Reads of legacy documents containing email, coordinates, Udzur, or any other extra field are denied as a whole document.
- Circle membership and progress writes are denied to clients except the scoped progress write. Membership administration remains server-owned.
- `CircleMember` no longer exposes an Udzur status field. Udzur and Safar settings remain local preferences and are absent from Firestore sync payloads.

### Authentication and transport

- Firebase Auth and Firestore production traffic uses the Firebase SDK. The release manifest explicitly disables cleartext traffic; the release APK manifest was inspected with `aapt` and reports `usesCleartextTraffic=false`.
- Cleartext is enabled only by the Debug manifest for local Firebase Emulator testing. The emulator host is configurable through the `functionsEmulatorHost` Gradle property and defaults to the Android Emulator host `10.0.2.2`.
- Firestore Rules derive access from `request.auth.uid`. The `deleteAccount` callable requires Firebase authentication and derives its target UID from the verified callable context. `verifyDeletionRecovery` is intentionally public but requires the random per-request recovery capability; it returns only `completed`, `pending`, or `unknown` and never returns a UID or account data.
- Firebase production deployment state and Google Cloud API-key restrictions cannot be verified from this repository. No production deployment was performed as part of this audit.

### Device permissions and backup

- The app requests foreground fine/coarse location only. The release APK permission list has no `ACCESS_BACKGROUND_LOCATION`.
- `android:allowBackup="false"` is set. Legacy backup rules and Android 12+ cloud-backup/device-transfer rules exclude all app storage domains, including databases and shared preferences.
- Location coordinates are kept in local `LocationPreferences`; the Firestore sync payload is explicitly assembled from check-in and streak fields and contains no coordinates or location names.

### Credential review

- The source and unsigned release APK were scanned for private-key blocks, Firebase service-account JSON, AWS access keys, GitHub tokens, and FCM legacy server keys. No such credential was found.
- `google-services.json` embeds a Firebase Android client API key in the APK as expected by the Firebase client SDK. This is a public project identifier, not an Admin/service-account credential. Restricting its permitted APIs and verifying production project configuration remain Firebase Console checks.

## Verification

| Check | Result |
|---|---:|
| Firebase Auth/Firestore/Functions Emulator deletion E2E | 8/8 passed |
| Firestore Security Rules Emulator | 32/32 passed |
| Cloud Functions unit tests | 14/14 passed |
| Android connected instrumentation on Pixel 9a AVD | 226/226 passed |
| Android Debug build and unit tests | Passed |
| Android Release build | Passed |
| Release APK cleartext and permission inspection | Cleartext disabled; no background-location permission |
| `git diff --check` | Passed |

The emulator suites cover cross-account reads, non-members, inactive/blocked members, signed-out access, sensitive extra Circle fields, deletion/auth behavior, and offline sync work waiting for network recovery.

## Release follow-up

Before production release, verify the deployed Firestore Rules and Cloud Functions against the production Firebase project, confirm the Android client API key restrictions, and review the Play Console Data Safety answers against the final signed AAB. These checks require Firebase/Play Console access and are outside this source-only emulator audit.
