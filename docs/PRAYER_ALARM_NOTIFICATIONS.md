# Alarm shalat offline — integrasi Android

## Cara mengaktifkan

1. Simpan lokasi melalui fitur lokasi foreground/manual. Jadwal dihitung oleh
   `PrayerTimeCalculator` menggunakan tanggal dan zona waktu **lokasi tersimpan**.
2. Buka ikon lonceng di beranda. Aktifkan notifikasi waktu shalat, pilih Adzan,
   Takbir singkat atau Getar saja; izinkan notifikasi di Android.
3. Android 12+: buka izin alarm tepat waktu jika diperlukan. Jika tidak diberikan,
   aplikasi menawarkan jadwal perkiraan dan menampilkan peringatan.
4. Status penjadwalan menunjukkan jumlah alarm yang didaftarkan oleh aplikasi;
   bukan bukti Android sudah mengirim notifikasi. Gunakan tombol perbarui jika perlu.

Tidak diperlukan koneksi internet, background location, foreground service,
full-screen intent, atau perubahan dependency. Pengaturan suara dan sakelar
notifikasi memakai `PreferencesRepository` yang sudah ada.

## Mekanisme penjadwalan

- Satu alarm satu kali untuk kejadian terdekat masing-masing Subuh, Dzuhur,
  Ashar, Maghrib, Isya (hari ini/esok), bukan interval tetap 24 jam.
- `AlarmManager.RTC_WAKEUP`, `setExactAndAllowWhileIdle` jika diizinkan;
  `setAndAllowWhileIdle` sebagai fallback. Alarm pemeliharaan inexact pada
  tengah malam lokal bukan notifikasi tambahan.
- Saat sebuah alarm selesai diproses, hitung kembali jadwal. Saat lokasi
  tersimpan, preferensi, profil, atau izin berubah, batalkan acara lama yang
  sudah tidak diperlukan. Observasi lokasi dilakukan ketika Activity STARTED;
  penerima membaca ulang lokasi terakhir saat alarm berbunyi.
- Receiver non-exported menerima PendingIntent eksplisit, boot selesai,
  pembaruan APK, perubahan jam/zona sistem, dan pemberian izin exact alarm.
  Perubahan zona sistem memicu hitung ulang, tetapi zona daerah pilihan pengguna
  tetap menjadi sumber kebenaran. Saat resume, cek ulang izin dan jadwal.
- Identitas PendingIntent menyertakan profil/tanggal/jenis waktu/jenis pengingat/
  lokasi/metode/timestamp melalui hash. Ledger lokal didasarkan pada
  profil/tanggal/jenis waktu/jenis pengingat, tanpa lokasi atau timestamp:
  perubahan lokasi/jam tidak memutar ulang alarm yang sama. Ledger dipertahankan
  setidaknya untuk 60 hari ke belakang dari tanggal event terakhir.
- Rencana alarm tersimpan sebelum pendaftaran ke sistem. Receiver memeriksa
  rencana terbaru, konfigurasi lokasi, izin dan kanal, serta menandai delivery
  sebelum memanggil NotificationManager. Identitas notifikasi juga stabil.
  Jika proses mati antara penyimpanan ledger dan posting, notifikasi mungkin
  hilang, tetapi tidak diputar dua kali secara otomatis.
- Alarm yang sudah didaftarkan tetapi terlambat boleh tetap menunggu maksimal
  60 menit (dapat menyebabkan status sementara lebih dari lima jika sudah ada
  penerusnya). Alarm yang terlalu lama, atau sudah lewat saat boot/penyesuaian
  jam, tidak diputar ulang. Tidak ada alarm catch-up langsung.
- Jika lokasi tidak ada atau perhitungan tidak valid, tidak memasang jadwal dummy.
  Rencana alarm lokal, termasuk hash lokasi, tidak ikut backup/transfer perangkat.
  Perhitungan sebelumnya tetap memakai konfigurasi kandidat Kemenag dari
  PRAYER_TIMES_OFFLINE.md; akurasi referensi Kemenag harus divalidasi terpisah.

## Kanal dan izin Android

| API | Izin dan perilaku |
| --- | --- |
| 26–30 | NotificationChannel; exact alarm tidak memerlukan special access ini. |
| 31–32 | Periksa `canScheduleExactAlarms()`; gunakan layar special app access bila diperlukan. |
| 33+ | Selain itu, `POST_NOTIFICATIONS` adalah izin runtime eksplisit. |
| 34+ hingga target proyek | Pada instalasi baru yang memenuhi kondisi OS, `SCHEDULE_EXACT_ALARM` tidak diberikan secara default. Selalu periksa kemampuan aktual, jangan berasumsi. |

Manifest: POST_NOTIFICATIONS, SCHEDULE_EXACT_ALARM, RECEIVE_BOOT_COMPLETED,
VIBRATE, ditambah izin lokasi foreground yang sudah ada. Tidak meminta
USE_EXACT_ALARM (izin dengan penggunaan ketat); tidak meminta pengabaian
penghematan baterai. Bila izin notifikasi/kanal ditolak, jadwal shalat tetap
tersedia tanpa notifikasi. Pencabutan exact access dapat mematikan proses dan
membatalkan exact alarm; jadwal fallback dipasang kembali saat aplikasi dibuka
atau event pemeliharaan yang masih tersedia, bukan dijamin seketika.

Empat kanal terpisah: `prayer_adhan_v1`, `prayer_takbir_v1`,
`prayer_vibration_v1`, `prayer_mandatory_v1`. Preferensi kanal Android yang
sudah dipilih pengguna tidak ditimpa. Audio tersimpan pada raw resource dengan
URI nama resource stabil. Getar memakai pola pendek dan sound null.
Sistem Android mengendalikan pemutaran suara notifikasi: volume, mode senyap,
Jangan Ganggu, kanal, kebijakan audio, dan durasi pemutaran dapat membatasi
atau memotong rekaman adzan. Fitur ini bukan pemutar audio penuh atau jam
alarm layar penuh. Tidak menjanjikan seluruh adzan diputar sampai selesai.
Jika audio kanal tidak tepat setelah upgrade APK, cek pilihan suara kanal
melalui setelan Android dan laporkan hasil pengujian perangkat.

Doze, kuota alarm, penghemat baterai/OEM, izin, perubahan jam, dan proses
broadcast dapat memengaruhi keterlambatan. Inexact alarm bisa lebih lambat;
tidak ada jaminan tepat pada detik masuk waktu. Setelah reboot, data
credential-encrypted tersedia setelah pengguna membuka kunci perangkat.
Force stop, aplikasi belum pernah dibuka, atau perangkat mati tidak dapat
menjamin alarm berjalan. Setelah force stop, buka aplikasi untuk reschedule.
Tidak mengklaim kompatibilitas nyata API terbaru sampai diuji.

## Integrasi MC-13 (Udzur) dan check-in

- Gunakan `MandatoryReminderGate.canSendMandatoryReminder(profileId)` saat
  merencanakan dan mengirim pengingat. Udzur aktif menahan pengingat wajib
  absen, **bukan** pemberitahuan masuk waktu shalat.
- Pengingat wajib absen default nonaktif. Kebijakan kandidat: 15 menit
  setelah awal waktu, dengan pilihan 5/15/30 menit; hanya jika masih dalam
  jendela waktu aktif dan Room belum memiliki check-in profil/tanggal/shalat.
  Delay adalah keputusan rancangan awal yang perlu disepakati tim.
- Layar beranda memakai `UdzurModeToggle` MC-13 dan preferensi persisten yang
  sama dengan coordinator. Tidak membuat model Udzur duplikat.
- Setelah merge Firebase dari develop, MainActivity mengamati profileId yang
  telah diselesaikan oleh UserViewModel (Firebase UID saat login atau UUID
  lokal persisten saat logout), lalu memanggil setActiveProfile saat berubah.
  Saat identitas belum siap, alarm ditahan dan jadwal sebelumnya dibatalkan;
  setelah identitas siap, jadwal dibangun kembali. Layar beranda menunggu
  profil yang cocok. Preferensi lama pada ID
  sementara local-device belum dimigrasikan; konfigurasi ulang jika perlu.
  Perubahan profil dan penjadwalan ulang saat login/logout masih perlu diuji.
- Check-in/Safar/streak mock pada UI lama belum diganti oleh tugas ini.
  Agar pengingat otomatis benar-benar membaca absen, integrasikan UI check-in
  dengan Room (dan ID profil yang sama). Pengingat tidak menulis check-in atau
  menandai pengguna absen sendiri. Sebelum integrasi ini selesai, sebaiknya
  tetap nonaktif. Kebijakan jendela dan jama mengikuti kontrak tim.

## Audio dan lisensi

Kedua rekaman berikut dinyatakan CC0 1.0 pada halaman berkas Wikimedia
Commons dan dibundel ke APK (bukan streaming). CC0 tidak mewajibkan
atribusi; kredit dicantumkan untuk pelacakan asal.

| Resource | Sumber / pembuat | Lisensi / perubahan |
| --- | --- | --- |
| `res/raw/prayer_adhan.ogg` | [Muslim calling to prayer.ogg](https://commons.wikimedia.org/wiki/File:Muslim_calling_to_prayer.ogg) — Aishatu98 | CC0 1.0; Ogg asli (~102 detik) |
| `res/raw/prayer_takbir.ogg` | [Allahuakbar.opus](https://commons.wikimedia.org/wiki/File:Allahuakbar.opus) — Bod lnga klang | CC0 1.0; ditranskode ke Ogg Vorbis (~2,56 detik) |

Lisensi: https://creativecommons.org/publicdomain/zero/1.0/
SHA-256 resource:
- 3b350bc210d657727578ed977e32323c06b63c2088c3ebcea9fc9afb7d487702  prayer_adhan.ogg
- bbe9c24db8d37cbedd82c5e7ba9de87949090fda7d3f4126d77fe0fd02b40dcc  prayer_takbir.ogg

Format/durasi diperiksa dari metadata; rekaman belum diuji dengar pada perangkat.
Tim perlu meninjau pelafalan, panjang rekaman, dan perilaku suara notifikasi.

## Checklist pengujian sebelum rilis — belum dijalankan

Lakukan pada emulator API 26, 31/32, 33/34, dan perangkat/target terbaru
yang tersedia, termasuk satu HP fisik. Uji alarm sebenarnya dengan waktu dan
lokasi yang valid atau pengaturan waktu emulator untuk mendekati jadwal;
jangan mengubah jam otomatis pada HP pengguna tanpa persetujuan.

| Skenario | Hasil yang diharapkan | Status |
| --- | --- | --- |
| Aktifkan notifikasi, lokasi valid, offline | Lima alarm masa depan terdaftar (dan maintenance), tanpa internet | Belum diuji |
| Waktu shalat masuk, aplikasi background/layar mati | Notifikasi sesuai waktu, satu per kejadian; rekam selisih detik | Belum diuji |
| Pilih Adzan/Takbir/Getar masing-masing | Kanal sesuai pilihan; suara asli atau pola getar | Belum diuji |
| Ubah lokasi, izin, atau waktu beberapa kali | Identitas lama dibatalkan; tidak ada duplikasi | Belum diuji |
| Pergantian hari/Isya ke Subuh esok | Jadwal tanggal lokal berganti; tidak ada dummy | Belum diuji |
| Reboot dan unlock | Alarm masa depan didaftarkan ulang | Belum diuji |
| Deny izin notifikasi / nonaktifkan kanal | Peringatan tanpa crash, jadwal tetap ada | Belum diuji |
| Deny/revoke exact access, kembali ke aplikasi | Peringatan alarm perkiraan + fallback; tidak crash | Belum diuji |
| Doze, DND, mode senyap, hemat baterai | Catat keterlambatan dan pembatasan suara aktual | Belum diuji |
| Aktif/nonaktif Mode Udzur | Pengingat wajib absen ditahan saat Udzur; adzan independen | Belum diuji |
| Check-in Room sebelum waktu reminder | Pengingat wajib absen tidak dipost untuk profil/tanggal/jenis sama | Belum diuji |
| Tanpa lokasi/koordinat tak valid | Peringatan dan tidak menjadwalkan alarm dummy | Belum diuji |

Catat tanggal, lokasi uji, zona, mode, versi API, izin, waktu target epoch,
waktu notifikasi aktual, deviasi, dan hasil (lulus/gagal), beserta log.
`adb shell dumpsys alarm` dan `adb logcat -s PrayerAlarm` membantu inspeksi.
Tim harus menyepakati toleransi exact alarm dan merekam keterlambatan fallback
secara terpisah. Tidak ada hasil performa/ketepatan yang diklaim sekarang.

## Referensi Android

- Alarm: https://developer.android.com/develop/background-work/services/alarms/schedule
- Android 14 exact alarm: https://developer.android.com/about/versions/14/changes/schedule-exact-alarms
- Kanal: https://developer.android.com/develop/ui/views/notifications/channels
- Izin notifikasi: https://developer.android.com/develop/ui/views/notifications/notification-permission
- Broadcast yang dikecualikan: https://developer.android.com/develop/background-work/background-tasks/broadcasts/broadcast-exceptions

## Review PR #37 — regression and device evidence

Dependency: PR #36 (offline prayer time calculation) must be integrated into
develop, including the reviewed fixes in PR #29. Verify the maintainer's merge
and re-sync the alarm branch; do not merge an overlapping PR blindly.

The alarm profile is selected from UserViewModel.uiState.profileId after
isIdentityReady. During unresolved identity, MainActivity pauses scheduling.
WorshipCoordinator and check-in must use that exact resolved profileId from
the same UserViewModel (local UUID for guest / Firebase UID for login).
MainActivity and the alarm gate are prepared; the existing HomeScreen demo
check-in still needs coordination with the HomeScreen integrator (Fahad).
No claim of completed real UI integration is made. Use PrayerScheduleStore
and the same locationKey/date/type for actual check-in.

Added regression tests:
- PrayerAlarmPlannerTest: five next events after Isya, mandatory gate
  selection, logical dedup across reschedule, and disabled channels.
- PrayerAlarmRuntimeStoreTest (instrumentation): persisted event identity,
  ledger and profile pause across store recreation; raw Ogg resources and
  separate channel modes. Recreation is not an Android reboot or audio test.
- MandatoryReminderIntegrationTest (instrumentation): actual in-memory Room,
  isolated DataStore, MandatoryReminderGate, production eligibility
  predicate, WorshipCoordinator Udzur activation/deactivation and check-in.
  It checks two profiles separately and notifications disabled.

Run from the project root on Windows:
```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
.\gradlew.bat testDebugUnitTest --tests "*PrayerAlarmPlannerTest"
```

If a physical device or a booted AVD is available:
```powershell
.\gradlew.bat connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.package=lat.pam.muslimculture.domain.alarm
```

An AVD may be started using the Android SDK emulator CLI. An actual Android
runtime is required for Android permission behavior, AlarmManager, reboot,
NotificationChannel, and audio. No JVM test verifies sound was heard.

Debug build diagnostics (no profile IDs or raw coordinates):
`adb logcat -s PrayerAlarm` records schedule mode/target and notification post
requests/actual timestamps. A post request is not proof OS delivered sound.
`adb shell dumpsys alarm` allows checking registered alarms. Select test
location, enable notifications and grant exact access before checking.
Use separate prayer occurrences for each audio mode; for controlled clock
testing change only the **emulator** date/time and allow for the configured
location zone. Do not set fake production schedules. Re-run after reboot +
unlock; collect device evidence in the table below. Check permission denial
before grant, exact access fallback, repeated refresh and Udzur on/off.
Observe the actual notification and audible audio or vibration, not just logs.
If the device is unavailable, report these rows as NOT RUN.
## Actual Testing Results

### Test Device
- Model: SM-A566B
- Android version: 17
- Android API level: 37
- Device type: Physical device

### Automated Testing
- Android build: SUCCESS
- Regression unit testing: SUCCESS
- Instrumentation testing: 3 passed, 0 failed

### Manual Testing
- [x] Prayer notification delivery
- [x] Adzan sound
- [x] Short takbir sound
- [x] Vibration mode
- [x] Permission denial handling
- [x] Alarm rescheduling after reboot
- [x] Duplicate notification prevention
- [x] Mandatory reminder suppression during Udzur mode
- [x] Mandatory reminder restored after Udzur deactivation

### Remaining Verification
- [ ] Confirm exact alarm permission denial separately
- [ ] HomeScreen integration coordination
- [ ] Confirm PR #36 integration into develop

## Regression Testing After Develop Merge

Device:
- Model: Samsung SM-A566B
- Android: 17
- API Level: 37

Automated testing:
- assembleDebug: PASSED
- testDebugUnitTest: PASSED
- Instrumentation tests: 5/5 PASSED

Exact alarm permission testing:
- Permission denied: PASSED
- Inexact alarm fallback: PASSED
- Permission restored: PASSED
- Exact alarm scheduling restored: PASSED

Alarm timing test:
- Prayer: Ashar
- Scheduled time: 15:20:00
- Actual notification post request: 15:20:01
- Delay: 1.5 seconds
- Proposed tolerance: 60 seconds
- Result: PASSED

Pending coordination:
- Persistent check-in and HomeScreen integration
  with Fahad.

Do not request re-review as complete until actual evidence is recorded and
the maintainer confirms the dependency integration.
