# Muslim Culture

Aplikasi mobile pengingat shalat dan pelacak streak ibadah
berbasis Android menggunakan Kotlin dan Jetpack Compose.

## Teknologi

- Kotlin
- Jetpack Compose
- Material 3
- Gradle 9.5.0
- Android Gradle Plugin 9.3.3
- JDK 25
- Minimum SDK 26 (Android 8.0)
- Compile SDK 37
- Target SDK 37

## Setup Project

1. Clone repository Muslim Culture.
2. Buka folder project menggunakan Android Studio.
3. Siapkan JDK 25 dan Android SDK sesuai konfigurasi project.
4. Jalankan Gradle Sync.
5. Buat emulator atau hubungkan perangkat Android.
6. Jalankan aplikasi melalui tombol Run.

## Build dan Testing

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```

Untuk Windows PowerShell, gunakan gradlew.bat.

## Git Workflow

- main: versi stabil.
- develop: integrasi fitur.
- feature/*: pengembangan fitur.
- fix/*: perbaikan bug.
- chore/*: konfigurasi dan pemeliharaan.

Buat branch dari develop untuk setiap pengerjaan issue.
Ajukan Pull Request ke develop setelah build dan testing berhasil.

## Keamanan

Jangan commit credential, token, signing key, .env,
atau konfigurasi lokal yang mengandung data rahasia.

## Project Management

- Backlog: https://github.com/users/Azkiya51/projects/3
- Issues: https://github.com/Azkiya51/Muslim-Culture/issues
- Kontrak data: docs/DATA_CONTRACT.md

## Tim Pengembang

Muslim Culture dikembangkan oleh tim yang terdiri dari
empat anggota dalam proyek Pemrograman Aplikasi Mobile.
