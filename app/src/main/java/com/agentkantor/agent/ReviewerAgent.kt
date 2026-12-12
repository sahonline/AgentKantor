package com.agentkantor.agent

/**
 * Agent 4 — Reviewer, sesuai spesifikasi-agent.md §4.4.
 *
 * Reviewer memeriksa draf Penulis/Coding (outputMarkdown) dengan
 * membandingkannya ke brief Koordinator (coordinatorPlan: kriteria
 * berhasil, format hasil) dan konteks Periset (perisetResearch;
 * fallback ke outputTerstruktur bila perlu). Hasilnya: temuan
 * spesifik, koreksi konkret yang dapat diterapkan Perangkum, dan
 * putusan kesiapan yang jelas — bukan pujian umum dan bukan
 * penulisan ulang seluruh draf.
 *
 * Pola v1 adalah evaluator satu putaran (§2.1 butir 3, §4.4):
 * Reviewer TIDAK mengembalikan draf ke Penulis untuk revisi
 * (tidak ada loop Penulis -> Reviewer -> Penulis). Koreksi yang
 * valid wajib dipakai Perangkum di tahap berikutnya (§4.5); karena
 * itu instruksi untuk Perangkum adalah bagian dari output JSON,
 * bukan catatan sampingan.
 *
 * Reviewer TIDAK membuat jawaban final, TIDAK menjalankan kode,
 * TIDAK browsing internet, dan TIDAK mengarang URL, sumber,
 * kutipan, atau angka (§3.3, §4.4). Ia juga tidak boleh mengubah
 * tujuan tugas dan tidak boleh mengarang masalah hanya agar
 * terlihat kritis: bila draf sudah baik, verdict boleh SIAP dan
 * temuan boleh kosong/sedikit.
 *
 * Output: JSON valid sesuai skema §4.4, `maxOutputTokens` 2.500,
 * thinking sedang bila model mendukung, boleh tinggi untuk mode
 * Coding bila model dan kuota pengguna mendukung (§4.4, §5.4).
 * Bila JSON tidak valid, dilakukan 1 kali retry perbaikan format
 * (§5.5). Bila tetap gagal, agent GAGAL — aplikasi tidak menebak
 * isi field yang hilang (§3.3).
 *
 * Bila draf Penulis kosong atau tidak ada (tidak ada hasil
 * Penulis/Coding yang SELESAI dengan outputMarkdown tidak kosong),
 * Reviewer GAGAL dengan pesan aman (OUTPUT_EMPTY) TANPA memanggil
 * API: tidak ada yang dapat diperiksa, dan isi yang hilang tidak
 * boleh ditebak. Jalur normal orchestrator tidak mencapai Reviewer
 * bila Penulis GAGAL (§5.6: pipeline berhenti), tetapi pemeriksaan
 * ini melindungi pemanggilan langsung dan retry agar tidak
 * membuang kuota untuk draf yang tidak ada.
 *
 * Input Reviewer adalah output agent sebelumnya:
 * [AgentInput.previousResults] dari orchestrator selalu berisi
 * hasil Koordinator, Periset, dan Penulis/Coding yang
 * SELESAI/DILEWATI sebelum Reviewer dipanggil. Bila Periset
 * dilewati (§5.6) atau brief/konteks riset tidak tersedia (mis.
 * pemanggilan langsung), Reviewer tetap bekerja dari tugas
 * pengguna + brief/draf yang ada dan mencatat ketiadaan konteks
 * itu di teks pengguna — Reviewer tidak gagal hanya karena
 * konteks Periset tidak ada, agar jalur "lanjut tanpa riset"
 * dan "lanjut tanpa review" tetap dapat dijalankan.
 */
class ReviewerAgent(
    private val geminiClient: GeminiClient
) : Agent {

    override val id: AgentId = AgentId.REVIEWER

    override val maxOutputTokens: Int = GeminiLimits.REVIEWER_MAX_OUTPUT_TOKENS

    override suspend fun run(input: AgentInput): AgentResult {
        if (input.userTask.isBlank()) {
            return AgentResult.failure(
                agent = id,
                kind = AgentErrorKind.INVALID_REQUEST,
                safeMessage = "Tugas kosong. Tulis tugas terlebih dahulu.",
                attempts = 0
            )
        }

        if (input.userTask.length > GeminiLimits.MAX_TASK_CHARS) {
            return AgentResult.failure(
                agent = id,
                kind = AgentErrorKind.INVALID_REQUEST,
                safeMessage = "Tugas melebihi batas ${GeminiLimits.MAX_TASK_CHARS} karakter. Persingkat atau bagi tugas, lalu coba lagi.",
                attempts = 0
            )
        }

        // Draf yang akan diperiksa. Tidak ada draf = tidak ada yang
        // dapat direview; gagal aman tanpa memanggil API dan tanpa
        // menebak isi yang hilang (§3.3, §4.4).
        val draft = draftFrom(input)
        if (draft.isBlank()) {
            return AgentResult.failure(
                agent = id,
                kind = AgentErrorKind.OUTPUT_EMPTY,
                safeMessage = "Draf Penulis/Coding kosong atau tidak ada, sehingga tidak ada yang dapat direview. Ulangi Penulis/Coding terlebih dahulu.",
                attempts = 0
            )
        }

        val userText = buildUserText(input, draft = draft, repairFormat = false)
        var attempts = 0
        var lastFailure: GeminiCallResult.Failure? = null
        var lastRawText: String? = null

        // Percobaan 1 + maksimal 1 retry perbaikan format JSON (§5.5).
        // For-loop (bukan repeat) agar pemanggilan suspend ke Gemini
        // dapat dilakukan di dalam badan fungsi suspend ini.
        for (attemptIndex in 0 until MAX_ATTEMPTS) {
            attempts = attemptIndex + 1

            val textForAttempt = if (attemptIndex == 0) {
                userText
            } else {
                buildUserText(input, draft = draft, repairFormat = true)
            }

            val request = GeminiRequest(
                modelId = input.modelId,
                systemInstruction = SYSTEM_PROMPT,
                userText = textForAttempt,
                maxOutputTokens = maxOutputTokens,
                jsonOutput = true,
                thinkingLevel = GeminiModels.thinkingLevelFor(
                    input.modelId,
                    thinkingLevelForMode(input.mode)
                )
            )

            when (val result = geminiClient.generate(request)) {
                is GeminiCallResult.Failure -> {
                    lastFailure = result
                    // Galat transport/API tidak diulang di sini; retry
                    // transport diatur orchestrator (§5.5). Keluar dan
                    // kembalikan galat agar orchestrator dapat memutuskan.
                    return AgentResult.failure(
                        agent = id,
                        kind = result.kind,
                        safeMessage = result.safeMessage,
                        attempts = attempts
                    )
                }

                is GeminiCallResult.Success -> {
                    lastRawText = result.text

                    // Pertahanan seperti PenulisAgent: klien HTTP
                    // memetakan MAX_TOKENS menjadi Failure, tetapi
                    // klien lain / fake di tes dapat meneruskan
                    // finishReason itu di Success. Output terpotong
                    // tidak boleh dianggap review yang lengkap.
                    if (result.finishReason == "MAX_TOKENS") {
                        return AgentResult.failure(
                            agent = id,
                            kind = AgentErrorKind.OUTPUT_TRUNCATED,
                            safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.OUTPUT_TRUNCATED),
                            attempts = attempts
                        ).copy(outputMentah = result.text)
                    }

                    val parsed = tryParseReview(result.text)
                    if (parsed != null) {
                        return AgentResult(
                            agent = id,
                            status = AgentStatus.SELESAI,
                            outputMentah = result.text,
                            outputTerstruktur = extractJsonObjectText(result.text),
                            pesanErrorAman = null,
                            errorKind = AgentErrorKind.NONE,
                            jumlahPercobaan = attempts,
                            tokenInput = result.usage.inputTokens,
                            tokenOutput = result.usage.outputTokens,
                            reviewerReview = parsed
                        )
                    }

                    // JSON tidak valid: lanjut ke percobaan perbaikan format.
                    lastFailure = GeminiCallResult.Failure(AgentErrorKind.INVALID_JSON)
                }
            }
        }

        return AgentResult.failure(
            agent = id,
            kind = lastFailure?.kind ?: AgentErrorKind.INVALID_JSON,
            safeMessage = lastFailure?.safeMessage
                ?: GeminiSafeMessages.forKind(AgentErrorKind.INVALID_JSON),
            attempts = attempts
        ).copy(outputMentah = lastRawText)
    }

    /**
     * Draf Penulis/Coding yang akan diperiksa: outputMarkdown dari
     * hasil Penulis/Coding yang SELESAI. Bila tidak ada hasil
     * terurai seperti itu, pakai teks tampilan hasil Penulis yang
     * ada (fallback, seperti PenulisAgent untuk hasil Periset).
     * Mengembalikan string kosong bila tidak ada draf sama sekali.
     */
    private fun draftFrom(input: AgentInput): String {
        val penulisResult = input.previousResults
            .firstOrNull { it.agent == AgentId.PENULIS_CODING }
        val markdown = penulisResult
            ?.takeIf { it.status == AgentStatus.SELESAI }
            ?.outputMarkdown
        if (!markdown.isNullOrBlank()) return markdown
        // Fallback: hasil Penulis yang hanya tersedia sebagai teks
        // (mis. pemanggilan langsung). Bila statusnya bukan SELESAI,
        // teksnya tidak dipakai sebagai draf yang dapat diperiksa.
        if (penulisResult?.status == AgentStatus.SELESAI) {
            val text = penulisResult.displayText().orEmpty()
            if (text.isNotBlank()) return text
        }
        return ""
    }

    private fun buildUserText(
        input: AgentInput,
        draft: String,
        repairFormat: Boolean
    ): String {
        val base = StringBuilder()

        base.append("Mode: ").append(input.mode.name).append("\n")
        base.append("Bahasa: ").append(input.language).append("\n\n")
        base.append("Tugas pengguna:\n").append(input.userTask).append("\n\n")
        base.append("Fokus pemeriksaan mode ini: ").append(focusForMode(input.mode)).append("\n\n")

        val coordinatorResult = input.previousResults
            .firstOrNull { it.agent == AgentId.KOORDINATOR && it.status == AgentStatus.SELESAI }
        val plan = coordinatorResult?.coordinatorPlan
        if (plan != null) {
            base.append("Brief Koordinator (bandingkan draf dengan brief ini):\n")
            base.append("Judul: ").append(plan.judulTugas).append("\n")
            base.append("Tujuan akhir: ").append(plan.tujuanAkhir).append("\n")
            base.append("Ringkasan tugas: ").append(plan.ringkasanTugas).append("\n")
            base.append("Format hasil yang diminta: ").append(plan.formatHasil).append("\n")
            base.append("Kriteria berhasil (periksa satu per satu; sebutkan yang belum terpenuhi):\n")
            plan.kriteriaBerhasil.forEach { base.append("- ").append(it).append("\n") }
            val reviewerStep = plan.rencana.firstOrNull { it.agent == AgentId.REVIEWER }
            if (reviewerStep != null) {
                base.append("Instruksi Koordinator untuk Reviewer: ")
                    .append(reviewerStep.instruksi).append("\n")
                base.append("Output yang diharapkan Koordinator: ")
                    .append(reviewerStep.outputYangDiharapkan).append("\n")
            }
            if (plan.asumsi.isNotEmpty()) {
                base.append("Asumsi Koordinator:\n")
                plan.asumsi.forEach { base.append("- ").append(it).append("\n") }
            }
            if (plan.risiko.isNotEmpty()) {
                base.append("Risiko menurut Koordinator:\n")
                plan.risiko.forEach { base.append("- ").append(it).append("\n") }
            }
        } else {
            base.append(
                "Brief Koordinator tidak tersedia sebagai rencana terurai. " +
                    "Periksa draf terhadap tugas pengguna dan mode di atas.\n"
            )
        }
        base.append("\n")

        val perisetResult = input.previousResults
            .firstOrNull { it.agent == AgentId.PERISET }
        val research = perisetResult?.perisetResearch
        if (research != null) {
            base.append("Konteks Periset (periksa apakah draf memakai konteks ini dengan benar dan tidak bertentangan dengannya):\n")
            base.append("Ringkasan konteks: ").append(research.ringkasanKonteks).append("\n")
            base.append("Poin penting:\n")
            research.poinPenting.forEach { poin ->
                base.append("- [").append(poin.jenis.name).append("] ")
                    .append(poin.poin).append(": ").append(poin.penjelasan).append("\n")
            }
            if (research.pilihanPendekatan.isNotEmpty()) {
                base.append("Pilihan pendekatan:\n")
                research.pilihanPendekatan.forEach { pilihan ->
                    base.append("- ").append(pilihan.nama)
                    if (pilihan.rekomendasi) base.append(" (direkomendasikan Periset)")
                    base.append("\n")
                }
            }
            if (research.risikoDanBatasan.isNotEmpty()) {
                base.append("Risiko dan batasan menurut Periset:\n")
                research.risikoDanBatasan.forEach { base.append("- ").append(it).append("\n") }
            }
            if (research.halYangBelumDiketahui.isNotEmpty()) {
                base.append("Hal yang belum diketahui menurut Periset (draf tidak boleh mengisinya dengan karangan):\n")
                research.halYangBelumDiketahui.forEach { base.append("- ").append(it).append("\n") }
            }
            base.append("Rekomendasi Periset untuk Penulis (periksa apakah draf mengikutinya):\n")
            research.rekomendasiUntukPenulis.forEach { base.append("- ").append(it).append("\n") }
        } else if (perisetResult?.status == AgentStatus.DILEWATI) {
            base.append(
                "Periset dilewati oleh pengguna; tidak ada konteks riset. " +
                    "Periksa draf hanya terhadap tugas pengguna dan brief Koordinator di atas. " +
                    "Jangan mengarang konteks riset yang tidak ada.\n"
            )
        } else if (perisetResult?.status == AgentStatus.SELESAI) {
            // Fallback: hasil Periset ada tetapi tidak terurai sebagai
            // PerisetResearch (mis. pemanggilan langsung). Pakai teks
            // sebelumnya yang sudah dibatasi orchestrator (§5.3,
            // penanda "[dipotong oleh aplikasi]" bila dipotong).
            // Teks ini adalah hasil Periset saja, bukan seluruh
            // previousTextFor, agar draf tidak tercampur di sini.
            val perisetText = AgentInput.truncateWithMarker(
                perisetResult.displayText().orEmpty(),
                GeminiLimits.maxPreviousCharsFor(AgentId.REVIEWER)
            )
            if (perisetText.isNotBlank()) {
                base.append("Hasil Periset (teks, bukan konteks terurai):\n")
                    .append(perisetText).append("\n")
            }
        } else {
            base.append(
                "Tidak ada hasil Periset. Periksa draf hanya terhadap tugas pengguna " +
                    "dan brief Koordinator di atas.\n"
            )
        }
        base.append("\n")

        // Bila brief Koordinator tidak terurai, sertakan juga konteks
        // sebelumnya yang sudah dibatasi, agar Reviewer tidak
        // kehilangan output Koordinator/Periset yang hanya tersedia
        // sebagai teks. Draf tidak disertakan lewat jalur ini karena
        // draf sudah disertakan utuh (dengan penanda potong) di bawah.
        if (plan == null) {
            val previous = input.previousTextFor(AgentId.REVIEWER)
            if (previous.isNotBlank()) {
                base.append("Konteks sebelumnya yang relevan:\n").append(previous).append("\n\n")
            }
        }

        // Draf dibatasi sesuai target konteks Reviewer (§5.3) dengan
        // penanda "[dipotong oleh aplikasi]" bila dipotong, agar
        // Reviewer tahu ia tidak melihat draf yang utuh.
        val draftForPrompt = AgentInput.truncateWithMarker(
            draft,
            GeminiLimits.maxPreviousCharsFor(AgentId.REVIEWER)
        )
        base.append("Draf Penulis/Coding yang harus diperiksa (jangan menulis ulang seluruh draf):\n")
            .append(draftForPrompt).append("\n\n")

        base.append(
            "Kembalikan hanya JSON valid dengan field berikut: " +
                "verdict (SIAP | SIAP_DENGAN_KOREKSI | PERLU_PERBAIKAN_BESAR), " +
                "skor_kesiapan (angka 0-100, hanya alat bantu penilaian, bukan jaminan kebenaran), " +
                "yang_sudah_baik (array string, bagian draf yang sudah memenuhi kriteria), " +
                "temuan (array; tiap entri berisi tingkat (TINGGI | SEDANG | RENDAH), " +
                "bagian (string, bagian draf yang bermasalah), " +
                "masalah (string, spesifik), " +
                "koreksi_yang_disarankan (string, konkret dan dapat diterapkan Perangkum, bukan sekadar \"perbaiki bagian ini\")), " +
                "kriteria_belum_terpenuhi (array string, kriteria Koordinator yang belum dipenuhi draf), " +
                "instruksi_untuk_perangkum (array string, koreksi yang wajib dipakai Perangkum; " +
                "kosongkan hanya bila verdict SIAP dan tidak ada koreksi)."
        )
        base.append(
            "\nTemuan harus spesifik: sebutkan bagian dan masalahnya. " +
                "Koreksi harus dapat diterapkan. Jangan mengarang masalah hanya agar terlihat kritis. " +
                "Jika draf sudah baik, verdict boleh SIAP dan temuan boleh kosong/sedikit. " +
                "Jika ada klaim yang tidak dapat diverifikasi, minta Perangkum melembutkan klaim " +
                "atau menandainya perlu verifikasi. Reviewer tidak boleh mengubah tujuan tugas. " +
                "Jangan membuat jawaban final dan jangan menulis ulang seluruh draf. " +
                "Koreksimu dipakai Perangkum di tahap berikutnya; draf tidak dikembalikan ke Penulis. " +
                "Jangan browsing internet, jangan menjalankan kode, dan jangan mengarang " +
                "URL, sumber, kutipan, statistik, harga, atau tanggal."
        )

        if (repairFormat) {
            base.append(
                "\n\nPerbaikan format: jawaban sebelumnya bukan JSON valid. " +
                    "Kembalikan HANYA JSON valid sesuai skema di atas, tanpa teks lain dan tanpa blok kode."
            )
        }

        return base.toString()
    }

    private fun focusForMode(mode: TaskMode): String = when (mode) {
        TaskMode.RISET -> "Logika, klaim tanpa dasar, asumsi tersembunyi, kesimpulan berlebihan."
        TaskMode.CODING -> "Bug, edge case, keamanan, dependensi, kesesuaian stack, kelengkapan langkah tes."
        TaskMode.KONTEN -> "Kesesuaian audiens/platform, hook, alur, kejelasan, gaya, ajakan bertindak."
    }

    /**
     * Level thinking per §4.4: sedang (MEDIUM) untuk semua mode,
     * boleh tinggi (HIGH) untuk mode Coding bila model dan kuota
     * pengguna mendukung. Level ini diteruskan ke
     * [GeminiModels.thinkingLevelFor], yang mengabaikannya untuk
     * model yang tidak mendukung thinking level (§5.4) dan
     * memetakan level yang tidak dikenal ke LOW. Bila kuota
     * pengguna menjadi masalah, Akun 1 cukup meminta level Coding
     * kembali ke MEDIUM; tidak ada logika lain yang bergantung
     * pada level ini.
     */
    private fun thinkingLevelForMode(mode: TaskMode): String = when (mode) {
        TaskMode.CODING -> "HIGH"
        TaskMode.RISET, TaskMode.KONTEN -> "MEDIUM"
    }

    /**
     * Urai dan validasi JSON Reviewer. Mengembalikan null bila
     * teks bukan JSON valid atau gagal validasi skema §4.4.
     * Field yang tidak ada di skema §4.4 diabaikan, bukan ditolak,
     * agar output model yang menambahkan field ekstra tetap dapat
     * dipakai selama field minimum valid.
     */
    fun tryParseReview(rawText: String): ReviewerReview? {
        val jsonText = extractJsonObjectText(rawText) ?: return null

        val root: Map<String, Any?> = try {
            SimpleJson.parseObject(jsonText)
        } catch (e: JsonParseException) {
            return null
        }

        val verdict = ReviewerVerdict.fromSpec(root["verdict"] as? String) ?: return null

        // SimpleJson mengurai semua angka sebagai Double; skor
        // harus angka 0-100. Nilai desimal dalam rentang diterima
        // dan disimpan sebagai Int (bagian desimal dibuang), karena
        // skor hanya alat bantu UI/penilaian (§4.4), bukan ukuran
        // presisi. Bukan angka atau di luar rentang = tidak valid.
        val skorRaw = root["skor_kesiapan"] as? Number ?: return null
        val skor = skorRaw.toInt()
        if (skorRaw.toDouble() < 0.0 || skorRaw.toDouble() > 100.0) return null

        // Field array harus ada dan berisi string saja (boleh
        // kosong), sesuai skema §4.4. Elemen bukan string tidak
        // ditebak menjadi string (§3.3).
        if (!isStringList(root["yang_sudah_baik"]) ||
            root["temuan"] !is List<*> ||
            !isStringList(root["kriteria_belum_terpenuhi"]) ||
            !isStringList(root["instruksi_untuk_perangkum"])
        ) {
            return null
        }

        val temuanRaw = root.objectListField("temuan")
        // objectListField membuang elemen bukan objek secara diam-diam;
        // tolak bila ada elemen temuan yang bukan objek.
        val temuanListRaw = root["temuan"] as List<*>
        if (temuanRaw.size != temuanListRaw.size) return null
        val temuan = ArrayList<ReviewerTemuan>(temuanRaw.size)
        for (temuanMap in temuanRaw) {
            val tingkat = ReviewerTingkat.fromSpec(temuanMap["tingkat"] as? String) ?: return null
            val bagian = temuanMap.stringField("bagian") ?: return null
            val masalah = temuanMap.stringField("masalah") ?: return null
            val koreksi = temuanMap.stringField("koreksi_yang_disarankan") ?: return null
            temuan += ReviewerTemuan(tingkat, bagian, masalah, koreksi)
        }

        val review = ReviewerReview(
            verdict = verdict,
            skorKesiapan = skor,
            yangSudahBaik = root.stringListField("yang_sudah_baik"),
            temuan = temuan,
            kriteriaBelumTerpenuhi = root.stringListField("kriteria_belum_terpenuhi"),
            instruksiUntukPerangkum = root.stringListField("instruksi_untuk_perangkum")
        )

        if (review.validationErrors().isNotEmpty()) return null

        return review
    }

    private fun isStringList(value: Any?): Boolean {
        if (value !is List<*>) return false
        return value.all { it is String }
    }

    /**
     * Ambil objek JSON dari teks mentah: buang pagar kode Markdown
     * bila ada, lalu ambil dari '{' pertama sampai '}' terakhir.
     * Mengembalikan null bila tidak ada objek JSON.
     *
     * Aturan yang sama dengan [CoordinatorAgent.extractJsonObjectText]
     * (§6.9); diduplikasi di sini agar file Koordinator/Periset/
     * Penulis tidak diubah di chat ini, sesuai batas tugas.
     */
    fun extractJsonObjectText(rawText: String): String? {
        var text = rawText.trim()

        if (text.startsWith("```")) {
            text = text.removePrefix("```")
            // Buang label bahasa seperti "json" di baris pertama pagar kode.
            val firstNewline = text.indexOf('\n')
            if (firstNewline >= 0 && text.substring(0, firstNewline).trim().isNotEmpty()) {
                text = text.substring(firstNewline + 1)
            }
            val fenceEnd = text.lastIndexOf("```")
            if (fenceEnd >= 0) {
                text = text.substring(0, fenceEnd)
            }
            text = text.trim()
        }

        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }

    companion object {
        /** Prompt sistem Reviewer, verbatim dari spesifikasi §4.4. */
        const val SYSTEM_PROMPT: String =
            "Kamu adalah Reviewer di aplikasi AgentKantor.\n" +
                "\n" +
                "Tugasmu memeriksa draf Penulis/Coding terhadap tugas asli,\n" +
                "brief Koordinator, kriteria berhasil, dan konteks Periset.\n" +
                "Cari kesalahan, kekurangan, pertentangan, risiko, dan klaim\n" +
                "yang tidak berdasar.\n" +
                "\n" +
                "Jangan menulis ulang seluruh draf. Beri temuan yang spesifik\n" +
                "beserta koreksi yang dapat diterapkan oleh Perangkum.\n" +
                "Jangan mengarang masalah. Jika draf sudah baik, katakan siap.\n" +
                "Untuk Coding, periksa bug, edge case, keamanan, dependensi,\n" +
                "dan langkah tes. Untuk Riset, periksa logika dan ketidakpastian.\n" +
                "Untuk Konten, periksa audiens, alur, kejelasan, dan gaya.\n" +
                "\n" +
                "Kembalikan hanya JSON valid sesuai skema yang diberikan.\n" +
                "Gunakan bahasa yang sama dengan tugas pengguna."

        private const val MAX_ATTEMPTS: Int = 2
    }
}

