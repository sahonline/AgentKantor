package com.agentkantor.agent

/**
 * Agent 2 — Periset, sesuai spesifikasi-agent.md §4.2.
 *
 * Periset menyusun konteks yang dibutuhkan Penulis/Coding: poin
 * penting, pilihan pendekatan, risiko, asumsi, dan hal yang belum
 * diketahui. Periset TIDAK membuat jawaban final dan TIDAK browsing
 * internet di v1: "pencarian" = pengetahuan model + konteks yang
 * diberikan Koordinator/pengguna (§2.4). Periset tidak boleh
 * mengarang URL, sumber, kutipan, statistik, harga, atau tanggal;
 * informasi yang mungkin berubah wajib ditandai PERLU_VERIFIKASI.
 *
 * Output: JSON valid sesuai skema §4.2, `maxOutputTokens` per mode
 * (Riset 4.000, Coding 3.000, Konten 3.000), thinking sedang bila
 * model mendukung (§4.2, §5.4).
 * Bila JSON tidak valid, dilakukan 1 kali retry perbaikan format
 * (§5.5). Bila tetap gagal, agent GAGAL — aplikasi tidak menebak
 * isi field yang hilang (§3.3).
 *
 * Input Periset adalah output Koordinator: [AgentInput.previousResults]
 * dari orchestrator selalu berisi hasil Koordinator yang SELESAI
 * sebelum Periset dipanggil. Bila brief Koordinator tidak tersedia
 * (mis. pemanggilan langsung), Periset tetap bekerja dari tugas
 * pengguna + mode dengan konteks sebelumnya yang sudah dibatasi,
 * dan mencatat ketiadaan brief itu di teks pengguna — Periset
 * tidak gagal hanya karena brief tidak ada, agar retry Periset
 * (§5.6) tidak terjebak pada kondisi yang sama.
 */
class PerisetAgent(
    private val geminiClient: GeminiClient
) : Agent {

    override val id: AgentId = AgentId.PERISET

    /**
     * Batas atas untuk antarmuka [Agent] (mode Riset).
     * Batas yang benar-benar dipakai tiap pemanggilan dihitung
     * di [run] lewat [GeminiLimits.maxOutputTokensForPeriset],
     * karena batas Periset bergantung pada mode (§4.2).
     */
    override val maxOutputTokens: Int = GeminiLimits.PERISET_MAX_OUTPUT_TOKENS_RISET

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

        val userText = buildUserText(input, repairFormat = false)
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
                buildUserText(input, repairFormat = true)
            }

            val request = GeminiRequest(
                modelId = input.modelId,
                systemInstruction = SYSTEM_PROMPT,
                userText = textForAttempt,
                maxOutputTokens = GeminiLimits.maxOutputTokensForPeriset(input.mode),
                jsonOutput = true,
                thinkingLevel = GeminiModels.thinkingLevelFor(input.modelId, THINKING_LEVEL)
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

                    val parsed = tryParseResearch(result.text)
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
                            perisetResearch = parsed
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

    private fun buildUserText(input: AgentInput, repairFormat: Boolean): String {
        val base = StringBuilder()

        base.append("Mode: ").append(input.mode.name).append("\n")
        base.append("Bahasa: ").append(input.language).append("\n\n")
        base.append("Tugas pengguna:\n").append(input.userTask).append("\n\n")
        base.append("Fokus mode: ").append(focusForMode(input.mode)).append("\n\n")

        val coordinatorResult = input.previousResults
            .firstOrNull { it.agent == AgentId.KOORDINATOR && it.status == AgentStatus.SELESAI }
        val plan = coordinatorResult?.coordinatorPlan
        if (plan != null) {
            base.append("Brief Koordinator:\n")
            base.append("Judul: ").append(plan.judulTugas).append("\n")
            base.append("Tujuan akhir: ").append(plan.tujuanAkhir).append("\n")
            base.append("Ringkasan tugas: ").append(plan.ringkasanTugas).append("\n")
            base.append("Format hasil: ").append(plan.formatHasil).append("\n")
            base.append("Kriteria berhasil:\n")
            plan.kriteriaBerhasil.forEach { base.append("- ").append(it).append("\n") }
            val perisetStep = plan.rencana.firstOrNull { it.agent == AgentId.PERISET }
            if (perisetStep != null) {
                base.append("Instruksi Koordinator untuk Periset: ")
                    .append(perisetStep.instruksi).append("\n")
                base.append("Output yang diharapkan Koordinator: ")
                    .append(perisetStep.outputYangDiharapkan).append("\n")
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
            // Fallback: konteks sebelumnya yang sudah dibatasi orchestrator
            // (§5.3, penanda "[dipotong oleh aplikasi]" bila dipotong).
            // Bukan seluruh riwayat tanpa seleksi.
            val previous = input.previousTextFor(AgentId.PERISET)
            base.append("Brief Koordinator tidak tersedia sebagai rencana terurai. ")
            if (previous.isNotBlank()) {
                base.append("Konteks sebelumnya yang relevan:\n").append(previous).append("\n")
            } else {
                base.append("Bekerja hanya dari tugas pengguna dan mode di atas.\n")
            }
        }
        base.append("\n")

        base.append(
            "Kembalikan hanya JSON valid dengan field berikut: " +
                "ringkasan_konteks (string, tidak kosong), " +
                "poin_penting (array tidak kosong; tiap entri berisi poin (string), " +
                "jenis (FAKTA_STABIL | INFORMASI_DARI_PENGGUNA | ASUMSI | PERLU_VERIFIKASI), " +
                "penjelasan (string)), " +
                "pilihan_pendekatan (array; tiap entri berisi nama (string), " +
                "kelebihan (array string), kekurangan (array string), " +
                "rekomendasi (boolean)), " +
                "risiko_dan_batasan (array string), " +
                "hal_yang_belum_diketahui (array string), " +
                "rekomendasi_untuk_penulis (array string, tidak kosong, konkret dan dapat langsung dipakai)."
        )
        base.append(
            "\nJangan mengarang URL, sumber, kutipan, statistik, harga, atau tanggal. " +
                "Informasi yang mungkin berubah harus ditandai PERLU_VERIFIKASI. " +
                "Pisahkan fakta stabil, informasi dari pengguna, asumsi, dan rekomendasi."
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
        TaskMode.RISET -> "Konsep, sudut pandang, perbandingan, pro-kontra, ketidakpastian."
        TaskMode.CODING -> "Kebutuhan teknis, batasan stack, pendekatan implementasi, edge case, risiko bug."
        TaskMode.KONTEN -> "Audiens, sudut cerita, hook, struktur, gaya bahasa, hal yang harus dihindari."
    }

    /**
     * Urai dan validasi JSON Periset. Mengembalikan null bila
     * teks bukan JSON valid atau gagal validasi skema §4.2.
     * Field yang tidak ada di skema §4.2 diabaikan, bukan ditolak,
     * agar output model yang menambahkan field ekstra tetap dapat
     * dipakai selama field minimum valid.
     */
    fun tryParseResearch(rawText: String): PerisetResearch? {
        val jsonText = extractJsonObjectText(rawText) ?: return null

        val root: Map<String, Any?> = try {
            SimpleJson.parseObject(jsonText)
        } catch (e: JsonParseException) {
            return null
        }

        val ringkasan = root.stringField("ringkasan_konteks") ?: return null

        // Field array harus ada (boleh kosong, kecuali poin_penting
        // dan rekomendasi_untuk_penulis yang divalidasi di bawah),
        // sesuai skema §4.2.
        if (root["poin_penting"] !is List<*> ||
            root["pilihan_pendekatan"] !is List<*> ||
            root["risiko_dan_batasan"] !is List<*> ||
            root["hal_yang_belum_diketahui"] !is List<*> ||
            root["rekomendasi_untuk_penulis"] !is List<*>
        ) {
            return null
        }

        val poinRaw = root.objectListField("poin_penting")
        if (poinRaw.isEmpty()) return null
        val poinPenting = ArrayList<PerisetPoinPenting>(poinRaw.size)
        for (poinMap in poinRaw) {
            val poin = poinMap.stringField("poin") ?: return null
            val jenis = PerisetJenisPoin.fromSpec(poinMap["jenis"] as? String) ?: return null
            val penjelasan = poinMap.stringField("penjelasan") ?: return null
            poinPenting += PerisetPoinPenting(poin, jenis, penjelasan)
        }

        val pilihanRaw = root.objectListField("pilihan_pendekatan")
        val pilihanPendekatan = ArrayList<PerisetPilihanPendekatan>(pilihanRaw.size)
        for (pilihanMap in pilihanRaw) {
            val nama = pilihanMap.stringField("nama") ?: return null
            val rekomendasiRaw = pilihanMap["rekomendasi"]
            if (rekomendasiRaw != null && rekomendasiRaw !is Boolean) return null
            pilihanPendekatan += PerisetPilihanPendekatan(
                nama = nama,
                kelebihan = pilihanMap.stringListField("kelebihan"),
                kekurangan = pilihanMap.stringListField("kekurangan"),
                rekomendasi = rekomendasiRaw as? Boolean ?: false
            )
        }

        val research = PerisetResearch(
            ringkasanKonteks = ringkasan,
            poinPenting = poinPenting,
            pilihanPendekatan = pilihanPendekatan,
            risikoDanBatasan = root.stringListField("risiko_dan_batasan"),
            halYangBelumDiketahui = root.stringListField("hal_yang_belum_diketahui"),
            rekomendasiUntukPenulis = root.stringListField("rekomendasi_untuk_penulis")
        )

        if (research.validationErrors().isNotEmpty()) return null

        return research
    }

    /**
     * Ambil objek JSON dari teks mentah: buang pagar kode Markdown
     * bila ada, lalu ambil dari '{' pertama sampai '}' terakhir.
     * Mengembalikan null bila tidak ada objek JSON.
     *
     * Aturan yang sama dengan [CoordinatorAgent.extractJsonObjectText]
     * (§6.9); diduplikasi di sini agar file Koordinator tidak diubah
     * di chat ini, sesuai batas tugas.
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
        /** Prompt sistem Periset, verbatim dari spesifikasi §4.2. */
        const val SYSTEM_PROMPT: String =
            "Kamu adalah Periset di aplikasi AgentKantor.\n" +
                "\n" +
                "Tugasmu menyusun konteks yang dibutuhkan agent berikutnya:\n" +
                "poin penting, pilihan pendekatan, risiko, asumsi, dan hal yang\n" +
                "belum diketahui. Kamu tidak membuat jawaban final.\n" +
                "\n" +
                "Kamu tidak sedang browsing internet. Jangan mengarang URL, sumber,\n" +
                "kutipan, statistik, harga, atau tanggal. Informasi yang mungkin\n" +
                "berubah harus ditandai PERLU_VERIFIKASI. Pisahkan fakta stabil,\n" +
                "informasi dari pengguna, asumsi, dan rekomendasi.\n" +
                "\n" +
                "Sesuaikan fokus dengan mode tugas: Riset, Coding, atau Konten.\n" +
                "Kembalikan hanya JSON valid sesuai skema yang diberikan.\n" +
                "Gunakan bahasa yang sama dengan tugas pengguna."

        /** Level thinking "sedang" (§4.2) untuk model yang mendukungnya. */
        private const val THINKING_LEVEL: String = "MEDIUM"

        private const val MAX_ATTEMPTS: Int = 2
    }
}
