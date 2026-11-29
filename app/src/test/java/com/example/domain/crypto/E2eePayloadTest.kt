package com.example.domain.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class E2eePayloadTest {

  @Test
  fun legacyPlaintext_parsesAsRawTextWithoutReply() {
    val parsed = E2eeCryptoEngine.parseDecryptedPayload("Hey Alice, see you at 5pm!")
    assertEquals("Hey Alice, see you at 5pm!", parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun structuredPayloadWithReply_roundTripsThroughAesGcmEncryption() {
    val alicePair = E2eeCryptoEngine.generateIdentityKeyPair()
    val bobPair = E2eeCryptoEngine.generateIdentityKeyPair()
    val keys =
      mapOf(
        "alice" to E2eeCryptoEngine.encodePublicKey(alicePair.public),
        "bob" to E2eeCryptoEngine.encodePublicKey(bobPair.public),
      )

    val reply =
      QuotedReplyInfo(
        id = "msg_12345",
        senderName = "Bob",
        snippet = "Are we still on for lunch?",
      )
    val payload = E2eeCryptoEngine.serializePayload("Yes, 12:30 works!", reply)
    val envelope =
      E2eeCryptoEngine.encryptMessage(
          chatId = "alice_bob",
          senderId = "alice",
          plaintext = payload,
          recipientPublicKeys = keys,
        )
        .getOrThrow()

    val decryptedByBob =
      E2eeCryptoEngine.decryptMessage(
          chatId = "alice_bob",
          senderId = "alice",
          recipientUid = "bob",
          recipientPrivateKey = bobPair.private,
          envelope = envelope,
        )
        .getOrThrow()

    val parsed = E2eeCryptoEngine.parseDecryptedPayload(decryptedByBob)
    assertEquals("Yes, 12:30 works!", parsed.text)
    assertEquals(reply, parsed.reply)
  }

  @Test
  fun structuredPayloadWithoutReply_parsesTextAndNullReply() {
    val encoded = E2eeCryptoEngine.encodeStructuredPayload(text = "hi", reply = null)
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(encoded)
    assertEquals("hi", parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun structuredPayloadWithEmptyText_preservesEmptyText() {
    val encoded = E2eeCryptoEngine.encodeStructuredPayload(text = "", reply = null)
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(encoded)
    assertEquals("", parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun acceptedEdgeCase_literalLegacyV2TextParsesAsStructuredJson() {
    val legacyLiteral = "{\"v\":2,\"text\":\"hi\"}"
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(legacyLiteral)
    assertEquals("hi", parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun malformedJsonStartingWithV2Prefix_fallsBackSafelyToRawText() {
    val malformed = "{\"v\":2, not valid json!!!"
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(malformed)
    assertEquals(malformed, parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun incompleteV2JsonMissingText_fallsBackSafelyToRawText() {
    val missingText = "{\"v\":2,\"other\":\"value\"}"
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(missingText)
    assertEquals(missingText, parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun v2PrefixWithVersion20_fallsBackSafelyToRawText() {
    val version20 = "{\"v\":20,\"text\":\"should stay raw\"}"
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(version20)
    assertEquals(version20, parsed.text)
    assertNull(parsed.reply)
  }

  @Test
  fun v2JsonWithMalformedReplyOrLongSnippet_handlesGracefullyAndPreservesUnicode() {
    val brokenReplyJson = "{\"v\":2,\"text\":\"Hello \\\"world\\\" \\n 🔒\",\"reply\":{\"id\":\"\"}}"
    val parsedBroken = E2eeCryptoEngine.parseDecryptedPayload(brokenReplyJson)
    assertEquals("Hello \"world\" \n 🔒", parsedBroken.text)
    assertNull(parsedBroken.reply)

    val longSnippet = "x".repeat(250)
    val encoded =
      E2eeCryptoEngine.serializePayload(
        text = "Quoted \"special\"\nline 🔒",
        reply = QuotedReplyInfo(id = "msg_99", senderName = "", snippet = longSnippet),
      )
    val parsedTruncated = E2eeCryptoEngine.parseDecryptedPayload(encoded)
    assertEquals("Quoted \"special\"\nline 🔒", parsedTruncated.text)
    assertTrue((parsedTruncated.reply?.snippet?.length ?: 0) == E2eeCryptoEngine.MAX_REPLY_SNIPPET_LENGTH)
    assertEquals("WOWO User", parsedTruncated.reply?.senderName)
  }

  @Test
  fun twoAccountBidirectionalMessaging_decryptsMessagesAndPreviewForBothUsers() {
    val alicePair = E2eeCryptoEngine.generateIdentityKeyPair()
    val bobPair = E2eeCryptoEngine.generateIdentityKeyPair()
    val alicePub = E2eeCryptoEngine.encodePublicKey(alicePair.public)
    val bobPub = E2eeCryptoEngine.encodePublicKey(bobPair.public)
    val chatId = com.example.domain.util.ChatIdGenerator.generate("alice_uid", "bob_uid")
    val recipientKeys = mapOf("alice_uid" to alicePub, "bob_uid" to bobPub)

    // 1. Alice sends message to Bob (chat message + chat summary envelope share encryptMessage)
    val alicePayload = E2eeCryptoEngine.serializePayload("Hey Bob, does this E2EE chat work?", null)
    val aliceMsgEnvelope =
      E2eeCryptoEngine.encryptMessage(chatId, "alice_uid", alicePayload, recipientKeys).getOrThrow()

    assertEquals(
      "Hey Bob, does this E2EE chat work?",
      E2eeCryptoEngine.parseDecryptedPayload(
        E2eeCryptoEngine.decryptMessage(chatId, "alice_uid", "bob_uid", bobPair.private, aliceMsgEnvelope).getOrThrow()
      ).text,
    )
    assertEquals(
      "Hey Bob, does this E2EE chat work?",
      E2eeCryptoEngine.parseDecryptedPayload(
        E2eeCryptoEngine.decryptMessage(chatId, "alice_uid", "alice_uid", alicePair.private, aliceMsgEnvelope).getOrThrow()
      ).text,
    )

    // 2. Bob replies to Alice
    val bobPayload = E2eeCryptoEngine.serializePayload("Yes Alice! Loud and clear.", null)
    val bobMsgEnvelope =
      E2eeCryptoEngine.encryptMessage(chatId, "bob_uid", bobPayload, recipientKeys).getOrThrow()

    assertEquals(
      "Yes Alice! Loud and clear.",
      E2eeCryptoEngine.parseDecryptedPayload(
        E2eeCryptoEngine.decryptMessage(chatId, "bob_uid", "alice_uid", alicePair.private, bobMsgEnvelope).getOrThrow()
      ).text,
    )
    assertEquals(
      "Yes Alice! Loud and clear.",
      E2eeCryptoEngine.parseDecryptedPayload(
        E2eeCryptoEngine.decryptMessage(chatId, "bob_uid", "bob_uid", bobPair.private, bobMsgEnvelope).getOrThrow()
      ).text,
    )
  }

  @Test
  fun attachmentPayload_roundTripsThroughAesGcmEncryption() {
    val alicePair = E2eeCryptoEngine.generateIdentityKeyPair()
    val bobPair = E2eeCryptoEngine.generateIdentityKeyPair()
    val chatId = com.example.domain.util.ChatIdGenerator.generate("alice", "bob")
    val recipientKeys =
      mapOf(
        "alice" to E2eeCryptoEngine.encodePublicKey(alicePair.public),
        "bob" to E2eeCryptoEngine.encodePublicKey(bobPair.public),
      )

    val originalAttachment =
      com.example.domain.model.ChatAttachment(
        type = com.example.domain.model.ChatMessage.TYPE_DOCUMENT,
        mediaId = "med_123456",
        fileName = "Quarter_Report.pdf",
        mimeType = "application/pdf",
        byteSize = 245_120L,
        chunkCount = 1,
        mediaKeyBase64 = E2eeCryptoEngine.generateMediaKeyBase64(),
        sha256 = "abcd1234",
      )
    val payload =
      E2eeCryptoEngine.serializePayload(
        text = "Please review",
        reply = null,
        attachment = originalAttachment,
      )
    val envelope =
      E2eeCryptoEngine.encryptMessage(chatId, "alice", payload, recipientKeys).getOrThrow()
    val decrypted =
      E2eeCryptoEngine.decryptMessage(chatId, "alice", "bob", bobPair.private, envelope).getOrThrow()
    val parsed = E2eeCryptoEngine.parseDecryptedPayload(decrypted)

    assertEquals("Please review", parsed.text)
    assertEquals(originalAttachment, parsed.attachment)
  }

  @Test
  fun mediaChunkEncryption_encryptsDecryptsAndRejectsTamperedAad() {
    val key = E2eeCryptoEngine.generateMediaKeyBase64()
    val plainBytes = "WOWO encrypted binary payload".toByteArray(Charsets.UTF_8)
    val encrypted =
      E2eeCryptoEngine.encryptMediaChunk(
          chatId = "alice_bob",
          mediaId = "med_abc",
          chunkIndex = 0,
          plainBytes = plainBytes,
          mediaKeyBase64 = key,
        )
        .getOrThrow()

    val decrypted =
      E2eeCryptoEngine.decryptMediaChunk(
          chatId = "alice_bob",
          mediaId = "med_abc",
          chunkIndex = 0,
          ciphertextBase64 = encrypted.ciphertextBase64,
          ivBase64 = encrypted.ivBase64,
          mediaKeyBase64 = key,
        )
        .getOrThrow()
    assertEquals("WOWO encrypted binary payload", String(decrypted, Charsets.UTF_8))

    // Wrong chunkIndex (tampered chunk ordering / AAD mismatch) must fail authentication
    val tampered =
      E2eeCryptoEngine.decryptMediaChunk(
        chatId = "alice_bob",
        mediaId = "med_abc",
        chunkIndex = 1,
        ciphertextBase64 = encrypted.ciphertextBase64,
        ivBase64 = encrypted.ivBase64,
        mediaKeyBase64 = key,
      )
    assertTrue(tampered.isFailure)
  }
}
