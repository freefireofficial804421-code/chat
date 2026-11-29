package com.example

import com.example.domain.crypto.E2eeCryptoEngine
import com.example.domain.util.ValidationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun normalizePhoneNumber_defaultsToIndiaAndPreservesInternational() {
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("9876543210"))
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("098765 43210"))
    assertEquals("+14155552671", ValidationUtils.normalizePhoneNumber("415-555-2671", "+1"))
    assertEquals("+447911123456", ValidationUtils.normalizePhoneNumber("+44 7911 123456"))
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("00919876543210"))
  }

  @Test
  fun phoneAndAboutValidation_enforcesBounds() {
    assertTrue(ValidationUtils.isValidPhoneNumber("9876543210", "+91"))
    assertFalse(ValidationUtils.isValidPhoneNumber("98765", "+91"))
    assertTrue(ValidationUtils.isValidPhoneNumber("4155552671", "+1"))

    assertTrue(ValidationUtils.isValidAbout("Hello WOWO Chat"))
    assertTrue(ValidationUtils.isValidAbout("a".repeat(ValidationUtils.MAX_ABOUT_LENGTH)))
    assertFalse(ValidationUtils.isValidAbout("a".repeat(ValidationUtils.MAX_ABOUT_LENGTH + 1)))
  }

  @Test
  fun e2eeCryptoEngine_encryptsAndDecryptsForBothParticipants() {
    val alicePair = E2eeCryptoEngine.generateIdentityKeyPair()
    val bobPair = E2eeCryptoEngine.generateIdentityKeyPair()
    val charliePair = E2eeCryptoEngine.generateIdentityKeyPair()

    val alicePub = E2eeCryptoEngine.encodePublicKey(alicePair.public)
    val bobPub = E2eeCryptoEngine.encodePublicKey(bobPair.public)

    val plaintext = "Confidential WOWO Chat E2EE message 🔐"
    val envelopeResult =
      E2eeCryptoEngine.encryptMessage(
        chatId = "alice_bob",
        senderId = "alice",
        plaintext = plaintext,
        recipientPublicKeys = mapOf("alice" to alicePub, "bob" to bobPub),
      )

    assertTrue(envelopeResult.isSuccess)
    val envelope = envelopeResult.getOrThrow()
    assertNotEquals(plaintext, envelope.ciphertext)

    val aliceDecrypted =
      E2eeCryptoEngine.decryptMessage("alice_bob", "alice", "alice", alicePair.private, envelope)
    val bobDecrypted =
      E2eeCryptoEngine.decryptMessage("alice_bob", "alice", "bob", bobPair.private, envelope)
    val charlieDecrypted =
      E2eeCryptoEngine.decryptMessage("alice_bob", "alice", "charlie", charliePair.private, envelope)
    val wrongChatAad =
      E2eeCryptoEngine.decryptMessage("alice_evil", "alice", "bob", bobPair.private, envelope)

    assertEquals(plaintext, aliceDecrypted.getOrNull())
    assertEquals(plaintext, bobDecrypted.getOrNull())
    assertTrue(charlieDecrypted.isFailure)
    assertTrue(wrongChatAad.isFailure)
  }

  @Test
  fun e2eeSafetyNumber_isSymmetricBetweenParticipants() {
    val alicePub = E2eeCryptoEngine.encodePublicKey(E2eeCryptoEngine.generateIdentityKeyPair().public)
    val bobPub = E2eeCryptoEngine.encodePublicKey(E2eeCryptoEngine.generateIdentityKeyPair().public)

    val aliceView = E2eeCryptoEngine.computePairSafetyNumber(alicePub, bobPub)
    val bobView = E2eeCryptoEngine.computePairSafetyNumber(bobPub, alicePub)

    assertTrue(aliceView.isNotBlank())
    assertEquals(aliceView, bobView)
    assertTrue(E2eeCryptoEngine.computeKeyFingerprint(alicePub).isNotBlank())
  }

  @Test
  fun publicProfileConversion_excludesPrivatePiiAndPreservesE2eeFields() {
    val pub =
      com.example.domain.model.PublicProfile(
        uid = "u_alice",
        name = "Alice",
        nameLower = "alice",
        profileImage = "https://example.com/alice.png",
        about = "Encrypted messaging only",
        publicKey = "sample_pub_key",
        keyFingerprint = "AA BB CC",
        keyVersion = 1,
        discoverableByName = true,
      )
    val converted = pub.toUserProfile()
    assertEquals("u_alice", converted.uid)
    assertEquals("Alice", converted.name)
    assertEquals("", converted.email)
    assertEquals("", converted.phoneNumber)
    assertEquals("sample_pub_key", converted.publicKey)
    assertEquals("AA BB CC", converted.keyFingerprint)
    assertTrue(converted.discoverableByName)
  }
}
