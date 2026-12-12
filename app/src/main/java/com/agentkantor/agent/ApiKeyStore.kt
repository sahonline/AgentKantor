package com.agentkantor.agent

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Penyimpanan API key Gemini milik pengguna (BYOK), sesuai
 * spesifikasi-agent.md §5.7.
 *
 * Aturan yang mengikat file ini:
 * 1. Jangan hardcode API key apa pun.
 * 2. Key disimpan terenkripsi dengan kunci yang dikelola Android
 *    Keystore; tidak pernah plaintext di SharedPreferences/DataStore
 *    biasa.
 * 3. Key selalu tampil tersamar (lihat [maskApiKey]).
 * 4. Jangan menulis key ke log, riwayat, laporan error, clipboard
 *    otomatis, atau file ekspor. File ini tidak memanggil Log sama
 *    sekali, sengaja.
 * 5. Key hanya dikirim ke endpoint Gemini resmi, lewat
 *    [GeminiHttpClient]; tidak pernah dimasukkan ke prompt/output.
 *
 * Implementasi memakai API framework Android saja (KeyStore +
 * AES/GCM), tanpa pustaka Jetpack Security lama yang dilaporkan
 * sudah deprecated. Bila dekripsi gagal (mis. kunci perangkat
 * berubah), nilai tersimpan dihapus dan pengguna diminta mengisi
 * ulang key — key lama tidak pernah ditampilkan.
 */

/** Bentuk tersamar: hanya 4 karakter terakhir yang terlihat. */
fun maskApiKey(apiKey: String?): String? {
    if (apiKey.isNullOrBlank()) return null
    val trimmed = apiKey.trim()
    if (trimmed.length <= 4) return "••••"
    return "••••••••" + trimmed.takeLast(4)
}

interface ApiKeyStore {
    /** Simpan key (sudah dipangkas spasi). String kosong = hapus key. */
    fun saveApiKey(apiKey: String)

    /** Kembalikan key plaintext hanya untuk dipakai memanggil Gemini. Jangan ditampilkan. */
    fun getApiKey(): String?

    fun hasApiKey(): Boolean

    fun clearApiKey()

    /** Bentuk tersamar untuk UI Pengaturan, atau null bila belum ada key. */
    fun maskedApiKey(): String?
}

class KeystoreApiKeyStore(context: Context) : ApiKeyStore {

    private val prefs = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun saveApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            clearApiKey()
            return
        }
        val encrypted = encrypt(trimmed)
        prefs.edit().putString(KEY_ENCRYPTED, encrypted).apply()
    }

    override fun getApiKey(): String? {
        val stored = prefs.getString(KEY_ENCRYPTED, null) ?: return null
        return try {
            decrypt(stored)
        } catch (e: Exception) {
            // Kunci Keystore berubah / data rusak: hapus dan minta isi ulang.
            // Sengaja tidak mencatat pesan exception apa pun (bisa berisi data sensitif).
            clearApiKey()
            null
        }
    }

    override fun hasApiKey(): Boolean = getApiKey() != null

    override fun clearApiKey() {
        prefs.edit().remove(KEY_ENCRYPTED).apply()
    }

    override fun maskedApiKey(): String? = maskApiKey(getApiKey())

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            // v1: tidak memakai biometric gate, agar panggilan agent
            // dapat jalan tanpa interaksi biometrik tiap request.
            // Keputusan ini dapat ditinjau Akun 1 di v2.
            .setUserAuthenticationRequired(false)
            .build()
        return KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        ).apply { init(spec) }.generateKey()
    }

    private fun encrypt(plaintext: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        iv.copyInto(combined, 0)
        ciphertext.copyInto(combined, iv.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val combined = Base64.decode(stored, Base64.NO_WRAP)
        require(combined.size > IV_SIZE_BYTES) { "Data terenkripsi tidak valid" }
        val iv = combined.copyOfRange(0, IV_SIZE_BYTES)
        val ciphertext = combined.copyOfRange(IV_SIZE_BYTES, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), spec)
        val plaintext = cipher.doFinal(ciphertext)
        return String(plaintext, Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "agentkantor_secure_prefs"
        private const val KEY_ENCRYPTED = "gemini_api_key_encrypted"
        private const val KEY_ALIAS = "agentkantor_gemini_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_SIZE_BYTES = 12
    }
}

/**
 * Implementasi in-memory, HANYA untuk unit test dan pratinjau data
 * dummy Akun 4. Tidak pernah dipakai di produksi: key hanya hidup
 * selama proses berjalan dan hilang saat aplikasi ditutup.
 */
class InMemoryApiKeyStore : ApiKeyStore {
    private var stored: String? = null

    override fun saveApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        stored = trimmed.ifEmpty { null }
    }

    override fun getApiKey(): String? = stored

    override fun hasApiKey(): Boolean = stored != null

    override fun clearApiKey() {
        stored = null
    }

    override fun maskedApiKey(): String? = maskApiKey(stored)
}
