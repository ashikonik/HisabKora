package com.hisabkora.app.domain.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class BackupTransactionDto(
    val id: String,
    val kind: String,
    val amountMinor: Long,
    val currency: String,
    val merchant: String,
    val note: String? = null,
    val occurredAtMillis: Long,
    val source: String,
    val category: String,
    val accountTag: String,
    val txnId: String? = null,
    val feeMinor: Long = 0L,
    val reportedBalanceMinor: Long? = null,
    val needsReview: Boolean = false,
    val receiptPath: String? = null,
    val updatedAtMillis: Long,
)

@Serializable
data class BackupRuleDto(
    val merchantKey: String,
    val displayMerchant: String,
    val category: String,
    val updatedAtMillis: Long,
)

@Serializable
data class BackupPayload(
    val exportedAtMillis: Long,
    val transactions: List<BackupTransactionDto>,
    val categoryRules: List<BackupRuleDto>,
)

@Serializable
data class EncryptedBackupEnvelope(
    val format: String = FORMAT_V1,
    val version: Int = 1,
    val createdAtMillis: Long,
    val kdf: String = "PBKDF2WithHmacSHA256",
    val iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    val saltBase64: String,
    val ivBase64: String,
    val cipherTextBase64: String,
    val plaintextSha256: String,
    val itemCount: Int,
) {
    companion object {
        const val FORMAT_V1 = "hisabkora-e2e-backup-v1"
        const val KDF_PBKDF2_SHA256 = "PBKDF2WithHmacSHA256"
        const val DEFAULT_PBKDF2_ITERATIONS = 120_000
        const val MIN_PBKDF2_ITERATIONS = 1_000
        const val MAX_PBKDF2_ITERATIONS = 1_000_000
    }
}

/**
 * WhatsApp-style end-to-end encrypted archive codec.
 *
 * Uses PBKDF2WithHmacSHA256 (120k iterations) + AES-256-GCM + SHA-256 payload
 * digest so Google Drive (`appDataFolder`) and local `.hkbak` files contain zero
 * plaintext ledger data. Pure JDK crypto — zero external dependencies.
 */
@OptIn(ExperimentalEncodingApi::class)
object BackupArchiveCodec {

    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val random = SecureRandom()

    fun seal(
        payload: BackupPayload,
        passphrase: String,
        iterations: Int = EncryptedBackupEnvelope.DEFAULT_PBKDF2_ITERATIONS,
    ): Result<ByteArray> = runCatching {
        require(passphrase.length >= 6) { "Passphrase must be at least 6 characters" }
        require(iterations >= 1_000) { "Iteration count must be at least 1,000" }

        val plaintextBytes = json.encodeToString(BackupPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        val digestHex = sha256Hex(plaintextBytes)

        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val keySpec = deriveAesKey(passphrase, salt, iterations)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherText = cipher.doFinal(plaintextBytes)

        val envelope = EncryptedBackupEnvelope(
            createdAtMillis = payload.exportedAtMillis,
            iterations = iterations,
            saltBase64 = Base64.encode(salt),
            ivBase64 = Base64.encode(iv),
            cipherTextBase64 = Base64.encode(cipherText),
            plaintextSha256 = digestHex,
            itemCount = payload.transactions.size,
        )
        json.encodeToString(EncryptedBackupEnvelope.serializer(), envelope)
            .toByteArray(Charsets.UTF_8)
    }

    fun open(
        archiveBytes: ByteArray,
        passphrase: String,
    ): Result<BackupPayload> = runCatching {
        require(passphrase.isNotEmpty()) { "Passphrase is required" }
        val envelope = json.decodeFromString(
            EncryptedBackupEnvelope.serializer(),
            archiveBytes.toString(Charsets.UTF_8),
        )
        require(envelope.format == EncryptedBackupEnvelope.FORMAT_V1) {
            "Unsupported backup format: ${envelope.format}"
        }
        require(envelope.kdf == EncryptedBackupEnvelope.KDF_PBKDF2_SHA256) {
            "Unsupported KDF algorithm: ${envelope.kdf}"
        }
        require(
            envelope.iterations in
                EncryptedBackupEnvelope.MIN_PBKDF2_ITERATIONS..EncryptedBackupEnvelope.MAX_PBKDF2_ITERATIONS,
        ) {
            "Unsupported KDF iteration count: ${envelope.iterations}"
        }

        val salt = Base64.decode(envelope.saltBase64)
        val iv = Base64.decode(envelope.ivBase64)
        val cipherText = Base64.decode(envelope.cipherTextBase64)
        val keySpec = deriveAesKey(passphrase, salt, envelope.iterations)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintextBytes = cipher.doFinal(cipherText)

        val actualSha = sha256Hex(plaintextBytes)
        require(actualSha == envelope.plaintextSha256) {
            "Backup checksum verification failed"
        }

        json.decodeFromString(
            BackupPayload.serializer(),
            plaintextBytes.toString(Charsets.UTF_8),
        )
    }

    fun peekMetadata(archiveBytes: ByteArray): EncryptedBackupEnvelope? = runCatching {
        json.decodeFromString(
            EncryptedBackupEnvelope.serializer(),
            archiveBytes.toString(Charsets.UTF_8),
        )
    }.getOrNull()

    private fun deriveAesKey(
        passphrase: String,
        salt: ByteArray,
        iterations: Int,
    ): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, iterations, KEY_BITS)
        val encoded = factory.generateSecret(spec).encoded
        return SecretKeySpec(encoded, "AES")
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(separator = "") { "%02x".format(it) }
}
