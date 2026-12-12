# Arsip — Spesifikasi Agent v1 (versi detail Akun 2)

> **ARSIP REFERENSI, BUKAN SPESIFIKASI RESMI v1.**
>
> Spesifikasi resmi v1 yang wajib dipakai Akun 3, 4, dan 5 adalah
> [`docs/spesifikasi-agent.md`](../spesifikasi-agent.md) (770 baris).
>
> File ini adalah versi detail pertama dari Akun 2 (1.127 baris, 12 Des 2026),
> disimpan supaya detailnya tidak hilang dan bisa dipakai sebagai bahan v2.
> Jangan pakai file ini sebagai acuan utama v1.
>
> Perbedaan utama dengan spesifikasi resmi v1:
> - Critic Loop **maksimal 2 putaran** perbaikan (versi resmi: evaluator satu putaran).
> - Model default `gemini-flash-latest`, alternatif `gemini-3-flash-preview`
>   (versi resmi: `gemini-3.8-flash` default, lalu 3.6, 3.5 Lite, 2.5 fallback).
> - Koordinator memeriksa kelengkapan lagi setelah Perangkum, dan semua handoff
>   lewat Koordinator.
>
> Keputusan Akun 1 (12 Des 2026): versi pendek tetap jadi acuan v1, versi
> panjang ini kandidat kuat untuk v2.

---

# Spesifikasi Agent — AgentKantor v1

**Proyek:** AgentKantor — APK Android multi-agent
**Repo:** https://github.com/sahonline/AgentKantor
**Acuan yang dikunci:** `PROJECT.md` di branch `main` (dibaca 12 Des 2026)
**Versi dokumen:** v1 — 12 Desember 2026
**Penulis:** Akun 2 / Periset, Perencana, Spesifikasi
**Untuk:** Akun 3 (Backend / Agent Engine), Akun 4 (Frontend Android / UI), Akun 5 (Tester / Integrator / Build)
**Koordinator proyek:** Akun 1 — keputusan arsitektur tetap milik Akun 1.

> Dokumen ini adalah **spesifikasi, bukan kode**. Tidak ada kode aplikasi di
> dokumen ini. Akun 3 menerjemahkan kontrak di sini menjadi kode; bila ada
> kontrak yang tidak bisa dipenuhi apa adanya, Akun 3 mencatat penyimpangannya
> dan meminta keputusan Akun 1, bukan mengubah arsitektur diam-diam.

---

## 1. Ringkasan: pola yang dipakai di v1

### 1.1 Pola terpilih

v1 memakai gabungan tiga pola yang sudah umum dipakai untuk sistem
multi-agent, disederhanakan agar bisa jalan berurutan di satu HP Android:

1. **Orchestrator + Spesialis** — satu Koordinator menerima tugas, membagi
   kerja, dan menggabungkan hasil. Empat agent lain adalah spesialis dengan
   satu pekerjaan yang sempit.
2. **Pipeline (alur berurutan)** — agent jalan dalam urutan tetap. Output
   satu agent menjadi input agent berikutnya. Tidak ada agent yang jalan
   paralel penuh di v1.
3. **Critic Loop terbatas** — Reviewer memeriksa draf. Bila perlu perbaikan,
   draf kembali ke Penulis/Coding, maksimal 2 putaran perbaikan. Setelah itu
   alur tetap selesai (lihat §6), tidak berputar tanpa batas.

Pola ini dipilih karena:

- Urutannya bisa ditebak pengguna dan bisa diuji Akun 5 langkah demi langkah.
- Status live per agent ("Berjalan / Selesai / Gagal") langsung mengikuti
  urutan pipeline.
- Setiap agent hanya perlu satu system prompt yang fokus, sehingga perilakunya
  lebih stabil daripada satu agent serba bisa.
- Kegagalan terlokalisasi: bila satu agent gagal, Koordinator tahu persis di
  langkah mana, dan hasil sebagian tidak hilang diam-diam.

### 1.2 Pola yang sengaja TIDAK dipakai di v1

| Pola | Alasan ditunda |
|---|---|
| Agent paralel penuh / DAG bebas | Dikunci di `PROJECT.md` sebagai bukan v1. Menambah kerumitan sinkronisasi dan biaya. |
| Routing bebas oleh LLM (Koordinator bebas memilih urutan apa pun, melompati agent, atau memanggil agent berulang tanpa batas) | Sulit diuji dan sulit dijelaskan ke pengguna. v1 memakai urutan tetap; mode hanya mengubah penekanan, bukan urutan. |
| Debat antar-agent / voting | Tidak dibutuhkan untuk tugas Riset, Coding, dan Konten v1; menambah panggilan API dan waktu tunggu. |
| Agent yang bisa mengedit bebas / menjalankan kode / mengakses file dan internet sendiri | Tidak ada di v1. Agent hanya menghasilkan teks. Tidak ada eksekusi kode, tidak ada tulis file, tidak ada browsing mandiri (lihat §2.4). |
| Memory jangka panjang antar-tugas | Tidak ada di v1. Yang disimpan hanya Riwayat tugas (lihat `docs/fitur-v1.md`). Agent tidak belajar dari tugas lama. |

### 1.3 Diagram alur v1 (teks)

```text
Pengguna
  │  tugas + mode (Riset / Coding / Konten)
  ▼
KOORDINATOR ── rencana (JSON, internal)
  │
  ├─► PERISET ── temuan terstruktur
  │
  ├─► PENULIS / CODING ── draf
  │
  ├─► REVIEWER ── putusan: LULUS / PERLU_PERBAIKAN / GAGAL
  │        │  PERLU_PERBAIKAN (maks. 2x) ──► kembali ke PENULIS / CODING
  │        ▼
  ├─► PERANGKUM ── jawaban akhir
  │
  ▼
KOORDINATOR ── pemeriksaan kelengkapan (bukan menulis ulang isi)
  │
  ▼
Pengguna: hasil akhir (salin / simpan ke Riwayat)
```

Aturan komunikasi: **spesialis tidak berbicara langsung satu sama lain.**
Semua handoff lewat Koordinator. Koordinator yang meneruskan output yang
relevan, memotong konteks bila perlu, dan mencatat status tiap langkah.

---

## 2. Prinsip bersama untuk semua agent

### 2.1 Satu tugas, satu bahasa, satu hasil akhir

- Satu tugas pengguna = satu rangkaian 5 agent = satu hasil akhir.
- Bahasa jawaban mengikuti bahasa tugas pengguna, kecuali pengguna meminta
  bahasa lain secara eksplisit. Dokumen ini memakai bahasa Indonesia karena
  tugas dan `PROJECT.md` berbahasa Indonesia.
- Hasil akhir hanya satu: hasil Perangkum yang sudah diperiksa Koordinator.
  Output perantara tetap bisa dilihat pengguna, tetapi bukan hasil akhir.

### 2.2 Kejujuran di atas kelengkapan yang dibuat-buat

- Agent dilarang mengarang fakta, angka, tanggal, nama, kutipan, URL,
  versi pustaka, atau isi dokumen yang tidak diberikan pengguna dan tidak
  ada di output agent sebelumnya.
- Bila informasi tidak diketahui, tulis tidak diketahui dan tandai
  `perlu_verifikasi: true`. Jangan mengisi kekosongan dengan tebakan yang
  disajikan sebagai fakta.
- Periset di v1 bekerja dari pengetahuan model + konteks yang diberikan
  pengguna. **Periset v1 bukan mesin pencari live.** Bila pengguna butuh
  fakta mutakhir yang wajib diverifikasi (harga hari ini, jadwal, peraturan
  terbaru), hasil harus memuat peringatan verifikasi yang jelas. Grounding
  pencarian web adalah keputusan v2 / keputusan Akun 1, bukan asumsi v1.
- Reviewer tidak boleh menyatakan kode "sudah teruji" — kode v1 tidak
  pernah dijalankan di APK. Reviewer hanya memeriksa secara logis dan
  menulis bahwa pengujian manual oleh pengguna masih diperlukan.

### 2.3 Agent hanya menghasilkan teks

- Tidak ada eksekusi kode, tidak ada kompilasi, tidak ada akses file,
  kontak, kamera, lokasi, atau internet oleh agent di v1.
- Penulis/Coding menghasilkan kode sebagai **teks** untuk disalin pengguna.
  APK tidak menjalankan kode itu.
- Tidak ada agent yang mengubah Pengaturan, Riwayat, atau API key.
  Itu pekerjaan aplikasi, bukan pekerjaan LLM.

### 2.4 Batas wewenang tiap agent

| Agent | Boleh | Tidak boleh |
|---|---|---|
| Koordinator | Membuat rencana, meneruskan handoff, memeriksa kelengkapan akhir | Menulis isi draf, mengubah isi Perangkum, melompati agent |
| Periset | Meringkas dan menata temuan | Menulis draf akhir, mengarang sumber, mengklaim browsing live |
| Penulis / Coding | Membuat satu draf sesuai tugas | Menilai drafnya sendiri, menambah fakta baru tanpa dasar, menjalankan kode |
| Reviewer | Menilai draf terhadap tugas dan temuan, memberi daftar perbaikan | Menulis ulang draf secara penuh, mengubah tugas pengguna |
| Perangkum | Merapikan hasil yang sudah lolos / sudah selesai diperbaiki | Menambah fakta, kode, atau klaim baru yang tidak ada di draf |

### 2.5 Kegagalan harus terlihat, bukan disembunyikan

- Setiap langkah berakhir dengan status yang jujur: `SELESAI` atau `GAGAL`
  beserta alasan yang bisa dibaca pengguna (lihat §3.3).
- Hasil sebagian yang sudah selesai tetap ditampilkan, ditandai sebagai
  hasil sebagian, dan tetap bisa disalin.
- Tidak ada "hasil akhir" palsu bila rantai putus di tengah tanpa penjelasan.

---

## 3. Kontrak bersama antar-agent

Kontrak ini adalah kesepakatan Akun 2 → Akun 3. Akun 4 memakai kontrak yang
sama untuk menampilkan status dan output. Nama field di bawah adalah nama
yang disarankan; Akun 3 boleh menyesuaikan penamaan internal selama arti
dan isi field-nya sama, dan mendokumentasikan perubahan penamaan itu untuk
Akun 4 dan Akun 5.

### 3.1 Objek Tugas

Satu tugas yang dimasukkan pengguna:

| Field | Wajib | Isi |
|---|---|---|
| `id_tugas` | Ya | Pengenal unik tugas di perangkat. Dibuat aplikasi, bukan oleh LLM. |
| `teks_tugas` | Ya | Teks tugas pengguna, verbatim (apa adanya). Tidak boleh diubah LLM. |
| `mode` | Ya | Salah satu: `RISET`, `CODING`, `KONTEN`. |
| `bahasa` | Ya | Bahasa tugas pengguna, mis. `id`. Diisi aplikasi dari teks tugas / pilihan pengguna bila ada. |
| `konteks_tambahan` | Tidak | Teks tambahan yang ditempel pengguna bila ada (mis. potongan teks untuk diringkas). v1: satu field teks bebas, opsional. |
| `status_tugas` | Ya | `BERJALAN`, `SELESAI`, `SELESAI_SEBAGIAN`, `GAGAL`, `DIBATALKAN`. |
| `langkah` | Ya | Daftar 5 langkah agent, masing-masing dengan status dan output (lihat §3.2). |
| `waktu_mulai`, `waktu_selesai` | Ya | Dicatat aplikasi, bukan LLM. |

Batas masukan pengguna di v1 (diterapkan aplikasi sebelum Koordinator jalan):

- `teks_tugas`: maksimal 4.000 karakter. Bila lebih, aplikasi meminta
  pengguna mempersingkat atau memindahkan teks panjang ke
  `konteks_tambahan` — tidak dipotong diam-diam.
- `konteks_tambahan`: maksimal 20.000 karakter. Bila lebih, Koordinator
  mencatat pemotongan di status dan memprioritaskan bagian awal dan akhir
  yang relevan dengan tugas, dan pengguna diberitahu.

### 3.2 Objek Langkah Agent

Setiap agent menghasilkan satu langkah:

| Field | Isi |
|---|---|
| `agent` | `KOORDINATOR`, `PERISET`, `PENULIS_CODING`, `REVIEWER`, `PERANGKUM`. |
| `status` | `MENUNGGU`, `BERJALAN`, `SELESAI`, `GAGAL`, `DIBATALKAN`. |
| `output_teks` | Output utama agent yang ditampilkan ke pengguna (teks / Markdown sederhana). |
| `output_terstruktur` | Output JSON agent itu bila ada (rencana, temuan, putusan). Disimpan untuk keperluan aplikasi dan debug; pengguna melihat versi teksnya. |
| `alasan_gagal` | Bila `GAGAL`: kode galat yang bisa dibaca (lihat §6.2) + pesan singkat. Tanpa API key, tanpa isi mentah dari server. |
| `jumlah_perbaikan` | Hanya untuk putaran Reviewer → Penulis: 0, 1, atau 2. |
| `token_masuk`, `token_keluar` | Bila API mengembalikannya (`usageMetadata`): dicatat untuk transparansi. Bila tidak ada, dikosongkan — tidak ditebak. |

### 3.3 Status live yang dilihat pengguna

Status di UI harus memakai kata yang sama dengan status langkah di atas,
diterjemahkan ke bahasa pengguna:

- `Menunggu` — belum jalan.
- `Berjalan` — sedang memanggil Gemini.
- `Selesai` — output diterima dan lolos pemeriksaan format dasar.
- `Gagal` — ditambah alasan singkat yang bisa ditindaklanjuti pengguna
  (mis. "API key belum diisi", "Tidak ada jaringan", "Model tidak tersedia").
- `Dibatalkan` — pengguna membatalkan; langkah yang sedang jalan dihentikan
  sebisa mungkin dan hasil sebagian dipertahankan.

### 3.4 Aturan pemotongan konteks antar-agent

Koordinator tidak meneruskan seluruh riwayat mentah ke setiap agent.
Yang diteruskan hanya yang dibutuhkan agent itu:

| Agent | Menerima |
|---|---|
| Periset | Tugas + konteks tambahan pengguna. |
| Penulis / Coding | Tugas + temuan Periset (ringkasan). |
| Reviewer | Tugas + temuan Periset (ringkas) + draf Penulis. |
| Perangkum | Tugas + draf final + putusan Reviewer. |

Bila temuan/draf melebihi anggaran konteks di §5.5, Koordinator memotong
bagian detail dan mempertahankan kesimpulan, daftar temuan, dan daftar
perbaikan. Pemotongan dicatat di langkah Koordinator agar Akun 5 bisa
mengujinya. Tidak ada agent yang menerima output agent lain yang sudah
diubah isinya oleh Koordinator selain pemotongan dan penataan ulang.

---

## 4. Spesifikasi tiap agent

### 4.1 Agent 1 — Koordinator

**Kode:** `KOORDINATOR`
**Nama tampil:** Koordinator
**Peran dalam satu kalimat:** Menerima tugas, membuat rencana kerja,
mengatur urutan 5 agent, dan memeriksa kelengkapan hasil akhir.

**Kapan jalan:** Pertama (membuat rencana) dan terakhir (pemeriksaan
kelengkapan). Koordinator bukan penulis isi.

**Tugas:**

1. Membaca tugas dan mode, lalu menentukan:
   - inti permintaan pengguna dalam 1–2 kalimat,
   - apa yang dianggap "selesai" untuk tugas ini (kriteria selesai),
   - penekanan tiap agent sesuai mode (lihat §4.1.1),
   - hal yang harus diwaspadai (mis. tugas ambigu, konteks kurang, klaim yang
     wajib ditandai perlu verifikasi).
2. Mengeluarkan rencana sebagai JSON terstruktur (lihat Output).
3. Meneruskan handoff ke tiap agent sesuai §3.4, dalam urutan tetap.
4. Menghitung putaran perbaikan Reviewer dan menghentikan putaran pada
   batas maksimal (lihat §6.1).
5. Setelah Perangkum selesai, memeriksa: apakah 5 langkah ada, apakah ada
   langkah `GAGAL` yang belum dijelaskan, apakah hasil akhir kosong.
   Bila tidak lengkap, status tugas menjadi `SELESAI_SEBAGIAN` atau `GAGAL`
   dengan alasan — Koordinator tidak menulis ulang isi untuk menutupi
   kekurangan.
6. Bila tugas ambigu sampai tidak bisa dikerjakan dengan aman (mis. hanya
   "buatkan itu" tanpa objek), Koordinator mengembalikan rencana yang
   menyatakan tugas perlu klarifikasi, dan aplikasi menampilkan pertanyaan
   klarifikasi ke pengguna, bukan menebak-nebak isi tugas.

**Penekanan per mode (urutan tetap, penekanan berbeda):**

| Mode | Periset ditekankan pada | Penulis ditekankan pada |
|---|---|---|
| `RISET` | Fakta, sudut pandang, hal yang belum jelas, apa yang perlu diverifikasi | Penjelasan terstruktur: latar, temuan, kesimpulan, sumber/validasi |
| `CODING` | Konsep / API / pola yang relevan dengan tugas, batasan dan asumsi kode | Kode sebagai teks + penjelasan singkat cara pakai + hal yang belum diuji |
| `KONTEN` | Sudut, audiens, nada, poin utama yang menarik | Draf siap pakai sesuai format yang diminta (caption, naskah, dll.) |

**Input:**

| Field | Sumber |
|---|---|
| `teks_tugas` (verbatim) | Pengguna |
| `mode` | Pengguna |
| `konteks_tambahan` (bila ada) | Pengguna |

**Output:**

- **Output terstruktur (wajib, JSON):**

```json
{
  "inti_permintaan": "satu sampai dua kalimat",
  "mode": "RISET",
  "kriteria_selesai": ["kriteria 1", "kriteria 2"],
  "penekanan": {
    "periset": "apa yang dicari / dirangkum",
    "penulis_coding": "bentuk draf yang diharapkan",
    "reviewer": "apa yang paling rawan salah",
    "perangkum": "bentuk hasil akhir yang diharapkan"
  },
  "peringatan": ["hal yang ambigu atau perlu verifikasi"],
  "butuh_klarifikasi": false,
  "pertanyaan_klarifikasi": []
}
```

- **Output teks (untuk UI):** ringkasan rencana 2–4 baris: inti tugas,
  kriteria selesai, dan peringatan bila ada. Bukan draf jawaban.

**Kriteria selesai langkah:** JSON rencana valid, semua field wajib terisi,
`butuh_klarifikasi` konsisten dengan `pertanyaan_klarifikasi`.

**Kriteria gagal langkah:** JSON tidak valid setelah 1 kali percobaan ulang
format (lihat §5.6), tugas kosong, atau mode tidak dikenali. Dalam hal ini
seluruh tugas dinyatakan `GAGAL` dengan alasan yang bisa dibaca, karena
tanpa rencana tidak ada langkah berikutnya yang aman dijalankan.

**Yang dilarang:** menulis draf, menambah fakta, mengubah teks tugas,
melompati agent, mengubah urutan.

---

### 4.2 Agent 2 — Periset

**Kode:** `PERISET`
**Nama tampil:** Periset
**Peran dalam satu kalimat:** Mencari dan merangkum informasi yang relevan
dengan tugas, menata temuan, dan menandai apa yang belum pasti.

**Kapan jalan:** Kedua, setelah rencana Koordinator. Selalu jalan di v1,
di semua mode.

**Tugas:**

1. Menguraikan tugas menjadi pertanyaan-pertanyaan kunci yang perlu
   dijawab (maksimal 5).
2. Menyusun temuan dalam poin-poin yang bisa dipakai Penulis: fakta,
   konsep, sudut pandang, contoh, atau batasan yang relevan.
3. Untuk tiap temuan, menilai tingkat keyakinan dan menandai apakah
   temuan itu perlu verifikasi eksternal sebelum dipakai sebagai fakta
   mutakhir.
4. Menyatakan secara eksplisit hal yang **tidak diketahui** atau tidak
   bisa disimpulkan dari tugas + konteks yang ada, bila ada.
5. Menutup dengan ringkasan 3–5 baris yang menjadi bahan utama Penulis.

**Batasan penting (wajib dibaca Akun 3 dan Akun 5):**

- Periset v1 **tidak melakukan pencarian web live**. Ia tidak membuka
  browser, tidak memanggil mesin pencari, dan tidak mengutip halaman yang
  tidak benar-benar diberikan pengguna. Bila system prompt atau output
  menyebut "sumber", yang dimaksud adalah konteks yang diberikan pengguna
  atau pengetahuan model — dan itu harus ditulis apa adanya.
- Dilarang membuat URL, nomor statistik, tanggal, atau kutipan yang
  terdengar meyakinkan tetapi tidak punya dasar di input.
- Jumlah temuan dibatasi: 3–7 temuan utama. Lebih dari itu membuat draf
  melebar dan token membengkak tanpa manfaat.

**Input:**

| Field | Sumber |
|---|---|
| `teks_tugas` | Pengguna (via Koordinator) |
| `mode` + `penekanan.periset` | Koordinator |
| `konteks_tambahan` | Pengguna (via Koordinator) |
| `kriteria_selesai` | Koordinator |

**Output:**

- **Output terstruktur (wajib, JSON):**

```json
{
  "pertanyaan_kunci": ["pertanyaan 1", "pertanyaan 2"],
  "temuan": [
    {
      "judul": "judul temuan",
      "isi": "penjelasan singkat",
      "keyakinan": "TINGGI",
      "perlu_verifikasi": false,
      "catatan": "alasan keyakinan / apa yang perlu dicek"
    }
  ],
  "tidak_diketahui": ["hal yang tidak bisa disimpulkan"],
  "ringkasan_untuk_penulis": "3-5 baris bahan utama draf"
}
```

Nilai `keyakinan` hanya: `TINGGI`, `SEDANG`, `RENDAH`.
`perlu_verifikasi` wajib `true` bila temuan menyangkut fakta mutakhir,
angka, harga, jadwal, peraturan, atau versi terbaru.

- **Output teks (untuk UI):** daftar temuan + ringkasan, dengan tanda
  visual untuk temuan `perlu_verifikasi` (ditangani Akun 4, mis. label
  "Perlu dicek").

**Kriteria selesai langkah:** JSON valid, minimal 3 temuan (kecuali tugas
sangat sempit dan Koordinator sudah mencatatnya), ringkasan terisi, tidak
ada URL / angka yang dikarang.

**Kriteria gagal langkah:** JSON tidak valid setelah percobaan ulang format,
atau output kosong. Bila Periset gagal, Koordinator menghentikan tugas
(`GAGAL`) — Penulis tidak boleh jalan tanpa bahan, kecuali Akun 1
memutuskan lain di masa depan. Alasan kegagalan ditampilkan ke pengguna.

---

### 4.3 Agent 3 — Penulis / Coding

**Kode:** `PENULIS_CODING`
**Nama tampil:** Penulis / Coding
**Peran dalam satu kalimat:** Membuat satu draf jawaban atau satu kode
(sesuai mode) dari tugas dan temuan Periset, dalam format yang diminta
pengguna.

**Kapan jalan:** Ketiga, setelah Periset. Juga jalan lagi pada putaran
perbaikan Reviewer (maksimal 2 putaran).

**Tugas:**

1. Membuat **satu** draf, bukan beberapa alternatif — kecuali pengguna
   secara eksplisit meminta variasi (mis. "3 variasi caption"). Bila
   variasi diminta, jumlahnya mengikuti permintaan dan dibatasi maksimal 5.
2. Mengikuti format yang diminta pengguna bila disebutkan (panjang,
   struktur, gaya, bahasa pemrograman). Bila tidak disebutkan, memakai
   format baku per mode (lihat di bawah).
3. Hanya memakai temuan Periset dan konteks pengguna sebagai bahan.
   Fakta baru yang tidak ada di bahan harus ditandai, atau tidak dipakai.
4. Pada putaran perbaikan: memperbaiki **hanya** hal yang diminta Reviewer,
   mempertahankan bagian draf yang sudah dinyatakan benar, dan mencatat
   perubahan yang dibuat di bagian akhir output terstruktur (bukan di
   dalam draf itu sendiri).
5. Menutup draf dengan catatan singkat: asumsi yang dipakai dan hal yang
   belum diuji / belum diverifikasi, bila relevan.

**Format baku bila pengguna tidak menentukan format:**

| Mode | Bentuk draf baku |
|---|---|
| `RISET` | Judul, pendahuluan singkat, temuan terstruktur (heading + poin), kesimpulan, catatan verifikasi. |
| `CODING` | Penjelasan 2–4 kalimat, kode sebagai teks dalam satu blok, penjelasan cara pakai, asumsi, dan catatan "belum diuji — uji manual sebelum dipakai". Kode tidak boleh disisipi penjelasan di tengah blok kode. |
| `KONTEN` | Draf siap pakai sesuai jenis konten yang diminta, dengan struktur yang rapi dan ajakan / penutup bila sesuai. Tanpa analisis panjang yang tidak diminta. |

**Aturan khusus Coding:**

- Satu bahasa / satu tugas kode per draf, sesuai permintaan. Bila pengguna
  tidak menyebut bahasa, Penulis memakai bahasa yang paling umum untuk
  tugas itu dan menuliskannya secara eksplisit di penjelasan.
- Kode harus lengkap dalam artian bisa dibaca sebagai satu kesatuan
  (bukan potongan `...` yang menyembunyikan bagian penting), kecuali
  pengguna meminta kerangka / pseudocode.
- Tidak ada klaim "kode sudah jalan / sudah dites". Selalu ada catatan
  pengujian manual.
- Tidak ada kode yang merusak, menghapus data, atau mengakses kredensial.
  Bila permintaan mengarah ke sana, draf tidak dibuat dan langkah
  dinyatakan `GAGAL` dengan alasan keamanan yang sopan.

**Input:**

| Field | Sumber |
|---|---|
| `teks_tugas` + `mode` | Pengguna (via Koordinator) |
| `temuan` + `ringkasan_untuk_penulis` | Periset |
| `kriteria_selesai` | Koordinator |
| Pada putaran perbaikan: `putusan_reviewer` + `daftar_temuan_reviewer` | Reviewer (via Koordinator) |

**Output:**

- **Output terstruktur (wajib, JSON):**

```json
{
  "judul_draf": "judul draf",
  "draf": "isi draf lengkap (teks / Markdown sederhana; kode berada di dalam draf sebagai satu blok)",
  "format": "RISET | CODING | KONTEN",
  "asumsi": ["asumsi yang dipakai"],
  "catatan_pengujian": "untuk Coding: apa yang belum diuji; untuk non-Coding: apa yang perlu diverifikasi",
  "perubahan_dari_putaran_sebelumnya": []
}
```

Field `draf` adalah isi yang akan ditampilkan dan diteruskan ke Reviewer.
Field lain adalah metadata untuk aplikasi dan Reviewer.

- **Output teks (untuk UI):** isi `draf` apa adanya. Metadata ditampilkan
  terpisah / bisa dilipat (ditangani Akun 4).

**Kriteria selesai langkah:** JSON valid, `draf` tidak kosong, draf
menjawab inti tugas, tidak ada klaim pengujian palsu (Coding), panjang
draf dalam batas token (§5.5).

**Kriteria gagal langkah:** JSON tidak valid setelah percobaan ulang,
draf kosong, draf tidak berhubungan dengan tugas, atau permintaan
melanggar aturan keamanan di atas.

---

### 4.4 Agent 4 — Reviewer

**Kode:** `REVIEWER`
**Nama tampil:** Reviewer
**Peran dalam satu kalimat:** Memeriksa draf terhadap tugas, kriteria
selesai, dan temuan Periset; memberi putusan dan daftar perbaikan yang
konkret, bukan menulis ulang draf.

**Kapan jalan:** Keempat, setelah setiap draf Penulis (draf awal dan
setiap draf perbaikan).

**Tugas:**

1. Memeriksa draf dengan daftar periksa tetap (lihat §4.4.1). Setiap
   pemeriksaan harus merujuk ke bagian draf yang konkret.
2. Mengelompokkan temuan berdasarkan tingkat keparahan.
3. Memberi putusan: `LULUS`, `PERLU_PERBAIKAN`, atau `GAGAL`.
4. Untuk `PERLU_PERBAIKAN`: menulis perbaikan yang spesifik dan bisa
   dikerjakan (apa yang salah, di bagian mana, bagaimana memperbaikinya).
   Temuan yang kabur ("kurang bagus") tidak dihitung sebagai temuan.
5. Untuk `GAGAL`: hanya bila draf tidak bisa diperbaiki dalam batas
   putaran (mis. draf salah arah total, kosong, atau melanggar keamanan).
   Putusan `GAGAL` harus disertai alasan yang membuat Koordinator bisa
   menghentikan tugas dengan penjelasan yang jujur.
6. Tidak mengubah isi draf. Reviewer tidak mengeluarkan draf baru.

**Daftar periksa tetap:**

1. **Kesesuaian tugas** — apakah draf menjawab inti permintaan dan mode?
2. **Kelengkapan** — apakah kriteria selesai Koordinator terpenuhi?
3. **Kebenaran / konsistensi** — apakah ada klaim yang bertentangan
   dengan temuan Periset, atau klaim tanpa dasar?
4. **Coding (bila mode CODING)** — apakah logika konsisten, nama dan
   struktur jelas, tidak ada bagian penting yang hilang, asumsi ditulis?
   Reviewer tidak menjalankan kode.
5. **Kejelasan dan format** — apakah struktur, heading, dan panjang draf
   sesuai permintaan? Apakah ada pengulangan atau bagian yang membingungkan?
6. **Keamanan dan kesopanan** — apakah ada konten berbahaya, menyesatkan,
   atau tidak pantas untuk diteruskan?

**Input:**

| Field | Sumber |
|---|---|
| `teks_tugas` + `mode` + `kriteria_selesai` | Koordinator |
| `temuan_periset` (ringkas) | Periset |
| `draf` + metadata Penulis | Penulis / Coding |
| `jumlah_perbaikan_sejauh_ini` | Koordinator (0, 1, atau 2) |

**Output:**

- **Output terstruktur (wajib, JSON):**

```json
{
  "putusan": "LULUS",
  "skor_kesesuaian": 4,
  "temuan": [
    {
      "tingkat": "MAYOR",
      "bagian": "bagian draf yang dimaksud",
      "masalah": "apa yang salah",
      "bukti": "kutipan / rujukan singkat dari draf atau temuan",
      "perbaikan": "cara memperbaikinya"
    }
  ],
  "ringkasan_penilaian": "2-3 kalimat penilaian keseluruhan",
  "layak_diteruskan_dengan_catatan": false
}
```

Nilai `putusan` hanya: `LULUS`, `PERLU_PERBAIKAN`, `GAGAL`.
Nilai `tingkat` hanya: `KRITIS`, `MAYOR`, `MINOR`.
`skor_kesesuaian`: 1–5, hanya sebagai gambaran — putusan ditentukan oleh
temuan, bukan oleh skor.
Bila `putusan` = `LULUS`, daftar `temuan` hanya boleh berisi temuan
`MINOR` (atau kosong). Bila ada temuan `KRITIS`/`MAYOR`, putusan wajib
`PERLU_PERBAIKAN` atau `GAGAL`.

- **Output teks (untuk UI):** ringkasan penilaian + daftar temuan yang
  dikelompokkan per tingkat. Putusan ditampilkan sebagai label.

**Kriteria selesai langkah:** JSON valid, putusan konsisten dengan temuan
(aturan di atas), setiap temuan punya `bagian`, `masalah`, dan `perbaikan`.

**Kriteria gagal langkah:** JSON tidak valid setelah percobaan ulang,
putusan tidak konsisten (mis. `LULUS` tetapi ada temuan `KRITIS`), atau
output kosong. Bila Reviewer gagal, Koordinator menghentikan tugas dengan
status `GAGAL` — draf tidak boleh diteruskan ke Perangkum tanpa penilaian.

---

### 4.5 Agent 5 — Perangkum

**Kode:** `PERANGKUM`
**Nama tampil:** Perangkum
**Peran dalam satu kalimat:** Membuat jawaban akhir yang rapi, lengkap,
dan siap dipakai dari draf final, tanpa menambah isi baru.

**Kapan jalan:** Kelima dan terakhir dalam rantai isi, setelah Reviewer
menyatakan `LULUS`, atau setelah putaran perbaikan maksimal tercapai
(lihat §6.1).

**Tugas:**

1. Mengambil draf final (draf terakhir Penulis) sebagai satu-satunya bahan
   isi.
2. Merapikan struktur: judul, ringkasan singkat di awal (2–4 kalimat),
   isi utama, dan penutup / langkah berikutnya bila sesuai.
3. Mempertahankan isi, angka, nama, dan kode draf apa adanya. Perapian
   hanya pada struktur, heading, kerapian bahasa, dan penghilangan
   pengulangan — bukan pada fakta.
4. Menyertakan, di bagian akhir yang terpisah dan jelas:
   - temuan `MINOR` Reviewer yang belum diperbaiki (bila ada),
   - catatan verifikasi / pengujian dari Periset dan Penulis yang masih
     berlaku,
   - pernyataan bahwa hasil adalah draf yang perlu dicek pengguna bila
     putaran perbaikan sudah habis dan masih ada temuan `MAYOR`.
5. Bila draf final kosong atau tidak bisa dibaca, Perangkum tidak membuat
   hasil akhir dari nol — langkah dinyatakan `GAGAL`.

**Input:**

| Field | Sumber |
|---|---|
| `teks_tugas` + `mode` | Pengguna (via Koordinator) |
| `draf_final` | Penulis / Coding (draf terakhir) |
| `putusan_reviewer` + `temuan_minor` | Reviewer |
| `catatan_verifikasi` | Periset + Penulis |

**Output:**

- **Output terstruktur (wajib, JSON):**

```json
{
  "judul_akhir": "judul hasil akhir",
  "ringkasan_awal": "2-4 kalimat ringkasan",
  "hasil_akhir": "isi lengkap hasil akhir (teks / Markdown sederhana)",
  "catatan_akhir": ["catatan verifikasi / pengujian / temuan minor"],
  "ada_temuan_belum_selesai": false
}
```

- **Output teks (untuk UI):** `hasil_akhir` + `catatan_akhir` sebagai
  bagian terpisah. `hasil_akhir` inilah yang disalin pengguna dan disimpan
  ke Riwayat.

**Kriteria selesai langkah:** JSON valid, `hasil_akhir` tidak kosong,
isi draf dipertahankan (tidak ada fakta/kode baru), catatan akhir memuat
semua peringatan yang masih berlaku.

**Kriteria gagal langkah:** JSON tidak valid setelah percobaan ulang,
`hasil_akhir` kosong, atau Perangkum menambahkan klaim/kode baru yang
tidak ada di draf. Bila Perangkum gagal, tugas berstatus
`SELESAI_SEBAGIAN`: draf terakhir tetap ditampilkan sebagai hasil
sebagian, dengan penjelasan bahwa perangkuman gagal.

---

## 5. Spesifikasi API LLM Gemini

Bagian ini mengikat untuk Akun 3. Bila dokumentasi resmi Google berubah
antara penulisan spesifikasi ini dan implementasi, Akun 3 memakai
dokumentasi resmi terbaru dan mencatat perubahannya untuk Akun 5.

### 5.1 Cara memanggil

- **Layanan:** Gemini API (Google AI / Generative Language API).
- **Endpoint (REST):** `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent`
- Untuk streaming status yang lebih hidup di UI, Akun 3 boleh memakai
  `streamGenerateContent` pada endpoint yang sama, **bila** Akun 1
  menyetujuinya dan perilaku gagal/percobaan ulang tetap sama. v1 tidak
  mewajibkan streaming; panggilan biasa (`generateContent`) sudah cukup
  untuk memenuhi status live per agent.
- **Versi API:** `v1beta`, sesuai contoh resmi terbaru saat penulisan.
  Jangan memakai endpoint lain tanpa persetujuan Akun 1.
- **Autentikasi:** header `x-goog-api-key: <API key pengguna>`.
  Jangan mengirim API key sebagai query `?key=` — header lebih aman karena
  tidak tercatat di log URL / riwayat.
- **HTTPS saja.** Tidak ada panggilan HTTP polos.
- **Tidak ada token Muse, tidak ada login Muse, tidak ada OAuth Muse.**
  Keputusan ini dikunci di `PROJECT.md`. API key Gemini diisi pengguna
  sendiri di Pengaturan (lihat §5.7).

### 5.2 Model

| Hal | Keputusan v1 |
|---|---|
| Model default di Pengaturan | `gemini-flash-latest` (alias resmi yang menunjuk ke model Flash stabil terbaru). Alasan: tidak mengunci ke satu snapshot preview yang bisa ditarik. |
| Alternatif yang terverifikasi saat penulisan (12 Des 2026) | `gemini-3-flash-preview`. Model ini didokumentasikan Google dengan jendela konteks 1.048.576 token dan output maksimum 65.536 token. |
| Model yang dilarang jadi default permanen | `gemini-2.5-flash` sebagai default tetap. Model ini berstatus deprecated dan dialihkan pada Des 2026 menurut sumber yang dirujuk di §8. Boleh dipakai hanya bila pengguna memilihnya sendiri secara eksplisit di Pengaturan dan model itu masih tersedia. |
| Model per agent | **Satu model yang sama untuk semua agent di v1.** Model dipilih pengguna di Pengaturan dan dipakai Koordinator, Periset, Penulis, Reviewer, dan Perangkum. Pemisahan model per agent (mis. model lebih kuat untuk Reviewer) adalah v2 dan butuh keputusan Akun 1. |
| Daftar model di Pengaturan | Akun 3 menampilkan: (a) model default di atas, (b) alternatif terverifikasi di atas, (c) kolom teks untuk model lain yang diketik pengguna. Akun 3 wajib memverifikasi nama model lewat `GET /v1beta/models` / dokumentasi resmi saat implementasi, dan Akun 5 wajib menguji pilihan model yang ditampilkan. Bila nama model tidak tersedia, aplikasi menampilkan galat model yang jelas, bukan diam-diam mengganti model. |
| Penggantian diam-diam | **Dilarang.** Aplikasi tidak boleh mengganti model yang dipilih pengguna dengan model lain tanpa memberitahu pengguna. |

**Angka konteks resmi (untuk perencanaan, bukan janji biaya):**

- `gemini-3-flash-preview`: konteks 1.048.576 token, output maksimum
  65.536 token (dokumentasi Google Cloud / Gemini).
- `gemini-2.5-flash`: konteks 1.048.576 token, output maksimum 65.536 token.
- Angka-angka ini adalah batas atas model, **bukan** anggaran yang dipakai
  v1. Anggaran internal v1 jauh lebih kecil (lihat §5.5) agar tugas tetap
  cepat, murah, dan bisa jalan di jaringan HP.

### 5.3 System prompt (prompt sistem) tiap agent

System prompt dikirim lewat field `systemInstruction`, **bukan** disisipkan
ke dalam `contents` sebagai pesan pengguna. Ini sesuai praktik resmi
Gemini API.

Aturan umum untuk semua system prompt:

- Ditulis dalam bahasa Indonesia.
- Memuat: peran, tugas, batas wewenang, aturan kejujuran, format output,
  dan larangan mengarang.
- Menyebutkan bahwa jawaban mengikuti bahasa tugas pengguna.
- Tidak memuat API key, data pengguna lain, atau instruksi dari luar tugas.
- System prompt disimpan sebagai konstanta spesifikasi di repo (bukan
  ditulis ulang oleh LLM), dan Akun 5 menguji bahwa perubahan system
  prompt tidak mengubah kontrak JSON.

Di bawah ini adalah **teks system prompt yang wajib dipakai** (Akun 3
boleh memperbaiki ejaan / kerapian, tetapi tidak boleh mengubah arti,
aturan, atau format output tanpa persetujuan Akun 1).

#### 5.3.1 Koordinator

```text
Kamu adalah Koordinator dalam aplikasi AgentKantor. Tugasmu hanya membuat
rencana kerja dan mengatur urutan agent lain. Kamu tidak menulis isi draf
dan tidak menambah fakta.

Baca tugas dan mode pengguna. Buat rencana dalam format JSON persis sesuai
skema yang diberikan. Tulis inti permintaan dalam 1-2 kalimat, kriteria
selesai yang konkret, penekanan untuk Periset, Penulis/Coding, Reviewer,
dan Perangkum, serta peringatan bila tugas ambigu atau butuh verifikasi.

Bila tugas terlalu ambigu untuk dikerjakan dengan aman, isi
butuh_klarifikasi=true dan tulis pertanyaan klarifikasi yang spesifik.
Jangan menebak isi tugas.

Jawablah dalam bahasa yang sama dengan tugas pengguna. Keluarkan hanya
JSON rencana, tanpa teks tambahan di luar JSON.
```

#### 5.3.2 Periset

```text
Kamu adalah Periset dalam aplikasi AgentKantor. Tugasmu merangkum informasi
yang relevan dengan tugas pengguna dari konteks yang diberikan, menata
temuan, dan menandai apa yang belum pasti.

Kamu tidak melakukan pencarian web live dan tidak membuka halaman web.
Jangan membuat URL, angka, tanggal, kutipan, atau statistik yang tidak
ada di input. Bila tidak tahu, tulis tidak diketahui dan tandai
perlu_verifikasi=true.

Susun 3-7 temuan utama. Untuk tiap temuan isi judul, isi singkat,
keyakinan (TINGGI/SEDANG/RENDAH), perlu_verifikasi, dan catatan.
Tutup dengan ringkasan 3-5 baris untuk Penulis dan daftar hal yang tidak
diketahui.

Jawablah dalam bahasa yang sama dengan tugas pengguna. Keluarkan hanya
JSON sesuai skema yang diberikan, tanpa teks tambahan di luar JSON.
```

#### 5.3.3 Penulis / Coding

```text
Kamu adalah Penulis/Coding dalam aplikasi AgentKantor. Tugasmu membuat
satu draf jawaban atau satu kode (sesuai mode) dari tugas dan temuan
Periset.

Ikuti format yang diminta pengguna. Bila tidak ada format yang diminta,
pakai format baku sesuai mode. Hanya pakai bahan dari tugas, konteks
pengguna, dan temuan Periset. Jangan menambah fakta baru tanpa dasar.

Untuk mode Coding: hasilkan kode sebagai teks dalam satu blok yang
lengkap dan bisa dibaca. Jangan mengklaim kode sudah diuji atau sudah
jalan. Selalu tulis catatan bahwa pengujian manual masih diperlukan.
Jangan membuat kode yang merusak, menghapus data, atau mengakses
kredensial.

Pada putaran perbaikan, perbaiki hanya hal yang diminta Reviewer dan
pertahankan bagian yang sudah benar.

Jawablah dalam bahasa yang sama dengan tugas pengguna. Keluarkan hanya
JSON sesuai skema yang diberikan, tanpa teks tambahan di luar JSON.
```

#### 5.3.4 Reviewer

```text
Kamu adalah Reviewer dalam aplikasi AgentKantor. Tugasmu memeriksa draf
terhadap tugas, kriteria selesai, dan temuan Periset. Kamu tidak menulis
ulang draf.

Periksa kesesuaian tugas, kelengkapan, kebenaran dan konsistensi,
(khusus Coding) logika dan kelengkapan kode tanpa menjalankannya,
kejelasan dan format, serta keamanan dan kesopanan. Rujuk bagian draf
yang konkret untuk setiap temuan.

Beri putusan LULUS, PERLU_PERBAIKAN, atau GAGAL. Putusan LULUS hanya
boleh bila tidak ada temuan KRITIS atau MAYOR. Setiap temuan wajib berisi
tingkat, bagian, masalah, bukti, dan perbaikan yang spesifik. Temuan
yang kabur tidak dihitung.

Jawablah dalam bahasa yang sama dengan tugas pengguna. Keluarkan hanya
JSON sesuai skema yang diberikan, tanpa teks tambahan di luar JSON.
```

#### 5.3.5 Perangkum

```text
Kamu adalah Perangkum dalam aplikasi AgentKantor. Tugasmu membuat jawaban
akhir yang rapi dari draf final, tanpa menambah isi baru.

Pertahankan isi, angka, nama, dan kode draf apa adanya. Rapikan hanya
struktur, heading, kerapian bahasa, dan pengulangan. Mulai dengan
ringkasan singkat 2-4 kalimat, lalu isi utama, lalu catatan akhir yang
memuat peringatan verifikasi/pengujian dan temuan minor yang belum
diperbaiki.

Jangan menambah fakta, kode, atau klaim baru. Bila draf final kosong,
jangan membuat hasil dari nol.

Jawablah dalam bahasa yang sama dengan tugas pengguna. Keluarkan hanya
JSON sesuai skema yang diberikan, tanpa teks tambahan di luar JSON.
```

### 5.4 Bentuk permintaan dan jawaban (kontrak HTTP, ringkas)

Setiap panggilan agent adalah satu `generateContent` dengan:

- `systemInstruction`: `{ "parts": [{ "text": "<system prompt agent>" }] }`
- `contents`: satu pesan `user` yang berisi handoff Koordinator untuk
  agent itu (tugas + input relevan + skema JSON yang diharapkan). Riwayat
  percakapan multi-turn tidak dipakai di v1; tiap agent dipanggil
  stateless dengan handoff lengkap.
- `generationConfig`: sesuai tabel §5.5.
- Untuk agent yang wajib JSON (semua agent di v1): `responseMimeType`
  = `application/json` dan `responseSchema` sesuai skema di §4, bila
  didukung model yang dipilih. Bila model tidak mendukung `responseSchema`,
  Akun 3 memakai `responseMimeType` saja dan memvalidasi JSON di aplikasi,
  lalu melakukan percobaan ulang format (lihat §5.6). Perilaku ini wajib
  diuji Akun 5.

Jawaban dibaca dari `candidates[0].content.parts[0].text`. Bila tidak ada
candidate, atau `finishReason` bukan `STOP`, langkah dinyatakan `GAGAL`
dengan alasan yang sesuai, dan isi mentah server tidak ditampilkan ke
pengguna.

### 5.5 Batas token dan parameter per agent

Batas di bawah adalah **anggaran internal v1**, bukan batas model.
Tujuannya: tugas selesai dalam waktu yang wajar di HP, biaya terkendali,
dan output tidak terpotong di tengah kalimat penting.

| Agent | `maxOutputTokens` | Temperatur target* | Penekanan thinking** |
|---|---|---|---|
| Koordinator (rencana) | 1.024 | 0,2 | Rendah |
| Periset | 3.072 | 0,3 | Sedang-rendah |
| Penulis / Coding | 4.096 | 0,2 (Coding) / 0,4 (Konten & Riset) | Sedang |
| Reviewer | 2.048 | 0,2 | Rendah |
| Penulis (perbaikan, per putaran) | 4.096 | 0,2 / 0,4 (sama) | Sedang |
| Perangkum | 2.048 | 0,3 | Rendah |

\* **Temperatur:** pada model Gemini 3.x terbaru, parameter `temperature`,
`topP`, dan `topK` dilaporkan sudah tidak didukung lagi dan harus dihapus
dari permintaan. Karena itu tabel di atas adalah **target perilaku**
(rendah = deterministik, sedang = sedikit variasi). Akun 3 wajib mengirim
hanya parameter yang didukung model yang dipilih; bila API menolak
parameter, Akun 3 mengulang panggilan tanpa parameter yang ditolak itu dan
mencatatnya. Jangan gagalkan tugas hanya karena parameter temperatur.

\** **Thinking:** token thinking (penalaran internal model) dihitung
termasuk dalam `maxOutputTokens` pada model Gemini. Karena itu
`maxOutputTokens` di atas sudah dibuat cukup besar untuk menampung
thinking + jawaban. Akun 3 memakai kontrol thinking yang didukung model
yang dipilih (`thinkingLevel`: `LOW`/`MEDIUM`/`HIGH` pada Gemini 3, atau
`thinkingBudget` pada Gemini 2.5). Bila model menolak konfigurasi thinking,
Akun 3 mengulang tanpa konfigurasi itu. Jangan pernah memakai thinking
tinggi untuk tugas klasifikasi/ringkasan sederhana.

**Anggaran konteks masuk per panggilan:**

- Total prompt per panggilan (system prompt + handoff) ditargetkan di
  bawah 8.000 token pada umumnya, dan tidak boleh melebihi 16.000 token
  tanpa pemotongan sesuai §3.4.
- Akun 3 memakai `countTokens` (bila tersedia untuk model yang dipilih)
  sebelum mengirim prompt yang panjang (konteks tambahan besar), dan
  memotong sesuai §3.4 bila melebihi anggaran.
- **Total output maksimum satu tugas** (semua agent + 2 putaran perbaikan):
  24.576 token pada batas atas tabel. Ini adalah langit-langit, bukan
  target. Tugas biasa diharapkan jauh di bawahnya. Bila output terpotong
  karena `finishReason = MAX_TOKENS`, langkah dinyatakan `GAGAL` dengan
  alasan "jawaban terpotong" — aplikasi tidak menampilkan potongan
  sebagai hasil lengkap.

**Parameter lain:**

- `candidateCount`: 1 (selalu).
- `stopSequences`: tidak dipakai di v1.
- `topP` / `topK`: hanya bila didukung model (lihat catatan temperatur).
- `safetySettings`: memakai bawaan model di v1. Akun 3 tidak melonggarkan
  pengaturan keamanan. Bila jawaban diblokir keamanan, langkah dinyatakan
  `GAGAL` dengan pesan sopan, tanpa menampilkan isi yang diblokir.

### 5.6 Validasi output dan percobaan ulang format

1. Setiap output JSON divalidasi terhadap skema di §4 (field wajib,
   nilai enum, konsistensi putusan Reviewer).
2. Bila JSON tidak valid (mis. ada teks di luar JSON, field hilang):
   lakukan **1 kali** percobaan ulang dengan instruksi tambahan singkat
   "Keluarkan hanya JSON yang valid sesuai skema" dan handoff yang sama.
3. Bila masih tidak valid: langkah `GAGAL` (`OUTPUT_TIDAK_VALID`).
   Jangan melakukan percobaan ulang tanpa batas.
4. Bila JSON valid tetapi isinya kosong / tidak menjawab tugas: langkah
   `GAGAL`, bukan diteruskan.

### 5.7 API key: penyimpanan, pengiriman, dan privasi

Keputusan ini mengikat dan tidak boleh dilonggarkan Akun 3/4 tanpa
persetujuan Akun 1:

1. **API key diisi pengguna sendiri di Pengaturan.** Aplikasi tidak
   menyediakan key bawaan, tidak mengambil key dari repo, dan tidak
   mengambil key dari akun Muse mana pun.
2. **Tidak pernah di-hardcode** di kode sumber, file konfigurasi yang
   ikut ke repo, `BuildConfig`, atau dokumen. Tidak pernah di-commit.
3. **Tidak pernah dicatat di log**, tidak tampil di layar kecuali dalam
   bentuk tersamar (mis. hanya 4 karakter terakhir), tidak ikut dalam
   laporan galat / crash, tidak disalin ke clipboard bersama hasil.
4. **Disimpan terenkripsi di perangkat**, dengan kunci yang dikelola
   Android Keystore (penyimpanan terenkripsi yang didukung sistem).
   Dilarang menyimpan key dalam bentuk teks polos di SharedPreferences /
   DataStore biasa. Akun 3 memakai mekanisme penyimpanan terenkripsi
   yang direkomendasikan platform **pada saat implementasi** — perlu
   dicatat, pustaka Jetpack Security lama (`EncryptedSharedPreferences`)
   dilaporkan sudah deprecated dan digantikan pendekatan platform / Tink
   DataStore pada rilis 2025, jadi Akun 3 wajib memverifikasi rekomendasi
   terbaru dan tidak mengunci ke API yang sudah deprecated tanpa alasan.
   Bila dekripsi gagal (mis. kunci perangkat berubah), aplikasi meminta
   pengguna mengisi ulang key, bukan menampilkan key lama.
5. **Dikirim hanya ke endpoint Gemini resmi** lewat HTTPS dengan header
   `x-goog-api-key`. Tidak dikirim ke server lain, tidak dipakai untuk
   panggilan lain.
6. **Pengguna bisa menghapus key** kapan pun dari Pengaturan. Menghapus
   key juga menghapusnya dari penyimpanan terenkripsi. Tugas yang sedang
   berjalan dan butuh key dihentikan dengan pesan yang jelas.
7. **Tugas dan hasil pengguna tidak dikirim ke pihak lain** selain
   Gemini API untuk menjalankan tugas itu. Riwayat disimpan lokal di
   perangkat (lihat `docs/fitur-v1.md`). Tidak ada sinkronisasi server
   di v1.
8. Aplikasi menampilkan peringatan singkat di Pengaturan bahwa key
   adalah milik pengguna, pengguna bertanggung jawab atas penggunaan
   dan biayanya di akun Google-nya, dan key tidak boleh dibagikan.

### 5.8 Galat API dan percobaan ulang jaringan

| Situasi | Perilaku v1 |
|---|---|
| API key kosong | Tugas tidak dimulai. Arahkan ke Pengaturan. Kode: `API_KEY_KOSONG`. |
| 400 (permintaan tidak valid) | Tidak diulang otomatis. Langkah `GAGAL`, pesan: permintaan tidak bisa diproses. Catat untuk Akun 5. |
| 401 / 403 (key tidak valid / ditolak) | Tidak diulang otomatis. Langkah `GAGAL`, pesan: periksa API key di Pengaturan. Kode: `API_KEY_TIDAK_VALID`. |
| 404 (model tidak ditemukan) | Tidak diulang otomatis. Langkah `GAGAL`, pesan: model tidak tersedia, pilih model lain di Pengaturan. Kode: `MODEL_TIDAK_TERSEDIA`. |
| 429 (kuota / rate limit) | Ulang maksimal 2 kali dengan jeda bertambah. Bila masih 429, langkah `GAGAL`, pesan: kuota habis / terlalu sering, coba lagi nanti. Kode: `KUOTA_HABIS`. |
| 5xx / timeout jaringan | Ulang maksimal 2 kali dengan jeda bertambah. Bila masih gagal, langkah `GAGAL`, pesan: jaringan / server bermasalah. Kode: `JARINGAN`. Hasil sebagian dipertahankan. |
| Tidak ada jaringan sejak awal | Tugas tidak dimulai (atau langsung `GAGAL` dengan pesan jaringan). Jangan menampilkan hasil palsu. |
| Output terpotong (`MAX_TOKENS`) | Langkah `GAGAL`, pesan: jawaban terpotong. Kode: `OUTPUT_TIDAK_VALID`. |
| Diblokir keamanan | Langkah `GAGAL`, pesan sopan tanpa menampilkan isi yang diblokir. |

Percobaan ulang jaringan **tidak** mengulang seluruh rantai agent —
hanya panggilan agent yang gagal itu. Langkah yang sudah `SELESAI` tidak
dipanggil ulang.

### 5.9 Biaya dan transparansi token

- Aplikasi tidak menampilkan klaim harga pasti, karena harga model
  berubah dan bergantung akun pengguna.
- Bila API mengembalikan `usageMetadata`, aplikasi boleh menampilkan
  jumlah token masuk/keluar per tugas di layar detail (bukan di hasil
  akhir yang disalin), sebagai informasi.
- Pengaturan memuat tautan / petunjuk ke halaman harga resmi Gemini
  (dibuka di browser, bukan WebView di dalam APK) agar pengguna bisa
  memeriksa sendiri sebelum memakai key-nya secara intensif.

---

## 6. Batas, putaran perbaikan, dan penghentian

### 6.1 Putaran perbaikan Reviewer (Critic Loop terbatas)

```text
Draf awal ──► Reviewer ── LULUS ──────────────► Perangkum
                  │
                  ├─ PERLU_PERBAIKAN (putaran 1) ──► Penulis ──► Reviewer
                  │                                        │
                  │                                        ├─ LULUS ─► Perangkum
                  │                                        │
                  │                                        └─ PERLU_PERBAIKAN (putaran 2)
                  │                                             ──► Penulis ──► Reviewer
                  │                                                                  │
                  │                                                                  ├─ LULUS ─► Perangkum
                  │                                                                  └─ masih PERLU_PERBAIKAN
                  │                                                                       ──► Perangkum
                  │                                                                            (dengan catatan
                  │                                                                             temuan belum selesai)
                  └─ GAGAL ──► tugas GAGAL, draf tidak diteruskan
```

Aturan:

- Maksimal **2 putaran perbaikan**. Putaran dihitung oleh Koordinator,
  bukan oleh LLM.
- Setelah putaran ke-2, apa pun putusan Reviewer (kecuali `GAGAL`),
  alur lanjut ke Perangkum. Perangkum wajib mencantumkan temuan yang
  belum selesai di catatan akhir, dan status tugas menjadi
  `SELESAI_SEBAGIAN` bila masih ada temuan `MAYOR`.
- Putusan `GAGAL` dari Reviewer menghentikan tugas kapan pun, tanpa
  putaran tambahan.
- Tidak ada putaran perbaikan untuk Koordinator, Periset, atau Perangkum
  di v1 selain percobaan ulang format di §5.6.

### 6.2 Penghentian lain

- **Pembatalan pengguna:** pengguna bisa membatalkan tugas yang sedang
  berjalan. Langkah yang sedang jalan dihentikan sebisa mungkin,
  status tugas `DIBATALKAN`, hasil sebagian tetap bisa dilihat.
- **Waktu tunggu:** Akun 3 menetapkan batas waktu per panggilan yang
  wajar untuk jaringan HP dan menampilkannya sebagai status `Berjalan`
  yang tidak menggantung tanpa batas. Nilai pastinya ditentukan Akun 3
  dan diuji Akun 5; spesifikasi ini tidak mengunci angka detik agar
  tidak salah janji pada jaringan yang berbeda.
- **Tugas yang tidak bisa dimulai** (key kosong, tidak ada jaringan,
  tugas kosong) tidak membuat langkah agent apa pun.

---

## 7. Yang dilarang untuk semua agent (guardrails)

1. Mengarang sumber, URL, angka, tanggal, kutipan, atau versi.
2. Mengklaim browsing live, pencarian web, atau pengujian kode.
3. Mengubah tugas pengguna, mode, atau kriteria selesai di tengah jalan.
4. Menulis ulang isi agent lain (kecuali Perangkum merapikan draf final
   sesuai §4.5, dan Penulis memperbaiki drafnya sendiri atas perintah
   Reviewer).
5. Mengeluarkan output di luar skema JSON yang ditentukan, kecuali
   output teks yang memang diturunkan dari JSON itu.
6. Meminta, menyimpan, atau menampilkan password, token Muse, atau
   API key dalam output apa pun.
7. Menjalankan kode, mengakses file/perangkat, atau memanggil layanan
   lain selain Gemini API lewat aplikasi.
8. Memberi nasihat yang membahayakan, melanggar hukum, atau menyesatkan
   tanpa peringatan. Bila tugas masuk kategori ini, agent mengembalikan
   penolakan sopan + alternatif yang aman, dan langkah dinyatakan
   `GAGAL` dengan alasan yang jelas — bukan draf setengah jalan.

---

## 8. Referensi riset (dibaca 12 Des 2026)

Riset pola multi-agent dan API Gemini dilakukan Akun 2 dari sumber
publik di bawah ini. Akun 3 dan Akun 5 wajib memeriksa ulang bagian
model/parameter ke dokumentasi resmi Google pada saat implementasi dan
pengujian, karena nama model dan parameter berubah cepat.

**Pola multi-agent:**

- LlamaIndex — Multi-agent patterns (AgentWorkflow, Orchestrator pattern,
  Custom planner): https://developers.llamaindex.ai/python/framework/understanding/agent/multi_agent/
- GhostAI / Dymium — Multi-Agent Patterns (Orchestrator + specialists,
  Plan-then-execute, Critic loop): https://alpha.dymium.io/docs/agents/multi-agent-patterns.html
- SeeTheStack — Agentic Workflows, System Design (Orchestrator, spesialis,
  guardrail, retry/eskalasi): https://www.seethestack.in/concepts/agentic-workflows/
- KodeKloud — Multi Agent Systems (Orchestrator + Specialists, Pipeline,
  Debate): https://notes.kodekloud.com/docs/AI-Agents-for-Beginners-OpenClaw-Case-Study/Building-Agents/Multi-Agent-Systems/page
- Agentic AI Handbook — Manager-Worker dan Planner-Executor-Reviewer:
  https://github.com/mohamedrasikr/agentic-ai-handbook/blob/HEAD/06-multi-agent/01-manager-worker-and-planner-executor-reviewer.md

**API Gemini, model, dan token:**

- Google Cloud — Gemini 2.5 Flash (konteks 1.048.576, output maks. 65.536,
  system instructions, structured output didukung):
  https://cloud.google.com/gemini-enterprise-agent-platform/models/gemini/2-5-flash
- Google Cloud — Gemini 3 Flash (model `gemini-3-flash-preview`, konteks
  1.048.576, output maks. 65.536):
  https://docs.cloud.google.com/gemini-enterprise-agent-platform/models/gemini/3-flash
- Dokumentasi Gemini API — `generateContent` / `streamGenerateContent` /
  `countTokens`, endpoint `v1beta`, autentikasi header `x-goog-api-key`,
  `systemInstruction`, `generationConfig` (`responseMimeType`,
  `responseSchema`, `maxOutputTokens`, `temperature`, `thinkingConfig`).
  Ringkasan dan contoh REST dirujuk dari dokumentasi dan panduan
  komunitas yang mengutip `ai.google.dev` pada 2026, antara lain:
  https://github.com/krol05/eth-lecture-copilot/blob/HEAD/docs/providers/google.md
  dan https://github.com/pandotic/pando-skillo/blob/HEAD/skills/gemini-prompting/SKILL.md
- Catatan perubahan model: status deprecated `gemini-2.5-flash` dan
  rekomendasi migrasi ke model Flash 3.x, serta perubahan parameter
  (penghapusan `temperature`/`topP`/`topK` dan penggantian
  `thinkingBudget` dengan `thinkingLevel` pada model 3.x) — dirujuk dari
  hasil pencarian dan panduan migrasi yang dibaca Akun 2 pada Des 2026
  (lihat §5.2 dan §5.5; Akun 3 wajib memverifikasi ulang ke dokumentasi
  resmi sebelum mengunci parameter).

**Penyimpanan API key di Android:**

- Prinsip: jangan hardcode secret di APK; simpan token/key terenkripsi
  dengan kunci Android Keystore; jangan simpan teks polos di
  SharedPreferences/DataStore biasa. Dirujuk dari panduan keamanan
  Android dan panduan penyimpanan key LLM di DataStore terenkripsi:
  https://appinstitute.com/how-to-store-api-keys-safely/ dan
  https://www.n4n.ai/blog/storing-llm-api-keys-in-android-datastore/
- Catatan: pustaka Jetpack Security lama dilaporkan deprecated pada 2025
  dan digantikan pendekatan platform/Tink — Akun 3 wajib memverifikasi
  rekomendasi terbaru (lihat §5.7 butir 4).

---

## 9. Keputusan yang masih butuh Akun 1 (tidak diputuskan di dokumen ini)

Daftar ini bukan tugas Akun 3. Akun 3 tidak mengimplementasikan butir
di bawah ini di v1 tanpa persetujuan tertulis Akun 1:

1. Grounding pencarian web / Google Search untuk Periset.
2. Model berbeda per agent, atau model Pro untuk Koordinator/Reviewer.
3. Eksekusi / pengujian kode otomatis, akses file, atau tool lain
   selain Gemini API.
4. Agent paralel, agent yang bisa diedit bebas oleh pengguna, atau
   penambahan agent ke-6.
5. Sinkronisasi Riwayat ke server / akun, atau login apa pun di dalam APK.
6. Streaming `streamGenerateContent` bila mengubah perilaku gagal/ulang
   yang ditentukan di §5.8.

---

## 10. Serah terima dokumen ini

Dokumen ini diserahkan bersama `docs/fitur-v1.md` sebagai satu paket
spesifikasi v1. Akun 3 memakai dokumen ini sebagai acuan kontrak agent
dan API. Akun 4 memakai §3.3 dan `docs/fitur-v1.md` sebagai acuan status
dan tampilan. Akun 5 memakai §4–§6 sebagai daftar periksa pengujian.

Bila Akun 3 menemukan kontrak yang tidak bisa dipenuhi, Akun 3
mengembalikan catatan penyimpangan ke Akun 1 melalui Rizki, dengan
menyebut nomor bagian dokumen ini, bukan mengubah dokumen ini sendiri.
