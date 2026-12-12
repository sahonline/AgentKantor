package com.agentkantor.agent

/**
 * Kontrak data minimum AgentKantor v1, sesuai spesifikasi-agent.md §6.
 *
 * Nama field memakai konvensi Kotlin (camelCase). Maknanya sama dengan
 * field di §6.1 / §6.2 spesifikasi; perubahan makna butuh persetujuan
 * Akun 1. File ini tidak berisi logika UI dan tidak berisi API key.
 *
 * Catatan: [AgentResult.errorKind], [AgentResult.catatan], dan
 * [AgentResult.coordinatorPlan] adalah tambahan implementasi yang tidak
 * mengubah makna §6.2. [errorKind] dibutuhkan orchestrator untuk
 * menentukan retry (§5.5); [catatan] untuk label "dilewati" dan
 * penanda pemotongan; [coordinatorPlan] adalah tampilan terurai dari
 * [AgentResult.outputTerstruktur] untuk Koordinator, agar Akun 4 tidak
 * perlu mengurai JSON sendiri.
 */

/** Mode tugas v1. Nilai persis seperti di spesifikasi §3.1 / §4. */
enum class TaskMode {
    RISET,
    CODING,
    KONTEN;

    companion object {
        fun fromSpec(value: String?): TaskMode? = when (value?.trim()?.uppercase()) {
            "RISET" -> RISET
            "CODING" -> CODING
            "KONTEN" -> KONTEN
            else -> null
        }
    }
}

/** Lima agent v1, dalam urutan resmi. Urutan ini dikunci; jangan diubah. */
enum class AgentId {
    KOORDINATOR,
    PERISET,
    PENULIS_CODING,
    REVIEWER,
    PERANGKUM;

    companion object {
        /** Urutan pipeline resmi v1. */
        val PIPELINE_ORDER: List<AgentId> = listOf(
            KOORDINATOR,
            PERISET,
            PENULIS_CODING,
            REVIEWER,
            PERANGKUM
        )
    }
}

/** Status satu agent, sesuai spesifikasi §3.2 / §6.2. Selalu tampil teks. */
enum class AgentStatus {
    MENUNGGU,
    BERJALAN,
    SELESAI,
    GAGAL,
    DILEWATI
}

/** Status keseluruhan satu pekerjaan, sesuai spesifikasi §6.1. */
enum class OverallStatus {
    BERJALAN,
    SELESAI,
    GAGAL,
    DIBATALKAN
}

/**
 * Jenis galat yang aman ditampilkan / dipakai untuk keputusan retry.
 * Tidak satu pun nilai di sini boleh membawa API key, header, atau
 * stack trace mentah. Pesan tampilannya ada di [GeminiSafeMessages].
 */
enum class AgentErrorKind {
    NONE,
    API_KEY_MISSING,
    API_KEY_INVALID,
    MODEL_NOT_FOUND,
    INVALID_REQUEST,
    RATE_LIMITED,
    NETWORK_ERROR,
    SERVER_ERROR,
    TIMEOUT,
    SAFETY_BLOCKED,
    INVALID_JSON,
    OUTPUT_EMPTY,
    OUTPUT_TRUNCATED,
    CANCELLED,
    NOT_IMPLEMENTED,
    UNKNOWN
}

/** Pemakaian token dari metadata API, bila tersedia. Keduanya opsional. */
data class GeminiUsage(
    val inputTokens: Int? = null,
    val outputTokens: Int? = null
)

/** Satu langkah rencana Koordinator untuk satu agent berikutnya (§4.1). */
data class CoordinatorPlanStep(
    val agent: AgentId,
    val instruksi: String,
    val outputYangDiharapkan: String
)

/**
 * Hasil urai output JSON Koordinator (§4.1). Field minimum spesifikasi;
 * daftar boleh kosong untuk asumsi / pertanyaan / risiko, tetapi
 * [kriteriaBerhasil] dan [rencana] tidak boleh kosong.
 */
data class CoordinatorPlan(
    val judulTugas: String,
    val tujuanAkhir: String,
    val ringkasanTugas: String,
    val mode: TaskMode,
    val formatHasil: String,
    val kriteriaBerhasil: List<String>,
    val rencana: List<CoordinatorPlanStep>,
    val asumsi: List<String>,
    val pertanyaanKlarifikasi: List<String>,
    val risiko: List<String>
) {
    /**
     * Validasi rencana terhadap mode yang diminta pengguna.
     * Mengembalikan daftar masalah; daftar kosong berarti valid.
     */
    fun validationErrors(expectedMode: TaskMode): List<String> {
        val errors = mutableListOf<String>()
        if (judulTugas.isBlank()) errors += "judul_tugas kosong"
        if (tujuanAkhir.isBlank()) errors += "tujuan_akhir kosong"
        if (ringkasanTugas.isBlank()) errors += "ringkasan_tugas kosong"
        if (formatHasil.isBlank()) errors += "format_hasil kosong"
        if (mode != expectedMode) errors += "mode pada output ($mode) tidak sama dengan mode pengguna ($expectedMode)"
        if (kriteriaBerhasil.isEmpty() || kriteriaBerhasil.any { it.isBlank() }) {
            errors += "kriteria_berhasil kosong atau berisi entri kosong"
        }
        val expectedOrder = listOf(
            AgentId.PERISET,
            AgentId.PENULIS_CODING,
            AgentId.REVIEWER,
            AgentId.PERANGKUM
        )
        if (rencana.map { it.agent } != expectedOrder) {
            errors += "rencana harus berisi tepat 4 agent berikutnya dalam urutan PERISET, PENULIS_CODING, REVIEWER, PERANGKUM"
        }
        if (rencana.any { it.instruksi.isBlank() || it.outputYangDiharapkan.isBlank() }) {
            errors += "rencana berisi instruksi atau output_yang_diharapkan yang kosong"
        }
        return errors
    }
}

/**
 * Hasil satu agent, sesuai spesifikasi §6.2.
 *
 * [outputMentah] hanya untuk debugging lokal; tidak pernah berisi
 * API key karena API key tidak pernah dimasukkan ke prompt/output.
 * [outputTerstruktur] adalah string JSON untuk agent JSON
 * (Koordinator, Periset, Reviewer). [outputMarkdown] untuk
 * Penulis/Coding dan Perangkum.
 */
data class AgentResult(
    val agent: AgentId,
    val status: AgentStatus,
    val outputMentah: String? = null,
    val outputTerstruktur: String? = null,
    val outputMarkdown: String? = null,
    val pesanErrorAman: String? = null,
    val errorKind: AgentErrorKind = AgentErrorKind.NONE,
    val jumlahPercobaan: Int = 0,
    val waktuMulai: Long? = null,
    val waktuSelesai: Long? = null,
    val tokenInput: Int? = null,
    val tokenOutput: Int? = null,
    val catatan: String? = null,
    val coordinatorPlan: CoordinatorPlan? = null
) {
    /** Teks utama untuk diteruskan ke agent berikutnya / ditampilkan. */
    fun displayText(): String? = outputMarkdown ?: outputTerstruktur ?: outputMentah

    companion object {
        fun waiting(agent: AgentId): AgentResult =
            AgentResult(agent = agent, status = AgentStatus.MENUNGGU)

        fun failure(
            agent: AgentId,
            kind: AgentErrorKind,
            safeMessage: String,
            attempts: Int = 0
        ): AgentResult = AgentResult(
            agent = agent,
            status = AgentStatus.GAGAL,
            pesanErrorAman = safeMessage,
            errorKind = kind,
            jumlahPercobaan = attempts
        )
    }
}

/**
 * Satu pekerjaan, sesuai spesifikasi §6.1.
 *
 * [waktuMulai] / [waktuSelesai] memakai epoch millis
 * (System.currentTimeMillis). [judul] diambil dari `judul_tugas`
 * Koordinator; bila Koordinator gagal, orchestrator memakai potongan
 * awal tugas pengguna (fitur-v1.md §3.2). [hasilAkhirMarkdown] hanya
 * diisi dari output Perangkum yang SELESAI; bila Perangkum gagal,
 * nilainya null dan Akun 4 menampilkan draf Penulis/Coding sebagai
 * hasil sementara dari [daftarHasilAgent] (§5.6).
 *
 * [labelHasil] berisi label seperti "Belum direview" atau
 * "Tanpa tahap riset" bila Periset/Reviewer dilewati (§5.6, fitur-v1
 * §4.3). Semua status (SELESAI/GAGAL/DIBATALKAN) dapat disimpan ke
 * riwayat — asumsi Akun 3 dari rekomendasi §10 fitur-v1 butir 4,
 * menunggu penguncian Akun 1.
 */
data class TaskRun(
    val id: String,
    val judul: String,
    val mode: TaskMode,
    val tugasPengguna: String,
    val modelId: String,
    val statusKeseluruhan: OverallStatus,
    val waktuMulai: Long,
    val waktuSelesai: Long? = null,
    val hasilAkhirMarkdown: String? = null,
    val daftarHasilAgent: List<AgentResult> = emptyList(),
    val bahasa: String = "id",
    val labelHasil: List<String> = emptyList()
) {
    fun resultFor(agent: AgentId): AgentResult? =
        daftarHasilAgent.firstOrNull { it.agent == agent }

    fun isFinished(): Boolean = waktuSelesai != null
}
