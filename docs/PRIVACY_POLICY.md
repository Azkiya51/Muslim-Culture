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
   - Riwayat check-in shalat (Subuh, Dzuhur, Ashar, Maghrib, Isya), tanggal lokal, waktu check-in, zona waktu, serta status *streak* (Api Oranye, Api Biru), Mode Udzur, dan Mode Safar.
   - Data disimpan secara lokal di perangkat Anda. Jika Anda masuk dengan akun, data dapat disinkronkan ke Cloud Firestore agar tersedia di akun Anda.
3. **Data Lokasi:**
   - Koordinat lokasi (melalui GPS atau input lokasi manual) **hanya digunakan secara lokal** di perangkat untuk menghitung jadwal waktu shalat.
   - **Koordinat GPS presisi Anda tidak pernah dikirim ke server Circle atau dibagikan kepada anggota lain.**
4. **Preferensi & Token Perangkat:**
   - Pengaturan alarm/notifikasi shalat disimpan secara lokal.
   - Jika fitur notifikasi push diaktifkan, token perangkat (FCM) disimpan di bawah akun Anda untuk pengiriman pengingat.

## 3. Penyimpanan & Keamanan Data

- **Offline-first:** Data ibadah utama disimpan secara lokal di database perangkat (Room & DataStore).
- **Backup Otomatis Dinonaktifkan:** `android:allowBackup="false"` diterapkan untuk mencegah penyalinan data sensitif ibadah ke cloud backup otomatis Android atau transfer antarperangkat.
- **Isolasi Antar Akun:** Akses data di Cloud Firestore dilindungi aturan keamanan (`firestore.rules`) sehingga hanya pemilik akun (`request.auth.uid == uid`) yang dapat mengakses data pribadinya.
- **Privasi Circle:** Anggota Circle hanya dapat melihat ringkasan progres terbatas (`dailyOrangeStreak`, `onTimeBlueStreak`, `hasPrayedCurrentTime`, `updatedAt`), bukan lokasi GPS, bukan email, dan bukan riwayat Mode Udzur.

## 4. Berbagi Data dengan Pihak Ketiga

Kami **tidak menjual** atau menyewakan data pribadi Anda. Aplikasi menggunakan layanan Google Firebase (Authentication, Cloud Firestore, Cloud Messaging) semata-mata untuk autentikasi, sinkronisasi data milik Anda, dan pengiriman notifikasi.

## 5. Retensi & Penghapusan Data

- **Data lokal** tetap berada di perangkat hingga Anda menghapus data aplikasi atau menghapus aplikasi.
- **Data akun cloud** disimpan selama akun Anda aktif.
- Anda dapat meminta **penghapusan akun dan data terkait** melalui dua jalur:
  1. **Dari dalam aplikasi (sudah tersedia):** Buka **Pengaturan → Hapus akun**, lalu konfirmasi kata sandi untuk memverifikasi kepemilikan akun.
  2. **Dari luar aplikasi (belum tersedia — BLOCKER sebelum rilis Google Play):** Jalur permintaan penghapusan akun eksternal yang privat belum tersedia. **Jangan** mengirimkan alamat email, kata sandi, UID, atau data pribadi melalui GitHub Issues atau forum publik. Kontak privat resmi harus disediakan sebelum publikasi di Google Play.

Detail lengkap prosedur dan catatan retensi dapat dilihat pada [ACCOUNT_DELETION.md](ACCOUNT_DELETION.md).

## 6. Kontak Penanggung Jawab

Jika Anda memiliki pertanyaan terkait privasi atau ingin mengajukan permintaan data/penghapusan akun, silakan hubungi:

- **Penanggung Jawab Privasi:** Tim Muslim Culture — PIC D (Arham / `@ArhamMahasin`)
- **Repositori Resmi:** https://github.com/Azkiya51/Muslim-Culture
- **Kontak Privat Permintaan Data / Penghapusan Akun:** Belum tersedia (harus dipublikasikan sebelum rilis Google Play)
