package com.agentkantor.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tes sederhana orchestrator + Koordinator, tanpa jaringan dan
 * tanpa Android. Dijalankan Akun 5 dengan `./gradlew :app:testDebugUnitTest`
 * setelah modul `app` dan dependensi coroutines + JUnit tersedia
 * (Akun 1/Akun 5 yang menyiapkan build Gradle; chat ini hanya
 * mengirim file .kt, bukan konfigurasi build).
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

    private class FakeGeminiClient(
        private val responses: MutableList<GeminiCallResult>
    ) : GeminiClient {
        var calls: Int = 0
            private set

        override suspend fun generate(request: GeminiRequest): GeminiCallResult {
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
            UnimplementedAgent(AgentId.PERISET),
            UnimplementedAgent(AgentId.PENULIS_CODING),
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
    fun coordinatorSucceedsThenPipelineStopsAtUnimplementedResearcher() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validCoordinatorJson))
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        val coordinator = run.resultFor(AgentId.KOORDINATOR)
        assertNotNull(coordinator)
        assertEquals(AgentStatus.SELESAI, coordinator?.status)
        assertEquals("Tes judul", coordinator?.coordinatorPlan?.judulTugas)
        assertEquals(AgentStatus.GAGAL, run.resultFor(AgentId.PERISET)?.status)
        assertEquals(
            AgentErrorKind.NOT_IMPLEMENTED,
            run.resultFor(AgentId.PERISET)?.errorKind
        )
        assertEquals(OverallStatus.GAGAL, run.statusKeseluruhan)
        // API key tidak pernah masuk output/riwayat.
        val allText = run.daftarHasilAgent.mapNotNull { it.displayText() }.joinToString(" ")
        assertFalse(allText.contains("SECRET-KEY-123"))
        assertEquals(1, client.calls)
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
                GeminiCallResult.Success(text = validCoordinatorJson)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(2, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
        assertEquals(2, run.resultFor(AgentId.KOORDINATOR)?.jumlahPercobaan)
    }

    @Test
    fun serverErrorIsRetriedByOrchestrator() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(
                GeminiCallResult.Failure(AgentErrorKind.SERVER_ERROR),
                GeminiCallResult.Success(text = validCoordinatorJson)
            )
        )
        val orchestrator = makeOrchestrator(client)
        val run = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")

        assertEquals(2, client.calls)
        assertEquals(AgentStatus.SELESAI, run.resultFor(AgentId.KOORDINATOR)?.status)
    }

    @Test
    fun skippingFailedResearcherContinuesPipeline() = runBlocking {
        val client = FakeGeminiClient(
            mutableListOf(GeminiCallResult.Success(text = validCoordinatorJson))
        )
        val orchestrator = makeOrchestrator(client)
        val failed = orchestrator.runTask("Buat ringkasan tes", TaskMode.RISET, "gemini-3.8-flash")
        assertEquals(AgentStatus.GAGAL, failed.resultFor(AgentId.PERISET)?.status)

        val skipped = orchestrator.skipAgent(failed, AgentId.PERISET)
        assertEquals(AgentStatus.DILEWATI, skipped.resultFor(AgentId.PERISET)?.status)
        assertTrue(skipped.labelHasil.contains("Tanpa tahap riset"))
        // Setelah Periset dilewati, pipeline lanjut dan berhenti di
        // Penulis/Coding yang masih placeholder di chat ini.
        assertEquals(AgentStatus.GAGAL, skipped.resultFor(AgentId.PENULIS_CODING)?.status)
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
}
