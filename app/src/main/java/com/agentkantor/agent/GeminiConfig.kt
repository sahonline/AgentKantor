package com.agentkantor.agent

/**
 * Konfigurasi model Gemini v1, sesuai spesifikasi-agent.md §5.2–§5.4.
 *
 * Verifikasi ulang 12 Des 2026 ke dokumentasi resmi Google
 * (ai.google.dev/gemini-api/docs/models): `gemini-3.8-flash` terdaftar
 * sebagai model Flash stabil ("most intelligent Flash model", untuk
 * agent/coding), `gemini-3.6-flash` stabil generasi sebelumnya,
 * `gemini-3.5-flash-lite` stabil dan lebih ringan. `gemini-2.5-flash`
 * sudah deprecated dan sejak 1 Des 2026 dialihkan Google ke
 * `gemini-3.5-flash-lite`; karena itu ia hanya fallback kompatibilitas
 * di daftar ini, bukan default, dan aplikasi tidak boleh mengganti
 * model pilihan pengguna diam-diam (§5.2).
 *
 * Perubahan default 12 Des 2026 (keputusan terkunci Akun 1):
 * default lama `gemini-3.8-flash` diganti ke
 * `gemini-3.5-flash-lite` karena kuota harian pemilik akun untuk
 * 3.8 Flash (20 request/hari, sudah habis menurut Akun 1) jauh
 * lebih kecil daripada 3.5 Flash-Lite (500 request/hari menurut
 * Akun 1). Angka kuota itu adalah keterangan Akun 1 tentang akun
 * pemilik, bukan angka yang diverifikasi dari dokumentasi publik
 * Google di chat ini — kuota dapat berbeda menurut tier/proyek.
 * `gemini-3.8-flash` dan `gemini-3.6-flash` tetap tersedia di
 * daftar; hanya default untuk pilihan yang belum disimpan yang
 * pindah. Pilihan model yang sudah tersimpan valid tidak diganti
 * diam-diam oleh perubahan default ini.
 *
 * Verifikasi ulang 12 Des 2026: `gemini-3.5-flash-lite` terdaftar
 * stabil/GA (konteks 1.048.576 token, output maks. 65.536 token,
 * mendukung thinking minimal/low/medium/high) menurut dokumentasi
 * model Google (ai.google.dev/gemini-api/docs/models dan halaman
 * model Gemini 3.5 Flash-Lite di docs.cloud.google.com).
 *
 * Daftar ini harus mudah diperbarui: semua ID model hanya ada di
 * [GeminiModels], bukan tersebar di logika agent. Bila Google mengubah
 * ketersediaan model, Akun 3/Akun 5 cukup memperbarui daftar ini dan
 * menguji ulang Tes Koneksi.
 */
object GeminiModels {

    const val DEFAULT_MODEL_ID: String = "gemini-3.5-flash-lite"

    const val FALLBACK_MODEL_ID: String = "gemini-2.5-flash"

    data class ModelOption(
        val label: String,
        val modelId: String,
        val description: String
    )

    /** Daftar pilihan di Pengaturan, sesuai spesifikasi §5.2 dan fitur-v1 §3.3. */
    val OPTIONS: List<ModelOption> = listOf(
        ModelOption(
            label = "Gemini 3.8 Flash",
            modelId = "gemini-3.8-flash",
            description = "Kemampuan agent/coding dan kecepatan kelas Flash. Bukan default sejak keputusan Akun 1 12 Des 2026 karena kuota harian pemilik."
        ),
        ModelOption(
            label = "Gemini 3.6 Flash",
            modelId = "gemini-3.6-flash",
            description = "Alternatif generasi sebelumnya."
        ),
        ModelOption(
            label = "Gemini 3.5 Flash-Lite — default (rekomendasi)",
            modelId = "gemini-3.5-flash-lite",
            description = "Default: lebih ringan/hemat dan kuota harian lebih besar menurut Akun 1."
        ),
        ModelOption(
            label = "Gemini 2.5 Flash — fallback",
            modelId = "gemini-2.5-flash",
            description = "Fallback kompatibilitas bila model baru tidak tersedia di akun pengguna. Sudah deprecated; Google mengalihkannya ke 3.5 Flash-Lite."
        )
    )

    fun isSupported(modelId: String): Boolean =
        OPTIONS.any { it.modelId == modelId }

    /**
     * Level thinking untuk model Gemini 3 ke atas, dengan level
     * rendah (LOW) sebagai default — sama seperti perilaku lama
     * [thinkingLevelFor] satu argumen, yang dipakai Koordinator.
     *
     * Aturan yang diverifikasi ke dokumentasi/migrasi Gemini 3:
     * `thinking_level` menggantikan `thinking_budget`; parameter
     * `temperature`/`topP`/`topK` tidak dikirim di v1 (§5.4).
     * `gemini-3.8-flash` menolak `minimal` — karena itu level terendah
     * yang dipakai di sini adalah `LOW`, bukan `MINIMAL`.
     * Model 2.5 tidak menerima `thinking_level`; kembalikan null agar
     * konfigurasi thinking diabaikan tanpa menggagalkan tugas (§5.4).
     */
    fun thinkingLevelFor(modelId: String): String? =
        thinkingLevelFor(modelId, desiredLevel = "LOW")

    /**
     * Level thinking per agent, mis. "MEDIUM" (sedang) untuk Periset
     * (§4.2). Level yang diminta dinormalisasi ke huruf besar dan
     * hanya LOW/MEDIUM/HIGH yang diteruskan apa adanya; MINIMAL
     * dipetakan ke LOW karena `gemini-3.8-flash` menolak MINIMAL,
     * dan level lain yang tidak dikenal juga jatuh ke LOW agar
     * panggilan tidak gagal karena nama level yang salah. Model
     * yang tidak dikenal tetap mengembalikan null (jangan tebak).
     */
    fun thinkingLevelFor(modelId: String, desiredLevel: String): String? {
        val id = modelId.trim().lowercase()
        if (id.startsWith("gemini-2.5")) return null
        if (!(id.startsWith("gemini-3") || id.startsWith("gemini-4"))) {
            // Model Gemini lain yang belum dikenal: jangan tebak.
            // Kembalikan null agar panggilan tetap jalan dengan default model.
            return null
        }
        return when (desiredLevel.trim().uppercase()) {
            "MEDIUM", "HIGH" -> desiredLevel.trim().uppercase()
            // LOW dan MINIMAL (serta level tidak dikenal) memakai LOW:
            // level terendah yang diterima gemini-3.8-flash.
            else -> "LOW"
        }
    }
}

/** Endpoint dan batas v1. Satu-satunya host yang boleh menerima API key. */
object GeminiEndpoints {
    const val BASE_URL: String = "https://generativelanguage.googleapis.com/v1beta/models"

    fun generateContentUrl(modelId: String): String =
        "$BASE_URL/$modelId:generateContent"
}

/** Batas aplikasi v1 (bukan batas maksimum model), sesuai §5.3 / §5.5. */
object GeminiLimits {
    /** Timeout satu agent, sesuai §5.5. */
    const val TIMEOUT_PER_AGENT_MS: Long = 90_000L

    /** Batas karakter tugas pengguna, sesuai §5.3 / fitur-v1 §2.1. */
    const val MAX_TASK_CHARS: Int = 20_000

    /** Koordinator, sesuai §4.1. */
    const val COORDINATOR_MAX_OUTPUT_TOKENS: Int = 1_200

    /** Periset mode Riset, sesuai §4.2. */
    const val PERISET_MAX_OUTPUT_TOKENS_RISET: Int = 4_000

    /** Periset mode Coding, sesuai §4.2. */
    const val PERISET_MAX_OUTPUT_TOKENS_CODING: Int = 3_000

    /** Periset mode Konten, sesuai §4.2. */
    const val PERISET_MAX_OUTPUT_TOKENS_KONTEN: Int = 3_000

    /** Batas output Periset per mode (§4.2): Riset 4.000, Coding/Konten 3.000. */
    fun maxOutputTokensForPeriset(mode: TaskMode): Int = when (mode) {
        TaskMode.RISET -> PERISET_MAX_OUTPUT_TOKENS_RISET
        TaskMode.CODING -> PERISET_MAX_OUTPUT_TOKENS_CODING
        TaskMode.KONTEN -> PERISET_MAX_OUTPUT_TOKENS_KONTEN
    }

    /** Penulis/Coding mode Riset, sesuai §4.3. */
    const val PENULIS_MAX_OUTPUT_TOKENS_RISET: Int = 6_000

    /** Penulis/Coding mode Coding, sesuai §4.3. */
    const val PENULIS_MAX_OUTPUT_TOKENS_CODING: Int = 8_000

    /** Penulis/Coding mode Konten, sesuai §4.3. */
    const val PENULIS_MAX_OUTPUT_TOKENS_KONTEN: Int = 6_000

    /** Batas output Penulis/Coding per mode (§4.3): Riset 6.000, Coding 8.000, Konten 6.000. */
    fun maxOutputTokensForPenulis(mode: TaskMode): Int = when (mode) {
        TaskMode.RISET -> PENULIS_MAX_OUTPUT_TOKENS_RISET
        TaskMode.CODING -> PENULIS_MAX_OUTPUT_TOKENS_CODING
        TaskMode.KONTEN -> PENULIS_MAX_OUTPUT_TOKENS_KONTEN
    }

    /** Reviewer, sesuai §4.4: satu batas untuk semua mode. */
    const val REVIEWER_MAX_OUTPUT_TOKENS: Int = 2_500

    /** Perangkum mode Riset, sesuai §4.5. */
    const val PERANGKUM_MAX_OUTPUT_TOKENS_RISET: Int = 5_000

    /** Perangkum mode Coding, sesuai §4.5. */
    const val PERANGKUM_MAX_OUTPUT_TOKENS_CODING: Int = 6_000

    /** Perangkum mode Konten, sesuai §4.5. */
    const val PERANGKUM_MAX_OUTPUT_TOKENS_KONTEN: Int = 5_000

    /** Batas output Perangkum per mode (§4.5): Riset 5.000, Coding 6.000, Konten 5.000. */
    fun maxOutputTokensForPerangkum(mode: TaskMode): Int = when (mode) {
        TaskMode.RISET -> PERANGKUM_MAX_OUTPUT_TOKENS_RISET
        TaskMode.CODING -> PERANGKUM_MAX_OUTPUT_TOKENS_CODING
        TaskMode.KONTEN -> PERANGKUM_MAX_OUTPUT_TOKENS_KONTEN
    }

    /**
     * Perkiraan karakter untuk target konteks input per agent (§5.3).
     * Ini perkiraan kasar (≈4 karakter per token untuk teks Indonesia/
     * Inggris campuran), bukan hitungan token presisi. Dipakai hanya
     * untuk memotong konteks antar-agent dengan penanda
     * "[dipotong oleh aplikasi]". UI tidak wajib menampilkan hitungan
     * token presisi di v1.
     */
    fun maxPreviousCharsFor(agent: AgentId): Int = when (agent) {
        AgentId.KOORDINATOR -> 16_000
        AgentId.PERISET -> 32_000
        AgentId.PENULIS_CODING -> 64_000
        AgentId.REVIEWER -> 80_000
        AgentId.PERANGKUM -> 80_000
    }
}

/**
 * Pesan galat aman berbahasa Indonesia. Tidak pernah berisi API key,
 * header request, body respons mentah, atau stack trace (§5.5, §5.7,
 * fitur-v1 §6). Dipakai [GeminiClient] dan [AgentOrchestrator].
 */
object GeminiSafeMessages {
    fun forKind(kind: AgentErrorKind): String = when (kind) {
        AgentErrorKind.API_KEY_MISSING ->
            "API key Gemini belum diisi. Isi API key di Pengaturan untuk mulai."
        AgentErrorKind.API_KEY_INVALID ->
            "API key ditolak. Periksa API key di Pengaturan."
        AgentErrorKind.MODEL_NOT_FOUND ->
            "Model yang dipilih tidak tersedia. Pilih model lain di Pengaturan."
        AgentErrorKind.INVALID_REQUEST ->
            "Permintaan tidak dapat diproses. Coba persingkat tugas, lalu coba lagi."
        AgentErrorKind.RATE_LIMITED ->
            "Kuota Gemini habis atau terlalu sering dipakai. Coba lagi nanti."
        AgentErrorKind.NETWORK_ERROR ->
            "Tidak ada jaringan atau koneksi terputus. Periksa koneksi, lalu coba lagi."
        AgentErrorKind.SERVER_ERROR ->
            "Server Gemini bermasalah untuk sementara. Coba lagi nanti."
        AgentErrorKind.TIMEOUT ->
            "Agent melebihi batas waktu 90 detik. Coba ulangi agent ini."
        AgentErrorKind.SAFETY_BLOCKED ->
            "Jawaban diblokir filter keamanan. Coba ubah tugas, lalu coba lagi."
        AgentErrorKind.INVALID_JSON ->
            "Jawaban agent tidak dapat dibaca. Coba ulangi agent ini."
        AgentErrorKind.OUTPUT_EMPTY ->
            "Agent tidak memberikan jawaban. Coba ulangi agent ini."
        AgentErrorKind.OUTPUT_TRUNCATED ->
            "Jawaban agent terpotong karena batas token. Coba persingkat tugas, lalu coba lagi."
        AgentErrorKind.CANCELLED ->
            "Tugas dibatalkan. Hasil sebagian masih dapat dilihat."
        AgentErrorKind.NOT_IMPLEMENTED ->
            "Agent ini belum diimplementasikan. Implementasinya dikerjakan di chat terpisah."
        AgentErrorKind.NONE, AgentErrorKind.UNKNOWN ->
            "Terjadi kesalahan. Coba ulangi agent ini."
    }
}
