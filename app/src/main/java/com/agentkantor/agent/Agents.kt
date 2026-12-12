package com.agentkantor.agent

/**
 * Antarmuka agent v1.
 *
 * Satu agent = satu tanggung jawab, satu pemanggilan terstruktur ke
 * Gemini (atau tanpa pemanggilan bila belum diimplementasikan).
 * Agent tidak memanggil agent lain secara langsung; semua handoff
 * lewat [AgentOrchestrator] (§2.1 spesifikasi: orchestrator-workers
 * deterministik, bukan keputusan bebas model).
 *
 * Agent menerima [AgentInput] yang sudah dibatasi konteksnya oleh
 * orchestrator (§2.3, §5.3). Agent tidak pernah menerima API key:
 * key hanya dipakai [GeminiHttpClient] lewat provider.
 */

/** Input satu pemanggilan agent. */
data class AgentInput(
    val taskId: String,
    val mode: TaskMode,
    val userTask: String,
    val language: String,
    val modelId: String,
    /** Hasil agent sebelumnya yang relevan, dalam urutan pipeline. */
    val previousResults: List<AgentResult> = emptyList()
) {
    /** Teks hasil agent sebelumnya, dipotong sesuai batas agent ini. */
    fun previousTextFor(agent: AgentId): String {
        val maxChars = GeminiLimits.maxPreviousCharsFor(agent)
        val joined = previousResults
            .mapNotNull { it.displayText() }
            .joinToString(separator = "\n\n---\n\n")
        return truncateWithMarker(joined, maxChars)
    }

    companion object {
        fun truncateWithMarker(text: String, maxChars: Int): String {
            if (text.length <= maxChars) return text
            return text.take(maxChars) + "\n[dipotong oleh aplikasi]"
        }
    }
}

interface Agent {
    val id: AgentId

    /** Batas output agent ini, sesuai §4 / §5.3. */
    val maxOutputTokens: Int

    /**
     * Jalankan agent dan kembalikan [AgentResult] dengan status
     * SELESAI atau GAGAL. Orchestrator menambahkan waktu mulai/selesai
     * dan mengakumulasi [AgentResult.jumlahPercobaan] bila agent
     * diulang. Implementasi harus mengembalikan GAGAL (bukan melempar)
     * untuk galat yang sudah dipetakan; hanya pembatalan coroutine
     * yang boleh diteruskan sebagai CancellationException.
     */
    suspend fun run(input: AgentInput): AgentResult
}

/**
 * Placeholder eksplisit untuk agent yang belum diimplementasikan di
 * chat ini. Tugas Akun 3 chat ini HANYA Koordinator; Periset,
 * Penulis/Coding, Reviewer, dan Perangkum dikerjakan di chat baru
 * terpisah, satu agent satu chat.
 *
 * Placeholder ini TIDAK berpura-pura berhasil: ia mengembalikan
 * GAGAL + NOT_IMPLEMENTED tanpa memanggil API, sehingga pipeline
 * berhenti dengan jujur di agent pertama yang belum ada (§5.6) dan
 * Akun 4/Akun 5 dapat melihat dengan jelas agent mana yang belum siap.
 * Jangan mengganti placeholder ini dengan jawaban palsu.
 */
class UnimplementedAgent(
    override val id: AgentId,
    override val maxOutputTokens: Int = 0
) : Agent {
    override suspend fun run(input: AgentInput): AgentResult {
        return AgentResult.failure(
            agent = id,
            kind = AgentErrorKind.NOT_IMPLEMENTED,
            safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.NOT_IMPLEMENTED) +
                " Agent $id dikerjakan di chat terpisah.",
            attempts = 0
        )
    }
}
