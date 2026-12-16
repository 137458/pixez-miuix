# PixEz MIUIX

<img src="../compose-miuix/shared/src/main/res/drawable-nodpi/ic_pixez_logo.png" alt="Logo PixEz MIUIX" width="112" height="112" align="right" />

Klien pihak ketiga Pixiv untuk ponsel dan tablet Android, dibangun dengan Kotlin dan Jetpack Compose. Tersedia antarmuka HyperOS (MIUIX) dan ColorOS (COUI). Memerlukan Android 12 (API 31) atau lebih baru.

[中文](../README.md) | [English](README_en.md) | Bahasa Indonesia | [Panduan & FAQ (Mandarin)](FAQ.md) | [Catatan Perubahan (Mandarin)](../CHANGELOG.md) | [Rilis](https://github.com/137458/pixez-miuix/releases)

## Unduh & Pasang

1. Buka [GitHub Releases](https://github.com/137458/pixez-miuix/releases) dan unduh APK Android bernama `PixEz-MIUIX-v*.apk`.
2. Pasang APK di perangkat Android 12 atau lebih baru. Izinkan pemasangan dari aplikasi pengunduh jika diminta Android.
3. Buka PixEz MIUIX dan masuk melalui otorisasi Pixiv, atau gunakan kolom kredensial pada halaman masuk.

Android adalah satu-satunya platform yang dipelihara. Paket desktop pada rilis lama tidak menunjukkan dukungan desktop saat ini. Catatan rilis menjelaskan paket yang telah diterbitkan; kode sumber juga dapat memuat perubahan dalam bagian Belum Dirilis (`未发布`) pada [catatan perubahan](../CHANGELOG.md).

## Fitur

- **Dua antarmuka**: pilih HyperOS atau ColorOS, gunakan tema terang/gelap dan warna dinamis, sesuaikan tata letak, serta gunakan kisi adaptif di ponsel dan tablet. Tersedia 13 bahasa antarmuka, termasuk bahasa Persia dengan tata letak RTL.
- **Jelajah karya**: rekomendasi, pencarian, peringkat, feed akun yang diikuti, profil seniman, daftar pantauan serial manga, komentar, artikel Pixivision, dan pencarian gambar terbalik melalui SauceNAO. Daftar mendukung penyegaran dan pemuatan halaman berikutnya.
- **Penampil karya**: ilustrasi dan manga multihalaman, penampil layar penuh dengan pembesaran, serta pemutaran Ugoira dengan kecepatan yang dapat diatur.
- **Pembaca novel**: pencarian dan bookmark, ilustrasi tersemat, serta penyimpanan posisi baca.
- **Bookmark dan filter**: tag bookmark, pemblokiran tag/seniman/karya, penutup NSFW, filter AI, serta otomatisasi bookmark dan unduhan opsional.
- **Unduhan**: gambar asli dan arsip ZIP Ugoira, percobaan ulang tugas gagal, penyimpanan ke galeri sistem atau folder pilihan, serta nama berkas yang dapat diatur. Mendukung 1 hingga 6 tugas bersamaan, dengan bawaan 2. Batas setiap unduhan adalah 256 MiB.
- **Akun dan pengaturan**: beberapa akun, otorisasi Pixiv, mode jaringan kompatibilitas dan standar, serta impor/ekspor sebagian data lokal.
- **Integrasi sistem**: widget layar utama, ubin pencarian di Pengaturan Cepat, pembaruan dalam aplikasi, serta transisi kartu sistem pada perangkat yang mendukung.

Mode kompatibilitas memakai DNS-over-HTTPS (DoH), sedangkan mode standar memakai DNS sistem; sumber gambar juga dapat diatur. Ketersediaan bergantung pada lingkungan jaringan. Lihat [panduan jaringan (Mandarin)](FAQ.md#网络连接) untuk pengaturan dan pemecahan masalah.

## Pratinjau

| Jelajah | Detail Karya |
| :---: | :---: |
| <img src="preview/2.jpg" alt="Pratinjau jelajah" width="320" /> | <img src="preview/1.jpg" alt="Pratinjau detail karya" width="320" /> |

## Penggunaan

Gunakan navigasi utama untuk membuka rekomendasi, pencarian, peringkat, feed, dan Pixivision. ColorOS menyediakan tombol pencarian terpisah. Buka karya untuk melihat halaman, menambahkan bookmark, menyimpan, atau mengunjungi profil senimannya.

Pengaturan mengelompokkan tema/bahasa/tata letak, unduhan, filter konten, dan jaringan. [Panduan penggunaan](FAQ.md) memuat jalur menu dalam bahasa Mandarin, perilaku unduhan, dan cakupan cadangan data.

Laporkan masalah melalui [GitHub Issues](https://github.com/137458/pixez-miuix/issues) atau [surel](mailto:PxezFeedBack@outlook.com). Sertakan versi aplikasi, versi Android, model perangkat, langkah reproduksi, dan pesan kesalahan. Hapus kredensial serta informasi pribadi dari lampiran.

## Pengembangan

Proyek Android Gradle berada di `compose-miuix/`. Baca [aturan proyek](../AGENTS.md#development-rules) dan [Build and Test](../AGENTS.md#build-and-test) untuk prasyarat, perintah Wrapper sesuai platform, penandatanganan, serta batas verifikasi.

## Kontributor & Terima Kasih

Kontribusi kode, antarmuka, dan terjemahan diterima melalui pull request. Ikuti aturan proyek dan jalankan pemeriksaan yang sesuai.

| Kontributor | Kontribusi |
| :--- | :--- |
| [137458 (Rosemary)](https://github.com/137458) | Kode dan antarmuka |
| [Perol_Notsfsssf](https://github.com/Notsfsssf) | Kode PixEz asli |
| [Skimige](https://xyx.moe) | Dokumentasi |
| [Tragic Life](https://github.com/TragicLifeHu) | Terjemahan Mandarin Tradisional |
| [karin722](http://ivtune.net) | Terjemahan Jepang |
| [Romani-Archman](http://archman.fun) | Dokumentasi |
| [Xian](https://github.com/itzXian) | Terjemahan Inggris |
| [Reiki Aigawara](https://github.com/ReikiAigawara) | Terjemahan Indonesia |

Terima kasih kepada [pixez-flutter](https://github.com/Notsfsssf/pixez-flutter) untuk klien PixEz asli, [MIUIX](https://github.com/compose-miuix-ui/miuix) untuk komponen Compose bergaya HyperOS, dan [COUI](https://github.com/itoseo/coui-kit) untuk komponen bergaya ColorOS.

## Klien Tidak Resmi & Lisensi

PixEz MIUIX adalah proyek independen yang tidak berafiliasi dengan atau didukung oleh pixiv Inc. Karya dan konten lainnya tetap menjadi milik pemegang hak masing-masing. Hormati hak pembuat dan ketentuan Pixiv saat mengakses atau menyimpan konten.

Kode sumber menggunakan lisensi [GPL-3.0](../LICENSE).
