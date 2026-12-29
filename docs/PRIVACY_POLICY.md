# Kebijakan Privasi — Muslim Culture

**Tanggal Berlaku:** 2026-12-27
**Terakhir Diperbarui:** 2026-12-27
**Aplikasi:** Muslim Culture (`lat.pam.muslimculture`)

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
   - Jika token perangkat FCM disimpan, token berada di `/users/{uid}/devices/{deviceId}` untuk notifikasi.
   - Jadwal shalat lokal menyimpan waktu, tanggal, zona waktu, profileId, dan locationKey turunan sebagai cache offline. Jadwal tidak dikirim ke Firestore dan dipertahankan setelah penghapusan akun agar aplikasi tetap berfungsi offline.

## 3. Penyimpanan & Keamanan Data

- **Offline-first:** Data ibadah utama disimpan secara lokal di database perangkat (Room & DataStore).
- **Backup Otomatis Dinonaktifkan:** `android:allowBackup="false"` diterapkan untuk mencegah penyalinan data sensitif ibadah ke cloud backup otomatis Android atau transfer antarperangkat.
- **Isolasi Antar Akun:** Akses data di Cloud Firestore dilindungi aturan keamanan (`firestore.rules`) sehingga hanya pemilik akun (`request.auth.uid == uid`) yang dapat mengakses data pribadinya.
- **Privasi Circle:** Anggota Circle hanya dapat melihat ringkasan progres terbatas (`dailyOrangeStreak`, `onTimeBlueStreak`, `hasPrayedCurrentTime`, `updatedAt`), bukan lokasi GPS, bukan email, dan bukan riwayat Mode Udzur.

## 4. Berbagi Data dengan Pihak Ketiga

Kami **tidak menjual** atau menyewakan data pribadi Anda. Aplikasi menggunakan layanan Google Firebase (Authentication, Cloud Firestore, Cloud Messaging) semata-mata untuk autentikasi, sinkronisasi data milik Anda, dan pengiriman notifikasi.

## 5. Retensi & Penghapusan Data

- **Data lokal** tetap berada di perangkat hingga Anda menghapusnya atau menghapus aplikasi. Setelah penghapusan server berhasil, check-in, streak, dan seluruh key DataStore berprefix UID target dibersihkan. Jadwal shalat lokal, data guest, dan data UID lain dipertahankan.
- **Data akun cloud** disimpan selama akun Anda aktif.
- Anda dapat meminta **penghapusan akun dan data terkait** melalui dua jalur:
  1. **Dari dalam aplikasi (sudah tersedia):** Buka **Pengaturan → Hapus akun**, lalu konfirmasi kata sandi untuk memverifikasi kepemilikan akun.
  2. **Dari luar aplikasi (belum tersedia — BLOCKER sebelum rilis Google Play):** Tim belum menetapkan email/formulir privat resmi. Jangan kirim kata sandi, UID, atau data pribadi melalui GitHub Issues atau forum publik.

Detail lengkap prosedur dan catatan retensi dapat dilihat pada [ACCOUNT_DELETION.md](ACCOUNT_DELETION.md).

## 6. Kontak Penanggung Jawab

Jika Anda memiliki pertanyaan terkait privasi atau ingin mengajukan permintaan data/penghapusan akun, silakan hubungi:

- **Penanggung Jawab Privasi:** Tim Muslim Culture — PIC D (Arham / `@ArhamMahasin`)
- **Repositori Resmi:** https://github.com/Azkiya51/Muslim-Culture
- **Kontak Privat Permintaan Data / Penghapusan Akun:** Belum ditetapkan oleh tim; permintaan eksternal belum tersedia.

Deletion lock `/deletionLocks/{uid}` dengan status `completed` dipertahankan permanen tanpa akses client. Tombstone ini tidak berisi riwayat ibadah; retensi UID/status diperlukan untuk menolak penulisan ulang dari token atau worker lama setelah data akun dihapus.
