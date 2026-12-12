package com.agentkantor.agent

/**
 * Agent 5 — Perangkum, sesuai spesifikasi-agent.md §4.5.
 *
 * Perangkum membuat hasil akhir yang rapi, utuh, dan siap dipakai:
 * ia merapikan draf Penulis/Coding (outputMarkdown) menjadi hasil
 * akhir yang mandiri, mengikuti brief Koordinator (coordinatorPlan:
 * tujuan akhir, format hasil, kriteria berhasil) dan menerapkan
 * koreksi Reviewer yang valid. Perangkum bukan sekadar memendekkan
 * teks: bila tugas meminta hasil panjang/kode lengkap, hasil akhir
 * tetap harus lengkap; untuk Coding, kode penting tidak boleh
 * dipotong hanya demi ringkas (§4.5).
 *
 * Output: Markdown, bukan JSON. Batas output per mode (§4.5):
 * Riset 5.000, Coding 6.000, Konten 5.000 token; thinking
 * rendah–sedang bila model mendukung — dipakai sedang (MEDIUM),
 * batas atas rentang itu, karena Perangkum harus menimbang koreksi
 * Reviewer terhadap brief dan konteks Periset (§4.5, §5.4).
 *
 * Perangkum WAJIB memakai koreksi Reviewer yang valid:
 * [ReviewerReview] dari [AgentInput.previousResults] bila ada
 * (field `reviewerReview`), dan bila field terurai itu tidak ada
 * tetapi hasil Reviewer yang SELESAI tersedia sebagai teks/JSON,
 * teks `outputTerstruktur` Reviewer itu disertakan apa adanya di
 * teks pengguna sebagai fallback — Perangkum tidak menebak
 * koreksi di luar teks tersebut. Instruksi untuk Perangkum
 * (`instruksi_untuk_perangkum`) dan temuan diterapkan; bagian
 * yang sudah ditandai salah tidak dipertahankan. Bila verdict
 * Reviewer `PERLU_PERBAIKAN_BESAR`, Perangkum memperbaiki sebisa
 * mungkin dari draf + koreksi yang ada, tanpa mengarang isi baru.
 * Bila koreksi bertentangan dengan tugas asli, tugas asli
 * diutamakan dan ketidakpastiannya dicatat (§4.5).
 *
 * Bila Reviewer dilewati (§5.6), Perangkum tetap bekerja dari
 * draf + brief, tanpa koreksi; hasil akhir berlabel
 * "Belum direview" — label itu sudah ditangani orchestrator
 * ([AgentOrchestrator]), bukan oleh agent ini. Bila Periset
 * dilewati, Perangkum tetap bekerja dari draf + brief; hasil
 * akhir berlabel "Tanpa tahap riset" (juga ditangani orchestrator).
 * Bila hasil Reviewer GAGAL atau tidak ada sama sekali (mis.
 * pemanggilan langsung), Perangkum tetap bekerja dari draf +
 * brief dan mencatat tidak ada koreksi yang dapat dipakai —
 * Perangkum tidak gagal hanya karena koreksi tidak ada, agar
 * jalur "lanjut tanpa review" tetap dapat menghasilkan hasil
 * akhir; kegagalan Reviewer sendiri sudah ditangani orchestrator
 * sebelum Perangkum dipanggil di jalur normal (§5.6).
 *
 * Perangkum TIDAK mengarang konten baru, TIDAK menjalankan kode,
 * TIDAK browsing internet, TIDAK mengarang URL, sumber, kutipan,
 * atau angka, dan TIDAK mengubah tujuan tugas (§3.3, §4.5).
 * Klaim yang tidak dapat diverifikasi atau bertentangan dengan
 * konteks Periset dilembutkan atau ditandai perlu verifikasi —
 * isinya tidak dihapus diam-diam. Asumsi dan informasi yang perlu
 * verifikasi ditandai singkat di bagian Catatan di akhir hasil,
 * bila relevan, dan dipisah jelas dari hasil siap pakai (§4.5).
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
 * Bila draf Penulis kosong atau tidak ada (tidak ada hasil
 * Penulis/Coding yang SELESAI dengan outputMarkdown tidak kosong),
 * Perangkum GAGAL dengan pesan aman (OUTPUT_EMPTY) TANPA memanggil
 * API: tidak ada yang dapat dirapikan, dan isi yang hilang tidak
 * boleh ditebak. Jalur normal orchestrator tidak mencapai
 * Perangkum bila Penulis GAGAL (§5.6: pipeline berhenti), tetapi
 * pemeriksaan ini melindungi pemanggilan langsung dan retry agar
 * tidak membuang kuota untuk draf yang tidak ada. Draf yang
 * diterima sudah berakhir dengan penanda "[dipotong oleh aplikasi]"
 * — bukti draf itu sudah dipotong di hulu sebelum sampai ke
 * Perangkum — juga digagalkan tanpa memanggil API
 * (OUTPUT_TRUNCATED): hasil akhir tidak boleh dibuat dari draf
 * yang diketahui tidak utuh.
 *
 * Input Perangkum adalah output agent sebelumnya:
 * [AgentInput.previousResults] dari orchestrator selalu berisi
 * hasil Koordinator, Periset, Penulis/Coding, dan Reviewer yang
 * SELESAI/DILEWATI sebelum Perangkum dipanggil. Bila brief
 * Koordinator atau konteks Periset tidak tersedia sebagai hasil
 * terurai (mis. pemanggilan langsung), Perangkum tetap bekerja
 * dari tugas pengguna + konteks sebelumnya yang sudah dibatasi,
 * dan mencatat ketiadaan konteks itu di teks pengguna — Perangkum
 * tidak gagal hanya karena konteks terurai tidak ada.
 */
class PerangkumAgent(
    private val geminiClient: GeminiClient
) : Agent {

    override val id: AgentId = AgentId.PERANGKUM

    /**
     * Batas atas untuk antarmuka [Agent] (mode Coding, 6.000).
     * Batas yang benar-benar dipakai tiap pemanggilan dihitung
     * di [run] lewat [GeminiLimits.maxOutputTokensForPerangkum],
     * karena batas Perangkum bergantung pada mode (§4.5).
     */
    override val maxOutputTokens: Int = GeminiLimits.PERANGKUM_MAX_OUTPUT_TOKENS_CODING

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

        // Draf yang akan dirapikan. Tidak ada draf = tidak ada yang
        // dapat menjadi hasil akhir; gagal aman tanpa memanggil API
        // dan tanpa menebak isi yang hilang (§3.3, §4.5). Draf yang
        // sudah terpotong di hulu (penanda pemotongan aplikasi di
        // ujung draf) juga gagal tanpa memanggil API.
        val draft = draftFrom(input)
        if (draft.isBlank()) {
            return AgentResult.failure(
                agent = id,
                kind = AgentErrorKind.OUTPUT_EMPTY,
                safeMessage = "Draf Penulis/Coding kosong atau tidak ada, sehingga tidak ada yang dapat dirapikan menjadi hasil akhir. Ulangi Penulis/Coding terlebih dahulu.",
                attempts = 0
            )
        }
        if (isTruncatedDraft(draft)) {
            return AgentResult.failure(
                agent = id,
                kind = AgentErrorKind.OUTPUT_TRUNCATED,
                safeMessage = "Draf Penulis/Coding terpotong, sehingga hasil akhir tidak dapat dibuat dari draf yang tidak utuh. Ulangi Penulis/Coding terlebih dahulu.",
                attempts = 0
            )
        }

        val request = GeminiRequest(
            modelId = input.modelId,
            systemInstruction = SYSTEM_PROMPT,
            userText = buildUserText(input, draft),
            maxOutputTokens = GeminiLimits.maxOutputTokensForPerangkum(input.mode),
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

    /**
     * Draf Penulis/Coding yang akan dirapikan: outputMarkdown dari
     * hasil Penulis/Coding yang SELESAI. Bila tidak ada hasil
     * terurai seperti itu, pakai teks tampilan hasil Penulis yang
     * ada (fallback, seperti ReviewerAgent untuk draf yang sama).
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
        // teksnya tidak dipakai sebagai draf yang dapat dirapikan.
        if (penulisResult?.status == AgentStatus.SELESAI) {
            val text = penulisResult.displayText().orEmpty()
            if (text.isNotBlank()) return text
        }
        return ""
    }

    /**
     * Benar bila draf yang diterima sudah berakhir dengan penanda
     * pemotongan aplikasi ([AgentInput.truncateWithMarker]): draf
     * itu diketahui tidak utuh sebelum Perangkum memanggil API.
     * Penanda yang muncul karena pemotongan draf di dalam
     * [buildUserText] sendiri (draf melebihi target konteks
     * Perangkum §5.3) tidak diperiksa di sini — pemeriksaan ini
     * hanya atas draf apa adanya, sebelum pemotongan prompt.
     */
    private fun isTruncatedDraft(draft: String): Boolean =
        draft.trimEnd().endsWith(TRUNCATION_MARKER)

    private fun buildUserText(input: AgentInput, draft: String): String {
        val base = StringBuilder()

        base.append("Mode: ").append(input.mode.name).append("\n")
        base.append("Bahasa: ").append(input.language).append("\n\n")
        base.append("Tugas pengguna:\n").append(input.userTask).append("\n\n")
        base.append("Fokus mode: ").append(focusForMode(input.mode)).append("\n\n")

        val coordinatorResult = input.previousResults
            .firstOrNull { it.agent == AgentId.KOORDINATOR && it.status == AgentStatus.SELESAI }
        val plan = coordinatorResult?.coordinatorPlan
        if (plan != null) {
            base.append("Brief Koordinator (hasil akhir harus mengikuti brief ini: tujuan akhir, format hasil, dan kriteria berhasil):\n")
            base.append("Judul: ").append(plan.judulTugas).append("\n")
            base.append("Tujuan akhir: ").append(plan.tujuanAkhir).append("\n")
            base.append("Ringkasan tugas: ").append(plan.ringkasanTugas).append("\n")
            base.append("Format hasil yang diminta: ").append(plan.formatHasil).append("\n")
            base.append("Kriteria berhasil (hasil akhir harus memenuhinya):\n")
            plan.kriteriaBerhasil.forEach { base.append("- ").append(it).append("\n") }
            val perangkumStep = plan.rencana.firstOrNull { it.agent == AgentId.PERANGKUM }
            if (perangkumStep != null) {
                base.append("Instruksi Koordinator untuk Perangkum: ")
                    .append(perangkumStep.instruksi).append("\n")
                base.append("Output yang diharapkan Koordinator: ")
                    .append(perangkumStep.outputYangDiharapkan).append("\n")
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
        val research = perisetResult
            ?.takeIf { it.status == AgentStatus.SELESAI }
            ?.perisetResearch
        if (research != null) {
            base.append("Konteks Periset (dipakai untuk catatan ketidakpastian: bila draf berisi klaim yang bertentangan dengan konteks ini atau tidak dapat diverifikasi, lembutkan klaim itu atau tandai perlu verifikasi — jangan menghapus isinya diam-diam):\n")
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
                base.append("Hal yang belum diketahui menurut Periset (jangan diisi dengan karangan di hasil akhir; tandai sebagai perlu verifikasi bila draf menyinggungnya):\n")
                research.halYangBelumDiketahui.forEach { base.append("- ").append(it).append("\n") }
            }
            base.append("Rekomendasi Periset untuk Penulis:\n")
            research.rekomendasiUntukPenulis.forEach { base.append("- ").append(it).append("\n") }
        } else if (perisetResult?.status == AgentStatus.DILEWATI) {
            base.append(
                "Periset dilewati oleh pengguna; tidak ada konteks riset. " +
                    "Rapikan draf hanya dari tugas pengguna dan brief Koordinator di atas, " +
                    "dan tandai bagian yang tidak pasti sebagai perlu verifikasi. " +
                    "Hasil akhir ini tanpa tahap riset.\n"
            )
        } else if (perisetResult?.status == AgentStatus.SELESAI) {
            // Fallback: hasil Periset ada tetapi tidak terurai sebagai
            // PerisetResearch (mis. pemanggilan langsung). Pakai teks
            // sebelumnya yang sudah dibatasi (§5.3, penanda
            // "[dipotong oleh aplikasi]" bila dipotong).
            val perisetText = AgentInput.truncateWithMarker(
                perisetResult.displayText().orEmpty(),
                GeminiLimits.maxPreviousCharsFor(AgentId.PERANGKUM)
            )
            if (perisetText.isNotBlank()) {
                base.append("Hasil Periset (teks, bukan konteks terurai; dipakai untuk catatan ketidakpastian):\n")
                    .append(perisetText).append("\n")
            }
        } else {
            base.append(
                "Tidak ada hasil Periset. Rapikan draf hanya dari tugas pengguna " +
                    "dan brief Koordinator di atas, dan tandai bagian yang tidak pasti " +
                    "sebagai perlu verifikasi.\n"
            )
        }
        base.append("\n")

        // Koreksi Reviewer. Prioritas: hasil terurai (reviewerReview)
        // dari Reviewer yang SELESAI; fallback ke teks/JSON
        // outputTerstruktur bila hasil terurai tidak ada; bila
        // Reviewer dilewati, tidak ada koreksi dan Perangkum tetap
        // bekerja dari draf + brief.
        val reviewerResult = input.previousResults
            .firstOrNull { it.agent == AgentId.REVIEWER }
        val review = reviewerResult
            ?.takeIf { it.status == AgentStatus.SELESAI }
            ?.reviewerReview
        if (review != null) {
            base.append("Koreksi Reviewer yang WAJIB diterapkan (jangan mempertahankan bagian yang sudah ditandai salah):\n")
            base.append("Verdict: ").append(review.verdict.name).append("\n")
            base.append("Skor kesiapan: ").append(review.skorKesiapan).append(" (hanya alat bantu penilaian, bukan jaminan kebenaran)\n")
            if (review.yangSudahBaik.isNotEmpty()) {
                base.append("Yang sudah baik (pertahankan):\n")
                review.yangSudahBaik.forEach { base.append("- ").append(it).append("\n") }
            }
            if (review.temuan.isNotEmpty()) {
                base.append("Temuan (perbaiki tiap temuan di bawah ini):\n")
                review.temuan.forEach { temuan ->
                    base.append("- [").append(temuan.tingkat.name).append("] Bagian: ")
                        .append(temuan.bagian).append(" — Masalah: ").append(temuan.masalah)
                        .append(" — Koreksi: ").append(temuan.koreksiYangDisarankan).append("\n")
                }
            }
            if (review.kriteriaBelumTerpenuhi.isNotEmpty()) {
                base.append("Kriteria Koordinator yang belum terpenuhi menurut Reviewer (penuhi dari draf + koreksi yang ada, tanpa mengarang isi baru):\n")
                review.kriteriaBelumTerpenuhi.forEach { base.append("- ").append(it).append("\n") }
            }
            if (review.instruksiUntukPerangkum.isNotEmpty()) {
                base.append("Instruksi untuk Perangkum (terapkan satu per satu):\n")
                review.instruksiUntukPerangkum.forEach { base.append("- ").append(it).append("\n") }
            }
            if (review.verdict == ReviewerVerdict.PERLU_PERBAIKAN_BESAR) {
                base.append(
                    "Verdict PERLU_PERBAIKAN_BESAR: perbaiki hasil sebisa mungkin dari draf " +
                        "dan koreksi di atas. Jangan mengarang isi baru untuk menutup kekurangan draf; " +
                        "bagian yang tidak dapat diperbaiki dari bahan yang ada ditandai perlu " +
                        "verifikasi atau dilengkapi di bagian Catatan, bukan diisi dengan karangan.\n"
                )
            }
        } else if (reviewerResult?.status == AgentStatus.DILEWATI) {
            base.append(
                "Reviewer dilewati oleh pengguna; tidak ada koreksi Reviewer. " +
                    "Rapikan draf dari tugas pengguna dan brief Koordinator di atas. " +
                    "Hasil akhir ini belum direview.\n"
            )
        } else if (reviewerResult?.status == AgentStatus.SELESAI) {
            // Fallback: hasil Reviewer ada tetapi tidak terurai sebagai
            // ReviewerReview (mis. pemanggilan langsung, atau hasil
            // hanya tersedia sebagai outputTerstruktur). Sertakan
            // teksnya apa adanya agar koreksi di dalamnya tetap dapat
            // dipakai, tanpa menebak field yang hilang.
            val reviewerText = AgentInput.truncateWithMarker(
                reviewerResult.outputTerstruktur
                    ?: reviewerResult.displayText().orEmpty(),
                GeminiLimits.maxPreviousCharsFor(AgentId.PERANGKUM)
            )
            if (reviewerText.isNotBlank()) {
                base.append("Hasil Reviewer (teks/JSON, bukan hasil terurai; terapkan koreksi yang tertulis di dalamnya, jangan mengarang koreksi lain):\n")
                    .append(reviewerText).append("\n")
            } else {
                base.append(
                    "Tidak ada koreksi Reviewer yang dapat dipakai. " +
                        "Rapikan draf dari tugas pengguna dan brief Koordinator di atas.\n"
                )
            }
        } else {
            base.append(
                "Tidak ada koreksi Reviewer yang dapat dipakai. " +
                    "Rapikan draf dari tugas pengguna dan brief Koordinator di atas.\n"
            )
        }
        base.append("\n")

        // Bila brief Koordinator tidak terurai, sertakan juga konteks
        // sebelumnya yang sudah dibatasi, agar Perangkum tidak
        // kehilangan output Koordinator/Periset/Reviewer yang hanya
        // tersedia sebagai teks. Draf tidak disertakan lewat jalur
        // ini secara terpisah karena draf sudah disertakan utuh
        // (dengan penanda potong) di bawah; konteks ini hanya
        // menutup kekurangan bila brief tidak terurai.
        if (plan == null) {
            val previous = input.previousTextFor(AgentId.PERANGKUM)
            if (previous.isNotBlank()) {
                base.append("Konteks sebelumnya yang relevan:\n").append(previous).append("\n\n")
            }
        }

        // Draf dibatasi sesuai target konteks Perangkum (§5.3) dengan
        // penanda "[dipotong oleh aplikasi]" bila dipotong, agar
        // Perangkum tahu ia tidak melihat draf yang utuh dan tidak
        // menebak bagian yang hilang.
        val draftForPrompt = AgentInput.truncateWithMarker(
            draft,
            GeminiLimits.maxPreviousCharsFor(AgentId.PERANGKUM)
        )
        base.append("Draf Penulis/Coding yang harus dirapikan menjadi hasil akhir:\n")
            .append(draftForPrompt).append("\n\n")

        base.append(
            "Hasilkan HANYA Markdown hasil akhir yang mandiri, rapi, dan siap disalin, " +
                "tanpa JSON dan tanpa blok kode JSON. Ikuti tujuan akhir, format hasil, " +
                "dan kriteria berhasil Koordinator di atas. Terapkan koreksi Reviewer yang valid; " +
                "jangan mempertahankan bagian yang sudah ditandai salah. " +
                "Bila koreksi Reviewer bertentangan dengan tugas asli, utamakan tugas asli " +
                "dan catat ketidakpastiannya di bagian Catatan. " +
                "Jangan menambahkan klaim atau fakta baru yang tidak ada di draf atau konteks Periset, " +
                "kecuali transisi/penjelasan seperlunya. Jangan mengubah tujuan tugas. " +
                "Jangan memotong bagian penting hanya agar terlihat ringkas; hasil harus dapat " +
                "berdiri sendiri tanpa membaca output agent sebelumnya. " +
                "Jangan menyebut proses internal agent secara berlebihan; pengguna membutuhkan hasil, " +
                "bukan laporan rapat. " +
                "Bila ada klaim yang tidak dapat diverifikasi atau bertentangan dengan konteks Periset, " +
                "lembutkan klaim itu atau tandai perlu verifikasi — jangan menghapus isinya diam-diam. " +
                "Di akhir hasil, bila relevan, tambahkan bagian singkat Catatan (Asumsi, Perlu verifikasi, " +
                "Langkah berikutnya) yang dipisah jelas dari hasil siap pakai, agar pengguna tahu " +
                "bagian mana yang siap disalin. " +
                "Jangan mengarang URL, sumber, kutipan, statistik, harga, atau tanggal. " +
                "Jangan mengaku sudah browsing, menjalankan kode, menguji sesuatu, " +
                "atau mengubah file bila itu tidak terjadi."
        )

        return base.toString()
    }

    private fun focusForMode(mode: TaskMode): String = when (mode) {
        TaskMode.RISET -> "Hasil utuh dan runtut; pisahkan kesimpulan, asumsi, dan hal yang perlu verifikasi di Catatan bila relevan."
        TaskMode.CODING -> "Kode lengkap dan utuh — jangan memotong kode penting; sertakan cara menjalankan/mengintegrasikan dan cara tes dari draf."
        TaskMode.KONTEN -> "Naskah siap pakai; pisahkan naskah siap pakai dari catatan produksi bila keduanya ada."
    }

    companion object {
        /** Prompt sistem Perangkum, verbatim dari spesifikasi §4.5. */
        const val SYSTEM_PROMPT: String =
            "Kamu adalah Perangkum di aplikasi AgentKantor.\n" +
                "\n" +
                "Tugasmu membuat hasil akhir yang rapi dan siap dipakai dari\n" +
                "draf Penulis/Coding, dengan menerapkan koreksi Reviewer yang\n" +
                "valid dan mengikuti brief Koordinator.\n" +
                "\n" +
                "Hasil akhir harus dapat berdiri sendiri. Jangan menambahkan\n" +
                "klaim baru yang tidak berdasar. Jangan memotong bagian penting\n" +
                "hanya agar terlihat ringkas. Tandai asumsi dan informasi yang\n" +
                "perlu verifikasi secara singkat bila relevan. Pisahkan hasil\n" +
                "siap pakai dari catatan internal.\n" +
                "\n" +
                "Hasilkan Markdown final dalam bahasa yang sama dengan tugas\n" +
                "pengguna, kecuali pengguna meminta bahasa lain."

        /** Level thinking "sedang" (§4.5: rendah–sedang) untuk model yang mendukungnya. */
        private const val THINKING_LEVEL: String = "MEDIUM"

        /** Penanda pemotongan dari [AgentInput.truncateWithMarker] (§5.3). */
        private const val TRUNCATION_MARKER: String = "[dipotong oleh aplikasi]"
    }
}
