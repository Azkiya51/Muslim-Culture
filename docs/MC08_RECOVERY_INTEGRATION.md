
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

## 13. Batasan implementasi saat ini

- Tracking awal dimulai berdasarkan riwayat check-in
  pertama yang tersimpan.
- Recovery menggunakan maksimal 31 hari per eksekusi.
- Riwayat jadwal yang hilang tidak dibuat secara asumsi.
- Perpindahan lokasi dengan konteks historis yang tidak
  dapat divalidasi menyebabkan finalisasi ditunda.
- Tidak ada perubahan skema Room pada implementasi ini.
- Integrasi HomeScreen dan lifecycle masih menjadi
  tanggung jawab integrasi UI.
- Integrasi cloud tetap mengikuti kontrak sinkronisasi
  yang sudah ditetapkan.

## 14. Testing Results

### Android 17 — Pixel 10 Pro

- WorshipRecoveryContextProviderTest: 7/7 PASS
- WorshipRecoveryIntegrationTest: 7/7 PASS
- Full instrumentation tests: 186/186 PASS
- Build Android: SUCCESS
- Unit tests: SUCCESS

### Android 8.0 — API 26

- Build dan pengujian: SUCCESS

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
