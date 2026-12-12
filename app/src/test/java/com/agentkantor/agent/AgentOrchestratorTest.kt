package com.agentkantor.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes sederhana orchestrator + Koordinator + Periset + Penulis/Coding, tanpa jaringan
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
            UnimplementedAgent(AgentId.REVIEWER),
            UnimplementedAgent(AgentId.PERANGKUM)
        )
        return AgentOrchestrator(
            agents = agents,
            apiKeyProvider = { apiKey },
            config = OrchestratorConfig(retryBaseDelayMs = 0L),
            delayProvider = {}
        )
    }

    @Test
    fun coordinatorResearcherAndWriterSucceedThenPipelineStopsAtUnimplementedReviewer() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown)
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
        assertEquals(
            AgentStatus.GAGAL,
            run.resultFor(AgentId.REVIEWER)?.status
        )
        assertEquals(
            AgentErrorKind.NOT_IMPLEMENTED,
            run.resultFor(AgentId.REVIEWER)?.errorKind
        )
        assertEquals(OverallStatus.GAGAL, run.statusKeseluruhan)
        // API key tidak pernah masuk output/riwayat.
        val allText = run.daftarHasilAgent.mapNotNull { it.displayText() }.joinToString(" ")
        assertFalse(allText.contains("SECRET-KEY-123"))
        assertEquals(3, client.calls)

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
                GeminiCallResult.Success(text = validPenulisMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(4, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
        assertEquals(2, run.resultFor(AgentId.KOORDINATOR)?.jumlahPercobaan)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PENULIS_CODING)?.status)
    }

    @Test
    fun serverErrorIsRetriedByOrchestrator() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Failure(AgentErrorKind.SERVER_ERROR),
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = validPerisetJson),
                GeminiCallResult.Success(text = validPenulisMarkdown)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(4, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PENULIS_CODING)?.status)
    }

    @Test
    fun skippingFailedResearcherContinuesPipeline() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Success(text = validCoordinatorJson),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = "bukan json"),
                GeminiCallResult.Success(text = validPenulisMarkdown)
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
        // Koordinator, lalu pipeline berhenti di Reviewer yang masih
        // placeholder di chat ini.
        assertEquals(AgentStatus.SELESAI, skipped.resultFor(AgentId.PENULIS_CODING)?.status)
        assertEquals(validPenulisMarkdown, skipped.resultFor(AgentId.PENULIS_CODING)?.outputMarkdown)
        assertEquals(AgentStatus.GAGAL, skipped.resultFor(AgentId.REVIEWER)?.status)
        assertEquals(4, client.calls)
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
        val codingCoordinatorJson = validCoordinatorJson.replace("RISET", "CODING")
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
                GeminiCallResult.Success(text = validPerisetJson)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "")

        assertEquals(GeminiModels.DEFAULT_MODEL_ID, run.modelId)
        assertEquals(GeminiModels.DEFAULT_MODEL_ID, client.requests[0].modelId)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.PERISET)?.status)
    }

    @Test
    fun penulisUses8000TokensForCodingAndMarkdownNotJson() = runBlocking {
        val fake = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validPenulisMarkdown))
        )
        val coordinatorAgent = CoordinatorAgent(fake)
        val codingCoordinatorJson = validCoordinatorJson.replace("RISET", "CODING")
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
}
