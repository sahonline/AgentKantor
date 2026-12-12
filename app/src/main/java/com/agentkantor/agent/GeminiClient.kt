package com.agentkantor.agent

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Klien Gemini API (REST `generateContent`), sesuai spesifikasi §5.4.
 *
 * Aturan yang mengikat file ini:
 * - API key dikirim lewat header `x-goog-api-key`, TIDAK lewat query
 *   string, agar key tidak tercatat di URL/log.
 * - HTTPS saja; satu-satunya host adalah
 *   generativelanguage.googleapis.com (§5.7 butir 6).
 * - `temperature`/`topP`/`topK` TIDAK dikirim (§5.4 butir 3; parameter
 *   sampling lama deprecated/ignored pada model Gemini 3 ke atas).
 * - Thinking hanya lewat `thinkingLevel` bila model mendukungnya
 *   (lihat [GeminiModels.thinkingLevelFor]); tidak pernah mengirim
 *   `thinkingBudget` dan `thinkingLevel` bersamaan.
 * - Klien melakukan SATU percobaan per panggilan. Retry diatur oleh
 *   [AgentOrchestrator] sesuai §5.5, kecuali retry perbaikan format
 *   JSON yang diatur agent itu sendiri.
 * - TIDAK ADA LOG yang berisi API key, header, body request, atau
 *   body respons. File ini tidak memanggil Log sama sekali.
 * - Respons `responseSchema` tidak dikirim di v1: mode JSON ditegakkan
 *   lewat `responseMimeType: application/json` + validasi aplikasi.
 *   Ini menghindari ketidakcocokan skema antar-model; skema dapat
 *   ditambahkan di chat Akun 3 berikutnya bila Akun 1 menyetujui.
 */
data class GeminiRequest(
    val modelId: String,
    val systemInstruction: String,
    val userText: String,
    val maxOutputTokens: Int,
    val jsonOutput: Boolean,
    val thinkingLevel: String? = null
)

sealed class GeminiCallResult {
    data class Success(
        val text: String,
        val usage: GeminiUsage = GeminiUsage(),
        val finishReason: String? = null
    ) : GeminiCallResult()

    data class Failure(
        val kind: AgentErrorKind,
        val safeMessage: String
    ) : GeminiCallResult() {
        constructor(kind: AgentErrorKind) : this(kind, GeminiSafeMessages.forKind(kind))
    }
}

interface GeminiClient {
    /** Satu percobaan generateContent. Tanpa retry di dalam klien. */
    suspend fun generate(request: GeminiRequest): GeminiCallResult

    /**
     * Tes koneksi untuk Pengaturan: request seminimal mungkin.
     * Tidak menjalankan rangkaian agent.
     */
    suspend fun testConnection(modelId: String): GeminiCallResult
}

class GeminiHttpClient(
    private val apiKeyProvider: () -> String?,
    private val timeoutMs: Long = GeminiLimits.TIMEOUT_PER_AGENT_MS
) : GeminiClient {

    override suspend fun generate(request: GeminiRequest): GeminiCallResult {
        val apiKey = apiKeyProvider()?.trim()
        if (apiKey.isNullOrEmpty()) {
            return GeminiCallResult.Failure(AgentErrorKind.API_KEY_MISSING)
        }
        if (request.modelId.isBlank()) {
            return GeminiCallResult.Failure(AgentErrorKind.MODEL_NOT_FOUND)
        }
        return try {
            withTimeout(timeoutMs) {
                executeOnce(request, apiKey)
            }
        } catch (e: TimeoutCancellationException) {
            GeminiCallResult.Failure(AgentErrorKind.TIMEOUT)
        } catch (e: CancellationException) {
            // Pembatalan pengguna: teruskan agar orchestrator menandai DIBATALKAN.
            throw e
        } catch (e: IOException) {
            GeminiCallResult.Failure(AgentErrorKind.NETWORK_ERROR)
        } catch (e: Exception) {
            GeminiCallResult.Failure(AgentErrorKind.UNKNOWN)
        }
    }

    override suspend fun testConnection(modelId: String): GeminiCallResult {
        val request = GeminiRequest(
            modelId = modelId,
            systemInstruction = "Kamu adalah pemeriksa koneksi. Jawab singkat saja.",
            userText = "Balas hanya dengan kata: OK",
            maxOutputTokens = 32,
            jsonOutput = false,
            thinkingLevel = null
        )
        return generate(request)
    }

    private suspend fun executeOnce(
        request: GeminiRequest,
        apiKey: String
    ): GeminiCallResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(GeminiEndpoints.generateContentUrl(request.modelId))
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            connection.readTimeout = timeoutMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")
            // Header, bukan query string. Nilai header tidak pernah dicatat.
            connection.setRequestProperty("x-goog-api-key", apiKey)

            val body = buildRequestBody(request).toByteArray(Charsets.UTF_8)
            connection.outputStream.use { it.write(body) }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                // Body error dibaca lalu dibuang; tidak pernah ditampilkan
                // atau dicatat, karena bisa berisi detail internal.
                try {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (ignored: Exception) {
                    // Abaikan: kode HTTP sudah cukup untuk pemetaan galat.
                }
                return@withContext GeminiCallResult.Failure(mapHttpCode(code))
            }

            val responseText = connection.inputStream
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseSuccess(responseText)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            GeminiCallResult.Failure(AgentErrorKind.NETWORK_ERROR)
        } catch (e: Exception) {
            GeminiCallResult.Failure(AgentErrorKind.UNKNOWN)
        } finally {
            connection?.disconnect()
        }
    }

    private fun buildRequestBody(request: GeminiRequest): String {
        val escapedSystem = SimpleJson.escape(request.systemInstruction)
        val escapedUser = SimpleJson.escape(request.userText)
        val generationConfig = StringBuilder()
        generationConfig.append("\"maxOutputTokens\":").append(request.maxOutputTokens)
        if (request.jsonOutput) {
            generationConfig.append(",\"responseMimeType\":\"application/json\"")
        }
        request.thinkingLevel?.takeIf { it.isNotBlank() }?.let { level ->
            generationConfig.append(",\"thinkingConfig\":{\"thinkingLevel\":\"")
            generationConfig.append(SimpleJson.escape(level.uppercase()))
            generationConfig.append("\"}")
        }
        return "{" +
            "\"systemInstruction\":{\"parts\":[{\"text\":\"$escapedSystem\"}]}," +
            "\"contents\":[{\"role\":\"user\",\"parts\":[{\"text\":\"$escapedUser\"}]}]," +
            "\"generationConfig\":{$generationConfig}" +
            "}"
    }

    private fun parseSuccess(responseText: String): GeminiCallResult {
        val root: Map<String, Any?> = try {
            SimpleJson.parseObject(responseText)
        } catch (e: JsonParseException) {
            return GeminiCallResult.Failure(AgentErrorKind.INVALID_JSON)
        }
        val candidates = root.objectListField("candidates")
        val first = candidates.firstOrNull()
            ?: return GeminiCallResult.Failure(AgentErrorKind.OUTPUT_EMPTY)
        val finishReason = first["finishReason"] as? String
        if (finishReason == "MAX_TOKENS") {
            return GeminiCallResult.Failure(AgentErrorKind.OUTPUT_TRUNCATED)
        }
        if (finishReason == "SAFETY") {
            return GeminiCallResult.Failure(AgentErrorKind.SAFETY_BLOCKED)
        }
        val content = first["content"] as? Map<String, Any?> ?: emptyMap()
        val parts = content.objectListField("parts")
        val text = parts.mapNotNull { it["text"] as? String }.joinToString("")
        if (text.isBlank()) {
            return GeminiCallResult.Failure(AgentErrorKind.OUTPUT_EMPTY)
        }
        val usageMap = root["usageMetadata"] as? Map<String, Any?> ?: emptyMap()
        val usage = GeminiUsage(
            inputTokens = (usageMap["promptTokenCount"] as? Double)?.toInt(),
            outputTokens = (usageMap["candidatesTokenCount"] as? Double)?.toInt()
        )
        return GeminiCallResult.Success(text = text, usage = usage, finishReason = finishReason)
    }

    private fun mapHttpCode(code: Int): AgentErrorKind = when (code) {
        HttpURLConnection.HTTP_BAD_REQUEST -> AgentErrorKind.INVALID_REQUEST
        HttpURLConnection.HTTP_UNAUTHORIZED,
        HttpURLConnection.HTTP_FORBIDDEN -> AgentErrorKind.API_KEY_INVALID
        HttpURLConnection.HTTP_NOT_FOUND -> AgentErrorKind.MODEL_NOT_FOUND
        429 -> AgentErrorKind.RATE_LIMITED
        in 500..599 -> AgentErrorKind.SERVER_ERROR
        else -> AgentErrorKind.UNKNOWN
    }
}
