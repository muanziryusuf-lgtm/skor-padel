# Skor Padel

Aplikasi papan skor digital untuk pertandingan padel di HP Android (v1.22).

## Isi folder
- `src/` — kode program aplikasi (Java)
- `res/` — gambar, ikon, logo, dan suara komentator
- `voice/` — bahan rekaman suara komentator
- `test/` — tes untuk aturan hitungan skor
- `AndroidManifest.xml` — pengaturan dasar aplikasi
- `build.sh` — skrip untuk membuat file APK

## Fitur utama
- Hitungan skor padel (0, 15, 30, 40, deuce, golden point, tie-break, super tie-break)
- Pilihan 1 set, best of 3, atau best of 5
- Suara komentator, timer pertandingan, tanda servis, dan fault servis
- Tampilan khusus di TV lewat Smart View

## Catatan
- File kunci tanda tangan aplikasi (`release.jks`) dan kunci API **tidak** diunggah ke sini demi keamanan.
- Kunci API Speko di `src/com/skorpadel/app/Secrets.java` sengaja dikosongkan.
