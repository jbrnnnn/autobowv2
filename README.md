# Auto Bow (Fabric, Minecraft 1.21.11)

Mod client-side: menembak otomatis mob yang ada di whitelist. GUI diakses lewat **Mod Menu** (tombol Configure) atau tombol **K**.
Tombol **V** untuk menyalakan/mematikan Auto Bow (bisa diubah di Controls).

## Cara build
1. Install JDK 21 dan Gradle 9.2.1+ (atau salin folder `gradle/` + `gradlew` dari template Fabric example mod).
2. Di folder ini jalankan: `gradle build` (atau `./gradlew build`).
3. Hasil: `build/libs/autobow-1.0.0.jar` -> taruh di folder `mods` bersama **Fabric API** dan **Mod Menu**.

## Fitur
- Whitelist mob lewat GUI (ikon spawn egg, pencarian, filter Musuh/Hewan/Semua/Terpilih, tombol pilih/hapus semua).
- Menembak otomatis saat mob whitelist terlihat; berhenti saat tidak ada target. Charge yang sedang berjalan dibatalkan tanpa menembak.
- Opsi Charge Penuh atau charge minimum (3-19 tick).
- Prediksi gerakan target + balistik panah (gravitasi & drag) untuk bidikan akurat.
- Prioritas target: Paling Berbahaya / Terdekat / HP Terendah. Cek garis pandang (blok) dan lindungi teman/NPC/peliharaan.
- Peringatan bow hampir hancur (banner HUD berkedip, suara, pesan) + opsi berhenti otomatis / ganti ke bow lain sebelum hancur.
- Auto pilih bow di hotbar dan kembalikan slot semula.
- Tetap berjalan di background saat chat, inventory, atau GUI lain terbuka (bisa dimatikan di pengaturan). Charge dilindungi dari pelepasan otomatis saat ESC/chat/inventory dibuka.
- Config: `config/autobow.json`.

Catatan: fitur bidik otomatis bisa dilarang di server multiplayer. Cek aturan servernya sebelum dipakai.
