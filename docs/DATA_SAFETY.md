# Draf Jawaban Google Play Data Safety — Muslim Culture (MC-26)

Dokumen ini disiapkan sebagai acuan pengisian formulir **Data Safety** di Google Play Console (PIC: Ahmad) berdasarkan konfigurasi kode dan SDK aktual.

> **Penting:** Sebelum mengirimkan formulir ke Google Play Console, verifikasi ulang terhadap **build release final** (bukan konfigurasi emulator).

## 1. Ringkasan Jawaban Umum

| Pertanyaan Google Play | Jawaban Disarankan | Penjelasan |
|---|---|---|
| Apakah aplikasi mengumpulkan atau membagikan salah satu jenis data pengguna yang diwajibkan? | **Ya** | Jika fitur login/sinkronisasi Firebase aktif (email, UID, riwayat check-in & streak disinkronkan ke Firestore). |
| Apakah semua data pengguna yang dikumpulkan oleh aplikasi dienkripsi saat dalam perjalanan (*in transit*)? | **Ya** | Firebase Auth dan Cloud Firestore menggunakan enkripsi TLS/HTTPS. |
| Penghapusan akun & data terkait | **Ya setelah verifikasi operasional** | Pengaturan → Hapus akun; permintaan eksternal melalui [halaman penghapusan akun](https://azkiya51.github.io/Muslim-Culture/account-deletion.html) dan email ahmadfadhilahgumantara@gmail.com. Uji alur produksi sebelum menyatakan tersedia. |
| Penghapusan sebagian/semua data tanpa menghapus akun (opsional) | **Tidak** | Tidak ada fitur khusus penghapusan data terpisah dari penghapusan akun. |

## 2. Rincian Jenis Data

| Jenis Data (Kategori Play Console) | Dikumpulkan? | Dibagikan ke Pihak Ketiga? | Diperlukan / Opsional? | Tujuan |
|---|---|---|---|---|
| **Personal info → Email address** | Ya (jika registrasi aktif) | Tidak | Opsional (hanya jika membuat akun) | Account management, App functionality |
| **Personal info → User IDs** | Ya (Firebase UID) | Tidak | Opsional (hanya jika membuat akun) | Account management, App functionality |
| **Personal info → Name (`displayName`)** | Ya (jika diisi) | Tidak | Opsional | Account management |
| **Location → Precise / Approximate location** | **Tidak** (hanya diproses lokal di perangkat untuk hitung jadwal shalat) | Tidak | Opsional (tersedia lokasi manual) | App functionality (on-device only) |
| **App activity / Other user-generated content** (check-in shalat, streak, check-in jama) | Ya (saat login & sinkronisasi aktif) | Tidak, Circle belum tersedia pada rilis awal | Opsional | App functionality |
| **Personal info → Political or religious beliefs** (aktivitas ibadah yang mengungkap keyakinan agama) | Ya (saat login & sinkronisasi aktif) | Tidak | Opsional | App functionality |
| **Mode Udzur & Mode Safar** | Disimpan lokal saja, tidak dikirim ke Firestore pada Alpha | Tidak | Opsional | App functionality; data lokal sensitif dan dihapus per UID saat penghapusan akun berhasil |
| **Device or other IDs** (Firebase installation ID dan token FCM) | Ya, termasuk pengumpulan default oleh SDK Installations yang menjadi dependensi FCM | Tidak jika Firebase hanya bertindak sebagai penyedia layanan | Diperlukan jika auto-init berjalan tanpa opt-out; verifikasi release | App functionality (notifications) |

## 3. Catatan Jika Menggunakan Opsi Guest-Only

Jika tim memutuskan menonaktifkan registrasi/login/sinkronisasi cloud pada rilis tertentu (*guest-only build*):
- Nonaktifkan Firebase Auth/Firestore sync secara nyata (bukan sekadar menyembunyikan tombol).
- Periksa juga SDK Firebase Messaging/Installations dan dependensi lain yang dapat mengirim ID atau data otomatis. Hanya nyatakan tidak mengumpulkan data jika build benar-benar tidak mengirim jenis data yang wajib dideklarasikan.

## 4. Checklist Verifikasi Release Final

- [ ] URL Privacy Policy publik (https://azkiya51.github.io/Muslim-Culture/) memuat revisi final yang dapat diakses tanpa login.
- [ ] URL Account Deletion (https://azkiya51.github.io/Muslim-Culture/account-deletion.html) dapat diakses tanpa login dan email ahmadfadhilahgumantara@gmail.com menerima serta menindaklanjuti permintaan secara privat; PIC Firebase menguji alur sampai penghapusan berhasil.
- [ ] Tanggal berlaku Privacy Policy (usulan 2026-12-30) dan applicationId release (app.project.appkelompokbktbkr) sudah dikonfirmasi tim.
- [ ] `google-services.json` mengarah ke project Firebase produksi (bukan emulator).
- [ ] Tidak ada credential rahasia yang di-commit ke GitHub.
- [ ] `firestore.rules` dan Cloud Function `deleteAccount` produksi sudah di-deploy dan diuji isolasi antar akun.
