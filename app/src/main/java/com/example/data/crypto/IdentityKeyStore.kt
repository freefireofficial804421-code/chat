package com.example.data.crypto

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.domain.crypto.E2eeCryptoEngine
import java.security.KeyPair
import java.security.KeyStore
import java.security.PrivateKey
import java.security.PublicKey
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredIdentityKey(
  val publicKeyBase64: String,
  val fingerprint: String,
  val privateKey: PrivateKey,
  val publicKey: PublicKey,
)

interface IdentityKeyStore {
  fun getOrCreateIdentityKey(uid: String): StoredIdentityKey

  fun getIdentityKey(uid: String): StoredIdentityKey?
}

/**
 * Hardware/OS-backed key storage wrapping the user's P-256 ECDH private key using an AES-256-GCM
 * master key stored in AndroidKeyStore. Keys are partitioned by Firebase UID.
 */
class AndroidKeyStoreIdentityKeyStore(context: Context) : IdentityKeyStore {
  private val prefs =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val memoryCache = ConcurrentHashMap<String, StoredIdentityKey>()

  @Synchronized
  override fun getOrCreateIdentityKey(uid: String): StoredIdentityKey {
    require(uid.isNotBlank()) { "UID must not be blank when provisioning E2EE keys." }
    getIdentityKey(uid)?.let { return it }

    val pair: KeyPair = E2eeCryptoEngine.generateIdentityKeyPair()
    val pubBase64 = E2eeCryptoEngine.encodePublicKey(pair.public)
    val privBase64 = E2eeCryptoEngine.encodePrivateKey(pair.private)
    val fingerprint = E2eeCryptoEngine.computeKeyFingerprint(pubBase64)

    val encryptedPrivate = encryptWithKeystore(privBase64.toByteArray(Charsets.UTF_8))
    prefs
      .edit()
      .putString(pubKeyKey(uid), pubBase64)
      .putString(privKeyKey(uid), encryptedPrivate)
      .apply()

    return StoredIdentityKey(
      publicKeyBase64 = pubBase64,
      fingerprint = fingerprint,
      privateKey = pair.private,
      publicKey = pair.public,
    ).also { memoryCache[uid] = it }
  }

  @Synchronized
  override fun getIdentityKey(uid: String): StoredIdentityKey? {
    if (uid.isBlank()) return null
    memoryCache[uid]?.let { return it }

    val pubBase64 = prefs.getString(pubKeyKey(uid), null) ?: return null
    val encryptedPriv = prefs.getString(privKeyKey(uid), null) ?: return null
    return runCatching {
      val privBytes = decryptWithKeystore(encryptedPriv)
      val privBase64 = String(privBytes, Charsets.UTF_8)
      val publicKey = E2eeCryptoEngine.decodePublicKey(pubBase64)
      val privateKey = E2eeCryptoEngine.decodePrivateKey(privBase64)
      StoredIdentityKey(
        publicKeyBase64 = pubBase64,
        fingerprint = E2eeCryptoEngine.computeKeyFingerprint(pubBase64),
        privateKey = privateKey,
        publicKey = publicKey,
      ).also { memoryCache[uid] = it }
    }.getOrNull()
  }

  private fun getOrCreateMasterKey(): SecretKey {
    val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
    if (existing != null) return existing

    val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    val spec =
      KeyGenParameterSpec.Builder(
          KEYSTORE_ALIAS,
          KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    keyGenerator.init(spec)
    return keyGenerator.generateKey()
  }

  private fun encryptWithKeystore(plaintext: ByteArray): String {
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
    val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
    val ct = Base64.encodeToString(cipher.doFinal(plaintext), Base64.NO_WRAP)
    return "$iv:$ct"
  }

  private fun decryptWithKeystore(payload: String): ByteArray {
    val parts = payload.split(":", limit = 2)
    require(parts.size == 2) { "Malformed stored key payload." }
    val iv = Base64.decode(parts[0], Base64.NO_WRAP)
    val ct = Base64.decode(parts[1], Base64.NO_WRAP)
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(128, iv))
    return cipher.doFinal(ct)
  }

  private fun pubKeyKey(uid: String) = "e2ee_pub_$uid"

  private fun privKeyKey(uid: String) = "e2ee_priv_$uid"

  private companion object {
    const val PREFS_NAME = "wowo_chat_e2ee_keys"
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val KEYSTORE_ALIAS = "wowo_chat_identity_wrap_v1"
    const val AES_GCM = "AES/GCM/NoPadding"
  }
}

/** Deterministic in-memory key store for JVM/Robolectric unit tests. */
class InMemoryIdentityKeyStore : IdentityKeyStore {
  private val keys = ConcurrentHashMap<String, StoredIdentityKey>()

  override fun getOrCreateIdentityKey(uid: String): StoredIdentityKey =
    keys.computeIfAbsent(uid) {
      val pair = E2eeCryptoEngine.generateIdentityKeyPair()
      val pubB64 = E2eeCryptoEngine.encodePublicKey(pair.public)
      StoredIdentityKey(
        publicKeyBase64 = pubB64,
        fingerprint = E2eeCryptoEngine.computeKeyFingerprint(pubB64),
        privateKey = pair.private,
        publicKey = pair.public,
      )
    }

  override fun getIdentityKey(uid: String): StoredIdentityKey? = keys[uid]
}
