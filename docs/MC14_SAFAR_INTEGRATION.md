
# MC-14 - Mode Safar dan Check-in Jama'

## Informasi

- GitHub Issue: #16
- Sprint: 3
- Story Points: 5
- Branch: feat/mc-14-safar-jama
- PIC: Azkiya51
- Dependensi: MC-07, MC-08, MC-09

## Implementasi

- Status Mode Safar disimpan melalui DataStore.
- Jama' Taqdim dan Ta'khir dideteksi otomatis.
- Validasi menggunakan jadwal dan waktu check-in aktual.
- Kedua shalat disimpan dalam satu transaksi Room.
- Check-in ganda ditolak tanpa menimpa data sebelumnya.
- Metadata jenis jama' disimpan pada setiap check-in.
- Jama' lintas tengah malam menggunakan tanggal ibadah asal.
- Aturan freeze Mode Udzur tetap berlaku.
- Toggle dan dialog menggunakan Jetpack Compose.

## Aturan Validasi Waktu

| Pasangan | Jenis | Jendela waktu aplikasi |
|---|---|---|
| Dzuhur-Ashar | Taqdim | Dzuhur sampai sebelum Ashar |
| Dzuhur-Ashar | Ta'khir | Ashar sampai sebelum Maghrib |
| Maghrib-Isya | Taqdim | Maghrib sampai sebelum Isya |
| Maghrib-Isya | Ta'khir | Isya sampai sebelum Subuh esok |

Jenis jama' ditentukan secara otomatis berdasarkan
waktu aktual saat check-in.

Pengguna harus mengonfirmasi bahwa kedua shalat
telah dilaksanakan.

Subuh tidak dapat dijama' dengan shalat lainnya.

Validasi aplikasi tidak dimaksudkan untuk menetapkan
sah atau tidaknya ibadah seseorang.

## Integrasi Mode Safar

Import:

    lat.pam.muslimculture.ui.safar.SafarModeToggle

Penggunaan:

    SafarModeToggle(
        profileId = profileId,
        preferencesRepository = preferencesRepository
    )

Gunakan PreferencesRepository dan profileId yang sama
dengan seluruh komponen aplikasi.

Status Mode Safar dapat diamati melalui:

    preferencesRepository.observePreferences(profileId)

Check-in shalat biasa tetap tersedia selama Mode Safar
aktif.

## Integrasi Dialog Jama'

Import:

    lat.pam.muslimculture.ui.safar.JamaCheckInDialog
    lat.pam.muslimculture.domain.safar.JamaPair
    lat.pam.muslimculture.domain.safar.JamaCheckInUseCase

Buat use case menggunakan database dan repository
yang sama dengan aplikasi:

    val jamaUseCase = JamaCheckInUseCase(
        database = database,
        preferencesRepository = preferencesRepository
    )

Contoh penggunaan dialog:

    JamaCheckInDialog(
        profileId = profileId,
        prayerDate = prayerDate,
        pair = selectedPair,
        locationKey = locationKey,
        jamaCheckInUseCase = jamaUseCase,
        onDismissRequest = {
            showJamaDialog = false
        },
        onSuccess = { result ->
            showJamaDialog = false
            // Jadwalkan refresh streak sesuai lifecycle.
        }
    )

Contoh di atas menggunakan state dan dependency
yang perlu disediakan oleh HomeScreen.

## Pemilihan Pasangan Jama'

Gunakan:

    JamaPair.DZUHUR_ASHAR

atau:

    JamaPair.MAGHRIB_ISYA

Tampilkan opsi jama' hanya untuk pasangan yang
didukung ketika Mode Safar aktif.

Jenis TAQDIM atau TAKHIR tidak perlu dipilih secara
manual oleh pengguna.

## Preview dan Konfirmasi

JamaCheckInUseCase.preview() melakukan validasi
tanpa menyimpan check-in.

JamaCheckInUseCase.execute() memvalidasi kembali
waktu aktual sebelum menyimpan kedua shalat.

Jika jenis jama' berubah setelah dialog dibuka,
pengguna harus melakukan konfirmasi ulang.

Jika satu shalat dalam pasangan sudah tercatat,
transaksi jama' ditolak. Catatan sebelumnya tidak
dihapus atau ditimpa.

## Tanggal dan Jadwal

Jadwal harus sesuai dengan profileId, locationKey,
tanggal ibadah dan zona waktu yang digunakan.

Pasangan Maghrib-Isya membutuhkan jadwal Subuh
pada hari berikutnya.

Jika check-in Isya dilakukan setelah tengah malam
dan sebelum Subuh, gunakan tanggal ibadah asal.

HomeScreen perlu menentukan tanggal ibadah yang
benar sebelum membuka dialog.

Apabila jadwal tidak lengkap atau zona tidak
konsisten, check-in jama' ditolak.

## Integrasi Streak

### Api Oranye

Kedua shalat dalam pasangan jama' dihitung sebagai
shalat selesai.

Api Oranye bertambah satu setelah seluruh lima
shalat pada hari ibadah tercatat dan hari tersebut
difinalisasi.

Gunakan UdzurOrangeStreakUseCase untuk recovery.

### Api Biru

Api Biru dihitung berdasarkan timestamp aktual
masing-masing shalat.

Jama' tidak otomatis memberikan dua poin Api Biru.

Gunakan UdzurBlueStreakUseCase setelah check-in
berhasil dan ketika aplikasi melakukan recovery.

Jangan menambahkan counter secara manual di UI.

### Mode Udzur

Mode Safar tidak menonaktifkan kebijakan freeze
Mode Udzur.

Check-in selama Udzur tetap mengikuti kebijakan
freeze yang telah ditetapkan pada MC-13.

Mode Safar sendiri tidak membekukan streak.

## Database

Menggunakan schema Room yang sudah tersedia.

Metadata jamaType:

- TAQDIM
- TAKHIR
- null untuk check-in shalat biasa

Penyimpanan menggunakan recordCheckInsAtomically()
dari PrayerRepository.

Tidak diperlukan migrasi schema database untuk MC-14.

## Testing

Perintah:

    .\gradlew.bat assembleDebug testDebugUnitTest connectedDebugAndroidTest

Hasil:

- Unit test: 71
- Instrumentation test: 130
- Total: 201
- Failed: 0
- Skipped: 0

Pengujian baru MC-14:

- JamaCheckInValidatorTest: 18
- JamaCheckInUseCaseTest: 31
- SafarModeToggleTest: 6
- JamaCheckInDialogTest: 10
- Total pengujian baru: 65

Perangkat: Pixel 10 Pro AVD.

## Integrasi yang Masih Diperlukan

- Mengganti toggle dummy pada HomeScreen.
- Menghubungkan dialog jama' ke jadwal shalat aktual.
- Menampilkan hasil check-in dan metadata jama'.
- Menentukan tanggal ibadah saat melewati tengah malam.
- Menghubungkan kalkulasi streak ke lifecycle aplikasi.
- Mengoordinasikan perubahan mode dengan transaksi
  check-in dan kalkulasi streak.
- Melakukan pengujian end-to-end setelah integrasi.

DataStore dan Room tidak berada dalam satu transaksi
bersama. Integrator perlu mencegah perubahan mode dan
check-in berjalan bersamaan menggunakan koordinasi
yang konsisten.

Issue #16 tetap terbuka sampai seluruh acceptance
criteria terpenuhi.
