package com.example.domain.util

import com.example.domain.model.CountryCodes

object ValidationUtils {
  private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
  private val E164_PHONE_REGEX = Regex("^\\+[1-9]\\d{6,14}$")
  private val OTP_REGEX = Regex("^\\d{6}$")
  private val UID_REGEX = Regex("^[a-zA-Z0-9_\\-]{6,128}$")
  private val DATA_IMAGE_URI_REGEX =
    Regex("^data:image/(jpeg|jpg|png|webp);base64,[A-Za-z0-9+/=]+$")

  const val MAX_NAME_LENGTH = 60
  const val MAX_ABOUT_LENGTH = 160
  const val MAX_MESSAGE_LENGTH = 2000
  const val MAX_PROFILE_IMAGE_LENGTH = 20_000

  fun isValidEmail(email: String): Boolean =
    email.trim().let { it.isNotEmpty() && it.length <= 120 && EMAIL_REGEX.matches(it) }

  fun isValidPassword(password: String): Boolean = password.length >= 6

  fun isValidName(name: String): Boolean =
    name.trim().let { it.isNotEmpty() && it.length <= MAX_NAME_LENGTH }

  fun isValidAbout(about: String): Boolean =
    about.trim().length <= MAX_ABOUT_LENGTH

  fun isValidUserId(uid: String): Boolean = UID_REGEX.matches(uid.trim())

  fun isValidProfileImage(value: String): Boolean {
    if (value.isEmpty()) return true
    if (value.length > MAX_PROFILE_IMAGE_LENGTH) return false
    return value.startsWith("https://") || DATA_IMAGE_URI_REGEX.matches(value)
  }

  fun normalizePhoneNumber(
    raw: String,
    defaultDialCode: String = CountryCodes.DEFAULT.dialCode,
  ): String {
    val cleaned = raw.trim().replace(Regex("[\\s\\-().]"), "")
    if (cleaned.isEmpty()) return ""
    val digitsAndPlus = cleaned.filter { it.isDigit() || it == '+' }
    val dialDigits = defaultDialCode.filter(Char::isDigit)
    val safeDialCode = if (dialDigits.isNotEmpty()) "+$dialDigits" else CountryCodes.DEFAULT.dialCode
    return when {
      digitsAndPlus.startsWith("+") -> {
        val rawRest = digitsAndPlus.drop(1).filter(Char::isDigit).trimStart('0')
        if (rawRest.isEmpty()) ""
        else {
          val normalizedRest =
            if (dialDigits.isNotEmpty() && rawRest.startsWith("${dialDigits}0") && rawRest.length > dialDigits.length + 1) {
              dialDigits + rawRest.drop(dialDigits.length).trimStart('0')
            } else {
              rawRest
            }
          if (normalizedRest.isEmpty()) "" else "+$normalizedRest"
        }
      }
      digitsAndPlus.startsWith("00") -> {
        val rawRest = digitsAndPlus.drop(2).filter(Char::isDigit).trimStart('0')
        if (rawRest.isEmpty()) "" else "+$rawRest"
      }
      else -> {
        val nationalDigits = digitsAndPlus.filter(Char::isDigit).trimStart('0')
        if (nationalDigits.isEmpty()) ""
        else if (
          dialDigits == "91" &&
            nationalDigits.startsWith("91") &&
            nationalDigits.length == 12
        ) {
          "+$nationalDigits"
        } else {
          "$safeDialCode$nationalDigits"
        }
      }
    }
  }

  fun isValidPhoneNumber(
    raw: String,
    defaultDialCode: String = CountryCodes.DEFAULT.dialCode,
  ): Boolean {
    val normalized = normalizePhoneNumber(raw, defaultDialCode)
    if (!E164_PHONE_REGEX.matches(normalized)) return false
    // Enforce standard 10-digit national mobile length for India (+91)
    if (normalized.startsWith("+91")) {
      return normalized.length == 13
    }
    return true
  }

  fun isValidOtp(code: String): Boolean = OTP_REGEX.matches(code.trim())

  fun sanitizeMessageText(raw: String): String = raw.trim()

  fun isValidMessageText(raw: String): Boolean =
    sanitizeMessageText(raw).let { it.isNotEmpty() && it.length <= MAX_MESSAGE_LENGTH }
}
