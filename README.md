# Stayboard

Keyboard Android buatan sendiri, dibangun dari nol dengan Kotlin — terinspirasi kemulusan Gboard.

## MVP Fase 1
- Keyboard QWERTY custom (Canvas, tanpa `android.inputmethodservice.KeyboardView` yang deprecated)
- Multi-touch + slide antar tombol
- Shift, caps lock (double-tap shift), auto-capitalization
- Haptic feedback, backspace dengan auto-repeat
- Layout huruf & simbol (?123 / ABC)
- Enter cerdas (mengikuti action editor: Go/Search/Send/Done)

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

## Roadmap
- [x] Autocorrect + kamus bahasa Indonesia (on-device)
- [x] Long-press angka di baris atas
- [x] Toolbar ramping: resize keyboard, baris angka opsional, clipboard, settings
- [x] Tanpa koreksi otomatis saat spasi — kata dikomit apa adanya, saran via tap strip
- [x] Clipboard history (riwayat teks tersalin, tap untuk paste)
- [x] Key preview popup saat menekan tombol
- [x] Mode terminal (Termux): huruf dikirim langsung tanpa composing
- [ ] Gesture typing (swipe)
- [ ] Tema & key height settings
- [ ] Clipboard / emoji panel
- [ ] Model prediksi on-device (TFLite)
