# AgentKantor — PROJECT.md

**Nama proyek:** AgentKantor
**Jenis:** APK Android multi-agent
**Stack:** Kotlin, Gradle, Jetpack Compose, GitHub Actions (build APK)
**Desain (dikunci 12 Des 2026):** 2D biasa Jetpack Compose, warna pastel mengikuti Kantor 3D, tanpa tab WebView 3D di v1.
**Status:** Perencanaan v1 dikunci 12 Des 2026. Repo sudah dibuat 12 Des 2026: https://github.com/sahonline/AgentKantor (privat).
**Koordinator:** Akun 1 (akun ini, Rin Chan)

## Yang dibangun

Aplikasi Android tempat pengguna memasukkan satu tugas, lalu 5 agent di dalam aplikasi bekerja berurutan dan hasilnya digabung jadi satu jawaban akhir.

Agent di dalam APK (bukan akun Muse):
1. **Koordinator** — menerima tugas, membagi ke agent lain, menggabungkan hasil
2. **Periset** — mencari dan merangkum informasi yang relevan
3. **Penulis / Coding** — membuat draf jawaban atau kode sesuai tugas
4. **Reviewer** — memeriksa hasil, mencari kesalahan dan kekurangan
5. **Perangkum** — membuat jawaban akhir yang rapi dan siap dipakai

Otak agent: API Gemini. API key diisi sendiri oleh pengguna di Pengaturan. Bukan token Muse.

## Fitur v1 (dikunci)

1. Input tugas + pilih mode: Riset / Coding / Konten
2. 5 agent di atas, jalan berurutan dengan status live per agent: Berjalan / Selesai / Gagal
3. Hasil akhir digabung, bisa di-copy dan disimpan ke riwayat
4. Halaman Riwayat: daftar tugas yang sudah selesai
5. Pengaturan: isi API key Gemini, pilih model
6. Halaman Akun: 5 profil tim pembangun (lihat bawah)
7. Build otomatis di GitHub Actions menjadi APK

## Fitur koneksi akun Muse (dikunci 12 Des 2026: Profil + Shortcut)

Login akun Muse beneran di dalam APK **tidak dibuat**, karena Muse tidak punya API/OAuth login untuk aplikasi pihak ketiga, menyimpan password di APK tidak aman, dan APK tetap tidak bisa membaca hasil kerja akun Muse lain.

Yang dibuat di v1:

Halaman **Akun** berisi 5 profil:
- Akun 1 — Koordinator / Arsitek
- Akun 2 — Periset / Perencana
- Akun 3 — Backend / Agent Engine
- Akun 4 — Frontend Android / UI
- Akun 5 — Tester / Integrator / Build

Tiap profil menampilkan: nama peran, email akun Muse, dan status terakhir.
Tap profil:
1. Copy prompt tugas untuk akun itu
2. Buka muse.ai di browser, tinggal paste

Tidak ada penyimpanan password Muse di APK. Tidak ada login WebView Muse di v1.

## Yang TIDAK masuk v1

- Login 5 akun Muse di dalam APK
- Otomasi WhatsApp
- Upload YouTube
- Agent yang berjalan paralel penuh dan bisa diedit bebas (v2)

## Tim pembangun (5 akun Muse)

Pembagian lengkap: `Pembagian-Tugas-5-Akun-Muse.md`

- Akun 1 — Koordinator / Arsitek (akun ini). Jangan dipakai coding berat, token akun ini sudah 97% batas mingguan gratis, reset 16 Des 00.35 WITA.
- Akun 2 — Periset / Perencana / Spesifikasi. Hasil: `docs/spesifikasi-agent.md`, `docs/fitur-v1.md`
- Akun 3 — Backend / Agent Engine. Hasil: kode di `app/src/main/java/.../agent/`
- Akun 4 — Frontend Android / UI Jetpack Compose. Hasil: kode di `app/src/main/java/.../ui/`
- Akun 5 — Tester / Integrator / Build & Dokumen. Hasil: laporan tes, APK GitHub, `README.md`

## Cara kumpul (tempat kerja bersama)

5 akun Muse tidak bisa chat satu sama lain dan tidak bisa melihat file akun lain. Tempat kumpulnya adalah repo GitHub ini.

Alur:
1. Akun 2 tulis spesifikasi di `docs/`, push ke GitHub
2. Rizki teruskan ringkasan + link ke Akun 3
3. Akun 3 push kode agent, Rizki teruskan ke Akun 4
4. Akun 4 push UI, Rizki teruskan ke Akun 5
5. Akun 5 tes, lapor ke Akun 1
6. Akun 1 gabung, update status di file ini

Aturan: 1 tugas = 1 chat baru. Jangan kirim ulang seluruh codebase, kirim hanya file yang diubah + ringkasan. Setiap selesai tugas pakai format Serah Terima.

## Struktur repo yang direncanakan

```
AgentKantor/
  PROJECT.md
  README.md
  docs/
    spesifikasi-agent.md
    fitur-v1.md
  app/
    src/main/java/.../agent/
    src/main/java/.../ui/
  .github/workflows/
    build-apk.yml
```

## Ruang visual tim

Space `kantor-5-agent` (Kantor 5 Agent) adalah kantor virtual 3D tim ini, dari model kantor 3D Thia Mmtda. Itu hanya visualisasi, bukan sistem yang menjalankan agent.

## Langkah berikutnya

1. Buat repo GitHub `AgentKantor` (Akun 1)
2. Akun 2 tulis spesifikasi agent dan fitur v1 di `docs/`
3. Akun 3 buat orchestrator + 1 agent dulu
4. Akun 4 buat UI dengan data dummy, sambung setelah interface Akun 3 siap
5. Akun 5 tes gabungan dan pastikan build GitHub jadi APK
