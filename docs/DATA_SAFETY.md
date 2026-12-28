# Draf Jawaban Google Play Data Safety — Muslim Culture (MC-26)

Dokumen ini disiapkan sebagai acuan pengisian formulir **Data Safety** di Google Play Console (PIC: Ahmad) berdasarkan konfigurasi kode dan SDK aktual.

> **Penting:** Sebelum mengirimkan formulir ke Google Play Console, verifikasi ulang terhadap **build release final** (bukan konfigurasi emulator).

## 1. Ringkasan Jawaban Umum

| Pertanyaan Google Play | Jawaban Disarankan | Penjelasan |
|---|---|---|
| Apakah aplikasi mengumpulkan atau membagikan salah satu jenis data pengguna yang diwajibkan? | **Ya** | Jika fitur login/sinkronisasi Firebase aktif (email, UID, riwayat check-in & streak disinkronkan ke Firestore). |
| Apakah semua data pengguna yang dikumpulkan oleh aplikasi dienkripsi saat dalam perjalanan (*in transit*)? | **Ya** | Firebase Auth dan Cloud Firestore menggunakan enkripsi TLS/HTTPS. |
| Apakah Anda menyediakan cara bagi pengguna untuk meminta agar datanya dihapus? | **Belum lengkap (BLOCKER)** | Penghapusan akun **dari dalam aplikasi sudah tersedia** (**Pengaturan → Hapus akun**), tetapi **jalur permintaan penghapusan eksternal belum tersedia** dan masih menjadi BLOCKER sebelum rilis Google Play (lihat [ACCOUNT_DELETION.md](ACCOUNT_DELETION.md)). |

## 2. Rincian Jenis Data

| Jenis Data (Kategori Play Console) | Dikumpulkan? | Dibagikan ke Pihak Ketiga? | Diperlukan / Opsional? | Tujuan |
|---|---|---|---|---|
| **Personal info → Email address** | Ya (jika registrasi aktif) | Tidak | Opsional (hanya jika membuat akun) | Account management, App functionality |
| **Personal info → User IDs** | Ya (Firebase UID) | Tidak | Opsional (hanya jika membuat akun) | Account management, App functionality |
| **Personal info → Name (`displayName`)** | Ya (jika diisi) | Tidak | Opsional | Account management |
| **Location → Precise / Approximate location** | **Tidak** (hanya diproses lokal di perangkat untuk hitung jadwal shalat) | Tidak | Opsional (tersedia lokasi manual) | App functionality (on-device only) |
| **App activity / Other user-generated content** (check-in shalat, streak, check-in jama) | Ya (saat login & sinkronisasi aktif) | Tidak (hanya ringkasan progres terbatas di Circle) | Opsional | App functionality; aktivitas ibadah dapat mengungkap keyakinan agama |
| **Mode Udzur & Mode Safar** | Disimpan lokal saja, tidak dikirim ke Firestore pada Alpha | Tidak | Opsional | App functionality; data lokal sensitif dan dihapus per UID saat penghapusan akun berhasil |
| **Device or other IDs** (FCM token) | Ya (jika push notification aktif) | Tidak | Opsional | App functionality (notifications) |

## 3. Catatan Jika Menggunakan Opsi Guest-Only

Jika tim memutuskan menonaktifkan registrasi/login/sinkronisasi cloud pada rilis tertentu (*guest-only build*):
- Nonaktifkan Firebase Auth/Firestore sync secara nyata (bukan sekadar menyembunyikan tombol).
- Sesuaikan deklarasi Data Safety menjadi **tidak mengumpulkan data pribadi ke server**.

## 4. Checklist Verifikasi Release Final

- [ ] URL Privacy Policy publik sudah aktif dan dapat diakses tanpa login (belum dipublikasikan oleh repo ini).
- [ ] Jalur/email privat permintaan penghapusan akun eksternal sudah tersedia (**BLOCKER; belum ditetapkan tim**).
- [ ] Tanggal berlaku Privacy Policy final sudah dikonfirmasi (**BLOCKER**).
- [ ] `google-services.json` mengarah ke project Firebase produksi (bukan emulator).
- [ ] Tidak ada credential rahasia yang di-commit ke GitHub.
- [ ] `firestore.rules` dan Cloud Function `deleteAccount` produksi sudah di-deploy dan diuji isolasi antar akun.
