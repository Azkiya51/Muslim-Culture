# Firebase Emulator Setup

Dokumentasi ini menjelaskan cara menjalankan Firebase Authentication Emulator dan Cloud Firestore Emulator untuk pengembangan dan pengujian aplikasi Muslim Culture.

## 1. Prasyarat

Pastikan perangkat pengembangan memiliki:

- Node.js
- npm
- Firebase CLI
- Android SDK
- Android Emulator atau perangkat Android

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

Biarkan emulator tetap berjalan selama pengujian aplikasi.

## 3. Menghubungkan Android Emulator

Buka PowerShell kedua dan periksa perangkat:

    & "D:\AndroidSDK\platform-tools\adb.exe" devices

Gunakan serial perangkat yang muncul. Contoh:

    $ADB = "D:\AndroidSDK\platform-tools\adb.exe"
    $DEVICE = "emulator-5554"

    & $ADB -s $DEVICE reverse tcp:9099 tcp:9099
    & $ADB -s $DEVICE reverse tcp:8080 tcp:8080

Sesuaikan `$DEVICE` dengan serial perangkat yang digunakan.

Pemetaan port perlu dilakukan kembali apabila Android Emulator dimulai ulang.

## 4. Instrumentation Test Sinkronisasi

Pastikan Firebase Emulator berjalan dan Android Emulator sudah terhubung.

Jalankan:

    cd D:\Muslim-Culture

    .\gradlew.bat :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=lat.pam.muslimculture.data.repository.FirestoreSyncRepositoryTest"

Pengujian ini memeriksa autentikasi, sinkronisasi data, pergantian akun, dan perlindungan data cloud.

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
- Konfigurasi cleartext untuk emulator hanya digunakan pada source debug.
- Jangan menggunakan kredensial akun pribadi untuk pengujian.
- Jangan menggunakan konfigurasi debug sebagai pengganti konfigurasi release.
- Pengujian emulator lokal tidak menggantikan pengujian pada Firebase project release.
