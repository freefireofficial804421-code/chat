package com.example.domain.crypto

import java.io.ByteArrayOutputStream
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

import com.example.domain.model.ChatAttachment
import com.example.domain.model.EncryptedMediaChunk
import org.json.JSONObject

data class QuotedReplyInfo(
  val id: String,
  val senderName: String,
  val snippet: String,
)

data class DecryptedMessageContent(
  val text: String,
  val reply: QuotedReplyInfo? = null,
  val attachment: ChatAttachment? = null,
)

data class E2eeEnvelope(
  val version: Int = CURRENT_VERSION,
  val ciphertext: String,
  val iv: String,
  val ephemeralPublicKey: String,
  val wrappedKeys: Map<String, String>,
) {
  companion object {
    const val CURRENT_VERSION = 1
  }
}

/**
 * Proprietary-safe End-to-End Encryption engine built purely on standard JCA/javax.crypto primitives
 * (ECDH P-256 + HKDF-SHA256 + AES-256-GCM), requiring zero copyleft dependencies.
 */
object E2eeCryptoEngine {
  const val ALGORITHM_ID = "ECDH-P256-HKDF-AES256GCM"
  const val CURRENT_KEY_VERSION = 1
  const val PAYLOAD_VERSION_STRUCTURED = 2
  const val MAX_REPLY_SNIPPET_LENGTH = 120

  private const val EC_CURVE = "secp256r1"
  private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
  private const val GCM_TAG_BITS = 128
  private const val GCM_IV_BYTES = 12
  private const val CEK_BYTES = 32
  private const val HKDF_INFO_PREFIX = "wowochat-e2ee-v1"

  fun serializePayload(
    text: String,
    reply: QuotedReplyInfo? = null,
    attachment: ChatAttachment? = null,
  ): String {
    if (reply == null && attachment == null) return text
    return encodeStructuredPayload(text = text, reply = reply, attachment = attachment)
  }

  fun encodeStructuredPayload(
    text: String,
    reply: QuotedReplyInfo? = null,
    attachment: ChatAttachment? = null,
  ): String {
    val root =
      JSONObject().apply {
        put("v", PAYLOAD_VERSION_STRUCTURED)
        put("text", text)
        if (reply != null) {
          put(
            "reply",
            JSONObject().apply {
              put("id", reply.id)
              put("senderName", reply.senderName)
              put("snippet", reply.snippet.take(MAX_REPLY_SNIPPET_LENGTH))
            },
          )
        }
        if (attachment != null) {
          put(
            "attachment",
            JSONObject().apply {
              put("type", attachment.type)
              if (attachment.mediaId.isNotEmpty()) put("mediaId", attachment.mediaId)
              if (attachment.fileName.isNotEmpty()) put("fileName", attachment.fileName)
              if (attachment.mimeType.isNotEmpty()) put("mimeType", attachment.mimeType)
              if (attachment.byteSize > 0L) put("byteSize", attachment.byteSize)
              if (attachment.chunkCount > 0) put("chunkCount", attachment.chunkCount)
              if (attachment.mediaKeyBase64.isNotEmpty()) put("mediaKey", attachment.mediaKeyBase64)
              if (attachment.sha256.isNotEmpty()) put("sha256", attachment.sha256)
              if (attachment.width > 0) put("width", attachment.width)
              if (attachment.height > 0) put("height", attachment.height)
              if (attachment.durationMs > 0L) put("durationMs", attachment.durationMs)
              if (attachment.thumbnailBase64.isNotEmpty()) put("thumb", attachment.thumbnailBase64)
              if (attachment.latitude != 0.0 || attachment.longitude != 0.0) {
                put("lat", attachment.latitude)
                put("lng", attachment.longitude)
              }
              if (attachment.accuracyMeters > 0f) put("acc", attachment.accuracyMeters.toDouble())
              if (attachment.address.isNotEmpty()) put("addr", attachment.address)
              if (attachment.liveDurationMinutes > 0) put("liveMins", attachment.liveDurationMinutes)
              if (attachment.liveExpiresAtMs > 0L) put("liveExp", attachment.liveExpiresAtMs)
            },
          )
        }
      }
    return root.toString()
  }

  fun parseDecryptedPayload(rawPlaintext: String): DecryptedMessageContent {
    if (!rawPlaintext.startsWith("{\"v\":2")) {
      return DecryptedMessageContent(text = rawPlaintext, reply = null, attachment = null)
    }
    return try {
      val root = JSONObject(rawPlaintext)
      if (root.optInt("v", -1) != PAYLOAD_VERSION_STRUCTURED || !root.has("text") || root.isNull("text")) {
        return DecryptedMessageContent(text = rawPlaintext, reply = null, attachment = null)
      }
      val text = root.getString("text")
      val replyObj = root.optJSONObject("reply")
      val reply =
        if (replyObj != null) {
          val replyId = replyObj.optString("id", "").trim()
          if (replyId.isNotEmpty()) {
            QuotedReplyInfo(
              id = replyId,
              senderName = replyObj.optString("senderName", "").ifBlank { "WOWO User" },
              snippet = replyObj.optString("snippet", ""),
            )
          } else {
            null
          }
        } else {
          null
        }
      val attObj = root.optJSONObject("attachment")
      val attachment =
        if (attObj != null) {
          val type = attObj.optString("type", "").trim()
          if (type.isNotEmpty()) {
            ChatAttachment(
              type = type,
              mediaId = attObj.optString("mediaId", ""),
              fileName = attObj.optString("fileName", ""),
              mimeType = attObj.optString("mimeType", ""),
              byteSize = attObj.optLong("byteSize", 0L),
              chunkCount = attObj.optInt("chunkCount", 0),
              mediaKeyBase64 = attObj.optString("mediaKey", ""),
              sha256 = attObj.optString("sha256", ""),
              width = attObj.optInt("width", 0),
              height = attObj.optInt("height", 0),
              durationMs = attObj.optLong("durationMs", 0L),
              thumbnailBase64 = attObj.optString("thumb", ""),
              latitude = attObj.optDouble("lat", 0.0),
              longitude = attObj.optDouble("lng", 0.0),
              accuracyMeters = attObj.optDouble("acc", 0.0).toFloat(),
              address = attObj.optString("addr", ""),
              liveDurationMinutes = attObj.optInt("liveMins", 0),
              liveExpiresAtMs = attObj.optLong("liveExp", 0L),
            )
          } else {
            null
          }
        } else {
          null
        }
      DecryptedMessageContent(text = text, reply = reply, attachment = attachment)
    } catch (_: Exception) {
      DecryptedMessageContent(text = rawPlaintext, reply = null, attachment = null)
    }
  }

  private const val B64_ALPHABET =
    "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
  private val B64_DECODE_TABLE =
    IntArray(256) { -1 }.apply {
      for (i in B64_ALPHABET.indices) this[B64_ALPHABET[i].code] = i
    }

  private val secureRandom = SecureRandom()

  fun generateIdentityKeyPair(): KeyPair {
    val generator = KeyPairGenerator.getInstance("EC")
    generator.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
    return generator.generateKeyPair()
  }

  fun encodePublicKey(publicKey: PublicKey): String =
    encodeBase64(publicKey.encoded)

  fun decodePublicKey(encoded: String): PublicKey {
    val bytes = decodeBase64(encoded)
    val spec = X509EncodedKeySpec(bytes)
    return KeyFactory.getInstance("EC").generatePublic(spec)
  }

  fun encodePrivateKey(privateKey: PrivateKey): String =
    encodeBase64(privateKey.encoded)

  fun decodePrivateKey(encoded: String): PrivateKey {
    val bytes = decodeBase64(encoded)
    val spec = PKCS8EncodedKeySpec(bytes)
    return KeyFactory.getInstance("EC").generatePrivate(spec)
  }

  fun computeKeyFingerprint(publicKeyBase64: String): String {
    if (publicKeyBase64.isBlank()) return ""
    val digest = MessageDigest.getInstance("SHA-256").digest(decodeBase64(publicKeyBase64))
    return digest.take(12).joinToString(" ") { byte -> "%02X".format(byte) }
  }

  fun computePairSafetyNumber(localPubBase64: String, remotePubBase64: String): String {
    if (localPubBase64.isBlank() || remotePubBase64.isBlank()) return ""
    val ordered = listOf(localPubBase64.trim(), remotePubBase64.trim()).sorted()
    val md = MessageDigest.getInstance("SHA-256")
    md.update(ordered[0].toByteArray(Charsets.UTF_8))
    md.update(0.toByte())
    md.update(ordered[1].toByteArray(Charsets.UTF_8))
    val hash = md.digest()
    val digits = StringBuilder(30)
    for (i in 0 until 15) {
      val pair = ((hash[i].toInt() and 0xFF) shl 8) or (hash[(i + 15) % hash.size].toInt() and 0xFF)
      digits.append("%02d".format(pair % 100))
    }
    return digits.toString().chunked(5).joinToString(" ")
  }

  fun sha256Hex(input: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
  }

  fun sha256BytesHex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    return digest.joinToString("") { "%02x".format(it) }
  }

  fun generateMediaKeyBase64(): String {
    val key = ByteArray(CEK_BYTES).also { secureRandom.nextBytes(it) }
    return encodeBase64(key)
  }

  fun encryptMediaChunk(
    chatId: String,
    mediaId: String,
    chunkIndex: Int,
    plainBytes: ByteArray,
    mediaKeyBase64: String,
  ): Result<EncryptedMediaChunk> =
    runCatching {
      val key = decodeBase64(mediaKeyBase64)
      require(key.size == CEK_BYTES) { "Invalid media encryption key length." }
      val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD("$chatId|$mediaId|$chunkIndex".toByteArray(Charsets.UTF_8))
      val encrypted = cipher.doFinal(plainBytes)
      EncryptedMediaChunk(
        ciphertextBase64 = encodeBase64(encrypted),
        ivBase64 = encodeBase64(iv),
      )
    }

  fun decryptMediaChunk(
    chatId: String,
    mediaId: String,
    chunkIndex: Int,
    ciphertextBase64: String,
    ivBase64: String,
    mediaKeyBase64: String,
  ): Result<ByteArray> =
    runCatching {
      val key = decodeBase64(mediaKeyBase64)
      require(key.size == CEK_BYTES) { "Invalid media decryption key length." }
      val iv = decodeBase64(ivBase64)
      val encrypted = decodeBase64(ciphertextBase64)
      val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
      cipher.updateAAD("$chatId|$mediaId|$chunkIndex".toByteArray(Charsets.UTF_8))
      cipher.doFinal(encrypted)
    }

  fun encryptMessage(
    chatId: String,
    senderId: String,
    plaintext: String,
    recipientPublicKeys: Map<String, String>,
  ): Result<E2eeEnvelope> {
    if (recipientPublicKeys.isEmpty() || recipientPublicKeys.values.any { it.isBlank() }) {
      return Result.failure(IllegalStateException("Missing recipient encryption key."))
    }
    return runCatching {
      val ephemeralPair = generateIdentityKeyPair()
      val cek = ByteArray(CEK_BYTES).also { secureRandom.nextBytes(it) }
      val contentIv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
      val aad = "$chatId|$senderId".toByteArray(Charsets.UTF_8)

      val contentCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      contentCipher.init(
        Cipher.ENCRYPT_MODE,
        SecretKeySpec(cek, "AES"),
        GCMParameterSpec(GCM_TAG_BITS, contentIv),
      )
      contentCipher.updateAAD(aad)
      val encryptedBytes = contentCipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))

      val wrappedKeys = linkedMapOf<String, String>()
      for ((uid, pubKeyB64) in recipientPublicKeys) {
        val recipientPub = decodePublicKey(pubKeyB64)
        val kek = deriveKeyEncryptionKey(ephemeralPair.private, recipientPub, chatId, uid)
        val wrapIv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val wrapCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        wrapCipher.init(
          Cipher.ENCRYPT_MODE,
          SecretKeySpec(kek, "AES"),
          GCMParameterSpec(GCM_TAG_BITS, wrapIv),
        )
        wrapCipher.updateAAD("$chatId|$uid".toByteArray(Charsets.UTF_8))
        val wrappedCek = wrapCipher.doFinal(cek)
        wrappedKeys[uid] = "${encodeBase64(wrapIv)}:${encodeBase64(wrappedCek)}"
      }

      E2eeEnvelope(
        version = E2eeEnvelope.CURRENT_VERSION,
        ciphertext = encodeBase64(encryptedBytes),
        iv = encodeBase64(contentIv),
        ephemeralPublicKey = encodePublicKey(ephemeralPair.public),
        wrappedKeys = wrappedKeys,
      )
    }
  }

  fun decryptMessage(
    chatId: String,
    senderId: String,
    recipientUid: String,
    recipientPrivateKey: PrivateKey,
    envelope: E2eeEnvelope,
  ): Result<String> {
    val wrappedEntry =
      envelope.wrappedKeys[recipientUid]
        ?: return Result.failure(IllegalStateException("No encryption key found for current account."))
    return runCatching {
      val parts = wrappedEntry.split(":", limit = 2)
      require(parts.size == 2) { "Malformed wrapped encryption key." }
      val wrapIv = decodeBase64(parts[0])
      val wrappedCek = decodeBase64(parts[1])

      val ephemeralPub = decodePublicKey(envelope.ephemeralPublicKey)
      val kek = deriveKeyEncryptionKey(recipientPrivateKey, ephemeralPub, chatId, recipientUid)

      val unwrapCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      unwrapCipher.init(
        Cipher.DECRYPT_MODE,
        SecretKeySpec(kek, "AES"),
        GCMParameterSpec(GCM_TAG_BITS, wrapIv),
      )
      unwrapCipher.updateAAD("$chatId|$recipientUid".toByteArray(Charsets.UTF_8))
      val cek = unwrapCipher.doFinal(wrappedCek)

      val contentCipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
      contentCipher.init(
        Cipher.DECRYPT_MODE,
        SecretKeySpec(cek, "AES"),
        GCMParameterSpec(GCM_TAG_BITS, decodeBase64(envelope.iv)),
      )
      contentCipher.updateAAD("$chatId|$senderId".toByteArray(Charsets.UTF_8))
      val plaintextBytes = contentCipher.doFinal(decodeBase64(envelope.ciphertext))
      String(plaintextBytes, Charsets.UTF_8)
    }
  }

  private fun deriveKeyEncryptionKey(
    privateKey: PrivateKey,
    publicKey: PublicKey,
    chatId: String,
    recipientUid: String,
  ): ByteArray {
    val keyAgreement = KeyAgreement.getInstance("ECDH")
    keyAgreement.init(privateKey)
    keyAgreement.doPhase(publicKey, true)
    val sharedSecret = keyAgreement.generateSecret()
    val salt = chatId.toByteArray(Charsets.UTF_8)
    val info = "$HKDF_INFO_PREFIX:$recipientUid".toByteArray(Charsets.UTF_8)
    return hkdfSha256(ikm = sharedSecret, salt = salt, info = info, length = CEK_BYTES)
  }

  private fun hkdfSha256(
    ikm: ByteArray,
    salt: ByteArray,
    info: ByteArray,
    length: Int,
  ): ByteArray {
    val hmacAlgorithm = "HmacSHA256"
    val actualSalt = if (salt.isEmpty()) ByteArray(32) else salt
    val extractMac = Mac.getInstance(hmacAlgorithm)
    extractMac.init(SecretKeySpec(actualSalt, hmacAlgorithm))
    val prk = extractMac.doFinal(ikm)

    val okm = ByteArray(length)
    var t = ByteArray(0)
    var offset = 0
    var counter = 1
    while (offset < length) {
      val expandMac = Mac.getInstance(hmacAlgorithm)
      expandMac.init(SecretKeySpec(prk, hmacAlgorithm))
      expandMac.update(t)
      expandMac.update(info)
      expandMac.update(counter.toByte())
      t = expandMac.doFinal()
      val copyLen = minOf(t.size, length - offset)
      System.arraycopy(t, 0, okm, offset, copyLen)
      offset += copyLen
      counter++
    }
    return okm
  }

  private fun encodeBase64(bytes: ByteArray): String {
    if (bytes.isEmpty()) return ""
    val out = StringBuilder(((bytes.size + 2) / 3) * 4)
    var i = 0
    while (i < bytes.size) {
      val b0 = bytes[i].toInt() and 0xFF
      val hasB1 = i + 1 < bytes.size
      val hasB2 = i + 2 < bytes.size
      val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
      val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

      out.append(B64_ALPHABET[b0 ushr 2])
      out.append(B64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
      out.append(if (hasB1) B64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
      out.append(if (hasB2) B64_ALPHABET[b2 and 0x3F] else '=')
      i += 3
    }
    return out.toString()
  }

  private fun decodeBase64(encoded: String): ByteArray {
    val clean = encoded.trim()
    if (clean.isEmpty()) return ByteArray(0)
    val out = ByteArrayOutputStream((clean.length * 3) / 4)
    var buffer = 0
    var bitsCollected = 0
    for (ch in clean) {
      if (ch == '=') break
      if (ch.isWhitespace()) continue
      val code = if (ch.code < 256) B64_DECODE_TABLE[ch.code] else -1
      require(code >= 0) { "Invalid Base64 character." }
      buffer = (buffer shl 6) or code
      bitsCollected += 6
      if (bitsCollected >= 8) {
        bitsCollected -= 8
        out.write((buffer ushr bitsCollected) and 0xFF)
      }
    }
    return out.toByteArray()
  }
}
