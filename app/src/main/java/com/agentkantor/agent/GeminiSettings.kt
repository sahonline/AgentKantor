package com.agentkantor.agent

import android.content.Context

/**
 * Antarmuka Pengaturan untuk Akun 4 (UI), sesuai spesifikasi §5.2,
 * §5.7, dan fitur-v1 §3.3. File ini tidak berisi logika UI: Akun 4
 * hanya memanggil fungsi-fungsi ini dari layar Pengaturan.
 *
 * - API key: simpan/hapus/cek/tampil tersamar, lewat [ApiKeyStore].
 * - Model: ID model yang dipilih disimpan di perangkat (bukan rahasia).
 *   Aplikasi tidak mengganti model diam-diam (§5.2).
 * - Tes koneksi: request seminimal mungkin lewat [GeminiClient].
 *
 * Asumsi Akun 3 untuk keputusan terbuka §10 fitur-v1 (menunggu
 * penguncian Akun 1, dicatat di laporan serah terima):
 * - Package sudah diberikan di chat ini: `com.agentkantor`.
 * - Riwayat gagal/dibatalkan: TaskRun untuk semua status akhir dapat
 *   disimpan (rekomendasi §10 butir 4); keputusan simpan riwayat ada
 *   di Akun 4, orchestrator hanya mengembalikan TaskRun-nya.
 * - Tombol Bagikan: diasumsikan v1.1 (§10 butir 5); backend tidak
 *   menyediakan fungsi berbagi di v1, hasil akhir Markdown sudah
 *   cukup untuk dibagikan Akun 4 nanti.
 */
interface GeminiSettingsRepository {
    fun getApiKey(): String?
    fun saveApiKey(apiKey: String)
    fun clearApiKey()
    fun hasApiKey(): Boolean
    fun maskedApiKey(): String?

    fun getModelId(): String

    /**
     * Simpan model bila ada di daftar [GeminiModels.OPTIONS].
     * Mengembalikan false bila model tidak didukung (model lama
     * dipertahankan); tidak pernah mengganti model diam-diam.
     */
    fun saveModelId(modelId: String): Boolean

    fun supportedModels(): List<GeminiModels.ModelOption>

    /**
     * Tes koneksi dengan model terpilih. Bila key kosong, langsung
     * gagal API_KEY_MISSING tanpa memanggil API.
     */
    suspend fun testConnection(geminiClient: GeminiClient): GeminiCallResult
}

class AndroidGeminiSettingsRepository(
    context: Context,
    private val apiKeyStore: ApiKeyStore
) : GeminiSettingsRepository {

    private val prefs = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun getApiKey(): String? = apiKeyStore.getApiKey()

    override fun saveApiKey(apiKey: String) {
        apiKeyStore.saveApiKey(apiKey)
    }

    override fun clearApiKey() {
        apiKeyStore.clearApiKey()
    }

    override fun hasApiKey(): Boolean = apiKeyStore.hasApiKey()

    override fun maskedApiKey(): String? = apiKeyStore.maskedApiKey()

    override fun getModelId(): String {
        val stored = prefs.getString(KEY_MODEL_ID, null)?.trim()
        return if (stored.isNullOrEmpty() || !GeminiModels.isSupported(stored)) {
            GeminiModels.DEFAULT_MODEL_ID
        } else {
            stored
        }
    }

    override fun saveModelId(modelId: String): Boolean {
        val trimmed = modelId.trim()
        if (!GeminiModels.isSupported(trimmed)) return false
        prefs.edit().putString(KEY_MODEL_ID, trimmed).apply()
        return true
    }

    override fun supportedModels(): List<GeminiModels.ModelOption> =
        GeminiModels.OPTIONS

    override suspend fun testConnection(
        geminiClient: GeminiClient
    ): GeminiCallResult {
        if (!hasApiKey()) {
            return GeminiCallResult.Failure(AgentErrorKind.API_KEY_MISSING)
        }
        return geminiClient.testConnection(getModelId())
    }

    companion object {
        private const val PREFS_NAME = "agentkantor_settings"
        private const val KEY_MODEL_ID = "gemini_model_id"
    }
}
