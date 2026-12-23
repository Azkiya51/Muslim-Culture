
# MC-13 - Mode Udzur dan Freeze Streak

## Informasi

- GitHub Issue: #15
- Sprint: 3
- Branch: feat/mc-13-udzur-mode
- PIC: Azkiya51
- Dependensi: MC-02, MC-08, MC-09, MC-11

## Implementasi

- Status dan riwayat Udzur disimpan melalui DataStore.
- Waktu aktivasi dan deaktivasi disimpan secara persisten.
- Api Oranye tidak bertambah atau reset pada hari ibadah
  yang terkena periode Udzur.
- Api Biru tidak bertambah dari check-in yang dilakukan
  selama periode Udzur.
- Kedua counter dipertahankan ketika Mode Udzur aktif.
- Pengingat wajib absen dapat ditahan tanpa mengubah
  preferensi notifikasi pengguna.
- Komponen toggle menggunakan Jetpack Compose.
- Data Udzur terisolasi berdasarkan profileId.

## Aturan Freeze

Hari ibadah dihitung dari Subuh sampai Subuh berikutnya.

Api Oranye dibekukan apabila periode Udzur memiliki
durasi overlap positif dengan hari ibadah tersebut.

Api Biru bersifat kumulatif. Check-in pada interval
aktivasi Udzur tidak memberikan tambahan poin.

Interval Udzur menggunakan aturan:

    start <= timestamp < end

Jika riwayat Udzur tidak lengkap, perubahan otomatis
pada streak ditahan untuk melindungi data pengguna.

## Integrasi MC-10 - HomeScreen

Gunakan komponen:

    UdzurModeToggle(
        profileId = profileId,
        preferencesRepository = preferencesRepository
    )

Import:

    lat.pam.muslimculture.ui.udzur.UdzurModeToggle

Gunakan profileId dan PreferencesRepository yang sama
dengan komponen aplikasi lainnya.

Hapus toggle dummy ketika komponen ini diintegrasikan.

Gunakan StreakRepository untuk menampilkan counter
Api Oranye dan Api Biru yang tersimpan di database.

## Integrasi Kalkulasi Streak

Gunakan UdzurOrangeStreakUseCase untuk recovery
Api Oranye yang mempertimbangkan riwayat Udzur.

Gunakan UdzurBlueStreakUseCase untuk kalkulasi ulang
Api Biru yang mempertimbangkan riwayat Udzur.

Jangan menjalankan kalkulasi streak lama tanpa
mempertimbangkan aturan freeze.

Recovery Api Oranye membutuhkan jadwal Subuh hari ini
dan Subuh hari berikutnya yang valid.

Perubahan status Udzur dan kalkulasi streak perlu
dikoordinasikan agar tidak berjalan bersamaan dan
menggunakan snapshot status yang berbeda.

## Integrasi MC-11 - Notifikasi

Gunakan MandatoryReminderGate:

    val reminderGate =
        MandatoryReminderGate(preferencesRepository)

Untuk memantau izin pengingat:

    reminderGate.observeReminderAllowed(profileId)

Untuk memeriksa izin sebelum mengirim pengingat:

    reminderGate.canSendMandatoryReminder(profileId)

Ketika Mode Udzur aktif:

- Tahan pengingat wajib absen.
- Jangan mengubah preferensi notifikasi pengguna.
- Batalkan pengingat wajib absen yang sudah dijadwalkan.
- Periksa kembali izin saat pengingat akan dikirim.

Ketika Mode Udzur nonaktif:

- Lanjutkan pengingat sesuai jadwal yang masih berlaku.
- Jangan mengirim ulang pengingat yang sudah terlewat.
- Hormati preferensi notifikasi pengguna.

MandatoryReminderGate tidak digunakan untuk
menonaktifkan notifikasi adzan secara keseluruhan.

## Privasi

Riwayat dan status Udzur merupakan data pribadi.

Jangan membagikan kondisi Udzur kepada anggota Circle
atau menyinkronkannya ke cloud tanpa persetujuan.

Aturan backup Android untuk data sensitif perlu
diperiksa sebelum rilis.

## Testing

Perintah:

    .\gradlew.bat assembleDebug testDebugUnitTest connectedDebugAndroidTest

Hasil pengujian:

- Unit test: 53
- Instrumentation test: 83
- Total: 136
- Failed: 0
- Skipped: 0

Perangkat pengujian: Pixel 10 Pro AVD.

## Integrasi yang Masih Diperlukan

- Menghubungkan UdzurModeToggle ke HomeScreen.
- Menghubungkan kalkulasi streak ke lifecycle aplikasi.
- Mengintegrasikan MandatoryReminderGate dengan
  scheduler dan pengiriman notifikasi Android.
- Mengoordinasikan perubahan Udzur dan kalkulasi streak.
- Memastikan perlindungan privasi dan backup.
- Pengujian end-to-end setelah integrasi antarfitur.

Issue #15 tetap terbuka sampai seluruh acceptance
criteria terpenuhi.
