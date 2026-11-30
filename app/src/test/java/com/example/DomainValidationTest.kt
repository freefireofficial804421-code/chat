package com.example

import com.example.domain.util.ChatIdGenerator
import com.example.domain.util.ValidationUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainValidationTest {

  @Test
  fun chatIdGenerator_isSymmetricAndDeterministic() {
    val ab = ChatIdGenerator.generate("user_b", "user_a")
    val ba = ChatIdGenerator.generate("user_a", "user_b")
    assertEquals("user_a_user_b", ab)
    assertEquals(ab, ba)
  }

  @Test(expected = IllegalArgumentException::class)
  fun chatIdGenerator_rejectsSameUser() {
    ChatIdGenerator.generate("user_a", "user_a")
  }

  @Test
  fun validationUtils_validatesEmailPasswordPhoneOtpAndMessages() {
    assertTrue(ValidationUtils.isValidEmail("alex@wowochat.app"))
    assertFalse(ValidationUtils.isValidEmail("not-an-email"))

    assertTrue(ValidationUtils.isValidPassword("secret123"))
    assertFalse(ValidationUtils.isValidPassword("12345"))

    assertEquals("+15551234567", ValidationUtils.normalizePhoneNumber("+1 (555) 123-4567"))
    assertTrue(ValidationUtils.isValidPhoneNumber("+1 555-123-4567"))
    assertFalse(ValidationUtils.isValidPhoneNumber("123"))

    assertTrue(ValidationUtils.isValidOtp("123456"))
    assertFalse(ValidationUtils.isValidOtp("12345"))
    assertFalse(ValidationUtils.isValidOtp("12a456"))

    assertTrue(ValidationUtils.isValidMessageText("  Hello!  "))
    assertFalse(ValidationUtils.isValidMessageText("   "))
  }

  @Test
  fun normalizePhoneNumber_respectsSelectedCountryCodeAndDoesNotCoerceInternationalNumbers() {
    // India default (+91) strips leading 0 and handles repeated 91 prefix
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("09876543210", "+91"))
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("9876543210", "+91"))
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("919876543210", "+91"))
    assertEquals("+919876543210", ValidationUtils.normalizePhoneNumber("+91 09876543210", "+91"))
    assertTrue(ValidationUtils.isValidPhoneNumber("09876543210", "+91"))
    assertTrue(ValidationUtils.isValidPhoneNumber("919876543210", "+91"))
    assertFalse(ValidationUtils.isValidPhoneNumber("98765", "+91"))

    // Non-India dial codes remain preserved and never forced to +91
    assertEquals("+16505550123", ValidationUtils.normalizePhoneNumber("6505550123", "+1"))
    assertTrue(ValidationUtils.isValidPhoneNumber("6505550123", "+1"))
    assertEquals("+447700900077", ValidationUtils.normalizePhoneNumber("07700900077", "+44"))
    assertTrue(ValidationUtils.isValidPhoneNumber("07700900077", "+44"))

    // Explicit + or 00 prefix overrides default dial code
    assertEquals("+16505550123", ValidationUtils.normalizePhoneNumber("+1 650 555 0123", "+91"))
    assertEquals("+447700900077", ValidationUtils.normalizePhoneNumber("00447700900077", "+91"))

    // Degenerate prefixes return empty string
    assertEquals("", ValidationUtils.normalizePhoneNumber("+", "+91"))
    assertEquals("", ValidationUtils.normalizePhoneNumber("000", "+91"))
  }

  @Test
  fun validationUtils_validatesProfileImageDataUrisAndUrls() {
    assertTrue(ValidationUtils.isValidProfileImage(""))
    assertTrue(ValidationUtils.isValidProfileImage("https://example.com/avatar.jpg"))
    assertTrue(ValidationUtils.isValidProfileImage("data:image/jpeg;base64,/9j/4AAQSkZJRg=="))
    assertTrue(ValidationUtils.isValidProfileImage("data:image/png;base64,iVBORw0KGgo="))
    assertTrue(ValidationUtils.isValidProfileImage("data:image/webp;base64,UklGRh4="))

    assertFalse(ValidationUtils.isValidProfileImage("http://example.com/insecure.jpg"))
    assertFalse(ValidationUtils.isValidProfileImage("javascript:alert(1)"))
    assertFalse(ValidationUtils.isValidProfileImage("data:text/html;base64,PHNjcmlwdD4="))
    assertFalse(
      ValidationUtils.isValidProfileImage(
        "data:image/jpeg;base64," + "A".repeat(ValidationUtils.MAX_PROFILE_IMAGE_LENGTH)
      )
    )
  }

  @Test
  fun validationUtils_validatesUserIds() {
    assertTrue(ValidationUtils.isValidUserId("alice_uid_001"))
    assertTrue(ValidationUtils.isValidUserId("abcDEF123456-xyz"))
    assertFalse(ValidationUtils.isValidUserId("short"))
    assertFalse(ValidationUtils.isValidUserId("alice@example.com"))
    assertFalse(ValidationUtils.isValidUserId("bad/uid/path"))
  }
}
