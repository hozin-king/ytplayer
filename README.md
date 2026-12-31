# Player Video

APK Android pemutar video dari URL (.mp4/.webm/.m3u8/.mpd), tampilan dan kontrol seperti YouTube.

- Tempel URL lalu Putar: langsung autoplay landscape/fullscreen
- Progress merah, seek, volume, kecepatan, kualitas HLS/DASH, miniplayer (PiP)
- Daftar Saya: simpan URL sendiri, tersimpan di perangkat
- Riwayat + posisi terakhir tersimpan, lanjut dari sana
- Buka tautan video dari aplikasi lain (intent VIEW/SEND): tautan ditampilkan dulu, diputar setelah mengetuk Putar

Build: ./build-manual.sh (Media3 ExoPlayer 1.4.1, tanpa Gradle daemon)

Auto build: GitHub Actions (`.github/workflows/build-apk.yml`) menjalankan
tes logika lalu build APK setiap push ke `main`, memakai JDK 17 dan Android
SDK yang sudah terpasang di runner serta alat build yang sama
(`build-manual.sh`). Dependensi di `deps/` di-cache dan dipakai ulang;
unduh lagi hanya bila `build-manual.sh` berubah. APK hasil build tersimpan
sebagai artifact `PlayerVideo-apk`. Push tag `v*` (mis. `v1.0.11`) juga
melampirkan APK dan tar source ke GitHub Release tag itu; naikkan
`VERSION_NAME`/`VERSION_CODE` di `build-manual.sh` sebelum men-tag rilis
baru. Tanda tangan memakai `debug.keystore` yang dipulihkan dari secret
`DEBUG_KEYSTORE_B64` supaya selalu sama antar-build.

## Belum rilis

- Fase 2 refactor (perilaku sama seperti v1.0.12): `MainActivity`
  dipecah per tanggung jawab menjadi `PlayerState` (satu sumber
  kebenaran state), `LibraryStore` (Daftar Saya, riwayat, posisi),
  `PlayerController` (ExoPlayer), `ThumbnailLoader`, `PlayerUi`,
  `LibraryUi`, dan `UiKit`; format simpan Daftar Saya/Riwayat diganti
  JSON per item (judul, URL, waktu ditambahkan) dengan migrasi
  otomatis dari format lama judul-tab-URL saat pertama dibuka, data
  lama tidak hilang; tes migrasi/serialisasi baru (`./test-library.sh`)

## v1.0.12

- Fase 1 poles UI dan state: token desain satu tempat (`DesignTokens`),
  tombol ber-ripple dengan ikon vektor konsisten (`IconView`) untuk
  play/pause, mundur/maju 10 detik, kecepatan, kualitas, fullscreen, dan
  menu baris; kecepatan, loop, dan video terakhir tersimpan dan
  dipulihkan dalam keadaan jeda di posisi terakhir sesudah proses mati
  (tautan dari aplikasi lain tetap tidak autoplay); daftar tidak dibangun
  ulang bila isinya tidak berubah, cache thumbnail memori dibatasi 16 MB
  dan penanda thumbnail thread-safe; menu baris daftar (Putar, Simpan ke
  Daftar Saya, Ubah judul, Salin URL, Hapus dengan undo); indikator
  buffering berisi persen buffer dan perkiraan kecepatan unduh; tes
  logika state baru (`./test-state.sh`)

## v1.0.11

- Perbaikan audit: tautan dari aplikasi lain tidak lagi autoplay dan hanya
  URL http/https yang diterima, redirect HTTPS tidak turun ke HTTP,
  thumbnail pindah ke cache dengan batas 200 berkas, Daftar Saya dibatasi
  100, posisi video lama dibersihkan, judul berisi tab/newline tidak lagi
  merusak daftar, backup data aplikasi dimatikan, tombol ikon berlabel
  pembaca layar, tes logika judul/URL (`./test-title.sh`)

## v1.0.10

- Seekbar merah hanya bisa digeser (drag): tap/klik di seekbar tidak lagi
  melompatkan video; waktu tujuan tampil selama drag (SeekbarLogic)
- Tes logika seekbar: ./test-seekbar.sh
- Auto Pas dan fullscreen selalu fit/contain: video tampil utuh,
  tidak ada yang terpotong, sisa ruang hitam bila rasio beda

## v1.0.1

- Perbaiki crash saat dibuka: dependensi transitif AndroidX/Media3 lengkap (PoolingContainer dll)
- Penjaga crash + dialog Salin Log
- Tes regresi: python3 test-dex.py <apk>

## v1.0.2

- UI ditulis ulang bersih seperti aplikasi video asli, tanpa emoji dan tanpa dekorasi asal
- Bagian atas khusus Tambahkan URL, semua video/URL contoh dihapus
- Daftar hanya URL sendiri (Daftar Saya) dan Riwayat, dengan keadaan kosong yang jelas
- Player selalu 16:9, progress dan kontrol menempel di tepi bawah player
- Pencet video langsung autoplay landscape, ikon layar penuh digambar garis
- Error tampil di player dengan sebab dan tombol Coba lagi

## v1.0.3

- Double tap kiri/kanan hanya seek -10/+10 detik, tidak lagi berubah jadi pause:
  sentuhan ditangani di kotak player sebelum tombol, single tap ditahan selama
  jendela double tap (TouchLogic)
- Single tap tampil/sembunyi kontrol, tombol tengah play/pause
- Tes logika sentuh: ./test-touch.sh

## v1.0.4

- Miniplayer (PiP) hanya saat video benar-benar memutar dan menampilkan
  video saja: header/Tambahkan URL, daftar, kontrol, dan overlay
  disembunyikan di PiP (PipLogic)
- Keluar aplikasi tanpa video, video jeda, selesai, atau error tidak
  masuk PiP; auto-enter Android 12+ mengikuti keadaan putar
- Rasio PiP mengikuti ukuran video
- Tes logika PiP: ./test-pip.sh

## v1.0.5

- Thumbnail daftar/riwayat dari frame asli video: tangkap frame saat
  memutar (PixelCopy) dan ambil frame URL di latar belakang, cache berkas
- Tambahkan URL memakai FAB: hilang saat scroll, muncul saat berhenti,
  dialog Tempel/Simpan/Putar
- Posisi video Pas (fit) / Penuh (fill) / Crop (zoom), geser naik-turun
  dengan jari atau tombol Naik/Turun/Tengah, tersimpan
- Progress bar tipis seperti YouTube: garis 2dp, titik scrubber 10dp
- Tes: ./test-features.sh
