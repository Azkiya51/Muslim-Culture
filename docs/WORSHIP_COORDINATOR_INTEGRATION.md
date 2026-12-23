# Worship Coordinator - Muslim Culture

## Informasi

- PIC: Azkiya51
- Branch: feat/core-worship-coordinator
- Related Issues: #9, #10, #11, #15, #16
- Platform: Android / Kotlin / Jetpack Compose

## Tujuan

Worship Coordinator mengoordinasikan operasi check-in,
streak, Mode Udzur, dan Mode Safar melalui satu jalur
operasi yang konsisten.

Coordinator menggunakan implementasi Room Database,
DataStore, dan use case yang sudah tersedia.

## Fitur

- Check-in shalat biasa.
- Preview dan konfirmasi check-in jama'.
- Kalkulasi ulang Api Biru.
- Recovery Api Oranye.
- Aktivasi dan deaktivasi Mode Udzur.
- Aktivasi dan deaktivasi Mode Safar.
- Pencegahan operasi ibadah yang berjalan bersamaan.
- Penanganan kegagalan refresh streak.

## Package

    lat.pam.muslimculture.domain.worship

File:

- WorshipCoordinator.kt
- WorshipCoordinatorModels.kt
- WorshipCoordinatorTest.kt

## Inisialisasi

```kotlin
val worshipCoordinator = WorshipCoordinator(
    database = database,
    preferencesRepository = preferencesRepository
)
```

Gunakan instance database dan PreferencesRepository
yang sama dengan aplikasi.

Jangan membuat database baru untuk setiap composable.

## Recovery Context

```kotlin
val recoveryContext = WorshipRecoveryContext(
    firstTrackedDate = firstTrackedDate,
    currentZone = currentZone,
    resolveLocationKey = { prayerDate ->
        // Ambil locationKey historis yang valid
        // untuk tanggal ibadah tersebut.
        historicalLocationResolver(prayerDate)
    }
)
```

Contoh di atas membutuhkan tanggal awal tracking,
zona waktu, dan resolver lokasi dari integrator.

Jangan menggunakan tanggal atau lokasi dummy.

Jika lokasi historis belum tersedia, resolver
harus mengembalikan null.

Jadwal Subuh tanggal ibadah dan Subuh berikutnya
harus tersedia dengan konteks lokasi yang sesuai.

Resolver tidak boleh memanggil kembali coordinator
karena mutex sedang dikunci.

## Check-in Shalat Biasa

```kotlin
val action = worshipCoordinator.checkIn(
    profileId = profileId,
    prayerDate = prayerDate,
    prayerType = prayerType,
    locationKey = locationKey,
    isCongregation = isCongregation,
    recoveryContext = recoveryContext
)
```

Gunakan action.result untuk menentukan keberhasilan
atau kegagalan check-in.

Jika check-in berhasil, coordinator otomatis
menjalankan kalkulasi ulang streak.

Jika recoveryContext tidak tersedia, Api Biru tetap
dihitung dan recovery Api Oranye belum dijalankan.

## Preview Jama'

```kotlin
val preview = worshipCoordinator.previewJama(
    profileId = profileId,
    prayerDate = prayerDate,
    pair = selectedPair,
    locationKey = locationKey
)
```

Jenis jama' dideteksi berdasarkan waktu aktual.

- Dzuhur-Ashar.
- Maghrib-Isya.
- Taqdim atau Ta'khir.

Konfirmasi hanya dapat dilanjutkan ketika preview
menghasilkan PREVIEW_READY dan jamaType tersedia.

## Konfirmasi Jama'

```kotlin
val action = worshipCoordinator.checkInJama(
    profileId = profileId,
    prayerDate = prayerDate,
    pair = selectedPair,
    locationKey = locationKey,
    expectedJamaType = confirmedJamaType,
    recoveryContext = recoveryContext
)
```

Jika hasilnya JAMA_TYPE_CHANGED, tampilkan jenis
jama' terbaru dan minta konfirmasi ulang.

Dua shalat disimpan melalui transaksi Room yang
sama sehingga tidak menghasilkan absensi ganda.

Api Biru dihitung menggunakan waktu aktual
masing-masing shalat.

## Mode Udzur

```kotlin
val refreshResult = worshipCoordinator.setUdzurActive(
    profileId = profileId,
    active = true,
    recoveryContext = recoveryContext
)
```

Untuk menonaktifkan Mode Udzur, gunakan active = false.

Coordinator menyimpan status dan timestamp,
kemudian menghitung ulang streak sesuai aturan freeze.

Pengaturan notifikasi pengguna tidak diubah.

Integrasi scheduler pengingat wajib absen tetap
menggunakan MandatoryReminderGate pada MC-11.

## Mode Safar

```kotlin
worshipCoordinator.setSafarActive(
    profileId = profileId,
    active = true
)
```

Mode Safar tidak membekukan streak.

Check-in biasa tetap dapat dilakukan ketika
Mode Safar aktif.

## Recovery Streak

```kotlin
val refreshResult = worshipCoordinator.refreshStreaks(
    profileId = profileId,
    recoveryContext = recoveryContext
)
```

Jalankan recovery ketika:

- Aplikasi dibuka atau kembali ke foreground.
- Jadwal shalat yang diperlukan tersedia.
- Hari ibadah berakhir pada Subuh berikutnya.
- Pembaruan streak sebelumnya gagal.
- Riwayat yang relevan selesai dipulihkan.

Recovery maksimal memproses 31 hari per pemanggilan
secara default.

Jika status recovery menunjukkan BATCH_LIMIT_REACHED,
jadwalkan pemanggilan berikutnya.

Jangan melakukan retry tanpa jeda ketika jadwal
atau konteks lokasi belum tersedia.

## Penanganan Hasil

WorshipActionResult berisi:

- result: hasil utama operasi ibadah.
- streakRefresh: hasil refresh streak jika dijalankan.

WorshipRefreshAttempt memiliki tiga kemungkinan:

- Completed: use case mengembalikan hasil.
- Failed: terjadi exception saat refresh.
- NotRequested: refresh tidak dijalankan.

Completed tidak selalu berarti seluruh recovery selesai.
Periksa status hasil domain seperti UDZUR_ACTIVE,
WAITING_FOR_DAY_END, MISSING_DAY_CONTEXT,
BATCH_LIMIT_REACHED, atau UNKNOWN_UDZUR_HISTORY.

Jika check-in berhasil tetapi refresh gagal,
jangan meminta pengguna mengulangi check-in.

Data check-in yang berhasil telah tersimpan.
Jadwalkan refresh ulang secara terpisah.

## Integrasi HomeScreen dan ViewModel

PIC C perlu melakukan hal berikut:

1. Gunakan profileId yang konsisten.
2. Gunakan jadwal dan locationKey aktual.
3. Hubungkan aksi check-in ke WorshipCoordinator.
4. Hubungkan konfirmasi jama' ke WorshipCoordinator.
5. Hubungkan perubahan Udzur dan Safar ke coordinator.
6. Amati state streak dari StreakRepository.
7. Amati pengaturan dari PreferencesRepository.
8. Hilangkan counter dan jadwal dummy.
9. Tangani loading, error, dan status recovery.

Komponen dialog dan toggle yang sudah tersedia
perlu disesuaikan agar aksi mutasinya melewati
coordinator, bukan langsung memanggil use case
atau PreferencesRepository.

UI tidak boleh menambahkan counter streak manual.

## Koordinasi Operasi

Worship Coordinator menggunakan Mutex bersama untuk
menjalankan operasi secara bergantian dalam satu
proses aplikasi.

Mutex hanya melindungi operasi yang menggunakan
Worship Coordinator.

Worker sinkronisasi, UI, dan komponen lain yang
mengubah data terkait harus menggunakan strategi
koordinasi yang konsisten.

Room dan DataStore bukan satu transaksi atomik.

Recovery diperlukan untuk menangani perubahan yang
sudah tersimpan sebelum refresh selesai.

## Testing

Perintah:

    .\gradlew.bat assembleDebug testDebugUnitTest connectedDebugAndroidTest

| Device | Android | Instrumentation | Result |
|--------|---------|-----------------|--------|
| Medium Phone | 8.0 / API 26 | 140/140 | PASS |
| Pixel 10 Pro | 17.0 | 140/140 | PASS |

- Debug Build: SUCCESS
- Unit Test: PASSED
- Instrumentation Test: PASSED
- New Worship Coordinator Tests: 10
- Failed: 0
- Skipped: 0

## Status

Implementasi dan pengujian lapisan domain selesai.

Pekerjaan yang masih diperlukan:

- Integrasi dengan HomeScreen dan ViewModel.
- Penyediaan jadwal dan lokasi aktual dari MC-04.
- Integrasi lifecycle recovery.
- Integrasi MandatoryReminderGate dengan scheduler.
- Koordinasi dengan worker sinkronisasi.
- Pengujian end-to-end aplikasi.

Related Issues tetap terbuka sampai acceptance
criteria masing-masing terpenuhi.