package com.example.ui.screens.auth

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.domain.model.AuthMethodTab
import com.example.domain.model.CountryCode
import com.example.domain.model.CountryCodes
import com.example.domain.model.PhoneVerificationState
import com.example.domain.repository.AuthCancelledException
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.PhoneVerificationCallbacks
import com.example.domain.util.ValidationUtils
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
  val selectedTab: AuthMethodTab = AuthMethodTab.EMAIL,
  val isRegisterMode: Boolean = false,
  val name: String = "",
  val email: String = "",
  val password: String = "",
  val confirmPassword: String = "",
  val phoneDisplayName: String = "",
  val selectedCountry: CountryCode = CountryCodes.DEFAULT,
  val phoneNumber: String = "",
  val otpCode: String = "",
  val phoneState: PhoneVerificationState = PhoneVerificationState.Idle,
  val isLoading: Boolean = false,
  val errorMessage: String? = null,
  val infoMessage: String? = null,
)

class AuthViewModel(
  private val authRepository: AuthRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(AuthUiState())
  val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

  private var resendToken: PhoneAuthProvider.ForceResendingToken? = null
  private var cooldownJob: Job? = null

  fun selectTab(tab: AuthMethodTab) {
    _uiState.update {
      it.copy(
        selectedTab = tab,
        errorMessage = null,
        infoMessage = null,
      )
    }
  }

  fun toggleRegisterMode(isRegister: Boolean) {
    _uiState.update {
      it.copy(
        isRegisterMode = isRegister,
        errorMessage = null,
        infoMessage = null,
      )
    }
  }

  fun onNameChanged(value: String) {
    _uiState.update { it.copy(name = value, errorMessage = null) }
  }

  fun onEmailChanged(value: String) {
    _uiState.update { it.copy(email = value, errorMessage = null) }
  }

  fun onPasswordChanged(value: String) {
    _uiState.update { it.copy(password = value, errorMessage = null) }
  }

  fun onConfirmPasswordChanged(value: String) {
    _uiState.update { it.copy(confirmPassword = value, errorMessage = null) }
  }

  fun onPhoneDisplayNameChanged(value: String) {
    _uiState.update { it.copy(phoneDisplayName = value, errorMessage = null) }
  }

  fun onCountrySelected(country: CountryCode) {
    _uiState.update { it.copy(selectedCountry = country, errorMessage = null) }
  }

  fun onPhoneNumberChanged(value: String) {
    _uiState.update { it.copy(phoneNumber = value, errorMessage = null) }
  }

  fun onOtpCodeChanged(value: String) {
    val digitsOnly = value.filter { it.isDigit() }.take(6)
    _uiState.update { it.copy(otpCode = digitsOnly, errorMessage = null) }
  }

  fun submitEmailAuth() {
    val state = _uiState.value
    if (state.isLoading) return

    val trimmedEmail = state.email.trim()
    if (!ValidationUtils.isValidEmail(trimmedEmail)) {
      _uiState.update { it.copy(errorMessage = "Please enter a valid email address.") }
      return
    }
    if (!ValidationUtils.isValidPassword(state.password)) {
      _uiState.update { it.copy(errorMessage = "Password must be at least 6 characters.") }
      return
    }
    if (state.isRegisterMode) {
      if (!ValidationUtils.isValidName(state.name)) {
        _uiState.update { it.copy(errorMessage = "Please enter your full name (1–60 characters).") }
        return
      }
      if (state.password != state.confirmPassword) {
        _uiState.update { it.copy(errorMessage = "Passwords do not match.") }
        return
      }
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
      val result =
        if (state.isRegisterMode) {
          authRepository.registerWithEmail(state.name, trimmedEmail, state.password)
        } else {
          authRepository.signInWithEmail(trimmedEmail, state.password)
        }
      result.fold(
        onSuccess = { _uiState.update { it.copy(isLoading = false) } },
        onFailure = { err ->
          _uiState.update {
            it.copy(isLoading = false, errorMessage = err.message ?: "Authentication failed.")
          }
        },
      )
    }
  }

  fun sendPasswordReset() {
    if (_uiState.value.isLoading) return
    val email = _uiState.value.email.trim()
    if (!ValidationUtils.isValidEmail(email)) {
      _uiState.update { it.copy(errorMessage = "Enter your email address first to reset your password.") }
      return
    }
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
      authRepository.sendPasswordReset(email).fold(
        onSuccess = {
          _uiState.update {
            it.copy(
              isLoading = false,
              infoMessage = "Password reset link sent to $email. Check your inbox or spam folder.",
            )
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(isLoading = false, errorMessage = err.message ?: "Could not send reset email.")
          }
        },
      )
    }
  }

  fun reportMissingActivity(action: String) {
    _uiState.update {
      it.copy(errorMessage = "Unable to launch $action from this screen context. Please reopen the app and try again.")
    }
  }

  fun sendPhoneOtp(activity: Activity, isResend: Boolean = false) {
    val state = _uiState.value
    if (
      state.phoneState is PhoneVerificationState.SendingCode ||
        state.phoneState is PhoneVerificationState.Verifying
    ) {
      return
    }
    val previousCodeSent = state.phoneState as? PhoneVerificationState.CodeSent
    val dialCode = state.selectedCountry.dialCode
    val normalizedPhone = ValidationUtils.normalizePhoneNumber(state.phoneNumber, dialCode)
    if (!ValidationUtils.isValidPhoneNumber(state.phoneNumber, dialCode)) {
      val hint =
        if (dialCode == "+91") "Enter a valid 10-digit mobile number for +91 (India)."
        else "Enter a valid mobile number for ${state.selectedCountry.name} ($dialCode)."
      _uiState.update { it.copy(errorMessage = hint) }
      return
    }

    _uiState.update {
      it.copy(
        phoneState = PhoneVerificationState.SendingCode,
        errorMessage = null,
        infoMessage = null,
      )
    }

    authRepository.startPhoneVerification(
      activity = activity,
      rawPhoneNumber = normalizedPhone,
      resendToken = if (isResend) resendToken else null,
      callbacks =
        object : PhoneVerificationCallbacks {
          override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            viewModelScope.launch {
              _uiState.update { it.copy(phoneState = PhoneVerificationState.Verifying) }
              authRepository
                .signInWithPhoneCredential(
                  credential = credential,
                  displayName = _uiState.value.phoneDisplayName,
                )
                .onFailure { err ->
                  _uiState.update {
                    it.copy(
                      phoneState = PhoneVerificationState.Idle,
                      errorMessage = err.message ?: "Auto verification failed.",
                    )
                  }
                }
            }
          }

          override fun onVerificationFailed(message: String) {
            cooldownJob?.cancel()
            _uiState.update {
              it.copy(
                phoneState =
                  PhoneVerificationState.Error(
                    message = message,
                    verificationId = previousCodeSent?.verificationId,
                    phoneNumber = previousCodeSent?.phoneNumber.orEmpty(),
                    resendSecondsRemaining = 0,
                  ),
                errorMessage = message,
              )
            }
          }

          override fun onCodeSent(
            verificationId: String,
            resendToken: PhoneAuthProvider.ForceResendingToken?,
          ) {
            this@AuthViewModel.resendToken = resendToken
            startResendCooldown(verificationId, normalizedPhone)
            _uiState.update {
              it.copy(
                infoMessage = "6-digit OTP verification code sent to $normalizedPhone.",
                errorMessage = null,
              )
            }
          }

          override fun onCodeAutoRetrievalTimeOut(verificationId: String) {
            _uiState.update { current ->
              val currentCodeSent = current.phoneState as? PhoneVerificationState.CodeSent
              if (currentCodeSent != null && currentCodeSent.verificationId == verificationId) {
                current.copy(
                  phoneState = currentCodeSent.copy(autoRetrievalTimedOut = true),
                  infoMessage =
                    "SMS auto-retrieval timed out. Enter the 6-digit OTP manually or tap Resend when ready.",
                )
              } else {
                current
              }
            }
          }
        },
    )
  }

  fun verifyPhoneOtp() {
    val state = _uiState.value
    if (state.phoneState is PhoneVerificationState.Verifying) return
    val activeCodeSent = state.phoneState as? PhoneVerificationState.CodeSent
    val activeError = state.phoneState as? PhoneVerificationState.Error
    val verificationId = activeCodeSent?.verificationId ?: activeError?.verificationId
    val activePhone =
      activeCodeSent?.phoneNumber
        ?: activeError?.phoneNumber?.takeIf { it.isNotBlank() }
        ?: ValidationUtils.normalizePhoneNumber(state.phoneNumber, state.selectedCountry.dialCode)
    val remainingSec = activeCodeSent?.resendSecondsRemaining ?: activeError?.resendSecondsRemaining ?: 0

    if (verificationId.isNullOrBlank()) {
      _uiState.update { it.copy(errorMessage = "Please request an OTP code first.") }
      return
    }
    if (!ValidationUtils.isValidOtp(state.otpCode)) {
      _uiState.update { it.copy(errorMessage = "Enter the 6-digit OTP verification code.") }
      return
    }

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          phoneState = PhoneVerificationState.Verifying,
          errorMessage = null,
          infoMessage = null,
        )
      }
      authRepository
        .verifyPhoneOtp(
          verificationId = verificationId,
          code = state.otpCode,
          displayName = state.phoneDisplayName,
        )
        .fold(
          onSuccess = { cooldownJob?.cancel() },
          onFailure = { err ->
            val msg = err.message ?: "Invalid or expired OTP code."
            val expired = msg.contains("expired", ignoreCase = true)
            if (expired) cooldownJob?.cancel()
            _uiState.update {
              it.copy(
                phoneState =
                  PhoneVerificationState.CodeSent(
                    verificationId = verificationId,
                    phoneNumber = activePhone,
                    resendSecondsRemaining = if (expired) 0 else remainingSec,
                  ),
                errorMessage = msg,
              )
            }
          },
        )
    }
  }

  fun resetPhoneFlow() {
    cooldownJob?.cancel()
    resendToken = null
    _uiState.update {
      it.copy(
        otpCode = "",
        phoneState = PhoneVerificationState.Idle,
        errorMessage = null,
        infoMessage = null,
      )
    }
  }

  fun signInWithGoogle(activity: Activity) {
    if (_uiState.value.isLoading) return
    viewModelScope.launch {
      _uiState.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
      authRepository.signInWithGoogle(activity).fold(
        onSuccess = { _uiState.update { it.copy(isLoading = false) } },
        onFailure = { err ->
          if (err is AuthCancelledException) {
            _uiState.update { it.copy(isLoading = false) }
          } else {
            _uiState.update {
              it.copy(
                isLoading = false,
                errorMessage = err.message ?: "Google Sign-In failed.",
              )
            }
          }
        },
      )
    }
  }

  private fun startResendCooldown(verificationId: String, phoneNumber: String) {
    cooldownJob?.cancel()
    cooldownJob =
      viewModelScope.launch {
        for (secondsLeft in RESEND_COOLDOWN_SECONDS downTo 0) {
          _uiState.update { current ->
            val timedOut =
              (current.phoneState as? PhoneVerificationState.CodeSent)?.autoRetrievalTimedOut ?: false
            if (current.phoneState is PhoneVerificationState.Verifying) {
              current
            } else {
              current.copy(
                phoneState =
                  PhoneVerificationState.CodeSent(
                    verificationId = verificationId,
                    phoneNumber = phoneNumber,
                    resendSecondsRemaining = secondsLeft,
                    autoRetrievalTimedOut = timedOut,
                  )
              )
            }
          }
          if (secondsLeft > 0) delay(1000L)
        }
      }
  }

  override fun onCleared() {
    super.onCleared()
    cooldownJob?.cancel()
  }

  private companion object {
    const val RESEND_COOLDOWN_SECONDS = 60
  }
}
