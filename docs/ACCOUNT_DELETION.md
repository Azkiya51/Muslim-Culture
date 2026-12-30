# Prosedur Penghapusan Akun & Data — Muslim Culture (MC-26)

Dokumen ini menjelaskan cara pengguna meminta penghapusan akun dan data terkait berdasarkan implementasi aktual repository.

## 1. Penghapusan Akun dari Dalam Aplikasi

1. Masuk ke aplikasi **Muslim Culture** dengan akun yang ingin dihapus.
2. Buka menu **Pengaturan**.
3. Pilih tombol **Hapus akun**.
4. Pada dialog konfirmasi, masukkan **kata sandi akun** Anda untuk memverifikasi kepemilikan (*re-authentication* wajib oleh Firebase Authentication).
5. Setelah verifikasi berhasil, aplikasi memanggil **Cloud Function `deleteAccount`** (`us-central1`) menggunakan Firebase ID token pengguna (bukan `user.delete()` langsung dari client).
6. Server (`functions/deleteAccountCore.js`):
   - Memvalidasi bahwa pemanggil terautentikasi dan mengambil `uid` hanya dari `request.auth.uid`.
   - Memvalidasi klaim **`auth_time`** dari token yang terverifikasi; autentikasi ulang harus masih berlaku **maksimal 5 menit (300 detik)**.
   - Membuat kunci/tombstone atomik di **`/deletionLocks/{uid}`** (status `deleting`) sebelum pengecekan kepemilikan Circle dan sebelum penghapusan data.
   - Memeriksa apakah pengguna masih menjadi pemilik (`ownerUid`) sebuah Circle. Jika iya, lock dilepas dan proses **dibatalkan** dengan error `failed-precondition` agar Circle tidak menjadi *orphan*.
   - Menghapus dokumen keanggotaan (`/circles/{circleId}/members/{uid}`) dan progres (`/circles/{circleId}/progress/{uid}`) pada Circle non-owner tanpa menghapus Circle tersebut maupun data anggota lain.
   - Menghapus secara rekursif `/users/{uid}` beserta subkoleksinya (`prayerCheckIns`, `streak`, `devices`).
   - Mengubah lock menjadi `pending_auth` sebelum menghapus akun Firebase Authentication.
   - Menghapus akun Firebase Authentication **hanya setelah** penghapusan Firestore berhasil.
   - Mempertahankan tombstone `/deletionLocks/{uid}` dengan status **`completed`** untuk mencegah operasi write atau sync lama membuat kembali data akun.
7. Setelah server mengonfirmasi keberhasilan, aplikasi menjalankan transaksi Room (`withTransaction`) untuk menghapus data lokal milik **UID yang dihapus saja** (`prayer_check_ins` dan `streak_states`), lalu memanggil `signOut()` agar aplikasi kembali ke identitas guest persisten.

## 2. Penghapusan Akun dari Luar Aplikasi

> **Peringatan:** GitHub Issues bersifat publik. **Jangan meminta pengguna mengirimkan email, password, UID, atau data pribadi melalui GitHub Issues.**

- **URL permintaan eksternal:** https://azkiya51.github.io/Muslim-Culture/account-deletion.html
- **Kontak:** [ahmadfadhilahgumantara@gmail.com](mailto:ahmadfadhilahgumantara@gmail.com?subject=Permintaan%20Penghapusan%20Akun%20Muslim%20Culture).
- **Prosedur pengguna:** Kirim email dengan subjek `Permintaan Penghapusan Akun Muslim Culture` dan alamat email yang terdaftar. Pengguna tidak harus menginstal ulang aplikasi. Tim memverifikasi kepemilikan secara privat, memproses penghapusan, dan memberikan konfirmasi. Jangan meminta kata sandi, OTP, token, atau UID lewat email.
- **Prosedur internal (wajib dikonfirmasi dan diuji sebelum rilis):** PIC kontak mencatat permintaan secara privat, memverifikasi penguasaan alamat email terdaftar melalui tantangan konfirmasi yang dikirim ke kotak surat terdaftar (jangan hanya percaya alamat From), dan mengeskalasi kasus tidak bisa mengakses email ke metode verifikasi alternatif yang aman. Setelah verifikasi, PIC Firebase yang berwenang memastikan UID cocok dengan akun yang diverifikasi dan menjalankan proses penghapusan server yang telah direview, dengan deletion lock, penghapusan rekursif data cloud, dan Auth deletion sesuai `deleteAccountCore.js`. Jangan menghapus Auth saja dan jangan membuka endpoint administratif ke publik. Jika akun menjadi pemilik Circle, selesaikan kepemilikan bersama pengguna. Konfirmasi hanya setelah penghapusan server berhasil. Uji alur dengan akun pengujian sebelum menyatakan saluran eksternal operasional.
- **Data lokal:** Penghapusan eksternal tidak dapat membersihkan perangkat dari jarak jauh; pengguna dapat menghapus semua penyimpanan aplikasi melalui pengaturan Android, termasuk data guest. Tidak perlu memasang ulang aplikasi.
- **Retensi email:** Gunakan korespondensi hanya untuk verifikasi dan penanganan permintaan; simpan hanya selama diperlukan, kecuali retensi yang diperlukan untuk keamanan atau kewajiban hukum.

## 3. Cakupan Penghapusan Data & Retensi

Penghapusan data server dan penghapusan data lokal memiliki cakupan berbeda:

| Jenis Data | Cakupan | Status Saat Hapus Akun | Retensi |
|---|---|---|---|
| Akun Firebase Authentication (email, UID) | Server | Dihapus permanen oleh Admin SDK setelah data Firestore terhapus | Tidak disimpan |
| Profil `/users/{uid}` | Server | Dihapus permanen (recursive delete) | Tidak disimpan |
| Riwayat `/users/{uid}/prayerCheckIns/*` | Server | Dihapus permanen (recursive delete) | Tidak disimpan |
| Streak `/users/{uid}/streak/*` | Server | Dihapus permanen (recursive delete) | Tidak disimpan |
| Token perangkat `/users/{uid}/devices/*` | Server | Dihapus permanen (recursive delete) | Tidak disimpan |
| Keanggotaan & progres Circle non-owner | Server | Dihapus permanen (Circle & anggota lain tetap utuh) | Tidak disimpan |
| Tombstone `/deletionLocks/{uid}` (`status: completed`) | Server | **Dipertahankan** untuk memblokir sync/write lama | Permanen (tanpa akses client) |
| Check-in (`prayer_check_ins`) & streak (`streak_states`) milik **UID yang dihapus** | Lokal (Room) | **Dihapus secara transaksional** setelah server mengonfirmasi sukses | Tidak disimpan |
| Data guest (`local-...`) | Lokal (Room & DataStore) | **Tetap dipertahankan** | Hingga pengguna menghapus data aplikasi / uninstall |
| Data milik UID Firebase lain | Lokal (Room) | **Tetap dipertahankan** | Hingga akun tersebut dihapus |
| `PrayerScheduleEntity` (jadwal shalat lokal) | Lokal (Room) | **Tetap dipertahankan** | Hingga pengguna menghapus data aplikasi / uninstall |
