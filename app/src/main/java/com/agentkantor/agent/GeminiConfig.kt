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
 * Daftar ini harus mudah diperbarui: semua ID model hanya ada di
 * [GeminiModels], bukan tersebar di logika agent. Bila Google mengubah
 * ketersediaan model, Akun 3/Akun 5 cukup memperbarui daftar ini dan
 * menguji ulang Tes Koneksi.
 */
object GeminiModels {

    const val DEFAULT_MODEL_ID: String = "gemini-3.8-flash"

    const val FALLBACK_MODEL_ID: String = "gemini-2.5-flash"

    data class ModelOption(
        val label: String,
        val modelId: String,
        val description: String
    )

    /** Daftar pilihan di Pengaturan, sesuai spesifikasi §5.2 dan fitur-v1 §3.3. */
    val OPTIONS: List<ModelOption> = listOf(
        ModelOption(
            label = "Gemini 3.8 Flash — rekomendasi",
            modelId = "gemini-3.8-flash",
            description = "Pilihan utama: kemampuan agent/coding dan kecepatan kelas Flash."
        ),
        ModelOption(
            label = "Gemini 3.6 Flash",
            modelId = "gemini-3.6-flash",
            description = "Alternatif generasi sebelumnya."
        ),
        ModelOption(
            label = "Gemini 3.5 Flash-Lite — lebih ringan",
            modelId = "gemini-3.5-flash-lite",
            description = "Alternatif lebih ringan/hemat."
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
     * Level thinking untuk model Gemini 3 ke atas.
     *
     * Aturan yang diverifikasi ke dokumentasi/migrasi Gemini 3:
     * `thinking_level` menggantikan `thinking_budget`; parameter
     * `temperature`/`topP`/`topK` tidak dikirim di v1 (§5.4).
     * `gemini-3.8-flash` menolak `minimal` — karena itu level terendah
     * yang dipakai di sini adalah `LOW`, bukan `MINIMAL`.
     * Model 2.5 tidak menerima `thinking_level`; kembalikan null agar
     * konfigurasi thinking diabaikan tanpa menggagalkan tugas (§5.4).
     */
    fun thinkingLevelFor(modelId: String): String? {
        val id = modelId.trim().lowercase()
        return when {
            id.startsWith("gemini-2.5") -> null
            id.startsWith("gemini-3") || id.startsWith("gemini-4") -> "LOW"
            // Model Gemini lain yang belum dikenal: jangan tebak.
            // Kembalikan null agar panggilan tetap jalan dengan default model.
            else -> null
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
