# Kebijakan Privasi — Muslim Culture

**Tanggal Berlaku:** 2026-12-30
**Terakhir Diperbarui:** 2026-12-30
**Aplikasi:** Muslim Culture (`app.project.appkelompokbktbkr`)

## 1. Pendahuluan

Muslim Culture adalah aplikasi pengingat shalat dan pelacak *streak* ibadah yang dikembangkan dengan pendekatan **offline-first**. Kebijakan Privasi ini menjelaskan data apa saja yang diakses, disimpan, digunakan, dan cara Anda dapat menghapus data atau akun Anda.

## 2. Data yang Kami Kumpulkan

Kami hanya mengakses data yang diperlukan agar fitur aplikasi berfungsi:

1. **Data Akun (Opsional — hanya jika Anda mendaftar/login):**
   - Alamat email, nama tampilan (*display name*), dan pengenal akun (Firebase UID).
   - Anda tetap dapat menggunakan fitur jadwal shalat dan pencatatan ibadah lokal tanpa membuat akun (*guest mode*).
2. **Data Ibadah:**
   - Riwayat check-in shalat (Subuh, Dzuhur, Ashar, Maghrib, Isya), tanggal lokal, waktu check-in, zona waktu, check-in jama, dan status streak (Api Oranye/Api Biru). Data ini dapat mengungkap keyakinan agama dan aktivitas ibadah.
   - Check-in dan streak disimpan di Room dan disinkronkan ke Cloud Firestore saat login/online. Mode Udzur, riwayat waktunya, dan Mode Safar disimpan lokal di DataStore; implementasi Alpha tidak mengirimkannya ke Firestore.
3. **Data Lokasi:**
   - Koordinat lokasi (melalui GPS atau input lokasi manual) **hanya digunakan secara lokal** di perangkat untuk menghitung jadwal waktu shalat.
   - **Koordinat GPS presisi Anda tidak pernah dikirim ke server Circle atau dibagikan kepada anggota lain.**
4. **Preferensi & Token Perangkat:**
   - Pengaturan alarm/notifikasi shalat disimpan secara lokal.
   - Firebase Cloud Messaging dapat menggunakan Firebase installation ID (FID) dan token notifikasi untuk menyediakan layanan perangkat. Jika token FCM disimpan oleh aplikasi, token berada di `/users/{uid}/devices/{deviceId}` untuk notifikasi. Firebase Authentication memproses alamat IP untuk keamanan dan pencegahan penyalahgunaan saat autentikasi.
   - Jadwal shalat lokal menyimpan waktu, tanggal, zona waktu, profileId, dan locationKey turunan sebagai cache offline. Jadwal tidak dikirim ke Firestore dan dipertahankan setelah penghapusan akun agar aplikasi tetap berfungsi offline.

## 3. Penyimpanan & Keamanan Data

- **Offline-first:** Data ibadah utama disimpan secara lokal di database perangkat (Room & DataStore).
- **Backup Otomatis Dinonaktifkan:** `android:allowBackup="false"` diterapkan untuk mencegah penyalinan data sensitif ibadah ke cloud backup otomatis Android atau transfer antarperangkat.
- **Isolasi Antar Akun:** Akses data di Cloud Firestore dilindungi aturan keamanan (`firestore.rules`) sehingga hanya pemilik akun (`request.auth.uid == uid`) yang dapat mengakses data pribadinya.
- **Privasi Circle:** Fitur Circle belum tersedia bagi pengguna pada rilis awal ini. Kebijakan akan diperbarui sebelum fitur berbagi antar pengguna tersebut diaktifkan.
- **Enkripsi dalam perjalanan:** Koneksi release ke Firebase menggunakan HTTPS/TLS.

## 4. Berbagi Data dengan Pihak Ketiga

Kami **tidak menjual** atau menyewakan data pribadi Anda. Aplikasi menggunakan layanan Google Firebase (Authentication, Cloud Firestore, Cloud Messaging) semata-mata untuk autentikasi, sinkronisasi data milik Anda, dan pengiriman notifikasi.

## 5. Retensi & Penghapusan Data

- **Data lokal** tetap berada di perangkat hingga Anda menghapusnya atau menghapus aplikasi. Setelah penghapusan server berhasil, check-in, streak, dan seluruh key DataStore berprefix UID target dibersihkan. Jadwal shalat lokal, data guest, dan data UID lain dipertahankan.
- **Data akun cloud** disimpan selama akun Anda aktif.
- Anda dapat meminta **penghapusan akun dan data terkait** melalui dua jalur:
  1. **Dari dalam aplikasi (sudah tersedia):** Buka **Pengaturan → Hapus akun**, lalu konfirmasi kata sandi untuk memverifikasi kepemilikan akun.
  2. **Dari luar aplikasi:** Ajukan permintaan ke [ahmadfadhilahgumantara@gmail.com](mailto:ahmadfadhilahgumantara@gmail.com?subject=Permintaan%20Penghapusan%20Akun%20Muslim%20Culture). Tim memverifikasi kepemilikan akun secara privat, memproses permintaan dan mengirim konfirmasi. Pengguna tidak perlu menginstal ulang aplikasi. Jangan kirim kata sandi, OTP, token, atau data pribadi melalui GitHub Issues atau forum publik.
- Penghapusan eksternal menghapus data server, tetapi tidak dapat menghapus penyimpanan pada perangkat secara jarak jauh. Pengguna dapat menghapus seluruh data aplikasi melalui pengaturan penyimpanan Android; tindakan ini juga menghapus data guest pada perangkat tersebut.
- Korespondensi permintaan digunakan untuk verifikasi dan penanganan dan disimpan selama diperlukan, kecuali retensi yang diperlukan untuk keamanan atau kewajiban hukum.

Detail lengkap prosedur dan catatan retensi dapat dilihat pada [halaman penghapusan akun](https://azkiya51.github.io/Muslim-Culture/account-deletion.html) dan [ACCOUNT_DELETION.md](ACCOUNT_DELETION.md).

## 6. Kontak Penanggung Jawab

Jika Anda memiliki pertanyaan terkait privasi atau ingin mengajukan permintaan data/penghapusan akun, silakan hubungi:

- **Penanggung Jawab Privasi:** Tim Muslim Culture — PIC D (Arham / `@ArhamMahasin`)
- **Repositori Resmi:** https://github.com/Azkiya51/Muslim-Culture
- **Kontak Privat Permintaan Data / Penghapusan Akun:** [ahmadfadhilahgumantara@gmail.com](mailto:ahmadfadhilahgumantara@gmail.com)
- **Kebijakan Privasi publik:** https://azkiya51.github.io/Muslim-Culture/

Deletion lock `/deletionLocks/{uid}` dengan status `completed` dipertahankan permanen tanpa akses client. Tombstone ini tidak berisi riwayat ibadah; retensi pengidentifikasi akun, status, dan metadata proses penghapusan diperlukan untuk menolak penulisan ulang dari token atau worker lama setelah data akun dihapus.
