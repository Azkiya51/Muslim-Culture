# Muslim Culture - Data Contract

Version: 1.0-draft
Status: Menunggu persetujuan tim

## Existing Models

- PrayerType: SUBUH, DZUHUR, ASHAR, MAGHRIB, ISYA.
- PrayerSchedule: jadwal dan status shalat.
- StreakSummary: ringkasan Api Oranye, Api Biru,
  Mode Udzur dan Mode Safar.
- CircleMember: informasi anggota Circle.

## Shared Data Rules

1. Timestamp menggunakan Unix epoch milliseconds (Long).
2. Tanggal ibadah menggunakan tanggal lokal pengguna.
3. Zona waktu dicatat menggunakan ID zona waktu.
4. Check-in tidak boleh tercatat ganda.
5. Data lokal menjadi sumber utama untuk operasi offline.
6. Perubahan data disinkronisasi ketika kembali online.
7. Koordinat GPS tidak dibagikan kepada anggota Circle.

## Repository Responsibilities

- PrayerRepository: jadwal dan riwayat check-in.
- StreakRepository: pengelolaan streak dan mode ibadah.
- LocationRepository: koordinat dan lokasi pengguna.
- UserRepository: autentikasi dan profil.
- CircleRepository: data grup dan anggota.

## UI State

ViewModel menyediakan state kepada layar Compose.
UI tidak mengakses database atau server secara langsung.

## SKPL Rules

- Api Oranye bertambah setelah lima shalat selesai.
- Api Biru mencatat check-in maksimal 30 menit
  setelah masuk waktu shalat.
- Mode Udzur membekukan streak.
- Mode Safar mendukung check-in jama.
- Jadwal dan check-in dapat digunakan secara offline.

## Team Responsibilities

- PIC A: local data, check-in, streak, Udzur dan Safar.
- PIC B: lokasi, jadwal shalat, alarm, kiblat dan widget.
- PIC C: UI, navigasi, statistik dan pengujian integrasi.
- PIC D: autentikasi, cloud, sinkronisasi dan Circle.

Perubahan terhadap kontrak data harus dikomunikasikan
dan disepakati bersama anggota tim sebelum integrasi.
