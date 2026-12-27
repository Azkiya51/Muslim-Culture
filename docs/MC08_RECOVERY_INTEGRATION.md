
# MC-08 — Automatic Streak Recovery Integration

## 1. Overview

- Project: Muslim Culture
- Related issue: #10 (MC-08)
- Related integration: #12 (MC-10)
- Developer: Azkiya51
- UI Integration: Fahad

Automatic Streak Recovery digunakan untuk memulihkan
dan menghitung Api Oranye berdasarkan riwayat ibadah
dan jadwal shalat aktual yang tersimpan di Room Database.

Fitur ini terintegrasi dengan Api Biru, Mode Udzur,
Mode Safar, dan check-in shalat.

## 2. Komponen

| Komponen | Tanggung jawab |
|---|---|
| PrayerScheduleDao | Mengambil jadwal historis |
| WorshipRecoveryContextProvider | Menentukan konteks recovery |
| WorshipCoordinator | Mengkoordinasikan operasi ibadah |
| OrangeStreakRecoveryUseCase | Memproses hari ibadah |
| StreakRepository | Menyimpan dan menyediakan state streak |
| PrayerScheduleStore | Menyimpan jadwal shalat aktual |

## 3. Perubahan API WorshipCoordinator

Parameter `currentZone` ditambahkan sebagai parameter opsional pada:

- checkIn()
- checkInJama()
- setUdzurActive()
- refreshStreaks()

Pemanggilan lama tetap kompatibel.

Untuk mengaktifkan automatic recovery, UI harus
meneruskan zona waktu aktual dari jadwal atau lokasi
pengguna.

```kotlin
import java.time.ZoneId

val currentZone = ZoneId.of(timeline.today.zoneId)
```

Jangan menggunakan zona waktu hardcoded seperti
Asia/Jakarta untuk seluruh pengguna.

Apabila recoveryContext diberikan secara eksplisit,
konteks tersebut tetap diprioritaskan.

## 4. Inisialisasi

Gunakan database dan PreferencesRepository yang
sudah digunakan oleh aplikasi.

```kotlin
val worshipCoordinator = WorshipCoordinator(
    database = database,
    preferencesRepository = preferencesRepository
)
```

Tidak perlu membuat database atau DataStore baru.

## 5. Simpan jadwal sebelum refresh streak

Pastikan jadwal aktual sudah tersimpan menggunakan
PrayerScheduleStore.

```kotlin
val scheduleStore = PrayerScheduleStore(
    PrayerRepository(database)
)

scheduleStore.save(
    profileId = profileId,
    timeline = timeline
)
```

Kemudian jalankan refresh:

```kotlin
val refresh = worshipCoordinator.refreshStreaks(
    profileId = profileId,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Automatic recovery menggunakan jadwal historis dari
database, bukan jadwal dummy atau lokasi hardcoded.

## 6. Integrasi check-in shalat biasa

```kotlin
val result = worshipCoordinator.checkIn(
    profileId = profileId,
    prayerDate = active.date,
    prayerType = active.schedule.type,
    locationKey = active.locationKey,
    isCongregation = isCongregation,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Gunakan PrayerOccurrence yang aktif untuk menentukan:

- prayerDate
- prayerType
- locationKey

Tanggal ibadah tidak selalu sama dengan tanggal
kalender saat ini.

Contohnya, check-in Isya setelah tengah malam dan
sebelum Subuh masih menggunakan tanggal ibadah
sebelumnya.

Setelah check-in berhasil, coordinator akan
menjalankan refresh streak secara otomatis.

Check-in yang ditolak atau duplikat tidak boleh
menambah streak.

## 7. Integrasi check-in jama'

```kotlin
val result = worshipCoordinator.checkInJama(
    profileId = profileId,
    prayerDate = prayerDate,
    pair = selectedPair,
    locationKey = locationKey,
    expectedJamaType = confirmedJamaType,
    isFirstPrayerCongregation = firstCongregation,
    isSecondPrayerCongregation = secondCongregation,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Jenis jama' harus berasal dari preview dan konfirmasi
pengguna melalui WorshipCoordinator.

Automatic recovery dijalankan setelah check-in jama'
berhasil.

## 8. Integrasi Mode Udzur

Aktivasi Mode Udzur:

```kotlin
val result = worshipCoordinator.setUdzurActive(
    profileId = profileId,
    active = true,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Nonaktivasi Mode Udzur:

```kotlin
val result = worshipCoordinator.setUdzurActive(
    profileId = profileId,
    active = false,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Selama Mode Udzur aktif, Api Oranye dipertahankan.

Recovery mempertimbangkan riwayat periode Udzur
yang tersimpan.

## 9. Integrasi Lifecycle

Jalankan refreshStreaks ketika:

1. HomeScreen pertama kali dibuka.
2. Aplikasi kembali ke foreground.
3. Jadwal aktual berhasil diperbarui.
4. Waktu Subuh berikutnya tercapai ketika aplikasi
   masih berada di foreground.
5. Pengguna aktif atau profileId berubah.

Contoh pemanggilan:

```kotlin
worshipCoordinator.refreshStreaks(
    profileId = profileId,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Pastikan jadwal sudah tersedia di Room sebelum
menjalankan refresh.

Panggil fungsi suspend dari coroutine yang terkelola,
misalnya melalui ViewModel.

Jangan menjalankan refresh pada setiap recomposition
atau setiap perubahan countdown detik.

Automatic recovery tidak menjalankan background
scheduler secara mandiri. Lifecycle atau scheduler
aplikasi harus memicu refresh.

## 10. Menampilkan state streak di HomeScreen

Gunakan StreakRepository sebagai sumber data.

```kotlin
val streakFlow = streakRepository.observeState(
    profileId
)
```

UI dapat mengobservasi Flow menggunakan mekanisme
state collection yang lifecycle-aware.

Field utama:

| Field | Keterangan |
|---|---|
| dailyOrangeStreak | Jumlah hari ibadah berturut-turut |
| onTimeBlueStreak | Jumlah kumulatif shalat tepat waktu |
| lastFinalizedPrayerDate | Tanggal terakhir yang difinalisasi |

Jangan menghitung ulang counter secara manual
pada HomeScreen.

Jangan menimpa state yang sudah tersimpan menggunakan
nilai dummy.

Pastikan profileId yang digunakan konsisten dengan
profil aktif pada autentikasi dan penyimpanan lokal.

## 11. Aturan Api Oranye

- Lima shalat lengkap dalam satu hari ibadah.
- Finalisasi dilakukan setelah Subuh berikutnya.
- Hari yang sama tidak dihitung dua kali.
- Hari tidak lengkap dapat mereset streak.
- Mode Udzur dapat membekukan streak.
- Jadwal historis yang tidak valid menyebabkan
  recovery ditunda.
- Recovery tetap tersedia setelah database dibuka kembali.

## 12. Penanganan hasil recovery

| Status | Penanganan |
|---|---|
| UP_TO_DATE | Tidak ada hari tambahan yang perlu diproses |
| WAITING_FOR_DAY_END | Tunggu Subuh berikutnya |
| MISSING_DAY_CONTEXT | Pertahankan streak dan tunggu data historis |
| MISSING_OR_INVALID_SCHEDULE | Jangan reset streak; periksa jadwal |
| PREVIOUS_DAY_PENDING | Selesaikan tanggal sebelumnya |
| BATCH_LIMIT_REACHED | Lanjutkan recovery pada kesempatan berikutnya |
| UDZUR_ACTIVE | Pertahankan streak |
| UNKNOWN_UDZUR_HISTORY | Tunda recovery |

WorshipRefreshAttempt.Completed tidak selalu berarti
seluruh recovery telah selesai.

UI tetap perlu memperhatikan status dari hasil recovery.

WorshipRefreshAttempt.NotRequested berarti tidak ada
konteks recovery yang dapat digunakan.

WorshipRefreshAttempt.Failed membutuhkan penanganan
error atau percobaan ulang yang terkontrol.

Kegagalan refresh tidak berarti check-in yang sudah
berhasil disimpan harus diulang.

## 13. Cross-Location dan Missing Historical Schedule Recovery

### Cross-Location Recovery

Recovery mendukung perubahan koordinat GPS, lokasi,
dan zona waktu antarhari.

Batas hari ibadah menggunakan:

- Timestamp Subuh pada tanggal ibadah.
- Timestamp Subuh berikutnya dari jadwal aktual.
- Validasi urutan waktu absolut.
- Validasi ulang konteks sebelum finalisasi.

Location key pada kedua tanggal tidak harus sama.

Mode Udzur menggunakan batas hari aktual untuk
menentukan periode freeze.

Apabila check-in yang sudah tersimpan bertentangan
dengan batas historis terbaru, recovery ditunda.

### Missing Historical Schedule Recovery

Fallback tersedia untuk profil lokal (local-)
yang memiliki riwayat finalisasi sebelumnya.

Hari dapat difinalisasi sebagai MISSED apabila:

- Jadwal salah satu atau kedua tanggal benar-benar hilang.
- Tidak ada check-in pada tanggal tersebut.
- Hari dipastikan telah berakhir menggunakan batas
  waktu konservatif.
- Tidak ada kemungkinan overlap periode Udzur.
- Tanggal diproses secara berurutan.

Fallback hanya mereset Api Oranye dan memperbarui
tanggal finalisasi.

Fallback tidak membuat jadwal atau koordinat historis
palsu dan tidak mereset Api Biru.

### Kontrak Integrasi UI

Pemanggilan WorshipCoordinator tetap sama:

```kotlin
val refresh = worshipCoordinator.refreshStreaks(
    profileId = profileId,
    currentZone = ZoneId.of(timeline.today.zoneId)
)
```

Tidak diperlukan perubahan signature tambahan pada UI.

Tetap gunakan StreakRepository sebagai sumber data
counter dan tangani status recovery yang tertunda.

### Batasan

- Recovery maksimal 31 hari per eksekusi secara default.
- Jadwal parsial atau tidak konsisten tetap ditunda.
- Hari dengan check-in tetapi jadwal hilang tetap ditunda.
- Riwayat Udzur yang tidak diketahui tetap ditunda.
- Akun Firebase tidak menggunakan fallback profil lokal.
- Penanganan gap akun cloud membutuhkan validasi
  kelengkapan riwayat sinkronisasi.
- Recovery lintas lokasi tidak mengubah aturan validasi
  check-in shalat yang sudah tersedia.
- Tidak ada perubahan skema Room atau konfigurasi Firebase.
- Integrasi HomeScreen dan lifecycle masih diperlukan.

## 14. Testing Results

### Android 17 - Pixel 10 Pro

- Android build: PASS
- Unit tests: PASS
- WorshipRecoveryContextProviderTest: 7/7 PASS
- WorshipRecoveryIntegrationTest: 7/7 PASS
- OrangeStreakDayWindowResolverTest: 6/6 PASS
- CrossLocationWorshipRecoveryTest: 6/6 PASS
- MissingHistoricalScheduleRecoveryTest: 7/7 PASS
- Full instrumentation tests: 205/205 PASS

### Android 8.0 - Medium Phone (API 26)

- Android build: PASS
- Unit tests: PASS
- Full instrumentation tests: 205/205 PASS

### Regression Coverage

- Validasi check-in dan batas akhir Subuh.
- Api Oranye dan pergantian hari.
- Api Biru kumulatif.
- Pencegahan streak duplikat.
- Mode Udzur dan freeze streak.
- Mode Safar dan check-in jama'.
- Recovery lintas lokasi dan zona waktu.
- Recovery beberapa hari untuk profil lokal.
- Perlindungan terhadap jadwal historis yang ambigu.

## 15. Checklist Integrasi UI

- [ ] Gunakan WorshipCoordinator pada check-in biasa.
- [ ] Gunakan WorshipCoordinator pada check-in jama'.
- [ ] Gunakan WorshipCoordinator untuk Mode Udzur.
- [ ] Teruskan currentZone berdasarkan jadwal aktual.
- [ ] Simpan jadwal sebelum refresh streak.
- [ ] Integrasikan refresh dengan lifecycle aplikasi.
- [ ] Integrasikan refresh ketika mencapai Subuh berikutnya.
- [ ] Observasi streak dari StreakRepository.
- [ ] Hapus counter streak dummy pada HomeScreen.
- [ ] Tangani status recovery dan kegagalan refresh.
- [ ] Uji check-in secara offline.
- [ ] Uji pergantian hari ibadah.
- [ ] Uji membuka kembali aplikasi.
- [ ] Uji Mode Udzur dan Mode Safar.
- [ ] Pastikan tidak ada penambahan streak duplikat.

## Conclusion

Automatic Streak Recovery telah diimplementasikan
dan lulus pengujian core serta integrasi.

UI dapat menggunakan WorshipCoordinator sebagai
pusat operasi ibadah dan StreakRepository sebagai
sumber state streak.
