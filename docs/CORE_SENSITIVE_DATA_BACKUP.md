# Core Sensitive Data Backup Protection

## 1. Information

- Project: Muslim Culture
- Branch: fix/core-sensitive-data-backup
- PIC: Azkiya51
- Related Issues: #15 (MC-13), #26 (MC-24), #40 (MC-26)
- Scope: Alpha Release Readiness

## 2. Objective

Melindungi data pribadi pengguna dari mekanisme
backup otomatis Android dan transfer antarperangkat.

## 3. Protected Data

- Riwayat check-in shalat.
- Jadwal shalat.
- Api Oranye dan Api Biru.
- Status dan riwayat Mode Udzur.
- Status Mode Safar.
- Preferensi lokasi.
- Preferensi notifikasi.
- Data profil lokal.
- Data sesi autentikasi lokal.

## 4. Implementation

### AndroidManifest.xml

Automatic backup dinonaktifkan menggunakan:

    android:allowBackup="false"

Referensi fullBackupContent dan dataExtractionRules
tetap dipertahankan.

### backup_rules.xml

Mengecualikan seluruh domain penyimpanan aplikasi
untuk perangkat Android 11 dan lebih lama.

### data_extraction_rules.xml

Mengecualikan seluruh domain penyimpanan aplikasi
pada cloud backup dan device-to-device transfer.

Protected domains:

- root
- file
- database
- sharedpref
- external
- device_root
- device_file
- device_database
- device_sharedpref

## 5. Compatibility

- Minimum supported Android: Android 8.0 (API 26).
- Tidak mengubah skema Room Database.
- Tidak menghapus data aplikasi yang sudah tersimpan.
- Tidak mengubah logika Api Oranye dan Api Biru.
- Tidak mengubah konfigurasi Firebase.
- Tidak mengubah fungsi HomeScreen.
- Tidak menonaktifkan sinkronisasi Firebase aplikasi.

## 6. Testing Results

### SensitiveDataBackupTest

| Test | Result |
|---|---|
| automaticBackupIsDisabled | PASS |
| legacyBackupExcludesAllProtectedDomains | PASS |
| cloudBackupExcludesAllProtectedDomains | PASS |
| deviceTransferExcludesAllProtectedDomains | PASS |

Total: 4/4 passed.

### Android 17 - Pixel 10 Pro

- Assemble Debug: SUCCESS
- Unit Testing: SUCCESS
- Instrumentation Testing: 209/209 passed
- Failed: 0
- Build duration: 2m 1s

### Android 8.0 - Medium Phone

- API Level: 26
- Assemble Debug: SUCCESS
- Unit Testing: SUCCESS
- Instrumentation Testing: 209/209 passed
- Failed: 0
- Build duration: 1m 23s

## 7. Privacy and Release Notes

Android automatic backup bukan mekanisme
sinkronisasi Firebase aplikasi.

Data yang hanya disimpan secara lokal tidak akan
dipulihkan melalui mekanisme backup yang dinonaktifkan.
Pengguna dapat kehilangan data lokal ketika aplikasi
dihapus atau perangkat diganti.

Perubahan ini tidak menjamin penghapusan backup lama
yang mungkin telah dibuat sebelum kebijakan diterapkan.

Kebijakan ini perlu dikomunikasikan kepada PIC privasi
untuk penyusunan Privacy Policy dan Data Safety.

## 8. Testing Limitations

Instrumentation tests memverifikasi flag backup
aplikasi terinstal dan resource XML hasil kompilasi.

Transfer antarperangkat dan backup/restore nyata
belum diuji secara end-to-end.

Build release final masih perlu diperiksa sebelum
dipublikasikan melalui Google Play.

## 9. Remaining Integration

- Review konfigurasi Firebase production.
- Audit akses dan isolasi data antar akun.
- Verifikasi perlindungan data Circle.
- Penyelesaian Privacy Policy dan Data Safety.
- Final release testing.

Issue #15, #26 dan #40 tetap terbuka sampai seluruh
acceptance criteria masing-masing terpenuhi.

## 10. Reference

Android Developers - Auto Backup:
https://developer.android.com/identity/data/autobackup
