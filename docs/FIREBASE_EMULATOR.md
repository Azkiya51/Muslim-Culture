# Firebase Emulator Setup

Dokumentasi ini menjelaskan cara menjalankan Firebase Authentication Emulator dan Cloud Firestore Emulator untuk pengembangan dan pengujian aplikasi Muslim Culture.

## 1. Prasyarat

Pastikan perangkat pengembangan memiliki:

- Node.js
- npm
- Firebase CLI
- Android SDK
- Perangkat Android fisik atau Android Emulator

Periksa instalasi:

    node --version
    npm --version
    firebase --version

## 2. Menjalankan Firebase Emulator

Jalankan dari direktori root repository:

    cd D:\Muslim-Culture
    firebase emulators:start --only auth,firestore

Port yang digunakan:

| Emulator                | Port |
| ----------------------- | ---: |
| Firebase Authentication | 9099 |
| Cloud Firestore         | 8080 |

Biarkan Firebase Emulator tetap berjalan selama pengujian aplikasi.

## 3. Menghubungkan Perangkat Android

Aplikasi debug menggunakan alamat `127.0.0.1` untuk mengakses Firebase Emulator.

Agar alamat tersebut dapat diakses dari perangkat Android fisik melalui USB, jalankan ADB reverse:

    & "D:\AndroidSDK\platform-tools\adb.exe" reverse tcp:9099 tcp:9099
    & "D:\AndroidSDK\platform-tools\adb.exe" reverse tcp:8080 tcp:8080

Perintah tersebut meneruskan koneksi port pada perangkat Android ke port yang sama pada komputer pengembangan.

Periksa konfigurasi yang aktif:

    & "D:\AndroidSDK\platform-tools\adb.exe" reverse --list

Pastikan kedua port berikut tercantum:

- `tcp:9099`
- `tcp:8080`

Konfigurasi alamat emulator pada `MuslimCultureApplication.kt`:

- Authentication: `127.0.0.1:9099`
- Firestore: `127.0.0.1:8080`

Instrumentation test `FirestoreSyncRepositoryTest` juga menggunakan alamat `127.0.0.1`.

Jika perangkat Android terputus atau ADB reverse tidak lagi aktif, jalankan kembali kedua perintah ADB reverse sebelum pengujian.

## 4. Instrumentation Test Sinkronisasi

Pastikan Firebase Emulator berjalan, perangkat Android terhubung, dan ADB reverse sudah aktif.

Untuk menjalankan pengujian repository sinkronisasi:

    cd D:\Muslim-Culture

    .\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=lat.pam.muslimculture.data.repository.FirestoreSyncRepositoryTest"

Untuk menjalankan seluruh instrumentation test:

    .\gradlew.bat connectedDebugAndroidTest

## 5. Firestore Security Rules Test

Jalankan dari root repository:

    cd D:\Muslim-Culture
    npm run test:rules

Perintah tersebut menjalankan Firestore Emulator secara otomatis melalui `firebase emulators:exec` untuk menguji Firestore Security Rules.

## 6. Unit Test dan Build

Jalankan:

    cd D:\Muslim-Culture

    .\gradlew.bat testDebugUnitTest assembleDebug assembleRelease

Perintah tersebut menjalankan unit test serta build debug dan release.

## 7. Catatan Keamanan

- Gunakan Firebase Emulator untuk pengujian lokal.
- Konfigurasi emulator hanya digunakan pada build debug.
- Jangan menggunakan kredensial akun pribadi untuk pengujian.
- Jangan menggunakan konfigurasi debug sebagai pengganti konfigurasi release.
- Pengujian emulator lokal tidak menggantikan pengujian pada Firebase project release.
