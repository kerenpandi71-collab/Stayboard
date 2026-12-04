# Stayboard

Keyboard Android buatan sendiri, dibangun dari nol dengan Kotlin — terinspirasi tampilan dan kemulusan Gboard.

## Fitur
**Tampilan ala Gboard**
- Tombol membulat dengan bayangan halus, tombol fungsi berwarna beda, tombol Enter aksen biru
- Tema terang, gelap, ikuti sistem, plus warna dinamis Material You (Android 12+)
- Pilihan batas tombol (on/off), baris angka, dan tinggi tombol 80–130%
- Toolbar atas: emoji, papan klip, ganti tema, pengaturan, sembunyikan keyboard

**Mengetik**
- Keyboard digambar dengan Canvas (tanpa `KeyboardView` yang deprecated)
- Multi-touch, rollover cepat, dan slide antar tombol
- Preview huruf saat ditekan, angka kecil di baris atas
- Tekan lama untuk angka & huruf beraksen (é, ñ, ü, …) dan simbol alternatif (€, £, ¿, …)
- Shift, caps lock (ketuk shift dua kali), kapitalisasi otomatis
- Geser spasi untuk memindah kursor, tekan lama spasi untuk ganti keyboard
- Backspace auto-repeat, ditahan lama menghapus per kata
- Geser backspace ke kiri untuk memilih lalu menghapus beberapa kata sekaligus
- Spasi dua kali jadi titik
- Enter cerdas (Go / Search / Send / Next / Done)
- Layout huruf, simbol (?123), simbol lanjutan (=\<), dan numpad otomatis untuk kolom angka/telepon

**Saran kata, autocorrect & prediksi**
- Kamus ±55 ribu kata Indonesia + Inggris (termasuk kata gaul chat seperti wkwk, otw, mager)
- 3 saran di atas keyboard, saran utama di tengah
- Autocorrect saat menekan spasi/tanda baca, memperhitungkan tombol yang bersebelahan
  (kata asli ditampilkan dalam tanda kutip; tekan backspace sekali untuk membatalkan koreksi)
- Prediksi kata berikutnya setelah spasi, makin pintar karena belajar pasangan kata yang kamu ketik
- Kata baru dianggap dikenal setelah diketik 2 kali atau dipilih dari saran
- Otomatis mati di kolom password, email, dan URL

**Gesture typing**
- Geser jari melewati huruf-huruf untuk mengetik satu kata, dengan jejak garis seperti Gboard
- Spasi otomatis di antara kata gesture, kata alternatif muncul di baris saran
- Backspace menghapus satu kata gesture sekaligus

**Panel**
- Emoji dengan kategori dan riwayat terakhir dipakai
- Papan klip: riwayat teks yang disalin, ketuk untuk tempel, tekan lama untuk hapus

## Build
```bash
./gradlew assembleDebug
```
APK debug akan tersedia di `app/build/outputs/apk/debug/`.

Setiap push/PR juga dibangun otomatis oleh GitHub Actions — unduh APK dari tab **Actions → CI → Artifacts**.

## Instalasi
1. Install APK debug.
2. Buka app → **Aktifkan Stayboard** (Settings → System → Languages & input).
3. Set Stayboard sebagai keyboard default.

## Kamus
`app/src/main/assets/dict.tsv` dibangun dengan `tools/build_dict.py` dari
[FrequencyWords](https://github.com/hermitdave/FrequencyWords) (MIT, data OpenSubtitles 2018).

## Roadmap
- [x] Tema & key height settings
- [x] Clipboard / emoji panel
- [x] Saran kata + belajar kata
- [x] Autocorrect + kamus Indonesia/Inggris
- [x] Prediksi kata berikutnya
- [x] Gesture typing (swipe)
- [ ] Input suara
- [ ] Model prediksi on-device (TFLite)
