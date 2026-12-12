package com.agentkantor.agent

/**
 * Agent 1 — Koordinator, sesuai spesifikasi-agent.md §4.1.
 *
 * Koordinator adalah perencana awal: memahami tugas, menentukan
 * tujuan akhir, membuat brief dan rencana untuk 4 agent berikutnya,
 * dan menetapkan kriteria hasil. Koordinator TIDAK membuat jawaban
 * final dan TIDAK melakukan riset panjang.
 *
 * Output: JSON valid sesuai skema §4.1, `maxOutputTokens` 1.200,
 * thinking rendah bila model mendukung (§4.1, §5.4).
 * Bila JSON tidak valid, dilakukan 1 kali retry perbaikan format
 * (§5.5). Bila tetap gagal, agent GAGAL — aplikasi tidak menebak
 * isi field yang hilang (§3.3).
 */
class CoordinatorAgent(
    private val geminiClient: GeminiClient
) : Agent {

    override val id: AgentId = AgentId.KOORDINATOR

    override val maxOutputTokens: Int = GeminiLimits.COORDINATOR_MAX_OUTPUT_TOKENS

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
                maxOutputTokens = maxOutputTokens,
                jsonOutput = true,
                thinkingLevel = GeminiModels.thinkingLevelFor(input.modelId)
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
                    val parsed = tryParsePlan(result.text, input.mode)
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
                            coordinatorPlan = parsed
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
        base.append(
            "Kembalikan hanya JSON valid dengan field berikut: " +
                "judul_tugas (string), tujuan_akhir (string), " +
                "ringkasan_tugas (string), mode (RISET | CODING | KONTEN, sama dengan mode di atas), " +
                "format_hasil (string), kriteria_berhasil (array string, tidak kosong), " +
                "rencana (array tepat 4 langkah dalam urutan PERISET, PENULIS_CODING, REVIEWER, PERANGKUM; " +
                "tiap langkah berisi agent, instruksi, output_yang_diharapkan), " +
                "asumsi (array string), pertanyaan_klarifikasi (array string), " +
                "risiko (array string)."
        )
        if (repairFormat) {
            base.append(
                "\n\nPerbaikan format: jawaban sebelumnya bukan JSON valid. " +
                    "Kembalikan HANYA JSON valid sesuai skema di atas, tanpa teks lain dan tanpa blok kode."
            )
        }
        return base.toString()
    }

    /**
     * Urai dan validasi JSON Koordinator. Mengembalikan null bila
     * teks bukan JSON valid atau gagal validasi skema §4.1.
     */
    fun tryParsePlan(rawText: String, expectedMode: TaskMode): CoordinatorPlan? {
        val jsonText = extractJsonObjectText(rawText) ?: return null
        val root: Map<String, Any?> = try {
            SimpleJson.parseObject(jsonText)
        } catch (e: JsonParseException) {
            return null
        }
        val judul = root.stringField("judul_tugas") ?: return null
        val tujuan = root.stringField("tujuan_akhir") ?: return null
        val ringkasan = root.stringField("ringkasan_tugas") ?: return null
        val formatHasil = root.stringField("format_hasil") ?: return null
        val mode = TaskMode.fromSpec(root["mode"] as? String) ?: return null
        val kriteria = root.stringListField("kriteria_berhasil")
        val rencanaRaw = root.objectListField("rencana")
        if (rencanaRaw.size != 4) return null
        val rencana = ArrayList<CoordinatorPlanStep>(4)
        for (stepMap in rencanaRaw) {
            val agent = when ((stepMap["agent"] as? String)?.trim()?.uppercase()) {
                "PERISET" -> AgentId.PERISET
                "PENULIS_CODING" -> AgentId.PENULIS_CODING
                "REVIEWER" -> AgentId.REVIEWER
                "PERANGKUM" -> AgentId.PERANGKUM
                else -> return null
            }
            val instruksi = stepMap.stringField("instruksi") ?: return null
            val output = stepMap.stringField("output_yang_diharapkan") ?: return null
            rencana += CoordinatorPlanStep(agent, instruksi, output)
        }
        // Field array harus ada (boleh kosong), sesuai skema §4.1.
        if (root["asumsi"] !is List<*> ||
            root["pertanyaan_klarifikasi"] !is List<*> ||
            root["risiko"] !is List<*>
        ) {
            return null
        }
        val plan = CoordinatorPlan(
            judulTugas = judul,
            tujuanAkhir = tujuan,
            ringkasanTugas = ringkasan,
            mode = mode,
            formatHasil = formatHasil,
            kriteriaBerhasil = kriteria,
            rencana = rencana,
            asumsi = root.stringListField("asumsi"),
            pertanyaanKlarifikasi = root.stringListField("pertanyaan_klarifikasi"),
            risiko = root.stringListField("risiko")
        )
        if (plan.validationErrors(expectedMode).isNotEmpty()) return null
        return plan
    }

    /**
     * Ambil objek JSON dari teks mentah: buang pagar kode Markdown
     * bila ada, lalu ambil dari '{' pertama sampai '}' terakhir.
     * Mengembalikan null bila tidak ada objek JSON.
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
        /** Prompt sistem Koordinator, verbatim dari spesifikasi §4.1. */
        const val SYSTEM_PROMPT: String =
            "Kamu adalah Koordinator di aplikasi AgentKantor.\n" +
                "\n" +
                "Tugasmu hanya memahami permintaan pengguna, menentukan tujuan akhir,\n" +
                "membuat brief kerja, dan menyusun instruksi untuk Periset,\n" +
                "Penulis/Coding, Reviewer, dan Perangkum secara berurutan.\n" +
                "\n" +
                "Jangan membuat jawaban final. Jangan melakukan riset panjang.\n" +
                "Jangan menambah agent di luar lima agent AgentKantor.\n" +
                "Jika permintaan ambigu, buat asumsi yang paling masuk akal, catat\n" +
                "asumsi itu, dan tetap buat rencana yang dapat dijalankan.\n" +
                "Pertanyaan klarifikasi hanya dicatat, tidak memblokir pekerjaan.\n" +
                "\n" +
                "Kembalikan hanya JSON valid sesuai skema yang diberikan.\n" +
                "Gunakan bahasa yang sama dengan tugas pengguna."

        private const val MAX_ATTEMPTS: Int = 2
    }
}
