# Firebase Emulator Setup

Dokumentasi ini menjelaskan cara menjalankan Firebase Authentication Emulator dan Cloud Firestore Emulator untuk pengembangan dan pengujian aplikasi Muslim Culture.

## 1. Prasyarat

Pastikan perangkat pengembangan memiliki:

- Node.js
- npm
- Firebase CLI
- Android SDK
- Android Emulator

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

Aplikasi debug menggunakan alamat host khusus Android Emulator:

    10.0.2.2

Alamat tersebut merupakan alias untuk mengakses localhost komputer pengembangan.

Konfigurasi aplikasi pada `MuslimCultureApplication.kt`:

- Authentication: `10.0.2.2:9099`
- Firestore: `10.0.2.2:8080`

Jangan mengganti alamat tersebut menjadi `127.0.0.1`, karena alamat itu menunjuk ke Android Emulator sendiri, bukan komputer pengembangan.

## 4. Instrumentation Test Sinkronisasi

Pastikan Firebase Emulator berjalan dan Android Emulator sudah aktif.

Untuk menjalankan pengujian sinkronisasi:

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
