# Inventaris Data & SDK — Muslim Culture (MC-26)

Dokumen ini mencatat data, izin perangkat, dan SDK pihak ketiga yang benar-benar digunakan oleh aplikasi **Muslim Culture** (`lat.pam.muslimculture`) berdasarkan konfigurasi kode saat ini.

- **Issue Terkait:** #40 (MC-26)
- **PIC:** D (Arham / @ArhamMahasin)
- **Versi Aplikasi:** `1.0` (`versionCode = 1`, `minSdk = 26`, `targetSdk = 37`)

## 1. Inventaris Data yang Diakses / Disimpan / Dikirim

| Kategori Data | Field / Contoh Data | Penyimpanan Lokal | Dikirim ke Cloud (Firestore / Auth) | Dibagikan ke Anggota Circle | Catatan Keamanan |
|---|---|---|---|---|---|
| **Akun & Autentikasi** | Email, Firebase UID, `displayName`, waktu pembuatan/pembaruan profil | Sesi autentikasi Firebase Auth | Ya — Firebase Auth & `/users/{uid}` | Tidak (hanya info dasar Circle sesuai aturan backend) | Wajib autentikasi; isolasi per `uid`. |
| **Riwayat Check-in Shalat** | `PrayerType` (Subuh–Isya), tanggal lokal, timestamp check-in (epoch ms), zona waktu, status Jama (Mode Safar) | Ya — Room (`MuslimCultureDatabase`) | Ya (saat login & online) — `/users/{uid}/prayerCheckIns/{checkInId}` | **Tidak** | Data pribadi; tidak pernah dibagikan ke Circle. |
| **Streak & aktivitas ibadah** | Api Oranye/Api Biru, check-in shalat, check-in jama | Ya — Room | Ya, ketika login dan online — `/users/{uid}/streak/current` dan `prayerCheckIns/*`; ringkasan progres terbatas ke Circle | Hanya `dailyOrangeStreak`, `onTimeBlueStreak`, `hasPrayedCurrentTime`, `updatedAt` | Termasuk data yang dapat mengungkap keyakinan agama dan aktivitas ibadah. |
| **Mode Udzur & Mode Safar** | Status aktif, riwayat waktu Udzur, status Safar | Ya — DataStore dengan key berprefix profileId | **Tidak dikirim ke Firestore** | Tidak | Data lokal sensitif; saat hapus akun key UID itu dibersihkan, key guest/akun lain dipertahankan. |
| **Lokasi Pengguna** | Koordinat lintang/bujur (GPS atau lokasi manual), nama lokasi | Ya — DataStore (`LocationPreferences`) | **Tidak** | **Tidak** | Digunakan lokal untuk menghitung jadwal shalat (`adhan`). |
| **Jadwal Shalat** | Waktu shalat, tanggal, zona waktu, `profileId`, `locationKey` turunan | Ya — Room (`PrayerScheduleEntity`) | Tidak | Tidak | Cache jadwal lokal untuk penggunaan offline; tidak memuat check-in atau koordinat mentah. Dipertahankan ketika akun dihapus agar aplikasi tetap dapat digunakan offline. |
| **Preferensi Alarm & Notifikasi** | Pengaturan suara (adzan/takbir), pengingat shalat | Ya — DataStore / store lokal alarm | Tidak | Tidak | Tidak dikirim ke server. |
| **Token Perangkat (FCM)** | Device push notification token | Tidak / dikelola SDK Firebase Messaging | Opsional — `/users/{uid}/devices/{deviceId}` | Tidak | Dapat dihapus langsung oleh pemilik akun. |

### Catatan sensitivitas

Riwayat shalat, check-in jama, dan streak adalah aktivitas ibadah yang dapat mengungkap keyakinan agama. Mode Udzur/Safar dan lokasi presisi diproses hanya di perangkat pada implementasi Alpha saat ini. Jadwal dengan `locationKey` disimpan lokal sebagai cache; `locationKey` bukan koordinat GPS dan tidak disinkronkan.

## 2. Izin Perangkat (`AndroidManifest.xml`)

| Izin | Tujuan Penggunaan |
|---|---|
| `INTERNET` | Autentikasi Firebase & sinkronisasi Cloud Firestore. |
| `ACCESS_NETWORK_STATE` | Memeriksa ketersediaan jaringan sebelum sinkronisasi. |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | Menghitung jadwal shalat akurat sesuai lokasi pengguna (diproses lokal, tidak dikirim ke Circle). |
| `POST_NOTIFICATIONS` | Menampilkan pengingat waktu shalat (Android 13+). |
| `SCHEDULE_EXACT_ALARM` | Menjadwalkan alarm waktu shalat tepat waktu. |
| `RECEIVE_BOOT_COMPLETED` | Menjadwalkan ulang alarm shalat setelah perangkat dinyalakan ulang. |
| `VIBRATE` | Getaran pada notifikasi/alarm shalat. |

## 3. Perlindungan Backup Otomatis

- `android:allowBackup="false"` di `AndroidManifest.xml`.
- `backup_rules.xml` dan `data_extraction_rules.xml` mengecualikan seluruh domain penyimpanan lokal dari cloud backup dan transfer antarperangkat (lihat [CORE_SENSITIVE_DATA_BACKUP.md](CORE_SENSITIVE_DATA_BACKUP.md)).

## 4. Inventaris SDK Pihak Ketiga

| SDK / Library | Versi (`libs.versions.toml`) | Fungsi | Pengumpulan Data Eksternal |
|---|---|---|---|
| **Firebase Authentication** (`firebase-auth`) | BoM `35.3.0` | Registrasi, login, logout, verifikasi & hapus akun | Email, UID, metadata sesi autentikasi. |
| **Cloud Firestore** (`firebase-firestore`) | BoM `35.3.0` | Sinkronisasi profil, check-in, streak, dan data Circle | Dokumen sesuai aturan `firestore.rules`. |
| **Firebase Cloud Messaging** (`firebase-messaging`) | BoM `35.3.0` | Token perangkat untuk notifikasi push (jika digunakan) | Token instalasi / perangkat. |
| **Batoulapps Adhan** (`com.batoulapps.adhan:adhan`) | `1.2.1` | Perhitungan waktu shalat secara offline | **Tidak ada** (pure offline calculation). |
| **AndroidX Room / DataStore / WorkManager** | `2.8.4` / `1.2.1` / `2.12.0` | Database lokal, preferensi, dan penjadwalan sinkronisasi | **Tidak ada** (lokal di perangkat). |
