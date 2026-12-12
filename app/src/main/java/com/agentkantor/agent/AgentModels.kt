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

/** Jenis satu poin penting Periset (§4.2). Wajib dibedakan agar Penulis tahu mana fakta, mana asumsi, dan mana yang perlu verifikasi. */
enum class PerisetJenisPoin {
    FAKTA_STABIL,
    INFORMASI_DARI_PENGGUNA,
    ASUMSI,
    PERLU_VERIFIKASI;

    companion object {
        fun fromSpec(value: String?): PerisetJenisPoin? = when (value?.trim()?.uppercase()) {
            "FAKTA_STABIL" -> FAKTA_STABIL
            "INFORMASI_DARI_PENGGUNA" -> INFORMASI_DARI_PENGGUNA
            "ASUMSI" -> ASUMSI
            "PERLU_VERIFIKASI" -> PERLU_VERIFIKASI
            else -> null
        }
    }
}

/** Satu poin penting dari output JSON Periset (§4.2). */
data class PerisetPoinPenting(
    val poin: String,
    val jenis: PerisetJenisPoin,
    val penjelasan: String
)

/** Satu pilihan pendekatan dari output JSON Periset (§4.2). */
data class PerisetPilihanPendekatan(
    val nama: String,
    val kelebihan: List<String>,
    val kekurangan: List<String>,
    val rekomendasi: Boolean
)

/**
 * Hasil urai output JSON Periset (§4.2). Field minimum spesifikasi;
 * daftar boleh kosong untuk pilihan pendekatan / risiko / hal yang
 * belum diketahui, tetapi [poinPenting] dan [rekomendasiUntukPenulis]
 * tidak boleh kosong, karena Periset wajib memberi konteks yang
 * dapat langsung dipakai Penulis dan rekomendasi yang konkret.
 */
data class PerisetResearch(
    val ringkasanKonteks: String,
    val poinPenting: List<PerisetPoinPenting>,
    val pilihanPendekatan: List<PerisetPilihanPendekatan>,
    val risikoDanBatasan: List<String>,
    val halYangBelumDiketahui: List<String>,
    val rekomendasiUntukPenulis: List<String>
) {
    /**
     * Validasi hasil urai terhadap skema §4.2.
     * Mengembalikan daftar masalah; daftar kosong berarti valid.
     */
    fun validationErrors(): List<String> {
        val errors = mutableListOf<String>()
        if (ringkasanKonteks.isBlank()) errors += "ringkasan_konteks kosong"
        if (poinPenting.isEmpty()) {
            errors += "poin_penting kosong"
        } else if (poinPenting.any { it.poin.isBlank() || it.penjelasan.isBlank() }) {
            errors += "poin_penting berisi poin atau penjelasan yang kosong"
        }
        if (pilihanPendekatan.any {
            it.nama.isBlank() ||
                it.kelebihan.any { entry -> entry.isBlank() } ||
                it.kekurangan.any { entry -> entry.isBlank() }
        }
        ) {
            errors += "pilihan_pendekatan berisi nama, kelebihan, atau kekurangan yang kosong"
        }
        if (risikoDanBatasan.any { it.isBlank() }) {
            errors += "risiko_dan_batasan berisi entri kosong"
        }
        if (halYangBelumDiketahui.any { it.isBlank() }) {
            errors += "hal_yang_belum_diketahui berisi entri kosong"
        }
        if (rekomendasiUntukPenulis.isEmpty() ||
            rekomendasiUntukPenulis.any { it.isBlank() }
        ) {
            errors += "rekomendasi_untuk_penulis kosong atau berisi entri kosong"
        }
        return errors
    }
}

/** Putusan kesiapan Reviewer (§4.4). */
enum class ReviewerVerdict {
    SIAP,
    SIAP_DENGAN_KOREKSI,
    PERLU_PERBAIKAN_BESAR;

    companion object {
        fun fromSpec(value: String?): ReviewerVerdict? = when (value?.trim()?.uppercase()) {
            "SIAP" -> SIAP
            "SIAP_DENGAN_KOREKSI" -> SIAP_DENGAN_KOREKSI
            "PERLU_PERBAIKAN_BESAR" -> PERLU_PERBAIKAN_BESAR
            else -> null
        }
    }
}

/** Tingkat keparahan satu temuan Reviewer (§4.4). */
enum class ReviewerTingkat {
    TINGGI,
    SEDANG,
    RENDAH;

    companion object {
        fun fromSpec(value: String?): ReviewerTingkat? = when (value?.trim()?.uppercase()) {
            "TINGGI" -> TINGGI
            "SEDANG" -> SEDANG
            "RENDAH" -> RENDAH
            else -> null
        }
    }
}

/** Satu temuan Reviewer (§4.4): bagian, masalah spesifik, dan koreksi konkret. */
data class ReviewerTemuan(
    val tingkat: ReviewerTingkat,
    val bagian: String,
    val masalah: String,
    val koreksiYangDisarankan: String
)

/**
 * Hasil urai output JSON Reviewer (§4.4). Field minimum spesifikasi;
 * daftar boleh kosong — temuan boleh kosong/sedikit bila verdict
 * SIAP — tetapi [skorKesiapan] harus 0–100 dan setiap temuan yang
 * ada harus lengkap (tingkat, bagian, masalah, koreksi).
 * Verdict PERLU_PERBAIKAN_BESAR tanpa satu pun temuan ditolak,
 * karena putusan itu tidak berdasar tanpa temuan yang menyebut
 * bagian dan masalahnya.
 */
data class ReviewerReview(
    val verdict: ReviewerVerdict,
    val skorKesiapan: Int,
    val yangSudahBaik: List<String>,
    val temuan: List<ReviewerTemuan>,
    val kriteriaBelumTerpenuhi: List<String>,
    val instruksiUntukPerangkum: List<String>
) {
    /**
     * Validasi hasil urai terhadap skema §4.4.
     * Mengembalikan daftar masalah; daftar kosong berarti valid.
     */
    fun validationErrors(): List<String> {
        val errors = mutableListOf<String>()
        if (skorKesiapan < 0 || skorKesiapan > 100) {
            errors += "skor_kesiapan di luar rentang 0-100"
        }
        if (yangSudahBaik.any { it.isBlank() }) {
            errors += "yang_sudah_baik berisi entri kosong"
        }
        if (temuan.any {
            it.bagian.isBlank() || it.masalah.isBlank() || it.koreksiYangDisarankan.isBlank()
        }
        ) {
            errors += "temuan berisi bagian, masalah, atau koreksi_yang_disarankan yang kosong"
        }
        if (verdict == ReviewerVerdict.PERLU_PERBAIKAN_BESAR && temuan.isEmpty()) {
            errors += "verdict PERLU_PERBAIKAN_BESAR harus disertai temuan"
        }
        if (kriteriaBelumTerpenuhi.any { it.isBlank() }) {
            errors += "kriteria_belum_terpenuhi berisi entri kosong"
        }
        if (instruksiUntukPerangkum.any { it.isBlank() }) {
            errors += "instruksi_untuk_perangkum berisi entri kosong"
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
 * [perisetResearch] adalah tampilan terurai dari
 * [outputTerstruktur] untuk Periset, sejajar dengan
 * [coordinatorPlan] untuk Koordinator, agar Akun 4 dan
 * Penulis/Coding tidak perlu mengurai JSON sendiri.
 * [reviewerReview] adalah tampilan terurai yang sejajar untuk
 * Reviewer, agar Akun 4 dan Perangkum tidak perlu mengurai JSON
 * sendiri untuk membaca verdict, temuan, dan instruksi untuk
 * Perangkum. Penambahan field opsional ini tidak mengubah makna
 * field §6.2 yang lain; alasannya dicatat di laporan serah
 * terima chat ini (Reviewer, agent ke-4).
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
    val coordinatorPlan: CoordinatorPlan? = null,
    val perisetResearch: PerisetResearch? = null,
    val reviewerReview: ReviewerReview? = null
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

