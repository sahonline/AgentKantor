package com.agentkantor.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.agentkantor.agent.AgentId
import com.agentkantor.agent.AgentOrchestrator
import com.agentkantor.agent.AgentResult
import com.agentkantor.agent.AgentStatus
import com.agentkantor.agent.AndroidGeminiSettingsRepository
import com.agentkantor.agent.CoordinatorAgent
import com.agentkantor.agent.GeminiCallResult
import com.agentkantor.agent.GeminiLimits
import com.agentkantor.agent.GeminiModels
import com.agentkantor.agent.GeminiSettingsRepository
import com.agentkantor.agent.GeminiHttpClient
import com.agentkantor.agent.KeystoreApiKeyStore
import com.agentkantor.agent.OverallStatus
import com.agentkantor.agent.PenulisAgent
import com.agentkantor.agent.PerangkumAgent
import com.agentkantor.agent.PerisetAgent
import com.agentkantor.agent.ReviewerAgent
import com.agentkantor.agent.TaskMode
import com.agentkantor.agent.TaskRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class TestConnectionState { BELUM, BERJALAN, BERHASIL, GAGAL }

data class AgentKantorUiState(
    val mode: TaskMode = TaskMode.RISET,
    val taskText: String = "",
    val currentRun: TaskRun = DummyData.waitingRun(),
    val isRunning: Boolean = false,
    val history: List<TaskRun> = DummyData.history(),
    val selectedHistoryId: String? = null,
    val hasApiKey: Boolean = false,
    val maskedApiKey: String? = null,
    val selectedModelId: String = GeminiModels.DEFAULT_MODEL_ID,
    val testConnectionState: TestConnectionState = TestConnectionState.BELUM,
    val testConnectionMessage: String? = null,
    /** Pesan singkat untuk Snackbar, berbahasa Indonesia sederhana. */
    val message: String? = null,
) {
    val selectedHistory: TaskRun?
        get() = history.firstOrNull { it.id == selectedHistoryId }

    val taskTooLong: Boolean
        get() = taskText.length > GeminiLimits.MAX_TASK_CHARS

    val canRun: Boolean
        get() = taskText.isNotBlank() && !taskTooLong && !isRunning
}

/** Aksi UI; diisi ViewModel di aplikasi nyata dan no-op di preview dummy. */
data class AgentKantorActions(
    val onModeChange: (TaskMode) -> Unit = {},
    val onTaskTextChange: (String) -> Unit = {},
    val onRun: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onRetryAgent: (AgentId) -> Unit = {},
    val onSkipAgent: (AgentId) -> Unit = {},
    val onNewTask: () -> Unit = {},
    val onSelectHistory: (String?) -> Unit = {},
    val onSaveApiKey: (String) -> Unit = {},
    val onClearApiKey: () -> Unit = {},
    val onSelectModel: (String) -> Unit = {},
    val onTestConnection: () -> Unit = {},
    val onRefreshSettings: () -> Unit = {},
    val onMessageShown: () -> Unit = {},
)

/**
 * ViewModel Akun 4. Hanya menyambungkan UI ke interface Akun 3
 * ([AgentOrchestrator] dan [GeminiSettingsRepository]); tidak ada logika
 * agent, prompt, atau pemanggilan Gemini langsung di sini selain wiring
 * yang dicontohkan Akun 3 di AgentOrchestrator.kt.
 *
 * Riwayat saat ini masih data dummy + hasil sesi ini di memori, karena
 * persistensi riwayat belum disediakan backend (fitur-v1 §3.2 menyusul).
 */
class AgentKantorViewModel(context: Context) : ViewModel() {

    private val apiKeyStore = KeystoreApiKeyStore(context.applicationContext)
    private val settings: GeminiSettingsRepository =
        AndroidGeminiSettingsRepository(context.applicationContext, apiKeyStore)
    private val geminiClient = GeminiHttpClient(
        apiKeyProvider = { apiKeyStore.getApiKey() },
    )
    private val orchestrator = AgentOrchestrator(
        agents = listOf(
            CoordinatorAgent(geminiClient),
            PerisetAgent(geminiClient),
            PenulisAgent(geminiClient),
            ReviewerAgent(geminiClient),
            PerangkumAgent(geminiClient),
        ),
        apiKeyProvider = { apiKeyStore.getApiKey() },
    )

    var uiState by mutableStateOf(AgentKantorUiState())
        private set

    private var pipelineJob: Job? = null
    private var testJob: Job? = null

    init {
        refreshSettings()
        viewModelScope.launch {
            orchestrator.taskRunFlow.collect { run ->
                if (run != null) {
                    uiState = uiState.copy(
                        currentRun = run,
                        isRunning = run.statusKeseluruhan == OverallStatus.BERJALAN,
                        history = upsertHistory(uiState.history, run),
                    )
                }
            }
        }
    }

    fun actions(): AgentKantorActions = AgentKantorActions(
        onModeChange = { mode -> uiState = uiState.copy(mode = mode) },
        onTaskTextChange = { text -> uiState = uiState.copy(taskText = text) },
        onRun = ::runTask,
        onCancel = ::cancelPipeline,
        onRetryAgent = ::retryAgent,
        onSkipAgent = ::skipAgent,
        onNewTask = ::newTask,
        onSelectHistory = { id -> uiState = uiState.copy(selectedHistoryId = id) },
        onSaveApiKey = ::saveApiKey,
        onClearApiKey = ::clearApiKey,
        onSelectModel = ::selectModel,
        onTestConnection = ::testConnection,
        onRefreshSettings = ::refreshSettings,
        onMessageShown = { uiState = uiState.copy(message = null) },
    )

    fun refreshSettings() {
        uiState = uiState.copy(
            hasApiKey = settings.hasApiKey(),
            maskedApiKey = settings.maskedApiKey(),
            selectedModelId = settings.getModelId(),
        )
    }

    private fun runTask() {
        if (uiState.isRunning || pipelineJob?.isActive == true) return
        if (!uiState.canRun) return
        refreshSettings()
        if (!uiState.hasApiKey) {
            uiState = uiState.copy(
                message = "Isi API key Gemini di Pengaturan untuk mulai.",
            )
            return
        }
        launchPipeline {
            orchestrator.runTask(
                taskText = uiState.taskText.trim(),
                mode = uiState.mode,
                modelId = uiState.selectedModelId,
            )
        }
    }

    private fun retryAgent(agentId: AgentId) {
        if (uiState.isRunning || pipelineJob?.isActive == true) return
        val run = uiState.currentRun
        launchPipeline { orchestrator.retryAgent(run, agentId) }
    }

    private fun skipAgent(agentId: AgentId) {
        if (uiState.isRunning || pipelineJob?.isActive == true) return
        val run = uiState.currentRun
        launchPipeline { orchestrator.skipAgent(run, agentId) }
    }

    private fun launchPipeline(block: suspend () -> TaskRun) {
        uiState = uiState.copy(isRunning = true, message = null)
        pipelineJob = viewModelScope.launch {
            try {
                val result = block()
                uiState = uiState.copy(
                    currentRun = result,
                    isRunning = false,
                    history = upsertHistory(uiState.history, result),
                    message = when (result.statusKeseluruhan) {
                        OverallStatus.SELESAI -> "Selesai. Hasil akhir siap di-copy."
                        OverallStatus.GAGAL ->
                            "Pipeline berhenti. Lihat agent yang gagal untuk langkah berikutnya."
                        OverallStatus.DIBATALKAN -> "Tugas dibatalkan."
                        OverallStatus.BERJALAN -> null
                    },
                )
            } catch (e: CancellationException) {
                // Status final dibaca dari taskRunFlow, sesuai kontrak Akun 3.
                val cancelled = orchestrator.currentRun()
                uiState = uiState.copy(
                    currentRun = cancelled ?: uiState.currentRun,
                    isRunning = false,
                    history = cancelled?.let { upsertHistory(uiState.history, it) }
                        ?: uiState.history,
                    message = "Tugas dibatalkan. Hasil agent yang selesai tetap terlihat.",
                )
            }
        }
    }

    private fun cancelPipeline() {
        pipelineJob?.cancel()
    }

    private fun newTask() {
        if (uiState.isRunning) return
        uiState = uiState.copy(
            taskText = "",
            currentRun = DummyData.waitingRun(
                mode = uiState.mode,
                modelId = uiState.selectedModelId,
            ),
            message = null,
        )
    }

    private fun saveApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        if (cleaned.isBlank()) {
            uiState = uiState.copy(message = "API key masih kosong. Isi dulu, lalu simpan.")
            return
        }
        settings.saveApiKey(cleaned)
        refreshSettings()
        uiState = uiState.copy(
            testConnectionState = TestConnectionState.BELUM,
            testConnectionMessage = null,
            message = "API key tersimpan terenkripsi di perangkat ini.",
        )
    }

    private fun clearApiKey() {
        settings.clearApiKey()
        refreshSettings()
        uiState = uiState.copy(
            testConnectionState = TestConnectionState.BELUM,
            testConnectionMessage = null,
            message = "API key dihapus dari perangkat ini.",
        )
    }

    private fun selectModel(modelId: String) {
        if (settings.saveModelId(modelId)) {
            refreshSettings()
            uiState = uiState.copy(
                testConnectionState = TestConnectionState.BELUM,
                testConnectionMessage = null,
                message = "Model tersimpan. Aplikasi tidak mengganti model diam-diam.",
            )
        } else {
            uiState = uiState.copy(
                message = "Model itu tidak didukung. Pilih model lain di daftar.",
            )
        }
    }

    private fun testConnection() {
        if (testJob?.isActive == true) return
        refreshSettings()
        uiState = uiState.copy(
            testConnectionState = TestConnectionState.BERJALAN,
            testConnectionMessage = "Menghubungi Gemini…",
        )
        testJob = viewModelScope.launch {
            when (val result = settings.testConnection(geminiClient)) {
                is GeminiCallResult.Success -> uiState = uiState.copy(
                    testConnectionState = TestConnectionState.BERHASIL,
                    testConnectionMessage =
                        "Koneksi berhasil. API key dan model terpilih dapat dipakai.",
                )
                is GeminiCallResult.Failure -> uiState = uiState.copy(
                    testConnectionState = TestConnectionState.GAGAL,
                    testConnectionMessage = result.safeMessage,
                )
            }
        }
    }

    private fun upsertHistory(history: List<TaskRun>, run: TaskRun): List<TaskRun> {
        if (!run.isFinished()) return history
        return (listOf(run) + history.filterNot { it.id == run.id })
            .sortedByDescending { it.waktuMulai }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AgentKantorViewModel(context.applicationContext) as T
            }
    }
}

/**
 * Data dummy untuk kerangka/preview (tugas Akun 4 chat ini).
 * Bentuknya sama persis dengan [TaskRun] Akun 3. Judul diberi awalan
 * "(Contoh)" agar tidak dikira riwayat sungguhan.
 */
object DummyData {

    fun waitingRun(
        mode: TaskMode = TaskMode.RISET,
        modelId: String = GeminiModels.DEFAULT_MODEL_ID,
    ): TaskRun = TaskRun(
        id = "belum-dimulai",
        judul = "",
        mode = mode,
        tugasPengguna = "",
        modelId = modelId,
        statusKeseluruhan = OverallStatus.BERJALAN,
        waktuMulai = System.currentTimeMillis(),
        daftarHasilAgent = AgentId.PIPELINE_ORDER.map { AgentResult.waiting(it) },
    )

    fun previewRun(): TaskRun {
        val now = System.currentTimeMillis()
        fun result(
            agent: AgentId,
            status: AgentStatus,
            markdown: String? = null,
            error: String? = null,
        ) = AgentResult(
            agent = agent,
            status = status,
            outputMarkdown = markdown,
            pesanErrorAman = error,
            jumlahPercobaan = if (status == AgentStatus.MENUNGGU) 0 else 1,
            waktuMulai = if (status == AgentStatus.MENUNGGU) null else now - 60_000,
            waktuSelesai = if (status == AgentStatus.SELESAI) now - 30_000 else null,
        )
        return TaskRun(
            id = "contoh-preview",
            judul = "(Contoh) Naskah Shorts tim kecil",
            mode = TaskMode.KONTEN,
            tugasPengguna = "Buat naskah Shorts 45 detik tentang aplikasi multi-agent.",
            modelId = GeminiModels.DEFAULT_MODEL_ID,
            statusKeseluruhan = OverallStatus.BERJALAN,
            waktuMulai = now - 120_000,
            daftarHasilAgent = listOf(
                result(
                    AgentId.KOORDINATOR, AgentStatus.SELESAI,
                    markdown = "Brief: hook 3 detik, isi, CTA. Kriteria: siap dibaca 45 detik.",
                ),
                result(AgentId.PERISET, AgentStatus.SELESAI, markdown = "Sudut cerita: kantor kecil di HP."),
                result(AgentId.PENULIS_CODING, AgentStatus.BERJALAN),
                result(AgentId.REVIEWER, AgentStatus.MENUNGGU),
                result(AgentId.PERANGKUM, AgentStatus.MENUNGGU),
            ),
        )
    }

    fun history(): List<TaskRun> {
        val now = System.currentTimeMillis()
        fun finished(
            id: String,
            judul: String,
            mode: TaskMode,
            status: OverallStatus,
            daysAgo: Long,
            hasil: String?,
        ): TaskRun {
            val start = now - daysAgo * 24 * 60 * 60 * 1000
            return TaskRun(
                id = id,
                judul = judul,
                mode = mode,
                tugasPengguna = "Tugas contoh untuk $judul",
                modelId = GeminiModels.DEFAULT_MODEL_ID,
                statusKeseluruhan = status,
                waktuMulai = start,
                waktuSelesai = start + 180_000,
                hasilAkhirMarkdown = hasil,
                daftarHasilAgent = AgentId.PIPELINE_ORDER.map { agent ->
                    AgentResult(
                        agent = agent,
                        status = if (status == OverallStatus.SELESAI) {
                            AgentStatus.SELESAI
                        } else if (agent == AgentId.PERISET) {
                            AgentStatus.GAGAL
                        } else if (agent == AgentId.KOORDINATOR) {
                            AgentStatus.SELESAI
                        } else {
                            AgentStatus.MENUNGGU
                        },
                        outputMarkdown = if (status == OverallStatus.SELESAI) {
                            "Output contoh ${agent.name}."
                        } else {
                            null
                        },
                        pesanErrorAman = if (status != OverallStatus.SELESAI &&
                            agent == AgentId.PERISET
                        ) {
                            "Agent ini belum diimplementasikan. Implementasinya dikerjakan di chat terpisah."
                        } else {
                            null
                        },
                        jumlahPercobaan = 1,
                    )
                },
            )
        }
        return listOf(
            finished(
                id = "contoh-1",
                judul = "(Contoh) API langsung vs server perantara",
                mode = TaskMode.RISET,
                status = OverallStatus.SELESAI,
                daysAgo = 0,
                hasil = "# Rekomendasi singkat\n\nUntuk v1, pakai API langsung dengan key milik pengguna.\n\n- Simpan key terenkripsi\n- Beri peringatan kuota",
            ),
            finished(
                id = "contoh-2",
                judul = "(Contoh) Validasi API key Kotlin",
                mode = TaskMode.CODING,
                status = OverallStatus.GAGAL,
                daysAgo = 1,
                hasil = null,
            ),
        )
    }
}
