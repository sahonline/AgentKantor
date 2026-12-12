package com.agentkantor.agent

import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout

/**
 * Orchestrator pipeline berurutan v1, sesuai spesifikasi §2.1 dan §5.5–§5.6.
 *
 * Antarmuka untuk Akun 4 (UI) — file ini tidak berisi logika UI:
 * - [runTask]: jalankan 5 agent berurutan, tepat satu BERJALAN pada
 *   satu waktu, status live lewat [taskRunFlow] dan callback [onUpdate].
 * - [retryAgent]: ulangi satu agent yang gagal, lalu lanjutkan pipeline
 *   dari agent itu (bukan dari awal).
 * - [skipAgent]: lanjut tanpa Periset/Reviewer yang gagal, sesuai §5.6.
 * - Pembatalan: pemanggil menjalankan [runTask]/[retryAgent]/[skipAgent]
 *   di coroutine scope yang dapat dibatalkan (mis. viewModelScope Akun 4);
 *   membatalkan coroutine itu menghentikan pipeline, menandai agent
 *   aktif GAGAL (CANCELLED) dan pekerjaan DIBATALKAN, serta
 *   mempertahankan hasil agent sebelumnya. Orchestrator tidak memiliki
 *   scope sendiri agar tidak bocor.
 * - Satu pipeline aktif dalam satu waktu: pemanggilan kedua saat
 *   pipeline berjalan mengembalikan TaskRun yang sedang berjalan
 *   tanpa memulai pipeline ganda (fitur-v1 §6 butir 5).
 *
 * Contoh konstruksi untuk Akun 4 (bukan kode UI, hanya wiring):
 * ```
 * val apiKeyStore = KeystoreApiKeyStore(context)
 * val settings = AndroidGeminiSettingsRepository(context, apiKeyStore)
 * val client = GeminiHttpClient(apiKeyProvider = { apiKeyStore.getApiKey() })
 * val agents = listOf(
 *     CoordinatorAgent(client),
 *     PerisetAgent(client),
 *     PenulisAgent(client),
 *     ReviewerAgent(client),
 *     UnimplementedAgent(AgentId.PERANGKUM)
 * )
 * val orchestrator = AgentOrchestrator(agents, apiKeyProvider = { apiKeyStore.getApiKey() })
 * ```
 * Chat Akun 3 berikutnya mengganti [UnimplementedAgent] yang
 * tersisa (Perangkum) dengan agent sungguhan, tanpa mengubah
 * orchestrator ini. Periset, Penulis/Coding, dan Reviewer sudah
 * diganti [PerisetAgent], [PenulisAgent], dan [ReviewerAgent] di
 * chat Akun 3 sebelumnya; urutan pipeline dan logika orchestrator
 * tidak diubah di chat ini, hanya contoh wiring di KDoc ini.
 */
data class OrchestratorConfig(
    val timeoutPerAgentMs: Long = GeminiLimits.TIMEOUT_PER_AGENT_MS,
    val retryBaseDelayMs: Long = 1_000L
)

class AgentOrchestrator(
    private val agents: List<Agent>,
    private val apiKeyProvider: () -> String?,
    private val config: OrchestratorConfig = OrchestratorConfig(),
    private val delayProvider: suspend (Long) -> Unit = { delay(it) }
) {

    init {
        require(agents.map { it.id } == AgentId.PIPELINE_ORDER) {
            "Daftar agent harus tepat 5 agent dalam urutan resmi: " +
                AgentId.PIPELINE_ORDER.joinToString(", ")
        }
    }

    private val _taskRunFlow = MutableStateFlow<TaskRun?>(null)

    /** Status live untuk UI (Compose dapat collectAsState). Tanpa logika UI di sini. */
    val taskRunFlow: StateFlow<TaskRun?> = _taskRunFlow.asStateFlow()

    private val running = AtomicBoolean(false)

    fun isRunning(): Boolean = running.get()

    fun currentRun(): TaskRun? = _taskRunFlow.value

    /**
     * Jalankan satu tugas dari awal. Mengembalikan TaskRun final
     * (SELESAI / GAGAL / DIBATALKAN). Bila pipeline sudah berjalan,
     * mengembalikan TaskRun yang sedang berjalan tanpa memulai yang baru.
     */
    suspend fun runTask(
        taskText: String,
        mode: TaskMode,
        modelId: String,
        language: String = "id",
        onUpdate: ((TaskRun) -> Unit)? = null
    ): TaskRun {
        if (!running.compareAndSet(false, true)) {
            return _taskRunFlow.value
                ?: throw IllegalStateException("Pipeline sedang berjalan tanpa TaskRun aktif")
        }
        try {
            val initial = createInitialRun(taskText, mode, modelId, language)
            publish(initial, onUpdate)
            if (initial.statusKeseluruhan != OverallStatus.BERJALAN) {
                // Validasi awal gagal (tugas kosong / terlalu panjang /
                // API key kosong): tidak ada pemanggilan API.
                return initial
            }
            return executeFrom(initial, startIndex = 0, onUpdate = onUpdate)
        } finally {
            running.set(false)
        }
    }

    /**
     * Ulangi satu agent yang gagal, lalu lanjutkan pipeline dari
     * agent itu. Agent sebelum target harus sudah SELESAI/DILEWATI.
     * Bila kondisi tidak terpenuhi atau pipeline sedang berjalan,
     * mengembalikan [taskRun] tanpa perubahan.
     */
    suspend fun retryAgent(
        taskRun: TaskRun,
        agentId: AgentId,
        onUpdate: ((TaskRun) -> Unit)? = null
    ): TaskRun {
        if (running.get()) return taskRun
        val targetIndex = AgentId.PIPELINE_ORDER.indexOf(agentId)
        if (targetIndex < 0) return taskRun
        val target = taskRun.resultFor(agentId) ?: return taskRun
        if (target.status != AgentStatus.GAGAL) return taskRun
        val before = taskRun.daftarHasilAgent.take(targetIndex)
        if (before.any { it.status != AgentStatus.SELESAI && it.status != AgentStatus.DILEWATI }) {
            return taskRun
        }
        if (!running.compareAndSet(false, true)) return taskRun
        try {
            val reset = resetFrom(taskRun, targetIndex)
                .copy(statusKeseluruhan = OverallStatus.BERJALAN, waktuSelesai = null)
            publish(reset, onUpdate)
            return executeFrom(reset, targetIndex, onUpdate)
        } finally {
            running.set(false)
        }
    }

    /**
     * Lanjut tanpa Periset/Reviewer yang gagal (§5.6). Hanya dua
     * agent itu yang boleh dilewati, dan hanya setelah gagal.
     * Agent dilewati ditandai DILEWATI; pipeline lanjut dari agent
     * berikutnya; hasil akhir mendapat label yang sesuai.
     */
    suspend fun skipAgent(
        taskRun: TaskRun,
        agentId: AgentId,
        onUpdate: ((TaskRun) -> Unit)? = null
    ): TaskRun {
        if (agentId != AgentId.PERISET && agentId != AgentId.REVIEWER) return taskRun
        if (running.get()) return taskRun
        val targetIndex = AgentId.PIPELINE_ORDER.indexOf(agentId)
        val target = taskRun.resultFor(agentId) ?: return taskRun
        if (target.status != AgentStatus.GAGAL) return taskRun
        if (!running.compareAndSet(false, true)) return taskRun
        try {
            val skipped = target.copy(
                status = AgentStatus.DILEWATI,
                pesanErrorAman = null,
                errorKind = AgentErrorKind.NONE,
                catatan = if (agentId == AgentId.PERISET) {
                    "Dilewati oleh pengguna; hasil akhir tanpa tahap riset."
                } else {
                    "Dilewati oleh pengguna; hasil akhir belum direview."
                }
            )
            val withSkipped = taskRun.copy(
                daftarHasilAgent = taskRun.daftarHasilAgent.map {
                    if (it.agent == agentId) skipped else it
                },
                statusKeseluruhan = OverallStatus.BERJALAN,
                waktuSelesai = null
            )
            val reset = resetFrom(withSkipped, targetIndex + 1)
            publish(reset, onUpdate)
            return executeFrom(reset, targetIndex + 1, onUpdate)
        } finally {
            running.set(false)
        }
    }

    // ---------- Internal ----------

    private fun createInitialRun(
        taskText: String,
        mode: TaskMode,
        modelId: String,
        language: String
    ): TaskRun {
        val now = System.currentTimeMillis()
        val waiting = AgentId.PIPELINE_ORDER.map { AgentResult.waiting(it) }
        val base = TaskRun(
            id = UUID.randomUUID().toString(),
            judul = taskText.trim().take(60),
            mode = mode,
            tugasPengguna = taskText,
            modelId = modelId.ifBlank { GeminiModels.DEFAULT_MODEL_ID },
            statusKeseluruhan = OverallStatus.BERJALAN,
            waktuMulai = now,
            daftarHasilAgent = waiting,
            bahasa = language
        )
        if (taskText.isBlank()) {
            return failBeforeStart(
                base,
                AgentErrorKind.INVALID_REQUEST,
                "Tugas kosong. Tulis tugas terlebih dahulu."
            )
        }
        if (taskText.length > GeminiLimits.MAX_TASK_CHARS) {
            return failBeforeStart(
                base,
                AgentErrorKind.INVALID_REQUEST,
                "Tugas melebihi batas ${GeminiLimits.MAX_TASK_CHARS} karakter. Persingkat atau bagi tugas, lalu coba lagi."
            )
        }
        if (apiKeyProvider()?.trim().isNullOrEmpty()) {
            return failBeforeStart(
                base,
                AgentErrorKind.API_KEY_MISSING,
                GeminiSafeMessages.forKind(AgentErrorKind.API_KEY_MISSING)
            )
        }
        return base
    }

    private fun failBeforeStart(
        base: TaskRun,
        kind: AgentErrorKind,
        message: String
    ): TaskRun {
        val failed = AgentResult.failure(
            agent = AgentId.KOORDINATOR,
            kind = kind,
            safeMessage = message,
            attempts = 0
        )
        return base.copy(
            statusKeseluruhan = OverallStatus.GAGAL,
            waktuSelesai = System.currentTimeMillis(),
            daftarHasilAgent = base.daftarHasilAgent.map {
                if (it.agent == AgentId.KOORDINATOR) failed else it
            }
        )
    }

    private fun resetFrom(taskRun: TaskRun, startIndex: Int): TaskRun {
        return taskRun.copy(
            daftarHasilAgent = taskRun.daftarHasilAgent.mapIndexed { index, result ->
                if (index >= startIndex) AgentResult.waiting(result.agent) else result
            },
            hasilAkhirMarkdown = null,
            labelHasil = emptyList()
        )
    }

    private suspend fun executeFrom(
        starting: TaskRun,
        startIndex: Int,
        onUpdate: ((TaskRun) -> Unit)?
    ): TaskRun {
        var current = starting
        try {
            for (index in startIndex until AgentId.PIPELINE_ORDER.size) {
                val agent = agents[index]
                val previous = current.resultFor(agent.id)
                if (previous?.status == AgentStatus.DILEWATI) {
                    continue
                }
                val runningResult = (previous ?: AgentResult.waiting(agent.id))
                    .copy(status = AgentStatus.BERJALAN)
                current = updateResult(current, runningResult)
                publish(current, onUpdate)

                val input = buildInput(current, index)
                val completed = runAgentWithRetries(
                    agent = agent,
                    input = input,
                    previousAttempts = previous?.jumlahPercobaan ?: 0
                )
                current = updateResult(current, completed)
                publish(current, onUpdate)

                if (completed.status == AgentStatus.GAGAL) {
                    break
                }
            }
        } catch (e: CancellationException) {
            // Pembatalan pengguna: tandai agent yang sedang BERJALAN
            // sebagai GAGAL/CANCELLED, pertahankan hasil sebelumnya,
            // publikasikan status DIBATALKAN, lalu teruskan pembatalan
            // agar scope pemanggil tahu coroutine-nya dibatalkan.
            // Akun 4 membaca status final dari taskRunFlow.
            val runningAgent = current.daftarHasilAgent
                .firstOrNull { it.status == AgentStatus.BERJALAN }
            if (runningAgent != null) {
                val cancelledResult = AgentResult.failure(
                    agent = runningAgent.agent,
                    kind = AgentErrorKind.CANCELLED,
                    safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.CANCELLED),
                    attempts = runningAgent.jumlahPercobaan
                ).copy(
                    waktuMulai = runningAgent.waktuMulai,
                    waktuSelesai = System.currentTimeMillis()
                )
                current = updateResult(current, cancelledResult)
            }
            val finalized = finalize(current, cancelled = true)
            publish(finalized, onUpdate)
            throw e
        }

        val finalized = finalize(current, cancelled = false)
        publish(finalized, onUpdate)
        return finalized
    }

    private fun buildInput(current: TaskRun, agentIndex: Int): AgentInput {
        val previousResults = current.daftarHasilAgent.take(agentIndex)
            .filter { it.status == AgentStatus.SELESAI || it.status == AgentStatus.DILEWATI }
        return AgentInput(
            taskId = current.id,
            mode = current.mode,
            userTask = current.tugasPengguna,
            language = current.bahasa,
            modelId = current.modelId,
            previousResults = previousResults
        )
    }

    private suspend fun runAgentWithRetries(
        agent: Agent,
        input: AgentInput,
        previousAttempts: Int
    ): AgentResult {
        var cumulativeAttempts = previousAttempts
        // Percobaan pertama + retry sesuai §5.5. Jumlah retry ditentukan
        // jenis galat percobaan terakhir; loop dibatasi agar tidak
        // berjalan tanpa batas. CancellationException (termasuk dari
        // delay) sengaja tidak ditangkap di sini: executeFrom yang
        // menanganinya dan mempublikasikan status DIBATALKAN.
        var attempt = 0
        while (true) {
            val startedAt = System.currentTimeMillis()
            val raw: AgentResult = try {
                withTimeout(config.timeoutPerAgentMs) {
                    agent.run(input)
                }
            } catch (e: TimeoutCancellationException) {
                AgentResult.failure(
                    agent = agent.id,
                    kind = AgentErrorKind.TIMEOUT,
                    safeMessage = GeminiSafeMessages.forKind(AgentErrorKind.TIMEOUT),
                    attempts = 1
                )
            }
            val finishedAt = System.currentTimeMillis()
            cumulativeAttempts += if (raw.jumlahPercobaan > 0) raw.jumlahPercobaan else 1
            val timed = raw.copy(
                waktuMulai = raw.waktuMulai ?: startedAt,
                waktuSelesai = raw.waktuSelesai ?: finishedAt,
                jumlahPercobaan = cumulativeAttempts
            )
            if (timed.status == AgentStatus.SELESAI) {
                return timed
            }
            val maxRetries = maxRetriesFor(timed.errorKind)
            if (attempt >= maxRetries) {
                return timed
            }
            attempt++
            delayProvider(config.retryBaseDelayMs * attempt)
        }
    }

    private fun maxRetriesFor(kind: AgentErrorKind): Int = when (kind) {
        // §5.5: 429 retry maks. 1 kali; 5xx/jaringan/timeout maks. 2 kali.
        AgentErrorKind.RATE_LIMITED -> 1
        AgentErrorKind.NETWORK_ERROR,
        AgentErrorKind.SERVER_ERROR,
        AgentErrorKind.TIMEOUT -> 2
        // Galat lain (key, model, request, JSON) tidak diulang transport.
        // JSON sudah mendapat 1 retry perbaikan format di dalam agent.
        else -> 0
    }

    private fun finalize(current: TaskRun, cancelled: Boolean): TaskRun {
        val coordinatorPlan = current.resultFor(AgentId.KOORDINATOR)?.coordinatorPlan
        val judul = coordinatorPlan?.judulTugas?.takeIf { it.isNotBlank() }
            ?: current.tugasPengguna.trim().take(60)
        val perangkum = current.resultFor(AgentId.PERANGKUM)
        val hasilAkhir = if (perangkum?.status == AgentStatus.SELESAI) {
            perangkum.outputMarkdown
        } else {
            null
        }
        val labels = buildList {
            if (current.resultFor(AgentId.PERISET)?.status == AgentStatus.DILEWATI) {
                add("Tanpa tahap riset")
            }
            if (current.resultFor(AgentId.REVIEWER)?.status == AgentStatus.DILEWATI) {
                add("Belum direview")
            }
        }
        val overall = when {
            cancelled -> OverallStatus.DIBATALKAN
            current.daftarHasilAgent.any { it.status == AgentStatus.GAGAL } -> OverallStatus.GAGAL
            current.daftarHasilAgent.all {
                it.status == AgentStatus.SELESAI || it.status == AgentStatus.DILEWATI
            } -> OverallStatus.SELESAI
            else -> OverallStatus.GAGAL
        }
        return current.copy(
            judul = judul,
            statusKeseluruhan = overall,
            waktuSelesai = System.currentTimeMillis(),
            hasilAkhirMarkdown = hasilAkhir,
            labelHasil = labels
        )
    }

    private fun updateResult(current: TaskRun, result: AgentResult): TaskRun {
        return current.copy(
            daftarHasilAgent = current.daftarHasilAgent.map {
                if (it.agent == result.agent) result else it
            }
        )
    }

    private fun publish(run: TaskRun, onUpdate: ((TaskRun) -> Unit)?) {
        _taskRunFlow.value = run
        onUpdate?.invoke(run)
    }
}

