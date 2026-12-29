# MC-10 · Beranda Muslim Culture Alpha

**IMPLEMENTATION COMPLETE — TEAM QA PENDING** · [Issue #12](https://github.com/Azkiya51/Muslim-Culture/issues/12) · 29 Desember 2026

Branch `feat/issue-12-home-integration` ditujukan ke `develop`. Cakupan SKPL-F-01, F-03, F-04, F-05 dan NF-04. Perubahan siap untuk tinjauan dan QA tim. Pertahankan PR sebagai draf dan issue tetap terbuka sampai hasil perangkat dan tinjauan tersedia.

## Integrasi yang dipertahankan

Commit `4a0970e` menyatukan pekerjaan Beranda hingga `4008980` dengan `origin/develop` pada `9ccd113`. Sebanyak 16 commit dari `fe6dba7` masuk melalui tiga PR di bawah. Backup lokal setelah integrasi berada di `backup/mc10-d41-upstream-integrated`.

| PR dan merge di develop | Implementasi tim | Bagian yang bersinggungan dengan Beranda |
|---|---|---|
| [#43](https://github.com/Azkiya51/Muslim-Culture/pull/43) · `e6ed205` | Sinkronisasi Firestore otomatis melalui Application, Room dan WorkManager | Perubahan check-in dan streak yang tertunda, koneksi kembali dan pergantian akun |
| [#50](https://github.com/Azkiya51/Muslim-Culture/pull/50) · `e49be75` | Kebijakan privasi, autentikasi ulang, penghapusan akun dan pemulihan proses yang terputus | Dialog Pengaturan, callback `onDeleteAccount`, isolasi UID serta penundaan sinkronisasi saat penghapusan |
| [#51](https://github.com/Azkiya51/Muslim-Culture/pull/51) · `9ccd113` | Pembatasan akses Firestore, data Circle, jaringan dan backup Android | Akses berbasis pemilik tetap diperiksa di backend. Konfigurasi debug dan rilis berbeda |

## Audit kesiapan Alpha

**Implemented** berarti alur tersedia dalam kode. **Team QA required** berarti perilaku aktualnya perlu dibuktikan pada perangkat atau lingkungan uji terisolasi. Semua temuan backend berasal dari kode dan dokumentasi tim. Tidak ada pemeriksaan layanan produksi.

| Area | Status | Bukti dan batas cakupan |
|---|---|---|
| Beranda dan Pengaturan | Implemented · Team QA required | Dua tab Senja. Ikon roda gigi membuka tab Pengaturan yang sama. Alarm dan autentikasi menjadi layar turunan. Identitas harus siap dan state dipisahkan oleh `key(account?.profileId)`. |
| Lokasi, jadwal dan waktu | Implemented · Team QA required | GPS atau pilihan manual disimpan lewat `LocationPreferences`. `PrayerTimeCalculator` menghitung lima waktu secara lokal berdasarkan tanggal dan zona lokasi. Countdown mengikuti waktu berikutnya di `PrayerTimeline`, termasuk Subuh esok. Jam diperbarui saat kembali aktif. |
| Check-in, progres, Api Oranye dan Api Biru | Implemented · Team QA required | `HomeWorshipState` mengamati check-in dan streak dari Room per profil dan tanggal. Status aktif, tercatat, berikutnya dan waktu habis membedakan jendela normal dari catatan tersimpan. Ketika data belum tersedia atau gagal dibaca, UI tidak menyimpulkan waktu terlewat. Streak mengikuti hasil penyimpanan. |
| Udzur, Safar dan Jama | Implemented · Team QA required | `WorshipCoordinator` menangani check-in, perubahan mode dan pemulihan. Jadwal disimpan sebelum pemulihan Udzur dari Pengaturan. Preview dan konfirmasi Jama memeriksa konteks waktu, lokasi dan pasangan. Preferensi mode tetap lokal. |
| Alarm, adzan dan tema | Implemented · Team QA required | `AlarmPreferencesScreen` menunggu profil alarm yang sesuai. Kanal notifikasi, audio dan izin khusus perlu diuji di perangkat. `SenjaTheme` mengikuti pengaturan sistem. |
| Tamu, akun dan data lokal | Implemented · Team QA required | Room versi 2 dan migrasi 1 ke 2 dipertahankan. `MainActivity` meneruskan callback daftar, masuk, keluar dan hapus akun. `UserViewModel` menyiapkan profil serta status sinkronisasi. Pemeriksaan isolasi tamu dan dua UID masih diperlukan. |
| Auto-sync | Implemented · Team QA required | `MuslimCultureApplication` mengamati data tertunda dengan jeda 750 ms. `SyncScheduler` menjadwalkan pekerjaan unik saat jaringan tersedia dan pekerjaan periodik 15 menit. Waktu aktual mengikuti WorkManager. `FirestoreSyncRepository` merekonsiliasi dokumen tertunda, dengan prioritas cloud jika lebih baru. Pemulihan seluruh riwayat dari cloud belum dibuktikan. |
| Privasi, keamanan dan penghapusan di aplikasi | Implemented · Team QA required | Dialog privasi dan hapus akun tetap tersedia sesuai status akun. Alur tim mencakup autentikasi ulang, callable `deleteAccount`, kunci penghapusan, pemulihan dan pembersihan lokal per UID. Rules, Functions, larangan backup dan pembatasan cleartext rilis dipertahankan. |
| Permintaan hapus akun di luar aplikasi | Incomplete | Jalur kontak privat belum tersedia. Ini menghambat rilis publik. |
| Kiblat, Circle dan Statistik | Placeholder · Deferred from Alpha | Layar, route dan aset lama dipertahankan. Ketiganya disembunyikan. Fungsi backend Circle memiliki aturan akses sendiri. |
| Kalender dan Widget | Incomplete · Deferred from Alpha | Kalender hanya disebut pada layar Statistik. Tidak ada tujuan navigasi mandiri untuk Kalender atau Widget, maupun penyedia widget yang ditemukan pada varian ini. |

## Mengaktifkan kembali fitur

[NavigationFeatures.kt](../app/src/main/java/lat/pam/muslimculture/ui/navigation/NavigationFeatures.kt) menyatukan daftar tab dan validasi state. `NavigationFeatures()` memakai `qibla = false`, `circle = false` dan `statistics = false`. Beranda dan Pengaturan selalu tersedia.

1. Untuk uji terbatas, berikan misalnya `features = NavigationFeatures(circle = true)` saat memanggil `MuslimCultureApp` di pengujian. Untuk versi berikutnya, ubah nilai bawaan fitur terkait setelah layar siap dan sesuaikan ekspektasi tab versi tersebut.
2. Jalankan kembali `NavigationFeaturesTest` dan `NavigationTest` dengan konfigurasi aktif dan nonaktif. Setelah pemulihan, tab tidak dikenal atau tersembunyi beserta layar turunannya harus kembali ke Beranda. Layar turunan yang tidak sah diabaikan pada tab yang sah.
3. Kalender dan Widget memerlukan implementasi titik masuk masing-masing. Mengaktifkan Statistik hanya membuka layar yang sudah ada. Flag UI tidak memberikan otorisasi ke data. Pertahankan pemeriksaan UID, Firestore Rules dan validasi Functions.

## Validasi lokal D4.3

Tanggal 29 Desember 2026, pukul 14.48–14.51 WIB. Gradle Wrapper 9.5.0 dijalankan berurutan dengan `--no-parallel --max-workers=2 --console=plain --info`. Launcher dan daemon memakai Eclipse Adoptium 25.0.3+9-LTS. Path executable daemon PID 4172 diperiksa sesudah setiap tugas. Untuk mengulang, arahkan `JAVA_HOME` dan awal PATH sesi ke JDK lengkap tersebut dan folder `bin`-nya. Tambahkan properti `-Porg.gradle.java.installations.paths=<folder JDK>`, `-Porg.gradle.java.installations.auto-detect=false` dan `-Porg.gradle.java.installations.auto-download=false`. Periksa PID daemon melalui `help --info` karena kriteria proyek menerima Java 25 dari vendor lain.

| Tugas Wrapper, berurutan | Exit | Durasi proses | Bukti |
|---|---:|---:|---|
| `:app:compileDebugKotlin` | 0 | 127,748 dtk | Kompilasi dijalankan |
| `:app:testDebugUnitTest --rerun` | 0 | 36,057 dtk | Gradle Test Executor mulai dan selesai dengan Adoptium |
| `:app:assembleDebug` | 0 | 39,438 dtk | `packageDebug` dijalankan |
| `:app:assembleDebugAndroidTest` | 0 | 28,258 dtk | Kode Android Test dikompilasi dan dikemas |

**99 dari 99 unit test lulus**, 0 failures, 0 errors dan 0 skipped. Sebanyak 13 XML baru di `app/build/test-results/testDebugUnitTest/` memuat 99 elemen testcase. Tugas unit test tidak berstatus `UP-TO-DATE` atau `FROM-CACHE`. Sembilan tes tambahan mencakup lima kasus kebijakan navigasi dan empat kasus status jadwal. Enam skenario Compose di `NavigationTest` hanya dikompilasi.

Kedua artefak lokal diperiksa sebagai arsip dengan manifest dan DEX, serta cocok dengan metadata keluaran. Jalur berikut relatif terhadap root proyek. APK dan laporan hasil build tidak disertakan di Git.

| APK | Ukuran | SHA-256 build lokal |
|---|---:|---|
| `app/build/outputs/apk/debug/app-debug.apk` | 20.536.259 byte | `2ADDBC4ADE5111EDFBE2AE5AA1B8FD9B66BD1D8A52F40F8FC45CC50B4D59DEC0` |
| `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 1.485.323 byte | `5B2F00010FFA0200FD0AFCD9C274877425EBAB32A0986A1D96558AB15FFAF60E` |

### Riwayat terpisah dari hasil D4.3

- D4.0B.1 sebelum perubahan Alpha menghasilkan 90/90 unit test lulus dan empat tugas Gradle berhasil.
- Angka 148/148 instrumentation berasal dari checkpoint lama MC-10. [Audit MC-24 milik tim](MC24_CLOUD_SECURITY_AUDIT.md) mencatat 226/226 di versinya sendiri. Keduanya tidak membuktikan hasil versi ini.
- D4.0C ditunda. **TEAM QA PENDING** untuk UI, instrumentation, integrasi Firebase dan perangkat. Tidak ada eksekusi emulator, tes perangkat, penghapusan akun nyata, akses produksi atau deployment pada D4.3.

## Skenario QA tim

Gunakan perangkat uji, data sintetis dan layanan uji terisolasi. Catat SHA commit, model, API, zona, kondisi jaringan, langkah reproduksi, hasil aktual serta bukti yang sudah disamarkan. Bandingkan hasil dengan kolom kanan.

| Prioritas | Langkah | Hasil yang diharapkan |
|---|---|---|
| P0 | Jalankan `NavigationTest`, buka tab dan roda gigi, tekan ulang tab, putar perangkat, pulihkan layar Alarm, batalkan login dan gunakan Back. | Hanya dua tab. Alarm dan login kembali ke satu Pengaturan lalu Beranda. Pemulihan Circle beserta AUTH tidak melewati flag. |
| P0 | Sebagai tamu, tolak izin GPS, masukkan lokasi manual, aktifkan mode pesawat, putar layar dan mulai ulang. Lalu ganti lokasi GPS dan zona WIB/WITA/WIT. | Pesan lokasi sesuai kondisi. Lima jadwal, tanggal, zona, progres dan catatan profil konsisten. Jadwal diperbarui saat lokasi berubah. |
| P0 | Amati batas Subuh, terbit, Dzuhur, setelah Isya dan sesudah tengah malam. Uji Hari ini dan Esok. | Subuh berakhir saat terbit. Tidak ada aksi normal sampai Dzuhur. Setelah Isya, countdown menuju Subuh esok meskipun ada shalat belum tercatat. Isya sebelum Subuh tetap milik tanggal sebelumnya. |
| P0 | Tekan check-in lalu pilih sendiri atau berjamaah. Ulangi cepat, biarkan dialog melewati batas waktu, kembali dari latar belakang dan mulai ulang saat offline. | Maksimal dua tap untuk aksi normal yang sah. Target basi ditolak, tidak ada duplikasi. Progres dan kedua streak mengikuti Room. Ukur latensi simpan lokal terhadap target < 500 ms. |
| P0 | Ubah Udzur lewat Beranda dan Pengaturan, periksa pemulihan dengan riwayat kurang lengkap. Aktifkan Safar, uji kedua pasangan Jama, batas waktu dan pasangan yang sebagian tercatat. | Pemulihan memakai zona lokasi. Ada pesan bila perlu dicoba ulang. Hanya pasangan sah yang dapat disimpan, tanpa catatan ganda. |
| P0 | Uji tamu → daftar/masuk A → keluar → B → tamu, termasuk ketika offline lalu tersambung kembali. Jalankan tes Room, worker dan repository sinkronisasi. | Profil, alarm dan catatan terisolasi. Data tamu tidak terkirim. Sinkronisasi memeriksa UID aktif, menangani data cloud lebih baru dan tidak menimpa catatan baru dengan data lama. |
| P0 | Di lingkungan uji terisolasi, periksa dialog privasi, batal, autentikasi ulang gagal, kunci penghapusan, koneksi putus, pemulihan dan pergantian sesi dengan pengujian otomatis serta akun fiktif. | Worker tidak mengirim untuk UID terkunci. Pembersihan lokal menunggu konfirmasi dan terbatas pada UID sasaran. Profil tamu dan akun lain utuh. Dokumentasikan perilaku sesi aktif saat callback lama selesai. |
| P1 | Uji tema terang/gelap, lebar 320 dp, font diperbesar, API 26 dan Android modern. Ubah izin notifikasi dan alarm presisi, pilih adzan, lalu ganti profil. | Tampilan Senja terbaca, kedua tab dapat dipakai. Alarm, audio dan notifikasi mengikuti profil, izin dan preferensi termasuk Udzur. |

## Risiko dan syarat rilis

- **Koneksi debug pada perangkat fisik.** Build ini menggunakan host bawaan `10.0.2.2` untuk layanan uji. [Panduan Firebase tim](FIREBASE_EMULATOR.md) mengasumsikan loopback `127.0.0.1` dengan penerusan USB. Sesuaikan properti Gradle lokal `functionsEmulatorHost` dengan lingkungan uji tim saat membangun ulang. Jangan mengarahkan debug ke produksi.
- **Akun dan sinkronisasi.** Tinjau khusus callback keluar sesi selama pergantian UID, persaingan antara pemulihan streak dan worker, serta pemulihan penghapusan setelah interupsi. Perilaku ini belum diuji pada versi Alpha. Lihat [kontrak data](DATA_CONTRACT.md) dan [kebijakan privasi](PRIVACY_POLICY.md).
- **Rilis publik diblokir** sampai tersedia kanal privat resmi untuk [permintaan penghapusan eksternal](ACCOUNT_DELETION.md). Jangan meminta data pribadi melalui issue publik. Penanggung jawab rilis juga perlu memverifikasi Rules dan Functions terpasang, pembatasan kunci klien, serta [Data Safety](DATA_SAFETY.md) untuk artefak final.
- **Keputusan merge menunggu tim.** Lampirkan hasil perangkat termasuk pengukuran offline dan kasus P0, selesaikan temuan yang menghambat, lalu minta review sebelum mengubah status draf atau menutup issue.
