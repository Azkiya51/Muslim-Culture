# Prosedur Penghapusan Akun & Data — Muslim Culture (MC-26)

Dokumen ini menjelaskan cara pengguna meminta penghapusan akun dan data terkait berdasarkan implementasi aktual repository.

## 1. Penghapusan Akun dari Dalam Aplikasi

1. Masuk ke aplikasi **Muslim Culture** dengan akun yang ingin dihapus.
2. Buka menu **Pengaturan**.
3. Pilih tombol **Hapus akun**.
4. Pada dialog konfirmasi, masukkan **kata sandi akun** Anda untuk memverifikasi kepemilikan (*re-authentication* wajib oleh Firebase Authentication).
5. Setelah verifikasi berhasil, aplikasi memanggil **Cloud Function `deleteAccount`** menggunakan Firebase ID token pengguna (bukan `user.delete()` langsung dari client).
6. Server (`functions/deleteAccountCore.js`):
   - Memvalidasi bahwa pemanggil terautentikasi dan mengambil `uid` hanya dari `request.auth.uid`.
   - Memeriksa apakah pengguna masih menjadi pemilik (`ownerUid`) sebuah Circle. Jika iya, proses **dibatalkan** dengan error `failed-precondition` agar Circle tidak menjadi *orphan*.
   - Menghapus dokumen keanggotaan (`/circles/{circleId}/members/{uid}`) dan progres (`/circles/{circleId}/progress/{uid}`) pada Circle lain yang diikuti tanpa menghapus Circle tersebut maupun data anggota lain.
   - Menghapus secara rekursif `/users/{uid}` beserta subkoleksinya (`prayerCheckIns`, `streak`, `devices`).
   - Menghapus akun Firebase Authentication **hanya setelah** penghapusan Firestore berhasil.
7. Setelah server mengonfirmasi keberhasilan, aplikasi memanggil `signOut()` untuk kembali ke identitas lokal persisten. **Data lokal Room dan DataStore tetap dipertahankan.**

## 2. Penghapusan Akun dari Luar Aplikasi

> **Peringatan:** GitHub Issues bersifat publik. **Jangan meminta pengguna mengirimkan email, password, UID, atau data pribadi melalui GitHub Issues.**

- **Status saat ini:** **BLOCKER sebelum rilis publik** — pemilik proyek perlu menyediakan **alamat email kontak resmi / formulir privat** dan mengaktifkan **GitHub Pages** untuk halaman `docs/account-deletion.html`.

## 3. Data yang Dihapus & Retensi

| Jenis Data | Status Saat Hapus Akun | Retensi |
|---|---|---|
| Akun Firebase Authentication (email, UID) | Dihapus permanen oleh Admin SDK setelah data Firestore terhapus | Tidak disimpan |
| Profil `/users/{uid}` | Dihapus permanen (recursive delete) | Tidak disimpan |
| Riwayat `/users/{uid}/prayerCheckIns/*` | Dihapus permanen (recursive delete) | Tidak disimpan |
| Streak `/users/{uid}/streak/*` | Dihapus permanen (recursive delete) | Tidak disimpan |
| Token perangkat `/users/{uid}/devices/*` | Dihapus permanen (recursive delete) | Tidak disimpan |
| Keanggotaan & progres Circle non-owner | Dihapus permanen (Circle & anggota lain tetap utuh) | Tidak disimpan |
| Data lokal perangkat (Room & DataStore) | **Tetap disimpan** (desain offline-first) | Hingga pengguna menghapus data aplikasi / uninstall |
