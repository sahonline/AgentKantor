# AgentKantor — Fitur v1

**Status:** Usulan spesifikasi Akun 2 untuk dikunci/ditinjau Akun 1 (Koordinator)  
**Tanggal:** 12 Desember 2026  
**Acuan:** `PROJECT.md` dan `docs/spesifikasi-agent.md`  
**Platform:** APK Android — Kotlin, Gradle, Jetpack Compose, build di GitHub Actions  
**Desain:** 2D biasa, warna pastel, tanpa tab WebView 3D di v1

Dokumen ini merinci fitur v1 yang sudah dikunci Akun 1. Dokumen ini tidak menambah login Muse, agent paralel, atau arsitektur baru.

---

## 1. Tujuan v1

Pengguna memasukkan satu tugas, memilih mode, lalu melihat 5 agent bekerja berurutan sampai menghasilkan satu jawaban akhir yang rapi, dapat di-copy, dan tersimpan di riwayat.

Agent di dalam APK:

1. Koordinator
2. Periset
3. Penulis / Coding
4. Reviewer
5. Perangkum

Otak agent adalah API Gemini dengan API key milik pengguna sendiri.

---

## 2. Daftar fitur v1

### 2.1 Wajib ada (must-have)

| No | Fitur | Rincian minimum |
|---:|---|---|
| 1 | Input tugas | Kolom teks multi-baris, placeholder contoh tugas, hitungan karakter, batas 20.000 karakter |
| 2 | Pilih mode | Riset, Coding, Konten; satu mode aktif; mode terakhir diingat |
| 3 | Tombol mulai | Nonaktif bila tugas kosong; bila API key kosong, arahkan ke Pengaturan |
| 4 | Pipeline 5 agent | Berurutan: Koordinator -> Periset -> Penulis/Coding -> Reviewer -> Perangkum |
| 5 | Status live per agent | Menunggu, Berjalan, Selesai, Gagal; selalu berupa teks, bukan hanya warna |
| 6 | Lihat output tiap agent | Pengguna dapat membuka hasil agent yang sudah selesai tanpa menunggu seluruh pipeline |
| 7 | Batalkan proses | Menghentikan pipeline dan mempertahankan output yang sudah selesai |
| 8 | Ulangi agent gagal | Mengulang dari agent yang gagal, bukan dari awal |
| 9 | Hasil akhir Markdown | Judul, isi, catatan asumsi/perlu verifikasi bila relevan |
| 10 | Copy hasil | Satu tombol menyalin hasil akhir; ada umpan balik "Hasil disalin" |
| 11 | Riwayat lokal | Daftar tugas selesai/gagal yang pernah dijalankan, dapat dibuka lagi |
| 12 | Pengaturan API key | Isi, simpan, tampil tersamar, hapus API key Gemini |
| 13 | Pengaturan model | Pilih model Gemini dari daftar; model tersimpan di perangkat |
| 14 | Tes koneksi | Memeriksa API key + model terpilih dengan request seminimal mungkin |
| 15 | Halaman Akun | 5 profil tim pembangun + copy prompt + buka muse.ai |
| 16 | Pesan error yang jelas | API key salah, model tidak tersedia, kuota/rate limit, tidak ada internet, timeout |
| 17 | Build APK otomatis | GitHub Actions menghasilkan APK debug yang dapat diunduh sebagai artifact |

### 2.2 Boleh ada bila waktu cukup (should-have)

| Fitur | Catatan |
|---|---|
| Contoh tugas siap tap | Satu contoh untuk tiap mode agar pengguna baru cepat mencoba |
| Bagikan hasil | Share sheet Android untuk hasil akhir |
| Hapus satu riwayat | Dengan konfirmasi |
| Hapus semua riwayat | Dengan konfirmasi; tidak menghapus API key |
| Tampilkan durasi tiap agent | Membantu pengguna dan tester melihat agent paling lama |
| Tampilkan pemakaian token | Hanya bila metadata dari API tersedia; beri label perkiraan bila tidak presisi |
| Mode gelap mengikuti sistem | Warna pastel tetap terbaca di mode terang/gelap |

Fitur should-have tidak boleh menunda must-have.

### 2.3 Tidak masuk v1

Sesuai keputusan Akun 1 dan batasan turunan yang perlu ditegaskan:

- login akun Muse di dalam APK;
- menyimpan password/token Muse;
- membaca hasil kerja akun Muse lain secara otomatis;
- tab WebView kantor 3D;
- agent berjalan paralel penuh;
- agent yang dapat diedit bebas oleh pengguna;
- menambah/menghapus agent;
- loop revisi otomatis tanpa batas;
- browsing/pencarian web live oleh Periset;
- menjalankan kode hasil mode Coding di dalam APK;
- otomasi WhatsApp;
- upload YouTube;
- sinkronisasi cloud/riwayat antar-perangkat;
- akun pengguna AgentKantor sendiri.

Jika salah satu fitur di atas ingin dimasukkan, perlu keputusan baru dari Akun 1.

---

## 3. Struktur halaman

Navigasi utama v1 cukup 4 tujuan:

1. **Tugas** — input tugas, mode, proses agent, hasil akhir
2. **Riwayat** — daftar pekerjaan sebelumnya
3. **Akun** — profil + shortcut 5 akun pembangun
4. **Pengaturan** — API key dan model Gemini

Navigasi dapat berupa bottom navigation pastel. Layar Proses dan Hasil dapat menjadi bagian dari alur halaman Tugas agar pengguna tidak kehilangan konteks.

### 3.1 Halaman Tugas

Elemen minimum:

- judul aplikasi "AgentKantor";
- pilihan mode: Riset / Coding / Konten;
- kolom tugas multi-baris;
- contoh placeholder berubah mengikuti mode;
- hitungan karakter dan batas maksimum;
- tombol utama **Jalankan 5 Agent**;
- peringatan kecil bila API key belum diisi: "Isi API key Gemini di Pengaturan untuk mulai" + tombol ke Pengaturan;
- setelah proses mulai: daftar 5 kartu agent dengan status live;
- tombol **Batalkan** selama proses berjalan;
- area hasil akhir setelah Perangkum selesai;
- tombol **Copy Hasil** dan **Tugas Baru**.

Kartu agent minimum berisi:

- nomor urutan;
- nama agent;
- tugas singkat agent;
- status teks;
- indikator loading saat berjalan;
- tombol/area tap untuk melihat output bila sudah selesai;
- pesan error singkat dan tombol ulangi bila gagal.

### 3.2 Halaman Riwayat

Elemen minimum:

- daftar riwayat terbaru di atas;
- tiap item: judul tugas, mode, tanggal/waktu, status keseluruhan, model yang dipakai;
- tap item membuka detail: tugas asli, status/output tiap agent, hasil akhir, tombol copy;
- keadaan kosong: teks "Belum ada riwayat" + tombol membuat tugas;
- riwayat hanya disimpan lokal di perangkat;
- API key tidak pernah masuk riwayat.

Judul riwayat diambil dari `judul_tugas` Koordinator. Bila Koordinator gagal sebelum memberi judul, gunakan potongan awal tugas pengguna.

### 3.3 Halaman Pengaturan

Elemen minimum:

- kolom API key Gemini dengan tampil/sembunyi dan bentuk tersamar setelah tersimpan;
- tombol **Simpan API Key**;
- tombol **Hapus API Key** dengan konfirmasi;
- pilihan model Gemini;
- tombol **Tes Koneksi**;
- hasil tes: berhasil/gagal + alasan singkat;
- penjelasan singkat:
  - API key diisi sendiri oleh pengguna;
  - key disimpan terenkripsi di perangkat;
  - pemakaian mengikuti kuota/biaya akun Gemini pengguna;
  - jangan membagikan API key ke orang lain.

Pilihan model awal:

| Label | Model ID |
|---|---|
| Gemini 3.8 Flash — rekomendasi | `gemini-3.8-flash` |
| Gemini 3.6 Flash | `gemini-3.6-flash` |
| Gemini 3.5 Flash-Lite — lebih ringan | `gemini-3.5-flash-lite` |
| Gemini 2.5 Flash — fallback | `gemini-2.5-flash` |

Daftar ini harus mudah diperbarui oleh Akun 3/Akun 5 bila Google mengubah ketersediaan model. Aplikasi tidak mengganti model diam-diam saat model terpilih gagal.

### 3.4 Halaman Akun — Profil + Shortcut

Halaman Akun **bukan** halaman login. Halaman ini menampilkan 5 profil tim pembangun:

| Profil | Peran | Aksi |
|---|---|---|
| Akun 1 | Koordinator / Arsitek | Copy prompt + buka muse.ai |
| Akun 2 | Periset / Perencana / Spesifikasi | Copy prompt + buka muse.ai |
| Akun 3 | Backend / Agent Engine | Copy prompt + buka muse.ai |
| Akun 4 | Frontend Android / UI | Copy prompt + buka muse.ai |
| Akun 5 | Tester / Integrator / Build | Copy prompt + buka muse.ai |

Tiap kartu profil minimum berisi:

- nama peran;
- email akun Muse bila sudah disediakan Rizki/Akun 1;
- status terakhir yang diisi manual dalam data aplikasi;
- tombol **Copy Prompt**;
- tombol **Buka Muse**.

Perilaku yang dikunci:

1. Tap profil/tombol copy menyalin prompt tugas untuk akun tersebut.
2. Tombol buka membuka `https://muse.ai` di browser perangkat.
3. Pengguna paste prompt secara manual di browser.
4. Tidak ada kolom password Muse.
5. Tidak ada WebView login Muse.
6. Tidak ada klaim aplikasi dapat membaca chat/hasil akun Muse lain.

Agar tidak mengejutkan pengguna, copy dan buka browser sebaiknya menjadi dua tombol terpisah. Setelah copy berhasil, tampilkan pesan "Prompt Akun X disalin".

Prompt shortcut tiap akun harus menyebut:

- peran akun;
- repo `https://github.com/sahonline/AgentKantor`;
- file acuan yang harus dibaca;
- tugas akun tersebut;
- larangan mengubah arsitektur tanpa izin Akun 1;
- format Serah Terima.

Isi prompt final dapat disiapkan Akun 1/Akun 5 agar status tugas selalu mutakhir. Akun 4 cukup menyediakan tempat data prompt yang mudah diperbarui.

---

## 4. Alur pakai utama

### 4.1 Alur pertama kali

1. Pengguna membuka AgentKantor.
2. Pengguna membuka Pengaturan.
3. Pengguna mengisi API key Gemini miliknya.
4. Pengguna memilih model, default rekomendasi Gemini 3.8 Flash.
5. Pengguna menekan **Tes Koneksi**.
6. Bila berhasil, pengguna kembali ke halaman Tugas.
7. Pengguna memilih mode dan menulis tugas.
8. Pengguna menekan **Jalankan 5 Agent**.
9. Aplikasi menjalankan agent berurutan dan memperbarui status live.
10. Hasil akhir muncul, dapat di-copy, dan otomatis tersimpan ke riwayat.

### 4.2 Alur tugas normal

```text
Pengguna kirim tugas
  -> Koordinator membuat brief dan kriteria hasil
  -> Periset menyusun konteks, asumsi, risiko
  -> Penulis/Coding membuat draf
  -> Reviewer memeriksa dan memberi koreksi
  -> Perangkum menerapkan koreksi dan membuat hasil akhir
  -> Pengguna copy hasil / membuka riwayat
```

Selama proses:

- agent yang belum mulai berstatus Menunggu;
- tepat satu agent berstatus Berjalan pada satu waktu;
- agent selesai dapat dibuka outputnya;
- tombol Jalankan nonaktif agar tidak ada dua pipeline bersamaan;
- pengguna dapat membatalkan proses.

### 4.3 Alur bila agent gagal

1. Pipeline berhenti di agent yang gagal.
2. Output agent sebelumnya tetap terlihat.
3. Aplikasi menampilkan alasan singkat dan tindakan yang disarankan.
4. Pengguna memilih:
   - **Ulangi agent ini**, atau
   - **Lanjut tanpa agent ini** khusus Periset/Reviewer, atau
   - **Batalkan tugas**.
5. Bila Reviewer dilewati, hasil akhir diberi label **Belum direview**.
6. Bila Periset dilewati, hasil akhir diberi catatan **Tanpa tahap riset**.
7. Bila Perangkum gagal, draf Penulis/Coding tetap dapat di-copy sebagai hasil sementara.

### 4.4 Alur shortcut akun pembangun

1. Pengguna membuka halaman Akun.
2. Pengguna memilih profil, misalnya Akun 3.
3. Pengguna menekan **Copy Prompt**.
4. Aplikasi menyalin prompt dan menampilkan konfirmasi.
5. Pengguna menekan **Buka Muse**.
6. Browser membuka `muse.ai`.
7. Pengguna login sendiri di browser bila diperlukan dan paste prompt.

AgentKantor tidak ikut campur dalam login browser tersebut.

---

## 5. Contoh alur pakai per mode

Contoh berikut adalah contoh perilaku yang diharapkan, bukan janji isi jawaban model selalu sama persis.

## 5.1 Mode Riset

### Input pengguna

> Bandingkan kelebihan dan kekurangan memakai API Gemini langsung dari APK Android dibanding memakai server perantara untuk aplikasi multi-agent kecil. Beri rekomendasi untuk v1.

### Agent yang jalan

1. **Koordinator**  
   Menentukan tujuan: perbandingan dua pendekatan + rekomendasi v1. Kriteria: bahas keamanan API key, biaya, kompleksitas, latency, dan kemudahan rilis.

2. **Periset**  
   Menyusun konteks: BYOK, risiko key di perangkat, kebutuhan server, rate limit, biaya operasional, dan hal yang perlu verifikasi. Tidak mengarang sumber.

3. **Penulis/Coding**  
   Membuat draf tabel perbandingan dan rekomendasi.

4. **Reviewer**  
   Memeriksa klaim keamanan yang terlalu mutlak, memastikan rekomendasi sesuai skala v1, dan meminta catatan risiko.

5. **Perangkum**  
   Menghasilkan jawaban final: ringkasan rekomendasi, tabel, alasan, risiko, dan langkah berikutnya.

### Bentuk hasil akhir

```markdown
# API Langsung vs Server Perantara untuk AgentKantor v1

## Rekomendasi singkat
...

## Perbandingan
| Aspek | API langsung dari APK | Server perantara |
|---|---|---|
| Keamanan key | ... | ... |
| Kompleksitas | ... | ... |
| Biaya | ... | ... |

## Risiko dan catatan
- ...

## Langkah berikutnya
- ...
```

## 5.2 Mode Coding

### Input pengguna

> Buat fungsi Kotlin untuk memvalidasi API key tidak kosong dan mengubah pesan error Gemini menjadi pesan Bahasa Indonesia yang ramah pengguna. Sertakan contoh pemakaian dan cara tes.

### Agent yang jalan

1. **Koordinator**  
   Menetapkan output: fungsi Kotlin, pemetaan error, contoh pakai, tes manual/unit.

2. **Periset**  
   Menyusun kebutuhan: error kosong, 400, 401/403, 404 model, 429, 5xx, timeout, dan aturan tidak menampilkan API key.

3. **Penulis/Coding**  
   Membuat draf kode Kotlin dan penjelasan integrasi.

4. **Reviewer**  
   Memeriksa edge case, kebocoran key di pesan error, dan kelengkapan kategori error.

5. **Perangkum**  
   Menghasilkan solusi final yang rapi, kode lengkap, contoh pemakaian, dan langkah tes.

### Bentuk hasil akhir

```markdown
# Validasi API Key dan Pemetaan Error Gemini

## Ringkasan pendekatan
...

## Kode Kotlin
...

## Contoh pemakaian
...

## Cara tes
1. API key kosong -> ...
2. API key salah -> ...
3. Model tidak ditemukan -> ...

## Batasan
- Kode belum dijalankan di dalam AgentKantor.
```

Catatan: mode Coding menghasilkan kode/teks. AgentKantor v1 tidak menjalankan kode tersebut.

## 5.3 Mode Konten

### Input pengguna

> Buat naskah Shorts 45 detik tentang kenapa aplikasi multi-agent terasa seperti punya tim kecil. Gaya santai Bahasa Indonesia, ada hook 3 detik pertama dan CTA di akhir.

### Agent yang jalan

1. **Koordinator**  
   Menetapkan format: hook, isi, CTA, estimasi durasi, gaya santai.

2. **Periset**  
   Menyusun sudut cerita, audiens, contoh analogi kantor, dan hal yang perlu dihindari.

3. **Penulis/Coding**  
   Membuat draf naskah per bagian waktu.

4. **Reviewer**  
   Memeriksa hook, kepadatan kata untuk 45 detik, alur, dan CTA.

5. **Perangkum**  
   Menghasilkan naskah siap baca, dipisah dari catatan produksi.

### Bentuk hasil akhir

```markdown
# Naskah Shorts: Tim Kecil di Dalam HP

## Naskah siap baca
[0–3 detik] ...
[3–35 detik] ...
[35–45 detik] ...

## Catatan produksi
- Teks layar: ...
- Visual: ...
- CTA: ...
```

---

## 6. Aturan pengalaman pengguna

1. Pengguna selalu tahu agent mana yang sedang berjalan.
2. Tidak ada loading tanpa penjelasan lebih dari beberapa detik; status agent harus terlihat.
3. Error ditulis dalam Bahasa Indonesia sederhana, dengan tindakan berikutnya.
4. Pesan error tidak menampilkan API key, header request, atau stack trace mentah.
5. Tombol utama tidak dapat ditekan dua kali untuk memulai pipeline ganda.
6. Hasil akhir mudah di-copy dalam satu tap.
7. Riwayat tidak hilang hanya karena aplikasi ditutup.
8. Menghapus API key tidak menghapus riwayat.
9. Menghapus riwayat tidak menghapus API key.
10. Warna pastel tidak mengurangi kontras teks. Status memakai teks + ikon.
11. Aplikasi tetap dapat dibuka dan riwayat tetap dapat dibaca tanpa internet; hanya menjalankan agent dan tes koneksi yang membutuhkan internet.

---

## 7. Data yang disimpan lokal

| Data | Disimpan? | Catatan |
|---|---|---|
| API key Gemini | Ya, terenkripsi | Dilindungi Android Keystore; tidak masuk riwayat/log |
| Model terpilih | Ya | ID model saja |
| Mode terakhir | Ya | Untuk kenyamanan |
| Tugas pengguna | Ya, di riwayat | Lokal di perangkat |
| Output tiap agent | Ya, di riwayat | Agar detail proses dapat dibuka lagi |
| Hasil akhir | Ya, di riwayat | Dapat di-copy ulang |
| Email/status profil pembangun | Ya, data statis aplikasi | Diisi dari keputusan Rizki/Akun 1 |
| Password Muse | Tidak | Dilarang |
| Token Muse | Tidak | Dilarang |

---

## 8. Kriteria penerimaan v1

v1 dianggap siap dites Akun 5 bila semua poin berikut terpenuhi:

### Fungsi utama

- [ ] Pengguna dapat memilih mode Riset, Coding, dan Konten.
- [ ] Tugas kosong tidak dapat dijalankan.
- [ ] Tugas lebih dari 20.000 karakter ditolak dengan pesan jelas.
- [ ] Tanpa API key, pengguna diarahkan ke Pengaturan.
- [ ] Dengan API key dan model valid, 5 agent berjalan berurutan.
- [ ] Tepat satu agent berstatus Berjalan pada satu waktu.
- [ ] Output tiap agent dapat dibuka setelah agent selesai.
- [ ] Hasil akhir muncul setelah Perangkum selesai.
- [ ] Hasil akhir dapat di-copy.
- [ ] Tugas tersimpan dan dapat dibuka dari Riwayat.

### Error dan pemulihan

- [ ] API key salah menghasilkan pesan yang benar dan tidak crash.
- [ ] Model tidak tersedia menghasilkan pesan untuk mengganti model.
- [ ] Tidak ada internet menghasilkan pesan jaringan yang jelas.
- [ ] Rate limit/kuota menghasilkan pesan kuota/rate limit.
- [ ] Agent gagal dapat diulang tanpa mengulang agent sebelumnya.
- [ ] Periset/Reviewer yang dilewati memberi label/catatan pada hasil.
- [ ] Tombol Batal menghentikan pipeline dan mempertahankan output selesai.

### Pengaturan dan akun

- [ ] API key tampil tersamar setelah disimpan.
- [ ] API key dapat dihapus.
- [ ] Model terpilih tetap tersimpan setelah aplikasi dibuka ulang.
- [ ] Tes koneksi memberi hasil berhasil/gagal yang jelas.
- [ ] Halaman Akun menampilkan 5 profil pembangun.
- [ ] Copy Prompt menyalin prompt akun yang benar.
- [ ] Buka Muse membuka `muse.ai` di browser.
- [ ] Tidak ada kolom password/login Muse di APK.

### Build dan desain

- [ ] UI 2D Jetpack Compose dengan warna pastel.
- [ ] Tidak ada tab WebView 3D.
- [ ] Teks status agent terbaca dan tidak hanya mengandalkan warna.
- [ ] Push ke branch `main` memicu GitHub Actions.
- [ ] GitHub Actions menghasilkan artifact APK debug.
- [ ] APK hasil build dapat dipasang dan dibuka di perangkat/emulator Android.

---

## 9. Urutan implementasi yang disarankan

Urutan ini mengikuti pembagian tim di `PROJECT.md` dan tidak mengubah arsitektur:

1. **Akun 2** — spesifikasi agent dan fitur v1 ini.
2. **Akun 3** — kontrak data, klien Gemini, orchestrator berurutan, penanganan error/retry, penyimpanan aman API key dan riwayat.
3. **Akun 4** — UI Compose pastel: Tugas, Proses/Hasil, Riwayat, Akun, Pengaturan; awalnya boleh memakai data dummy sesuai kontrak Akun 3.
4. **Akun 5** — integrasi, tes 3 mode, tes error, verifikasi GitHub Actions dan APK.
5. **Akun 1** — meninjau hasil, mengunci perubahan, memperbarui status `PROJECT.md`.

---

## 10. Keputusan terbuka untuk Akun 1

Hal berikut belum dikunci di `PROJECT.md` dan tidak diputuskan sepihak oleh Akun 2:

1. Email masing-masing dari 5 akun Muse yang akan ditampilkan di halaman Akun.
2. Status terakhir tiap akun pembangun yang akan ditampilkan.
3. Isi prompt shortcut final tiap akun.
4. Apakah riwayat gagal/dibatalkan ikut disimpan, atau hanya tugas selesai. Rekomendasi Akun 2: simpan juga yang gagal/dibatalkan agar mudah diulang dan dites.
5. Apakah tombol Bagikan hasil masuk v1 atau v1.1. Rekomendasi Akun 2: v1.1 bila mengganggu jadwal.
6. Nama package Android dan identitas visual final aplikasi.

Keputusan terbuka ini tidak menghalangi Akun 3 memulai agent engine dan Akun 4 memulai UI dengan data contoh.
