package com.agentkantor.agent

/**
 * Agent 3 — Penulis/Coding, sesuai spesifikasi-agent.md §4.3.
 *
 * Penulis/Coding membuat draf utama berdasarkan brief Koordinator
 * dan konteks Periset: draf penjelasan/analisis (Riset), solusi
 * kode + penjelasan singkat + cara tes (Coding), atau draf konten
 * siap edit/pakai (Konten). Output: Markdown, bukan JSON.
 *
 * Batas output per mode (§4.3): Riset 6.000, Coding 8.000,
 * Konten 6.000 token; thinking sedang bila model mendukung
 * (§4.3, §5.4).
 *
 * Penulis/Coding HANYA menghasilkan draf berupa teks/kode. Ia
 * TIDAK menjalankan kode di APK, TIDAK browsing internet, TIDAK
 * mengklaim sudah menjalankan/mengubah file atau menguji sesuatu,
 * dan TIDAK mengarang URL, sumber, kutipan, statistik, harga,
 * atau tanggal (§3.3, §4.3). Rekomendasi Periset dipakai sebagai
 * bahan, bukan disalin mentah-mentah tanpa disusun menjadi hasil.
 *
 * Tidak ada retry perbaikan format seperti agent JSON: Markdown
 * tidak punya skema yang bisa diperbaiki. Satu pemanggilan per
 * [run]; retry transport diatur orchestrator (§5.5). Bila output
 * kosong atau terpotong karena batas token, agent GAGAL dengan
 * pesan aman — aplikasi tidak menebak isi yang hilang (§3.3).
 * Pemotongan oleh API sudah dipetakan [GeminiClient] menjadi
 * galat OUTPUT_TRUNCATED (finishReason MAX_TOKENS); [run] juga
 * memeriksanya secara defensif dari [GeminiCallResult.Success]
 * bila klien lain meneruskan finishReason itu.
 *
 * Input Penulis adalah output agent sebelumnya: [AgentInput.previousResults]
 * dari orchestrator selalu berisi hasil Koordinator dan Periset
 * yang SELESAI/DILEWATI sebelum Penulis dipanggil. Bila Periset
 * dilewati (§5.6) atau brief tidak tersedia (mis.
 * pemanggilan langsung), Penulis tetap bekerja dari tugas pengguna
 * + mode + konteks sebelumnya yang sudah dibatasi, dan mencatat
 * ketiadaan konteks itu di teks pengguna — Penulis tidak gagal
 * hanya karena hasil Periset tidak ada, agar jalur "lanjut tanpa
 * riset" tetap dapat menghasilkan draf.
 */
class PenulisAgent(
    private val geminiClient: GeminiClient
) : Agent {

    override val id: AgentId = AgentId.PENULIS_CODING

    /**
     * Batas atas untuk antarmuka [Agent] (mode Coding, 8.000).
     * Batas yang benar-benar dipakai tiap pemanggilan dihitung
     * di [run] lewat [GeminiLimits.maxOutputTokensForPenulis],
     * karena batas Penulis bergantung pada mode (§4.3).
     */
    override val maxOutputTokens: Int = GeminiLimits.PENULIS_MAX_OUTPUT_TOKENS_CODING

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

        val request = GeminiRequest(
            modelId = input.modelId,
            systemInstruction = SYSTEM_PROMPT,
            userText = buildUserText(input),
            maxOutputTokens = GeminiLimits.maxOutputTokensForPenulis(input.mode),
            jsonOutput = false,
            thinkingLevel = GeminiModels.thinkingLevelFor(input.modelId, THINKING_LEVEL)
        )

        return when (val result = geminiClient.generate(request)) {
            is GeminiCallResult.Failure -> {
                // Galat transport/API tidak diulang di sini; retry
                // transport diatur orchestrator (§5.5). Kembalikan
                // galat agar orchestrator dapat memutuskan.
                AgentResult.failure(
                    agent = id,
                    kind = result.kind,
                    safeMessage = result.safeMessage,
                    attempts = 1
                )
            }

            is GeminiCallResult.Success -> {
                if (result.finishReason == "MAX_TOKENS") {
                    return AgentResult.failure(
                        agent = id,
                        kind = AgentErrorKind.OUTPUT_TRUNCATED,
                        safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.OUTPUT_TRUNCATED),
                        attempts = 1
                    ).copy(outputMentah = result.text)
                }
                if (result.text.isBlank()) {
                    return AgentResult.failure(
                        agent = id,
                        kind = AgentErrorKind.OUTPUT_EMPTY,
                        safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.OUTPUT_EMPTY),
                        attempts = 1
                    )
                }
                AgentResult(
                    agent = id,
                    status = AgentStatus.SELESAI,
                    outputMentah = result.text,
                    outputMarkdown = result.text,
                    pesanErrorAman = null,
                    errorKind = AgentErrorKind.NONE,
                    jumlahPercobaan = 1,
                    tokenInput = result.usage.inputTokens,
                    tokenOutput = result.usage.outputTokens
                )
            }
        }
    }

    private fun buildUserText(input: AgentInput): String {
        val base = StringBuilder()

        base.append("Mode: ").append(input.mode.name).append("\n")
        base.append("Bahasa: ").append(input.language).append("\n\n")
        base.append("Tugas pengguna:\n").append(input.userTask).append("\n\n")
        base.append("Fokus mode: ").append(focusForMode(input.mode)).append("\n\n")
        base.append("Struktur draf yang diharapkan:\n")
            .append(structureForMode(input.mode)).append("\n\n")

        val coordinatorResult = input.previousResults
            .firstOrNull { it.agent == AgentId.KOORDINATOR && it.status == AgentStatus.SELESAI }
        val plan = coordinatorResult?.coordinatorPlan
        if (plan != null) {
            base.append("Brief Koordinator:\n")
            base.append("Judul: ").append(plan.judulTugas).append("\n")
            base.append("Tujuan akhir: ").append(plan.tujuanAkhir).append("\n")
            base.append("Ringkasan tugas: ").append(plan.ringkasanTugas).append("\n")
            base.append("Format hasil yang diminta: ").append(plan.formatHasil).append("\n")
            base.append("Kriteria berhasil (draf harus memenuhinya):\n")
            plan.kriteriaBerhasil.forEach { base.append("- ").append(it).append("\n") }
            val penulisStep = plan.rencana.firstOrNull { it.agent == AgentId.PENULIS_CODING }
            if (penulisStep != null) {
                base.append("Instruksi Koordinator untuk Penulis/Coding: ")
                    .append(penulisStep.instruksi).append("\n")
                base.append("Output yang diharapkan Koordinator: ")
                    .append(penulisStep.outputYangDiharapkan).append("\n")
            }
            if (plan.asumsi.isNotEmpty()) {
                base.append("Asumsi Koordinator:\n")
                plan.asumsi.forEach { base.append("- ").append(it).append("\n") }
            }
            if (plan.pertanyaanKlarifikasi.isNotEmpty()) {
                base.append("Pertanyaan klarifikasi Koordinator (dicatat, tidak memblokir):\n")
                plan.pertanyaanKlarifikasi.forEach { base.append("- ").append(it).append("\n") }
            }
            if (plan.risiko.isNotEmpty()) {
                base.append("Risiko menurut Koordinator:\n")
                plan.risiko.forEach { base.append("- ").append(it).append("\n") }
            }
        } else {
            base.append(
                "Brief Koordinator tidak tersedia sebagai rencana terurai. " +
                    "Bekerja dari tugas pengguna, mode, dan konteks sebelumnya di bawah ini.\n"
            )
        }
        base.append("\n")

        val perisetResult = input.previousResults
            .firstOrNull { it.agent == AgentId.PERISET }
        val research = perisetResult?.perisetResearch
        if (research != null) {
            base.append("Konteks Periset (gunakan rekomendasinya; susun menjadi draf, jangan salin mentah-mentah):\n")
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
                    if (pilihan.kelebihan.isNotEmpty()) {
                        base.append("  Kelebihan: ").append(pilihan.kelebihan.joinToString("; ")).append("\n")
                    }
                    if (pilihan.kekurangan.isNotEmpty()) {
                        base.append("  Kekurangan: ").append(pilihan.kekurangan.joinToString("; ")).append("\n")
                    }
                }
            }
            if (research.risikoDanBatasan.isNotEmpty()) {
                base.append("Risiko dan batasan menurut Periset:\n")
                research.risikoDanBatasan.forEach { base.append("- ").append(it).append("\n") }
            }
            if (research.halYangBelumDiketahui.isNotEmpty()) {
                base.append("Hal yang belum diketahui menurut Periset (tandai sebagai ketidakpastian di draf, jangan diisi dengan karangan):\n")
                research.halYangBelumDiketahui.forEach { base.append("- ").append(it).append("\n") }
            }
            base.append("Rekomendasi Periset untuk Penulis (ikuti; bila satu rekomendasi tidak dipakai, alasannya harus terlihat dari draf):\n")
            research.rekomendasiUntukPenulis.forEach { base.append("- ").append(it).append("\n") }
        } else if (perisetResult?.status == AgentStatus.DILEWATI) {
            base.append(
                "Periset dilewati oleh pengguna; tidak ada hasil riset. " +
                    "Buat draf hanya dari tugas pengguna dan brief Koordinator di atas, " +
                    "dan tandai bagian yang tidak pasti sebagai perlu verifikasi.\n"
            )
        } else if (perisetResult?.status == AgentStatus.SELESAI) {
            // Fallback: hasil Periset ada tetapi tidak terurai sebagai
            // PerisetResearch (mis. pemanggilan langsung). Pakai teks
            // sebelumnya yang sudah dibatasi orchestrator (§5.3,
            // penanda "[dipotong oleh aplikasi]" bila dipotong).
            val perisetText = perisetResult.displayText().orEmpty()
            val truncated = AgentInput.truncateWithMarker(
                perisetText,
                GeminiLimits.maxPreviousCharsFor(AgentId.PENULIS_CODING)
            )
            if (truncated.isNotBlank()) {
                base.append("Hasil Periset (teks, bukan rencana terurai):\n")
                    .append(truncated).append("\n")
            }
        } else {
            base.append(
                "Tidak ada hasil Periset. Buat draf hanya dari tugas pengguna " +
                    "dan brief Koordinator di atas, dan tandai bagian yang tidak pasti " +
                    "sebagai perlu verifikasi.\n"
            )
        }
        base.append("\n")

        // Bila brief Koordinator tidak terurai, sertakan juga konteks
        // sebelumnya yang sudah dibatasi, agar Penulis tidak kehilangan
        // output Koordinator/Periset yang hanya tersedia sebagai teks.
        if (plan == null) {
            val previous = input.previousTextFor(AgentId.PENULIS_CODING)
            if (previous.isNotBlank()) {
                base.append("Konteks sebelumnya yang relevan:\n").append(previous).append("\n\n")
            }
        }

        base.append(
            "Hasilkan HANYA Markdown draf utama, tanpa JSON dan tanpa blok kode JSON. " +
                "Ikuti kriteria berhasil Koordinator dan rekomendasi Periset di atas. " +
                "Jangan menulis proses berpikir internal; tulis hasil yang berguna bagi pengguna. " +
                "Jangan mengarang URL, sumber, kutipan, statistik, harga, atau tanggal. " +
                "Jangan mengaku sudah browsing, menjalankan kode, menguji sesuatu, " +
                "atau mengubah file bila itu tidak terjadi. " +
                "Untuk kode, sebutkan bahasa/framework, file yang perlu dibuat/diubah bila relevan, " +
                "dependensi, dan langkah tes — sebagai teks untuk disalin pengguna, bukan sebagai " +
                "klaim bahwa kode sudah dijalankan."
        )

        return base.toString()
    }

    private fun focusForMode(mode: TaskMode): String = when (mode) {
        TaskMode.RISET -> "Penjelasan/analisis yang runtut; pisahkan kesimpulan, asumsi, dan hal yang perlu verifikasi."
        TaskMode.CODING -> "Solusi kode yang lengkap dan benar, penjelasan singkat, cara integrasi, dan cara tes."
        TaskMode.KONTEN -> "Konten siap edit/pakai; ikuti platform, durasi/panjang, audiens, dan gaya yang diminta."
    }

    /**
     * Struktur default §4.3. Bagian yang tidak relevan boleh
     * dihilangkan dan judul bagian boleh disesuaikan dengan tugas;
     * struktur ini adalah panduan di teks pengguna, bukan validasi
     * kaku atas output model — draf Markdown yang tidak kosong
     * tetap diterima agar Reviewer/Perangkum yang menilainya.
     */
    private fun structureForMode(mode: TaskMode): String = when (mode) {
        TaskMode.CODING -> "# [Judul solusi]\n\n## Ringkasan pendekatan\n\n## Kode\n\n## Cara menjalankan / mengintegrasikan\n\n## Cara tes\n\n## Batasan"
        else -> "# [Judul]\n\n[Isi utama]\n\n## Catatan penting\n\n## Langkah berikutnya / cara tes"
    }

    companion object {
        /** Prompt sistem Penulis/Coding, verbatim dari spesifikasi §4.3. */
        const val SYSTEM_PROMPT: String =
            "Kamu adalah Penulis/Coding di aplikasi AgentKantor.\n" +
                "\n" +
                "Tugasmu membuat draf utama berdasarkan tugas pengguna, brief\n" +
                "Koordinator, dan konteks Periset. Ikuti mode yang dipilih:\n" +
                "Riset, Coding, atau Konten.\n" +
                "\n" +
                "Hasilkan Markdown yang rapi dan siap diperiksa Reviewer.\n" +
                "\n" +
                "Jangan mengarang sumber atau data. Jangan mengaku sudah browsing,\n" +
                "menjalankan kode, atau menguji sesuatu bila itu tidak terjadi.\n" +
                "\n" +
                "Untuk Coding, sertakan pendekatan, kode yang diperlukan, cara\n" +
                "integrasi, cara tes, dan batasan. Untuk Konten, ikuti audiens,\n" +
                "format, panjang, dan gaya yang diminta. Untuk Riset, pisahkan\n" +
                "kesimpulan, asumsi, dan hal yang perlu verifikasi.\n" +
                "\n" +
                "Gunakan bahasa yang sama dengan tugas pengguna, kecuali pengguna\n" +
                "meminta bahasa lain."

        /** Level thinking "sedang" (§4.3) untuk model yang mendukungnya. */
        private const val THINKING_LEVEL: String = "MEDIUM"
    }
}
