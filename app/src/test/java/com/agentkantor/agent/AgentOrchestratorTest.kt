package com.agentkantor.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes sederhana orchestrator + Koordinator + Periset + Penulis/Coding + Reviewer + Perangkum, tanpa jaringan
 * dan tanpa Android. Dijalankan Akun 5 dengan
 * `./gradlew :app:testDebugUnitTest` setelah modul `app` dan
 * dependensi coroutines + JUnit tersedia (Akun 1/Akun 5 yang
 * menyiapkan build Gradle; chat ini hanya mengirim file .kt,
 * bukan konfigurasi build).
 *
 * Cara tes manual tanpa Gradle ada di laporan serah terima:
 * jalankan runTask dengan FakeGeminiClient di bawah dan periksa
 * status tiap agent di TaskRun yang dikembalikan.
 */
class AgentOrchestratorTest {

    private val validCoordinatorJson = """
        {
          "judul_tugas": "Tes judul",
          "tujuan_akhir": "Tujuan tes",
          "ringkasan_tugas": "Ringkasan tes",
          "mode": "RISET",
          "format_hasil": "Markdown",
          "kriteria_berhasil": ["Kriteria 1"],
          "rencana": [
            {"agent": "PERISET", "instruksi": "Riset", "output_yang_diharapkan": "Konteks"},
            {"agent": "PENULIS_CODING", "instruksi": "Tulis draf", "output_yang_diharapkan": "Draf"},
            {"agent": "REVIEWER", "instruksi": "Periksa", "output_yang_diharapkan": "Koreksi"},
            {"agent": "PERANGKUM", "instruksi": "Rapikan", "output_yang_diharapkan": "Hasil akhir"}
          ],
          "asumsi": [],
          "pertanyaan_klarifikasi": [],
          "risiko": []
        }
    """.trimIndent()

    private val validPerisetJson = """
        {
          "ringkasan_konteks": "Konteks tes untuk Penulis.",
          "poin_penting": [
            {"poin": "Harga berubah", "jenis": "PERLU_VERIFIKASI", "penjelasan": "Harga dapat berubah, perlu cek ulang."},
            {"poin": "Tugas ditulis Bahasa Indonesia", "jenis": "INFORMASI_DARI_PENGGUNA", "penjelasan": "Bahasa tugas adalah informasi dari pengguna."}
          ],
          "pilihan_pendekatan": [
            {"nama": "Pendekatan A", "kelebihan": ["Cepat"], "kekurangan": ["Dangkal"], "rekomendasi": true}
          ],
          "risiko_dan_batasan": ["Risiko tes"],
          "hal_yang_belum_diketahui": ["Hal yang belum diketahui tes"],
          "rekomendasi_untuk_penulis": ["Gunakan konteks tes sebagai kerangka draf."]
        }
    """.trimIndent()

    private val validPenulisMarkdown = """
        # Draf tes

        Isi draf tes untuk Reviewer.

        ## Cara tes

        - Langkah tes
    """.trimIndent()

    private val validReviewerJson = """
        {
          "verdict": "SIAP_DENGAN_KOREKSI",
          "skor_kesiapan": 80,
          "yang_sudah_baik": ["Struktur draf mengikuti format yang diminta."],
          "temuan": [
            {"tingkat": "SEDANG", "bagian": "Cara tes", "masalah": "Langkah tes tidak menyebut perintah yang dijalankan.", "koreksi_yang_disarankan": "Tambahkan perintah tes persis yang harus dijalankan Perangkum di bagian Cara tes."}
          ],
          "kriteria_belum_terpenuhi": ["Kriteria 1"],
          "instruksi_untuk_perangkum": ["Tambahkan perintah tes persis di bagian Cara tes."]
        }
    """.trimIndent()

    private val validPerangkumMarkdown = """
        # Hasil akhir tes

        Isi hasil akhir tes, sudah dirapikan dari draf dan koreksi Reviewer.

        ## Cara tes

        - Perintah tes persis

        ## Catatan

        - Perlu verifikasi: -
    """.trimIndent()

    private class FakeGeminiClient(
        private val responses: MutableList<GeminiCallResult>
    ) : GeminiClient {
        var calls: Int = 0
            private set

        val requests: MutableList<GeminiRequest> = mutableListOf()

        override suspend fun generate(request: GeminiRequest): GeminiCallResult {
            requests += request
            val index = calls.coerceAtMost(responses.lastIndex)
            calls++
            return responses[index]
        }

        override suspend fun testConnection(modelId: String): GeminiCallResult {
            return GeminiCallResult.Success(text = "OK")
        }
    }

    private fun makeOrchestrator(
        client: GeminiClient,
        apiKey: String? = "SECRET-KEY-123"
    ): AgentOrchestrator {
        val agents = listOf(
            CoordinatorAgent(client),
            PerisetAgent(client),
            PenulisAgent(client),
            ReviewerAgent(client),
            PerangkumAgent(client)
        )
        return AgentOrchestrator(
            agents = agents,
            apiKeyProvider = { apiKey },
            config = OrchestratorConfig(retryBaseDelayMs = 0L),
            delayProvider = {}
        )
    }

    @Test
    fun allFiveAgentsSucceedAndSummarizerProducesFinalResult() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = validReviewerJson),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        val coordinator = run.resultFor(AgentId.KOORDINATOR)
        assertNotNull(coordinator)
        assertEquals(AgentStatus.SELESAI, coordinator?.status)
        assertEquals("Tes judul", coordinator?.coordinatorPlan?.judulTugas)

        val researcher = run.resultFor(AgentId.PERISET)
        assertEquals(AgentStatus.SELESAI, researcher?.status)
        assertEquals(
            "Konteks tes untuk Penulis.",
            researcher?.perisetResearch?.ringkasanKonteks
        )
        assertEquals(
            PerisetJenisPoin.PERLU_VERIFIKASI,
            researcher?.perisetResearch?.poinPenting?.firstOrNull()?.jenis
        )
        val reviewer = run.resultFor(AgentId.REVIEWER)
        assertEquals(AgentStatus.SELESAI, reviewer?.status)
        assertEquals(
            ReviewerVerdict.SIAP_DENGAN_KOREKSI,
            reviewer?.reviewerReview?.verdict
        )
        assertEquals(80, reviewer?.reviewerReview?.skorKesiapan)
        assertEquals(
            "Tambahkan perintah tes persis di bagian Cara tes.",
            reviewer?.reviewerReview?.instruksiUntukPerangkum?.firstOrNull()
        )
        assertEquals(
            AgentStatus.SELESAI,
            run.resultFor(AgentId.PERANGKUM)?.status
        )
        assertEquals(
            validPerangkumMarkdown,
            run.resultFor(AgentId.PERANGKUM)?.outputMarkdown
        )
        assertNull(run.resultFor(AgentId.PERANGKUM)?.outputTerstruktur)
        assertEquals(validPerangkumMarkdown, run.hasilAkhirMarkdown)
        assertTrue(run.labelHasil.isEmpty())
        assertEquals(OverallStatus.SELESAI, run.statusKeseluruhan)
        // API key tidak pernah masuk output/riwayat.
        val allText = run.daftarHasilAgent.mapNotNull { it.displayText() }.joinToString(" ")
        assertFalse(allText.contains("SECRET-KEY-123"))
        assertEquals(5, client.calls)

        // Request Perangkum: Markdown (bukan JSON), batas Riset
        // 5.000, thinking sedang, draf + brief Koordinator +
        // konteks Periset + koreksi Reviewer diteruskan.
        val summarizerRequest = client.requests[4]
        assertEquals("gemini-3.8-flash", summarizerRequest.modelId)
        assertFalse(summarizerRequest.jsonOutput)
        assertEquals(5_000, summarizerRequest.maxOutputTokens)
        assertEquals("MEDIUM", summarizerRequest.thinkingLevel)
        assertTrue(summarizerRequest.userText.contains("Isi draf tes untuk Reviewer."))
        assertTrue(summarizerRequest.userText.contains("Tes judul"))
        assertTrue(summarizerRequest.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(summarizerRequest.userText.contains("Tambahkan perintah tes persis di bagian Cara tes."))
        assertTrue(summarizerRequest.userText.contains("SIAP_DENGAN_KOREKSI"))
        assertTrue(summarizerRequest.userText.contains("Jangan menambahkan klaim"))

        // Request Reviewer: JSON, batas 2.500, thinking sedang untuk
        // Riset, draf + kriteria Koordinator + rekomendasi Periset
        // diteruskan, dan koreksi ditujukan ke Perangkum.
        val reviewerRequest = client.requests[3]
        assertEquals("gemini-3.8-flash", reviewerRequest.modelId)
        assertTrue(reviewerRequest.jsonOutput)
        assertEquals(2_500, reviewerRequest.maxOutputTokens)
        assertEquals("MEDIUM", reviewerRequest.thinkingLevel)
        assertTrue(reviewerRequest.userText.contains("Isi draf tes untuk Reviewer."))
        assertTrue(reviewerRequest.userText.contains("Kriteria 1"))
        assertTrue(reviewerRequest.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(reviewerRequest.userText.contains("tidak dikembalikan ke Penulis"))

        // Request Penulis: Markdown (bukan JSON), batas Riset 6.000,
        // thinking sedang, brief Koordinator + rekomendasi Periset
        // diteruskan, dan larangan klaim palsu ada.
        val writerRequest = client.requests[2]
        assertEquals("gemini-3.8-flash", writerRequest.modelId)
        assertFalse(writerRequest.jsonOutput)
        assertEquals(6_000, writerRequest.maxOutputTokens)
        assertEquals("MEDIUM", writerRequest.thinkingLevel)
        assertTrue(writerRequest.userText.contains("Tes judul"))
        assertTrue(writerRequest.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(writerRequest.userText.contains("Jangan mengaku sudah browsing"))

        val writer = run.resultFor(AgentId.PENULIS_CODING)
        assertEquals(AgentStatus.SELESAI, writer?.status)
        assertEquals(validPenulisMarkdown, writer?.outputMarkdown)
        assertNull(writer?.outputTerstruktur)

        // Request Periset: JSON, batas Riset 4.000, thinking sedang,
        // brief Koordinator diteruskan, dan aturan anti-karang ada.
        val researcherRequest = client.requests[1]
        assertEquals("gemini-3.8-flash", researcherRequest.modelId)
        assertTrue(researcherRequest.jsonOutput)
        assertEquals(4_000, researcherRequest.maxOutputTokens)
        assertEquals("MEDIUM", researcherRequest.thinkingLevel)
        assertTrue(researcherRequest.userText.contains("Tes judul"))
        assertTrue(researcherRequest.userText.contains("PERLU_VERIFIKASI"))
        assertTrue(researcherRequest.userText.contains("Jangan mengarang URL"))
    }

    @Test
    fun missingApiKeyMakesNoCall() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validCoordinatorJson))
        )
        val orchestrator = makeOrchestrator(client, apiKey = null)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(0, client.calls)
        assertEquals(OverallStatus.GAGAL, run.statusKeseluruhan)
        assertEquals(
            AgentErrorKind.API_KEY_MISSING,
            run.resultFor(AgentId.KOORDINATOR)?.errorKind
        )
    }

    @Test
    fun invalidJsonGetsOneFormatRetryThenSucceeds() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = validReviewerJson),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(6, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
        assertEquals(2, run.resultFor(AgentId.KOORDINATOR)?.jumlahPercobaan)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PENULIS_CODING)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERANGKUM)?.status)
    }

    @Test
    fun serverErrorIsRetriedByOrchestrator() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Failure(AgentErrorKind.SERVER_ERROR),
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = validReviewerJson),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(6, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PENULIS_CODING)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERANGKUM)?.status)
    }

    @Test
    fun skippingFailedResearcherContinuesPipeline() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = validReviewerJson),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val failed = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")
        assertEquals(AgentStatus.GAGAL, failed.resultFor(AgentId.PERISET)?.status)
        assertEquals(
            AgentErrorKind.INVALID_JSON,
            failed.resultFor(AgentId.PERISET)?.errorKind
        )
        assertEquals(3, client.calls)

        val skipped = orchestrator.skipAgent(failed, AgentId.PERISET)
        assertEquals(AgentStatus.DILEWATI, skipped.resultFor(AgentId.PERISET)?.status)
        assertTrue(skipped.labelHasil.contains("Tanpa tahap riset"))
        // Setelah Periset dilewati, Penulis tetap jalan dari brief
        // Koordinator, Reviewer memeriksa draf tanpa konteks riset,
        // lalu Perangkum merapikan draf menjadi hasil akhir.
        assertEquals(AgentStatus.SELESAI, skipped.resultFor(AgentId.PENULIS_CODING)?.status)
        assertEquals(validPenulisMarkdown, skipped.resultFor(AgentId.PENULIS_CODING)?.outputMarkdown)
        assertEquals(AgentStatus.SELESAI, skipped.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(AgentStatus.SELESAI, skipped.resultFor(AgentId.PERANGKUM)?.status)
        assertEquals(validPerangkumMarkdown, skipped.hasilAkhirMarkdown)
        assertEquals(OverallStatus.SELESAI, skipped.statusKeseluruhan)
        assertEquals(6, client.calls)
    }

    @Test
    fun coordinatorRejectsWrongPlanOrder() {
        val agent = CoordinatorAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val wrongOrderJson = validCoordinatorJson.replace(
            "\"agent\": \"PERISET\"",
            "\"agent\": \"REVIEWER\""
        )
        val plan = agent.tryParsePlan(wrongOrderJson, TaskMode.RISET)
        assertNull(plan)
    }

    @Test
    fun perisetUses3000TokensForCoding() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerisetJson))
        )
        val coordinatorAgent = CoordinatorAgent(fake)
        val codingCoordinatorJson = validCoordinatorJson.replace("\"mode\": \"RISET\"", "\"mode\": \"CODING\"")
        val plan = coordinatorAgent.tryParsePlan(codingCoordinatorJson, TaskMode.CODING)
        assertNotNull(plan)
        val coordinatorResult = AgentResult(
            agent = AgentId.KOORDINATOR,
            status = AgentStatus.SELESAI,
            outputTerstruktur = codingCoordinatorJson,
            coordinatorPlan = plan
        )
        val input = AgentInput(
            taskId = "tes-1",
            mode = TaskMode.CODING,
            userTask = "Buat fungsi tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(coordinatorResult)
        )

        val result = PerisetAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(1, fake.calls)
        val request = fake.requests.single()
        assertEquals("gemini-3.5-flash-lite", request.modelId)
        assertEquals(3_000, request.maxOutputTokens)
        assertTrue(request.jsonOutput)
        assertEquals("MEDIUM", request.thinkingLevel)
        assertNotNull(result.perisetResearch)
    }

    @Test
    fun perisetInvalidJsonGetsOneFormatRetryThenSucceeds() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validPerisetJson)
            )
        )
        val input = AgentInput(
            taskId = "tes-2",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite"
        )

        val result = PerisetAgent(fake).run(input)

        assertEquals(2, fake.calls)
        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(2, result.jumlahPercobaan)
        assertTrue(fake.requests[1].userText.contains("Perbaikan format"))
    }

    @Test
    fun perisetRejectsEmptySummaryAndMissingRecommendations() {
        val agent = PerisetAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val emptySummaryJson = validPerisetJson.replace(
            "\"ringkasan_konteks\": \"Konteks tes untuk Penulis.\"",
            "\"ringkasan_konteks\": \"\""
        )
        assertNull(agent.tryParseResearch(emptySummaryJson))

        val noRecommendationsJson = validPerisetJson.replace(
            "\"rekomendasi_untuk_penulis\": [\"Gunakan konteks tes sebagai kerangka draf.\"]",
            "\"rekomendasi_untuk_penulis\": []"
        )
        assertNull(agent.tryParseResearch(noRecommendationsJson))

        assertNotNull(agent.tryParseResearch(validPerisetJson))
    }

    @Test
    fun defaultModelIsFlashLiteAndOlderFlashModelsRemainAvailable() {
        assertEquals("gemini-3.5-flash-lite", GeminiModels.DEFAULT_MODEL_ID)
        assertTrue(GeminiModels.isSupported("gemini-3.5-flash-lite"))
        assertTrue(GeminiModels.isSupported("gemini-3.8-flash"))
        assertTrue(GeminiModels.isSupported("gemini-3.6-flash"))
        assertEquals(
            "MEDIUM",
            GeminiModels.thinkingLevelFor("gemini-3.5-flash-lite", "MEDIUM")
        )
        assertNull(GeminiModels.thinkingLevelFor("gemini-2.5-flash", "MEDIUM"))
        // Perilaku lama satu argumen (Koordinator) tidak berubah: LOW.
        assertEquals("LOW", GeminiModels.thinkingLevelFor("gemini-3.8-flash"))
    }

    @Test
    fun blankModelIdFallsBackToDefaultModel() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = validReviewerJson),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "")

        assertEquals(GeminiModels.DEFAULT_MODEL_ID, run.modelId)
        assertEquals(GeminiModels.DEFAULT_MODEL_ID, client.requests[0].modelId)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERANGKUM)?.status)
    }

    @Test
    fun penulisUses8000TokensForCodingAndMarkdownNotJson() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPenulisMarkdown))
        )
        val coordinatorAgent = CoordinatorAgent(fake)
        val codingCoordinatorJson = validCoordinatorJson.replace("\"mode\": \"RISET\"", "\"mode\": \"CODING\"")
        val plan = coordinatorAgent.tryParsePlan(codingCoordinatorJson, TaskMode.CODING)
        assertNotNull(plan)
        val coordinatorResult = AgentResult(
            agent = AgentId.KOORDINATOR,
            status = AgentStatus.SELESAI,
            outputTerstruktur = codingCoordinatorJson,
            coordinatorPlan = plan
        )
        val perisetAgent = PerisetAgent(fake)
        val research = perisetAgent.tryParseResearch(validPerisetJson)
        assertNotNull(research)
        val perisetResult = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.SELESAI,
            outputTerstruktur = validPerisetJson,
            perisetResearch = research
        )
        val input = AgentInput(
            taskId = "tes-penulis-1",
            mode = TaskMode.CODING,
            userTask = "Buat fungsi tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(coordinatorResult, perisetResult)
        )

        val result = PenulisAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(validPenulisMarkdown, result.outputMarkdown)
        assertNull(result.outputTerstruktur)
        // Mengurai contoh Koordinator/Periset di atas tidak memanggil
        // API; hanya ada 1 pemanggilan Penulis.
        assertEquals(1, fake.calls)
        val request = fake.requests.single()
        assertEquals("gemini-3.5-flash-lite", request.modelId)
        assertEquals(8_000, request.maxOutputTokens)
        assertFalse(request.jsonOutput)
        assertEquals("MEDIUM", request.thinkingLevel)
        assertTrue(request.userText.contains("Tes judul"))
        assertTrue(request.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(request.userText.contains("## Cara menjalankan / mengintegrasikan"))
        assertEquals(6_000, GeminiLimits.maxOutputTokensForPenulis(TaskMode.RISET))
        assertEquals(8_000, GeminiLimits.maxOutputTokensForPenulis(TaskMode.CODING))
        assertEquals(6_000, GeminiLimits.maxOutputTokensForPenulis(TaskMode.KONTEN))
    }

    @Test
    fun penulisEmptyOutputFailsWithoutGuessing() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = "   "))
        )
        val input = AgentInput(
            taskId = "tes-penulis-2",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite"
        )

        val result = PenulisAgent(fake).run(input)

        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, result.errorKind)
        assertNull(result.outputMarkdown)
        assertEquals(1, fake.calls)
    }

    @Test
    fun penulisTruncatedFinishReasonFails() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(
                    text = "# Draf terpotong",
                    finishReason = "MAX_TOKENS"
                )
            )
        )
        val input = AgentInput(
            taskId = "tes-penulis-3",
            mode = TaskMode.KONTEN,
            userTask = "Buat draf tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite"
        )

        val result = PenulisAgent(fake).run(input)

        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_TRUNCATED, result.errorKind)
        assertNull(result.outputMarkdown)
    }

    @Test
    fun penulisWorksWhenResearcherSkipped() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPenulisMarkdown))
        )
        val skippedResearcher = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.DILEWATI,
            catatan = "Dilewati oleh pengguna; hasil akhir tanpa tahap riset."
        )
        val input = AgentInput(
            taskId = "tes-penulis-4",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes tanpa riset",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(skippedResearcher)
        )

        val result = PenulisAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(validPenulisMarkdown, result.outputMarkdown)
        assertTrue(fake.requests.single().userText.contains("Periset dilewati"))
    }

    private fun reviewerInput(
        mode: TaskMode = TaskMode.CODING,
        previousResults: List<AgentResult> = emptyList()
    ): AgentInput {
        val coordinatorAgent = CoordinatorAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val codingCoordinatorJson = validCoordinatorJson.replace("\"mode\": \"RISET\"", "\"mode\": \"${mode.name}\"")
        val plan = coordinatorAgent.tryParsePlan(codingCoordinatorJson, mode)
        assertNotNull(plan)
        val coordinatorResult = AgentResult(
            agent = AgentId.KOORDINATOR,
            status = AgentStatus.SELESAI,
            outputTerstruktur = codingCoordinatorJson,
            coordinatorPlan = plan
        )
        val perisetAgent = PerisetAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val research = perisetAgent.tryParseResearch(validPerisetJson)
        assertNotNull(research)
        val perisetResult = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.SELESAI,
            outputTerstruktur = validPerisetJson,
            perisetResearch = research
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val previous = if (previousResults.isEmpty()) {
            listOf(coordinatorResult, perisetResult, penulisResult)
        } else {
            previousResults
        }
        return AgentInput(
            taskId = "tes-reviewer-1",
            mode = mode,
            userTask = "Buat fungsi tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = previous
        )
    }

    @Test
    fun reviewerUses2500TokensAndHighThinkingForCoding() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validReviewerJson))
        )

        val result = ReviewerAgent(fake).run(reviewerInput(TaskMode.CODING))

        assertEquals(AgentStatus.SELESAI, result.status)
        assertNotNull(result.reviewerReview)
        assertEquals(
            ReviewerVerdict.SIAP_DENGAN_KOREKSI,
            result.reviewerReview?.verdict
        )
        assertEquals(80, result.reviewerReview?.skorKesiapan)
        assertEquals(ReviewerTingkat.SEDANG, result.reviewerReview?.temuan?.firstOrNull()?.tingkat)
        assertEquals(validReviewerJson, result.outputTerstruktur)
        assertNull(result.outputMarkdown)
        assertEquals(1, fake.calls)
        val request = fake.requests.single()
        assertEquals("gemini-3.5-flash-lite", request.modelId)
        assertEquals(2_500, request.maxOutputTokens)
        assertTrue(request.jsonOutput)
        // §4.4: thinking sedang, boleh tinggi untuk mode Coding.
        assertEquals("HIGH", request.thinkingLevel)
        assertEquals(GeminiLimits.REVIEWER_MAX_OUTPUT_TOKENS, ReviewerAgent(fake).maxOutputTokens)
        assertTrue(request.userText.contains("Isi draf tes untuk Reviewer."))
        assertTrue(request.userText.contains("Kriteria 1"))
        assertTrue(request.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(request.userText.contains("Jangan mengarang masalah"))
    }

    @Test
    fun reviewerUsesMediumThinkingForResearch() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validReviewerJson))
        )

        val result = ReviewerAgent(fake).run(reviewerInput(TaskMode.RISET))

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals("MEDIUM", fake.requests.single().thinkingLevel)
        assertEquals(2_500, fake.requests.single().maxOutputTokens)
    }

    @Test
    fun reviewerInvalidJsonGetsOneFormatRetryThenSucceeds() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validReviewerJson)
            )
        )

        val result = ReviewerAgent(fake).run(reviewerInput())

        assertEquals(2, fake.calls)
        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(2, result.jumlahPercobaan)
        assertTrue(fake.requests[1].userText.contains("Perbaikan format"))
    }

    @Test
    fun reviewerInvalidJsonTwiceFailsWithoutGuessing() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = "{ tidak valid")
            )
        )

        val result = ReviewerAgent(fake).run(reviewerInput())

        assertEquals(2, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.INVALID_JSON, result.errorKind)
        assertNull(result.reviewerReview)
        assertNull(result.outputTerstruktur)
    }

    @Test
    fun reviewerRejectsInvalidVerdictOutOfRangeScoreAndIncompleteFinding() {
        val agent = ReviewerAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val badVerdictJson = validReviewerJson.replace(
            "\"verdict\": \"SIAP_DENGAN_KOREKSI\"",
            "\"verdict\": \"BAGUS\""
        )
        assertNull(agent.tryParseReview(badVerdictJson))

        val badScoreJson = validReviewerJson.replace(
            "\"skor_kesiapan\": 80",
            "\"skor_kesiapan\": 101"
        )
        assertNull(agent.tryParseReview(badScoreJson))

        val incompleteFindingJson = validReviewerJson.replace(
            "\"koreksi_yang_disarankan\": \"Tambahkan perintah tes persis yang harus dijalankan Perangkum di bagian Cara tes.\"",
            "\"koreksi_yang_disarankan\": \"\""
        )
        assertNull(agent.tryParseReview(incompleteFindingJson))

        // Hapus objek temuan (substring tanpa indentasi, karena
        // trimIndent sudah mengubah indentasi fixture); array
        // temuan menjadi kosong dan verdict besar harus ditolak.
        val majorWithoutFindingJson = validReviewerJson.replace(
            "\"verdict\": \"SIAP_DENGAN_KOREKSI\"",
            "\"verdict\": \"PERLU_PERBAIKAN_BESAR\""
        ).replace(
            "{\"tingkat\": \"SEDANG\", \"bagian\": \"Cara tes\", \"masalah\": \"Langkah tes tidak menyebut perintah yang dijalankan.\", \"koreksi_yang_disarankan\": \"Tambahkan perintah tes persis yang harus dijalankan Perangkum di bagian Cara tes.\"}",
            ""
        )
        assertNull(agent.tryParseReview(majorWithoutFindingJson))

        assertNotNull(agent.tryParseReview(validReviewerJson))
        // JSON dalam pagar kode tetap dapat diurai.
        assertNotNull(agent.tryParseReview("```json\n$validReviewerJson\n```"))
    }

    @Test
    fun reviewerFailsWithoutCallingApiWhenDraftEmpty() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validReviewerJson))
        )
        val emptyDraftResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = "   "
        )
        val input = AgentInput(
            taskId = "tes-reviewer-kosong",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(emptyDraftResult)
        )

        val result = ReviewerAgent(fake).run(input)

        assertEquals(0, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, result.errorKind)
        assertNull(result.reviewerReview)

        // Tanpa hasil Penulis sama sekali juga gagal tanpa memanggil API.
        val noDraftInput = input.copy(previousResults = emptyList())
        val noDraftResult = ReviewerAgent(fake).run(noDraftInput)
        assertEquals(0, fake.calls)
        assertEquals(AgentStatus.GAGAL, noDraftResult.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, noDraftResult.errorKind)
    }

    @Test
    fun reviewerTruncatedFinishReasonFails() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(
                    text = validReviewerJson,
                    finishReason = "MAX_TOKENS"
                )
            )
        )

        val result = ReviewerAgent(fake).run(reviewerInput())

        assertEquals(1, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_TRUNCATED, result.errorKind)
        assertNull(result.reviewerReview)
    }

    @Test
    fun reviewerWorksWhenResearcherSkippedAndUsesFallbackText() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validReviewerJson))
        )
        val skippedResearcher = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.DILEWATI,
            catatan = "Dilewati oleh pengguna; hasil akhir belum direview."
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val input = AgentInput(
            taskId = "tes-reviewer-lewat",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes tanpa riset",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(skippedResearcher, penulisResult)
        )

        val result = ReviewerAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertTrue(fake.requests.single().userText.contains("Periset dilewati"))
        assertTrue(fake.requests.single().userText.contains("Isi draf tes untuk Reviewer."))
    }

    @Test
    fun skippingFailedReviewerContinuesToSummarizerWithLabel() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validPerangkumMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val failed = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")
        assertEquals(AgentStatus.GAGAL, failed.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(AgentErrorKind.INVALID_JSON, failed.resultFor(AgentId.REVIEWER)?.errorKind)
        assertEquals(5, client.calls)

        val skipped = orchestrator.skipAgent(failed, AgentId.REVIEWER)
        assertEquals(AgentStatus.DILEWATI, skipped.resultFor(AgentId.REVIEWER)?.status)
        assertTrue(skipped.labelHasil.contains("Belum direview"))
        // Perangkum bekerja dari draf + brief tanpa koreksi Reviewer
        // dan menghasilkan hasil akhir berlabel "Belum direview".
        assertEquals(AgentStatus.SELESAI, skipped.resultFor(AgentId.PERANGKUM)?.status)
        assertEquals(validPerangkumMarkdown, skipped.hasilAkhirMarkdown)
        assertEquals(OverallStatus.SELESAI, skipped.statusKeseluruhan)
        assertEquals(6, client.calls)
    }

    private fun perangkumInput(
        mode: TaskMode = TaskMode.CODING,
        previousResults: List<AgentResult> = emptyList()
    ): AgentInput {
        val coordinatorAgent = CoordinatorAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val codingCoordinatorJson = validCoordinatorJson.replace("\"mode\": \"RISET\"", "\"mode\": \"${mode.name}\"")
        val plan = coordinatorAgent.tryParsePlan(codingCoordinatorJson, mode)
        assertNotNull(plan)
        val coordinatorResult = AgentResult(
            agent = AgentId.KOORDINATOR,
            status = AgentStatus.SELESAI,
            outputTerstruktur = codingCoordinatorJson,
            coordinatorPlan = plan
        )
        val perisetAgent = PerisetAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val research = perisetAgent.tryParseResearch(validPerisetJson)
        assertNotNull(research)
        val perisetResult = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.SELESAI,
            outputTerstruktur = validPerisetJson,
            perisetResearch = research
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val reviewerAgent = ReviewerAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val review = reviewerAgent.tryParseReview(validReviewerJson)
        assertNotNull(review)
        val reviewerResult = AgentResult(
            agent = AgentId.REVIEWER,
            status = AgentStatus.SELESAI,
            outputTerstruktur = validReviewerJson,
            reviewerReview = review
        )
        val previous = if (previousResults.isEmpty()) {
            listOf(coordinatorResult, perisetResult, penulisResult, reviewerResult)
        } else {
            previousResults
        }
        return AgentInput(
            taskId = "tes-perangkum-1",
            mode = mode,
            userTask = "Buat fungsi tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = previous
        )
    }

    @Test
    fun perangkumUses6000TokensForCodingAndMarkdownNotJson() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )

        val result = PerangkumAgent(fake).run(perangkumInput(TaskMode.CODING))

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals(validPerangkumMarkdown, result.outputMarkdown)
        assertNull(result.outputTerstruktur)
        assertEquals(1, fake.calls)
        val request = fake.requests.single()
        assertEquals("gemini-3.5-flash-lite", request.modelId)
        assertEquals(6_000, request.maxOutputTokens)
        assertFalse(request.jsonOutput)
        assertEquals("MEDIUM", request.thinkingLevel)
        assertEquals(GeminiLimits.PERANGKUM_MAX_OUTPUT_TOKENS_CODING, PerangkumAgent(fake).maxOutputTokens)
        assertEquals(5_000, GeminiLimits.maxOutputTokensForPerangkum(TaskMode.RISET))
        assertEquals(6_000, GeminiLimits.maxOutputTokensForPerangkum(TaskMode.CODING))
        assertEquals(5_000, GeminiLimits.maxOutputTokensForPerangkum(TaskMode.KONTEN))
        assertTrue(request.userText.contains("Isi draf tes untuk Reviewer."))
        assertTrue(request.userText.contains("Tes judul"))
        assertTrue(request.userText.contains("Gunakan konteks tes sebagai kerangka draf."))
        assertTrue(request.userText.contains("SIAP_DENGAN_KOREKSI"))
        assertTrue(request.userText.contains("Tambahkan perintah tes persis di bagian Cara tes."))
        assertTrue(request.userText.contains("Jangan memotong bagian penting"))
        assertTrue(request.userText.contains("Jangan menambahkan klaim"))
    }

    @Test
    fun perangkumUses5000TokensForResearch() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )

        val result = PerangkumAgent(fake).run(perangkumInput(TaskMode.RISET))

        assertEquals(AgentStatus.SELESAI, result.status)
        assertEquals("MEDIUM", fake.requests.single().thinkingLevel)
        assertEquals(5_000, fake.requests.single().maxOutputTokens)
    }

    @Test
    fun perangkumFailsWithoutCallingApiWhenDraftEmpty() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        val emptyDraftResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = "   "
        )
        val input = AgentInput(
            taskId = "tes-perangkum-kosong",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(emptyDraftResult)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(0, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, result.errorKind)
        assertNull(result.outputMarkdown)

        // Tanpa hasil Penulis sama sekali juga gagal tanpa memanggil API.
        val noDraftInput = input.copy(previousResults = emptyList())
        val noDraftResult = PerangkumAgent(fake).run(noDraftInput)
        assertEquals(0, fake.calls)
        assertEquals(AgentStatus.GAGAL, noDraftResult.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, noDraftResult.errorKind)
    }

    @Test
    fun perangkumFailsWithoutCallingApiWhenDraftTruncatedUpstream() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        val truncatedDraftResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = "# Draf terpotong\n\nIsi sebagian\n[dipotong oleh aplikasi]"
        )
        val input = AgentInput(
            taskId = "tes-perangkum-terpotong",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(truncatedDraftResult)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(0, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_TRUNCATED, result.errorKind)
        assertNull(result.outputMarkdown)
    }

    @Test
    fun perangkumTruncatedFinishReasonFails() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(
                    text = validPerangkumMarkdown,
                    finishReason = "MAX_TOKENS"
                )
            )
        )

        val result = PerangkumAgent(fake).run(perangkumInput())

        assertEquals(1, fake.calls)
        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_TRUNCATED, result.errorKind)
        assertNull(result.outputMarkdown)
    }

    @Test
    fun perangkumEmptyOutputFailsWithoutGuessing() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = "   "))
        )

        val result = PerangkumAgent(fake).run(perangkumInput())

        assertEquals(AgentStatus.GAGAL, result.status)
        assertEquals(AgentErrorKind.OUTPUT_EMPTY, result.errorKind)
        assertNull(result.outputMarkdown)
        assertEquals(1, fake.calls)
    }

    @Test
    fun perangkumWorksWhenReviewerSkipped() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        val skippedReviewer = AgentResult(
            agent = AgentId.REVIEWER,
            status = AgentStatus.DILEWATI,
            catatan = "Dilewati oleh pengguna; hasil akhir belum direview."
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val input = AgentInput(
            taskId = "tes-perangkum-lewat-review",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes tanpa review",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(skippedReviewer, penulisResult)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertTrue(fake.requests.single().userText.contains("Reviewer dilewati"))
        assertTrue(fake.requests.single().userText.contains("belum direview"))
        assertTrue(fake.requests.single().userText.contains("Isi draf tes untuk Reviewer."))
    }

    @Test
    fun perangkumWorksWhenResearcherSkipped() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        val skippedResearcher = AgentResult(
            agent = AgentId.PERISET,
            status = AgentStatus.DILEWATI,
            catatan = "Dilewati oleh pengguna; hasil akhir tanpa tahap riset."
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val input = AgentInput(
            taskId = "tes-perangkum-lewat-riset",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes tanpa riset",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(skippedResearcher, penulisResult)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertTrue(fake.requests.single().userText.contains("Periset dilewati"))
        assertTrue(fake.requests.single().userText.contains("tanpa tahap riset"))
    }

    @Test
    fun perangkumUsesFallbackReviewerTextWhenReviewNotParsed() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        // Reviewer SELESAI tetapi hanya sebagai teks/JSON, tanpa
        // reviewerReview terurai: koreksinya tetap harus sampai ke
        // Perangkum lewat outputTerstruktur.
        val reviewerTextOnly = AgentResult(
            agent = AgentId.REVIEWER,
            status = AgentStatus.SELESAI,
            outputTerstruktur = validReviewerJson,
            reviewerReview = null
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val input = AgentInput(
            taskId = "tes-perangkum-fallback-review",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(penulisResult, reviewerTextOnly)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertTrue(fake.requests.single().userText.contains("Tambahkan perintah tes persis di bagian Cara tes."))
        assertTrue(fake.requests.single().userText.contains("SIAP_DENGAN_KOREKSI"))
    }

    @Test
    fun perangkumAppliesMajorCorrectionWithoutInventingNewContent() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPerangkumMarkdown))
        )
        val reviewerAgent = ReviewerAgent(
            FakeGeminiClient(mutableListOf(GeminiCallResult.Success(text = "{}")))
        )
        val majorReviewerJson = validReviewerJson.replace(
            "\"verdict\": \"SIAP_DENGAN_KOREKSI\"",
            "\"verdict\": \"PERLU_PERBAIKAN_BESAR\""
        )
        val majorReview = reviewerAgent.tryParseReview(majorReviewerJson)
        assertNotNull(majorReview)
        val reviewerResult = AgentResult(
            agent = AgentId.REVIEWER,
            status = AgentStatus.SELESAI,
            outputTerstruktur = majorReviewerJson,
            reviewerReview = majorReview
        )
        val penulisResult = AgentResult(
            agent = AgentId.PENULIS_CODING,
            status = AgentStatus.SELESAI,
            outputMarkdown = validPenulisMarkdown
        )
        val input = AgentInput(
            taskId = "tes-perangkum-perbaikan-besar",
            mode = TaskMode.RISET,
            userTask = "Buat ringkasan tes",
            language = "id",
            modelId = "gemini-3.5-flash-lite",
            previousResults = listOf(penulisResult, reviewerResult)
        )

        val result = PerangkumAgent(fake).run(input)

        assertEquals(AgentStatus.SELESAI, result.status)
        assertTrue(fake.requests.single().userText.contains("PERLU_PERBAIKAN_BESAR"))
        assertTrue(fake.requests.single().userText.contains("Jangan mengarang isi baru"))
    }
}
