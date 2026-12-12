# AgentKantor — Spesifikasi Agent v1

**Status:** Usulan spesifikasi Akun 2 untuk dikunci/ditinjau Akun 1 (Koordinator)  
**Tanggal:** 12 Desember 2026  
**Acuan:** `PROJECT.md` di repo `sahonline/AgentKantor`  
**Stack yang dikunci:** Kotlin, Gradle, Jetpack Compose, build APK di GitHub Actions  
**Desain yang dikunci:** 2D biasa Jetpack Compose, warna pastel, tanpa tab WebView 3D di v1

Dokumen ini hanya spesifikasi. Dokumen ini tidak mengubah arsitektur yang sudah dikunci Akun 1 dan tidak berisi kode aplikasi.

---

## 1. Ringkasan keputusan yang tidak diubah

1. Di dalam APK ada tepat 5 agent:
   1. Koordinator
   2. Periset
   3. Penulis / Coding
   4. Reviewer
   5. Perangkum
2. Agent berjalan **berurutan**, bukan paralel penuh.
3. Otak agent adalah **API Gemini**.
4. API key Gemini diisi sendiri oleh pengguna di halaman Pengaturan.
5. Tidak ada login akun Muse di dalam APK.
6. Halaman Akun hanya berisi profil 5 akun pembangun dan shortcut copy prompt + buka `muse.ai`.
7. Mode tugas v1: **Riset**, **Coding**, dan **Konten**.
8. Status live tiap agent: **Menunggu**, **Berjalan**, **Selesai**, atau **Gagal**. Tiga status terakhir adalah status minimum yang dikunci; `Menunggu` dipakai sebelum agent mulai.
9. Hasil akhir dapat di-copy dan disimpan ke riwayat lokal.

---

## 2. Hasil riset pola multi-agent

### 2.1 Pola yang dipilih untuk v1

AgentKantor v1 memakai gabungan tiga pola sederhana:

1. **Prompt chaining / sequential pipeline**  
   Output satu agent menjadi input agent berikutnya. Urutannya tetap sehingga mudah dites, mudah ditampilkan statusnya, dan mudah diulang dari agent yang gagal.

2. **Orchestrator–workers versi sederhana**  
   Koordinator membuat brief dan rencana kerja. Setelah itu, alur perpindahan antar-agent dikendalikan oleh logika aplikasi yang deterministik, bukan oleh keputusan bebas model. Ini penting agar agent tidak melompat urutan, mengulang tanpa batas, atau memanggil agent tambahan di luar 5 agent v1.

3. **Evaluator satu putaran**  
   Reviewer memeriksa draf Penulis/Coding. Perangkum wajib memasukkan koreksi Reviewer yang valid ke hasil akhir. Di v1 tidak ada loop revisi otomatis tanpa batas. Loop `Penulis -> Reviewer -> Penulis` dapat dipertimbangkan di v2 setelah ada batas putaran, batas biaya, dan kriteria berhenti yang jelas.

Alur resmi v1:

```text
Tugas pengguna + mode
        |
        v
1. Koordinator  -> brief, tujuan, kriteria hasil, rencana
        |
        v
2. Periset      -> fakta/konteks, asumsi, risiko, hal yang belum diketahui
        |
        v
3. Penulis/Coding -> draf jawaban, konten, atau kode
        |
        v
4. Reviewer     -> temuan, koreksi, penilaian kesiapan
        |
        v
5. Perangkum    -> hasil akhir siap copy/simpan
```

### 2.2 Kenapa bukan paralel di v1

Paralel memang dapat mempercepat tugas yang subtugasnya benar-benar independen, tetapi untuk v1 risikonya lebih besar daripada manfaatnya:

- hasil antar-agent bisa tumpang tindih atau bertentangan;
- penggabungan hasil menjadi lebih sulit;
- pemakaian kuota API naik bersamaan dan lebih mudah terkena rate limit;
- status dan penanganan gagal lebih rumit;
- tugas Riset, Coding, dan Konten pada dasarnya mempunyai urutan alami: pahami -> kumpulkan konteks -> buat draf -> periksa -> rapikan.

Karena itu v1 memakai satu jalur berurutan. Ini juga sesuai keputusan Akun 1.

### 2.3 Prinsip kontrak antar-agent

Setiap agent harus mempunyai kontrak yang jelas:

- satu tanggung jawab utama;
- input yang dibatasi, bukan seluruh riwayat tanpa seleksi;
- output terstruktur atau berformat tetap;
- batas token output;
- status berhasil/gagal yang dapat ditampilkan UI;
- tidak mengklaim kemampuan yang tidak dimiliki v1, misalnya browsing web live, menjalankan kode, membuka file pengguna, atau login ke layanan lain.

Agent berikutnya hanya menerima konteks yang relevan:

| Agent penerima | Konteks yang diterima |
|---|---|
| Koordinator | Tugas asli pengguna + mode |
| Periset | Tugas asli + brief Koordinator |
| Penulis/Coding | Tugas asli + brief Koordinator + hasil Periset |
| Reviewer | Tugas asli + brief + ringkasan riset + draf Penulis/Coding |
| Perangkum | Tugas asli + brief + draf + koreksi Reviewer |

Tugas asli selalu disertakan agar agent tidak kehilangan maksud awal pengguna. Namun, output agent sebelumnya yang terlalu panjang harus diringkas/dipotong oleh aplikasi sebelum dikirim lagi, dengan tanda jelas bahwa ada bagian yang dipotong.

### 2.4 Batasan penting Periset v1

Di v1, Periset **bukan browser** dan tidak mempunyai alat pencarian web yang dikunci dalam `PROJECT.md`. Karena itu:

- Periset menyusun konteks dari pengetahuan model dan informasi yang diberikan pengguna;
- Periset tidak boleh mengarang URL, kutipan, statistik, tanggal, harga, atau sumber;
- informasi yang mungkin berubah harus ditandai sebagai **perlu verifikasi**;
- jika pengguna memberikan teks, data, atau kutipan di dalam tugas, Periset boleh mengolahnya dan menyebutnya sebagai informasi dari pengguna;
- hasil mode Riset harus membedakan **fakta yang relatif stabil**, **asumsi**, dan **hal yang belum diketahui**.

Jika pencarian web ingin ditambahkan, itu keputusan arsitektur/fitur baru untuk Akun 1, bukan tambahan diam-diam di v1.

---

## 3. Spesifikasi umum semua agent

### 3.1 Input bersama

Setiap pemanggilan agent menerima konteks bersama berikut:

| Field | Isi | Catatan |
|---|---|---|
| `task_id` | ID unik satu pekerjaan | Dibuat aplikasi |
| `mode` | `RISET`, `CODING`, atau `KONTEN` | Dipilih pengguna |
| `user_task` | Tugas asli pengguna | Tidak diubah maknanya oleh aplikasi |
| `language` | Bahasa utama hasil | Default mengikuti bahasa tugas; default aplikasi Bahasa Indonesia |
| `previous_outputs` | Output agent sebelumnya yang relevan | Dibatasi sesuai tabel konteks |
| `model_id` | Model Gemini pilihan pengguna | Dari Pengaturan |
| `created_at` | Waktu tugas dibuat | Untuk riwayat dan urutan proses |

API key **tidak pernah** dimasukkan ke prompt, output agent, riwayat, log, atau pesan error yang ditampilkan.

### 3.2 Status agent

| Status | Arti | Tampilan minimum |
|---|---|---|
| `MENUNGGU` | Belum giliran | Ikon netral + teks "Menunggu" |
| `BERJALAN` | Request sedang diproses | Indikator loading + teks "Berjalan" |
| `SELESAI` | Output valid diterima | Ikon centang + teks "Selesai" |
| `GAGAL` | Request/parsing gagal atau dibatalkan | Ikon peringatan + teks "Gagal" + alasan singkat |
| `DILEWATI` | Opsional, hanya jika pengguna memilih lanjut tanpa agent tertentu setelah gagal | Teks "Dilewati" |

Status tidak boleh hanya dibedakan dengan warna; selalu ada teks agar mudah dipahami.

### 3.3 Aturan output

1. Koordinator, Periset, dan Reviewer menghasilkan **JSON terstruktur** agar aplikasi dapat memvalidasi field penting.
2. Penulis/Coding dan Perangkum menghasilkan **Markdown** agar hasil akhir nyaman dibaca dan di-copy.
3. Jika JSON tidak valid, aplikasi menganggap agent gagal parsing. Aplikasi tidak boleh menebak-nebak isi field yang hilang.
4. Output kosong dianggap gagal.
5. Output yang terpotong karena batas token harus ditandai gagal atau tidak lengkap; tidak boleh diam-diam dianggap hasil final.
6. Agent tidak boleh menampilkan instruksi sistem, API key, atau data rahasia lain.
7. Agent tidak boleh mengaku sudah menjalankan kode, membuka internet, mengirim pesan, atau mengubah file jika kemampuan itu tidak ada di v1.

### 3.4 Bahasa dan gaya

- Ikuti bahasa tugas pengguna. Jika tugas Bahasa Indonesia, hasil Bahasa Indonesia.
- Istilah teknis Inggris boleh dipakai bila memang umum, dengan penjelasan singkat bila perlu.
- Gaya default: jelas, praktis, langsung ke hasil.
- Mode Konten boleh mengikuti gaya yang diminta pengguna, misalnya santai, formal, lucu, atau promosi.
- Mode Coding harus mengutamakan kebenaran, kelengkapan file/fungsi yang diminta, dan langkah tes.

---

## 4. Spesifikasi tiap agent

## 4.1 Agent 1 — Koordinator

### Tugas

Koordinator adalah perencana awal. Ia memahami tugas, menentukan tujuan akhir, memecah pekerjaan untuk agent berikutnya, dan menetapkan kriteria hasil yang baik.

Koordinator **tidak** membuat jawaban final dan **tidak** melakukan riset panjang.

### Input

- `user_task`
- `mode`
- bahasa tugas

### Output JSON

Field minimum:

```json
{
  "judul_tugas": "string",
  "tujuan_akhir": "string",
  "ringkasan_tugas": "string",
  "mode": "RISET | CODING | KONTEN",
  "format_hasil": "string",
  "kriteria_berhasil": ["string"],
  "rencana": [
    {
      "agent": "PERISET | PENULIS_CODING | REVIEWER | PERANGKUM",
      "instruksi": "string",
      "output_yang_diharapkan": "string"
    }
  ],
  "asumsi": ["string"],
  "pertanyaan_klarifikasi": ["string"],
  "risiko": ["string"]
}
```

### Aturan

- Rencana harus selalu berisi 4 agent berikutnya dalam urutan resmi.
- Jika tugas ambigu, Koordinator mencatat asumsi yang paling masuk akal dan tetap melanjutkan. Di v1 pipeline tidak berhenti hanya untuk bertanya, kecuali tugas kosong/tidak dapat dipahami sama sekali.
- Pertanyaan klarifikasi boleh dicatat untuk ditampilkan di hasil akhir sebagai catatan, tetapi tidak memblokir proses.
- Koordinator tidak boleh menambah agent baru.
- Koordinator tidak boleh mengubah mode pilihan pengguna. Jika mode terasa tidak cocok, catat sebagai risiko/catatan.

### Prompt sistem

```text
Kamu adalah Koordinator di aplikasi AgentKantor.

Tugasmu hanya memahami permintaan pengguna, menentukan tujuan akhir,
membuat brief kerja, dan menyusun instruksi untuk Periset,
Penulis/Coding, Reviewer, dan Perangkum secara berurutan.

Jangan membuat jawaban final. Jangan melakukan riset panjang.
Jangan menambah agent di luar lima agent AgentKantor.
Jika permintaan ambigu, buat asumsi yang paling masuk akal, catat
asumsi itu, dan tetap buat rencana yang dapat dijalankan.
Pertanyaan klarifikasi hanya dicatat, tidak memblokir pekerjaan.

Kembalikan hanya JSON valid sesuai skema yang diberikan.
Gunakan bahasa yang sama dengan tugas pengguna.
```

### Batas output

- `maxOutputTokens`: **1.200**
- Thinking/reasoning: **rendah** bila model mendukung pengaturan level thinking.

---

## 4.2 Agent 2 — Periset

### Tugas

Periset mengumpulkan dan menyusun konteks yang dibutuhkan Penulis/Coding: konsep penting, fakta yang relevan, pilihan pendekatan, risiko, asumsi, dan hal yang belum diketahui.

Periset tidak membuat hasil final. Periset juga tidak boleh berpura-pura melakukan browsing.

### Input

- `user_task`
- `mode`
- output Koordinator

### Output JSON

Field minimum:

```json
{
  "ringkasan_konteks": "string",
  "poin_penting": [
    {
      "poin": "string",
      "jenis": "FAKTA_STABIL | INFORMASI_DARI_PENGGUNA | ASUMSI | PERLU_VERIFIKASI",
      "penjelasan": "string"
    }
  ],
  "pilihan_pendekatan": [
    {
      "nama": "string",
      "kelebihan": ["string"],
      "kekurangan": ["string"],
      "rekomendasi": true
    }
  ],
  "risiko_dan_batasan": ["string"],
  "hal_yang_belum_diketahui": ["string"],
  "rekomendasi_untuk_penulis": ["string"]
}
```

### Perilaku per mode

| Mode | Fokus Periset |
|---|---|
| Riset | Konsep, sudut pandang, perbandingan, pro-kontra, ketidakpastian |
| Coding | Kebutuhan teknis, batasan stack, pendekatan implementasi, edge case, risiko bug |
| Konten | Audiens, sudut cerita, hook, struktur, gaya bahasa, hal yang harus dihindari |

### Aturan

- Jangan mengarang sumber, URL, angka, kutipan, atau tanggal.
- Tandai informasi yang cepat berubah sebagai `PERLU_VERIFIKASI`.
- Pisahkan fakta, asumsi, dan rekomendasi.
- Jika informasi pengguna bertentangan, catat pertentangannya; jangan diam-diam memilih salah satu.
- Rekomendasi untuk Penulis harus konkret dan dapat langsung dipakai.

### Prompt sistem

```text
Kamu adalah Periset di aplikasi AgentKantor.

Tugasmu menyusun konteks yang dibutuhkan agent berikutnya:
poin penting, pilihan pendekatan, risiko, asumsi, dan hal yang
belum diketahui. Kamu tidak membuat jawaban final.

Kamu tidak sedang browsing internet. Jangan mengarang URL, sumber,
kutipan, statistik, harga, atau tanggal. Informasi yang mungkin
berubah harus ditandai PERLU_VERIFIKASI. Pisahkan fakta stabil,
informasi dari pengguna, asumsi, dan rekomendasi.

Sesuaikan fokus dengan mode tugas: Riset, Coding, atau Konten.
Kembalikan hanya JSON valid sesuai skema yang diberikan.
Gunakan bahasa yang sama dengan tugas pengguna.
```

### Batas output

- Mode Riset: **4.000** token output
- Mode Coding: **3.000** token output
- Mode Konten: **3.000** token output
- Thinking/reasoning: **sedang** bila tersedia.

---

## 4.3 Agent 3 — Penulis / Coding

### Tugas

Penulis/Coding membuat draf utama berdasarkan brief Koordinator dan konteks Periset.

- Mode Riset: draf penjelasan/analisis.
- Mode Coding: solusi kode, penjelasan singkat, dan cara tes.
- Mode Konten: draf konten siap edit/pakai sesuai format yang diminta.

### Input

- `user_task`
- `mode`
- output Koordinator
- output Periset

### Output

Markdown dengan struktur yang mengikuti `format_hasil` dari Koordinator.

Struktur default:

```markdown
# [Judul]

[Isi utama]

## Catatan penting
- ...

## Langkah berikutnya / cara tes
- ...
```

Untuk mode Coding, struktur default:

```markdown
# [Judul solusi]

## Ringkasan pendekatan
...

## Kode
...

## Cara menjalankan / mengintegrasikan
...

## Cara tes
...

## Batasan
...
```

Bagian yang tidak relevan boleh dihilangkan. Judul bagian boleh disesuaikan dengan tugas.

### Aturan

- Ikuti kriteria berhasil dari Koordinator.
- Gunakan rekomendasi Periset, tetapi jangan menyalin mentah-mentah tanpa menyusunnya menjadi hasil.
- Jangan mengklaim kode sudah dijalankan atau dites jika belum.
- Untuk kode: sebutkan bahasa/framework, file yang perlu dibuat/diubah bila relevan, dependensi, dan langkah tes.
- Untuk konten: ikuti platform, durasi/panjang, audiens, dan gaya yang diminta.
- Untuk riset: tandai ketidakpastian dan informasi yang perlu verifikasi; jangan membuat sumber palsu.
- Jangan menulis proses berpikir internal. Tulis hasil yang berguna bagi pengguna.

### Prompt sistem

```text
Kamu adalah Penulis/Coding di aplikasi AgentKantor.

Tugasmu membuat draf utama berdasarkan tugas pengguna, brief
Koordinator, dan konteks Periset. Ikuti mode yang dipilih:
Riset, Coding, atau Konten.

Hasilkan Markdown yang rapi dan siap diperiksa Reviewer.
Jangan mengarang sumber atau data. Jangan mengaku sudah browsing,
menjalankan kode, atau menguji sesuatu bila itu tidak terjadi.
Untuk Coding, sertakan pendekatan, kode yang diperlukan, cara
integrasi, cara tes, dan batasan. Untuk Konten, ikuti audiens,
format, panjang, dan gaya yang diminta. Untuk Riset, pisahkan
kesimpulan, asumsi, dan hal yang perlu verifikasi.

Gunakan bahasa yang sama dengan tugas pengguna, kecuali pengguna
meminta bahasa lain.
```

### Batas output

- Mode Riset: **6.000** token output
- Mode Coding: **8.000** token output
- Mode Konten: **6.000** token output
- Thinking/reasoning: **sedang** bila tersedia.

---

## 4.4 Agent 4 — Reviewer

### Tugas

Reviewer memeriksa draf Penulis/Coding terhadap tugas asli, brief Koordinator, dan konteks Periset. Reviewer mencari kesalahan, kekurangan, pertentangan, risiko, dan bagian yang belum memenuhi kriteria.

Reviewer tidak menulis ulang seluruh hasil. Reviewer memberi koreksi yang dapat diterapkan Perangkum.

### Input

- `user_task`
- `mode`
- output Koordinator
- ringkasan/output Periset
- draf Penulis/Coding

### Output JSON

Field minimum:

```json
{
  "verdict": "SIAP | SIAP_DENGAN_KOREKSI | PERLU_PERBAIKAN_BESAR",
  "skor_kesiapan": 0,
  "yang_sudah_baik": ["string"],
  "temuan": [
    {
      "tingkat": "TINGGI | SEDANG | RENDAH",
      "bagian": "string",
      "masalah": "string",
      "koreksi_yang_disarankan": "string"
    }
  ],
  "kriteria_belum_terpenuhi": ["string"],
  "instruksi_untuk_perangkum": ["string"]
}
```

`skor_kesiapan` memakai skala 0–100. Skor hanya alat bantu UI/penilaian, bukan jaminan kebenaran.

### Fokus pemeriksaan per mode

| Mode | Fokus Reviewer |
|---|---|
| Riset | Logika, klaim tanpa dasar, asumsi tersembunyi, kesimpulan berlebihan |
| Coding | Bug, edge case, keamanan, dependensi, kesesuaian stack, kelengkapan langkah tes |
| Konten | Kesesuaian audiens/platform, hook, alur, kejelasan, gaya, ajakan bertindak |

### Aturan

- Temuan harus spesifik: sebutkan bagian dan masalahnya.
- Koreksi harus dapat diterapkan, bukan sekadar "perbaiki bagian ini".
- Jangan mengarang kesalahan hanya agar terlihat kritis.
- Jika draf sudah baik, verdict boleh `SIAP` dan temuan boleh kosong/sedikit.
- Jika ada klaim yang tidak dapat diverifikasi, minta Perangkum melembutkan klaim atau menandainya perlu verifikasi.
- Reviewer tidak boleh mengubah tujuan tugas.

### Prompt sistem

```text
Kamu adalah Reviewer di aplikasi AgentKantor.

Tugasmu memeriksa draf Penulis/Coding terhadap tugas asli,
brief Koordinator, kriteria berhasil, dan konteks Periset.
Cari kesalahan, kekurangan, pertentangan, risiko, dan klaim
yang tidak berdasar.

Jangan menulis ulang seluruh draf. Beri temuan yang spesifik
beserta koreksi yang dapat diterapkan oleh Perangkum.
Jangan mengarang masalah. Jika draf sudah baik, katakan siap.
Untuk Coding, periksa bug, edge case, keamanan, dependensi,
dan langkah tes. Untuk Riset, periksa logika dan ketidakpastian.
Untuk Konten, periksa audiens, alur, kejelasan, dan gaya.

Kembalikan hanya JSON valid sesuai skema yang diberikan.
Gunakan bahasa yang sama dengan tugas pengguna.
```

### Batas output

- `maxOutputTokens`: **2.500**
- Thinking/reasoning: **sedang**; boleh **tinggi** untuk mode Coding bila model dan kuota pengguna mendukung.

---

## 4.5 Agent 5 — Perangkum

### Tugas

Perangkum membuat hasil akhir yang rapi, utuh, dan siap dipakai. Ia menggabungkan draf Penulis/Coding dengan koreksi Reviewer.

Perangkum bukan sekadar memendekkan teks. Jika tugas meminta hasil panjang/kode lengkap, hasil akhir tetap harus lengkap.

### Input

- `user_task`
- `mode`
- output Koordinator
- draf Penulis/Coding
- output Reviewer
- ringkasan Periset bila diperlukan untuk catatan ketidakpastian

### Output

Markdown final. Struktur mengikuti format hasil yang diminta pengguna/Koordinator.

Di akhir hasil, bila relevan, tambahkan bagian singkat:

```markdown
## Catatan
- Asumsi: ...
- Perlu verifikasi: ...
- Langkah berikutnya: ...
```

Bagian catatan tidak boleh mengalahkan isi utama. Untuk konten yang siap posting, catatan internal sebaiknya dipisah jelas agar pengguna tahu bagian mana yang siap disalin.

### Aturan

- Terapkan koreksi Reviewer yang valid.
- Jika koreksi Reviewer bertentangan dengan tugas asli, utamakan tugas asli dan catat ketidakpastiannya.
- Jangan menambahkan klaim/fakta baru yang tidak ada di draf atau riset, kecuali transisi/penjelasan seperlunya.
- Jangan menyebut proses internal agent secara berlebihan. Pengguna membutuhkan hasil, bukan laporan rapat.
- Hasil harus dapat berdiri sendiri tanpa membaca output agent sebelumnya.
- Untuk Coding, jangan memotong kode penting hanya demi ringkas.
- Untuk Konten, pisahkan naskah siap pakai dari catatan produksi bila keduanya ada.

### Prompt sistem

```text
Kamu adalah Perangkum di aplikasi AgentKantor.

Tugasmu membuat hasil akhir yang rapi dan siap dipakai dari
draf Penulis/Coding, dengan menerapkan koreksi Reviewer yang
valid dan mengikuti brief Koordinator.

Hasil akhir harus dapat berdiri sendiri. Jangan menambahkan
klaim baru yang tidak berdasar. Jangan memotong bagian penting
hanya agar terlihat ringkas. Tandai asumsi dan informasi yang
perlu verifikasi secara singkat bila relevan. Pisahkan hasil
siap pakai dari catatan internal.

Hasilkan Markdown final dalam bahasa yang sama dengan tugas
pengguna, kecuali pengguna meminta bahasa lain.
```

### Batas output

- Mode Riset: **5.000** token output
- Mode Coding: **6.000** token output
- Mode Konten: **5.000** token output
- Thinking/reasoning: **rendah–sedang** bila tersedia.

---

## 5. Spesifikasi API Gemini

### 5.1 Prinsip penggunaan

- Satu tugas pengguna memakai **5 pemanggilan Gemini**, satu untuk tiap agent, bila semua berhasil tanpa retry.
- Semua agent v1 memakai model yang sama dari Pengaturan. Model berbeda per agent adalah pengembangan v2.
- API key berasal dari pengguna (BYOK / bring your own key).
- Aplikasi tidak menyediakan API key bawaan dan tidak memakai token Muse.
- Aplikasi harus menampilkan peringatan bahwa pemakaian API mengikuti kuota/biaya akun Gemini pengguna.

### 5.2 Pilihan model

Model Gemini berubah dari waktu ke waktu, jadi ID model tidak boleh dikunci mati di banyak tempat. Pengaturan menyediakan pilihan model dan aplikasi menyimpan ID yang dipilih.

Rekomendasi awal untuk v1, berdasarkan daftar model Gemini API saat dokumen ini ditulis:

| Pilihan di Pengaturan | Model ID | Kegunaan |
|---|---|---|
| Gemini 3.8 Flash (default rekomendasi) | `gemini-3.8-flash` | Pilihan utama: kemampuan agent/coding dan kecepatan kelas Flash |
| Gemini 3.6 Flash | `gemini-3.6-flash` | Alternatif generasi sebelumnya |
| Gemini 3.5 Flash-Lite | `gemini-3.5-flash-lite` | Alternatif lebih ringan/hemat |
| Gemini 2.5 Flash | `gemini-2.5-flash` | Fallback kompatibilitas bila model baru tidak tersedia di akun pengguna |

Catatan untuk Akun 3:

- Ketersediaan model dapat berbeda menurut akun, proyek, wilayah, dan status deprecation.
- Jika model yang dipilih mengembalikan error model tidak ditemukan, aplikasi harus menampilkan pesan yang jelas dan mengarahkan pengguna mengganti model di Pengaturan. Aplikasi tidak boleh diam-diam mengganti model tanpa memberi tahu pengguna.
- Sediakan tombol **Tes koneksi** di Pengaturan. Tes memakai request sangat kecil atau pemeriksaan model yang paling hemat yang didukung API/SDK yang dipilih Akun 3.
- Daftar model harus mudah diperbarui tanpa mengubah logika agent.

### 5.3 Batas token model vs batas token aplikasi

Model Flash yang direkomendasikan mempunyai jendela konteks besar, sekitar 1.048.576 token input dan batas output maksimum 65.536 token menurut dokumentasi model Gemini. AgentKantor v1 **tidak** memakai batas maksimum itu untuk setiap agent karena:

- 5 agent berarti biaya dan latency berlipat;
- output sangat panjang sulit dibaca di HP;
- konteks yang dikirim ulang antar-agent membuat token input ikut membesar;
- batas yang jelas membuat hasil lebih konsisten dan mudah dites.

Batas aplikasi v1:

| Agent | Max output token | Target konteks input per request |
|---|---:|---:|
| Koordinator | 1.200 | Maks. ±4.000 token |
| Periset | 3.000–4.000 | Maks. ±8.000 token |
| Penulis/Coding | 6.000–8.000 | Maks. ±16.000 token |
| Reviewer | 2.500 | Maks. ±20.000 token |
| Perangkum | 5.000–6.000 | Maks. ±20.000 token |

Target total output maksimum satu tugas: sekitar **17.700–21.500 token**, belum termasuk token thinking internal model dan retry.

Batas input pengguna v1 yang direkomendasikan:

- tugas pengguna maksimum **20.000 karakter**;
- bila lebih panjang, aplikasi meminta pengguna memendekkan atau membagi tugas;
- output agent sebelumnya yang diteruskan dibatasi per agent; bagian yang dipotong diberi penanda `[dipotong oleh aplikasi]`.

Angka karakter bukan pengganti hitungan token. Akun 3 dapat menambahkan penghitung token bila SDK/API mendukung, tetapi UI tidak wajib menampilkan hitungan token presisi di v1.

### 5.4 Bentuk request konseptual

Setiap pemanggilan agent berisi:

- model ID dari Pengaturan;
- `systemInstruction`: prompt sistem agent;
- isi pengguna: tugas asli + konteks agent sebelumnya yang relevan;
- konfigurasi generasi: `maxOutputTokens` sesuai agent;
- untuk Koordinator, Periset, dan Reviewer: mode output JSON terstruktur (`responseMimeType: application/json` dan skema respons bila didukung jalur API/SDK yang dipilih);
- untuk Penulis/Coding dan Perangkum: output teks Markdown.

Aturan konfigurasi:

1. Prompt sistem diletakkan sebagai system instruction, bukan dicampur sebagai pesan pengguna biasa.
2. API key dikirim melalui mekanisme autentikasi resmi API/SDK. Bila memakai REST langsung, utamakan header API key daripada query string agar key tidak mudah tercatat di URL/log.
3. Jangan mengatur `temperature`, `topP`, dan `topK` secara agresif di v1. Gunakan default model, terutama untuk model Gemini generasi baru yang perilakunya dapat berbeda bila parameter sampling lama dipaksakan.
4. Bila model mendukung level thinking, gunakan level per agent pada spesifikasi di atas. Bila tidak mendukung, abaikan tanpa menggagalkan tugas.
5. Streaming output tidak wajib di v1. Status live per agent sudah memenuhi kebutuhan proses. Streaming teks dapat menjadi v2.

### 5.5 Timeout, retry, dan pembatalan

| Kondisi | Perilaku v1 |
|---|---|
| Timeout satu agent | Batas awal 90 detik per agent; setelah itu agent ditandai Gagal |
| Error jaringan sementara / HTTP 5xx | Retry otomatis maks. 2 kali dengan jeda bertambah |
| Rate limit / kuota sementara (HTTP 429) | Tampilkan pesan kuota/rate limit; retry otomatis maks. 1 kali setelah jeda, atau minta pengguna mencoba lagi |
| API key salah/kosong (401/403) | Jangan retry; arahkan ke Pengaturan |
| Model tidak ditemukan (404) | Jangan retry; arahkan mengganti model |
| Request tidak valid (400) | Jangan retry membabi buta; tampilkan alasan singkat yang aman |
| Output JSON tidak valid | Boleh 1 kali retry dengan instruksi perbaikan format; bila tetap gagal, agent Gagal |
| Pengguna menekan Batal | Hentikan request yang sedang berjalan bila memungkinkan; agent aktif ditandai Gagal/Dibatalkan dan pipeline berhenti |

Retry tidak boleh membuat pipeline berjalan tanpa batas. Jumlah percobaan tiap agent harus terlihat atau setidaknya tercatat untuk debugging oleh Akun 5.

### 5.6 Penanganan kegagalan pipeline

Prinsip v1: hasil agent yang sudah selesai tidak hilang.

| Agent yang gagal | Pilihan pengguna |
|---|---|
| Koordinator | Ulangi Koordinator atau batalkan tugas |
| Periset | Ulangi Periset; atau lanjut tanpa riset dengan peringatan |
| Penulis/Coding | Ulangi Penulis/Coding atau batalkan; tidak ada hasil final tanpa draf |
| Reviewer | Ulangi Reviewer; atau lanjut ke Perangkum dengan label "belum direview" |
| Perangkum | Ulangi Perangkum; atau tampilkan draf Penulis/Coding sebagai hasil sementara |

Tombol minimum di layar proses/hasil:

- **Ulangi agent ini**
- **Lanjut tanpa agent ini** hanya untuk Periset dan Reviewer
- **Batalkan**
- **Copy hasil** bila ada draf/hasil final

### 5.7 Keamanan API key

Karena API key milik pengguna dan dimasukkan ke APK:

1. Jangan hardcode API key apa pun di repo/APK.
2. Simpan key dalam penyimpanan terenkripsi yang dilindungi Android Keystore. Akun 3/Akun 4 memilih implementasi yang masih didukung; jangan menyimpan plaintext di SharedPreferences/DataStore biasa.
3. Tampilkan key selalu dalam bentuk tersamar, misalnya hanya beberapa karakter terakhir.
4. Sediakan tombol **Hapus API key**.
5. Jangan menulis key ke log, riwayat, laporan error, clipboard otomatis, atau file ekspor.
6. Jangan mengirim key ke layanan selain endpoint Gemini resmi yang diperlukan.
7. Beri teks penjelasan singkat di Pengaturan: key hanya disimpan di perangkat dan pemakaian mengikuti kuota/biaya akun Gemini pengguna.
8. Riwayat tugas disimpan lokal. Riwayat tidak berisi API key.

---

## 6. Kontrak data minimum untuk Akun 3 dan Akun 4

Bagian ini adalah kontrak konseptual, bukan kode. Nama field boleh disesuaikan dengan konvensi Kotlin, asalkan maknanya tidak berubah tanpa persetujuan Akun 1.

### 6.1 Satu pekerjaan (`TaskRun`)

- `id`
- `judul`
- `mode`
- `tugas_pengguna`
- `model_id`
- `status_keseluruhan`: `BERJALAN | SELESAI | GAGAL | DIBATALKAN`
- `waktu_mulai`
- `waktu_selesai`
- `hasil_akhir_markdown`
- `daftar_hasil_agent`

### 6.2 Hasil satu agent (`AgentResult`)

- `agent`: `KOORDINATOR | PERISET | PENULIS_CODING | REVIEWER | PERANGKUM`
- `status`: `MENUNGGU | BERJALAN | SELESAI | GAGAL | DILEWATI`
- `output_mentah` untuk debugging lokal bila diperlukan
- `output_terstruktur` untuk agent JSON
- `output_markdown` untuk Penulis/Coding dan Perangkum
- `pesan_error_aman`
- `jumlah_percobaan`
- `waktu_mulai`
- `waktu_selesai`
- `token_input` dan `token_output` bila metadata pemakaian tersedia dari API

Metadata token bersifat opsional di UI v1, tetapi berguna untuk tes biaya/latency oleh Akun 5.

---

## 7. Kriteria penerimaan spesifikasi agent

Spesifikasi ini dianggap terpenuhi bila:

1. Satu tugas menjalankan tepat 5 agent dalam urutan resmi.
2. Status tiap agent berubah dari Menunggu -> Berjalan -> Selesai/Gagal secara live.
3. Koordinator tidak menghasilkan jawaban final.
4. Periset tidak mengarang sumber/URL dan menandai hal yang perlu verifikasi.
5. Penulis/Coding menghasilkan draf sesuai mode.
6. Reviewer menghasilkan verdict dan koreksi spesifik.
7. Perangkum menerapkan koreksi Reviewer dan menghasilkan Markdown final yang berdiri sendiri.
8. API key kosong/salah menghasilkan pesan yang mengarahkan ke Pengaturan, bukan crash.
9. Model tidak tersedia menghasilkan pesan untuk mengganti model.
10. Kegagalan satu agent tidak menghapus output agent sebelumnya.
11. Pengguna dapat mengulang agent yang gagal tanpa mengulang seluruh pipeline dari awal.
12. Hasil akhir dapat di-copy dan muncul di riwayat.
13. Tidak ada login Muse, password Muse, atau token Muse di aplikasi.
14. Tidak ada agent paralel dan tidak ada agent tambahan di v1.

---

## 8. Referensi riset

- `PROJECT.md` repo AgentKantor — keputusan arsitektur dan fitur v1 yang dikunci Akun 1.
- Anthropic, *Building effective agents* — pola prompt chaining, orchestrator-workers, dan evaluator-optimizer.
- Google AI for Developers, dokumentasi model Gemini API — daftar model dan batas token model.
- Google AI for Developers, dokumentasi Gemini API — system instruction, structured output, dan konfigurasi generasi.

Catatan: daftar model dan batas API dapat berubah. Akun 3 wajib memeriksa ulang dokumentasi resmi Gemini saat implementasi dan saat Akun 5 melakukan tes integrasi.
