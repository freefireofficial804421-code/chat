package com.example.ui.screens.auth

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.AuthMethodTab
import com.example.domain.model.CountryCode
import com.example.domain.model.PhoneVerificationState
import com.example.ui.components.CountryCodePickerDialog
import com.example.ui.components.CountryCodeSelectorChip
import com.example.ui.components.InfoBanner
import com.example.ui.components.WowoBrandLogo
import com.example.ui.components.findActivity
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite

@Composable
fun AuthScreen(
  viewModel: AuthViewModel,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val activity = LocalContext.current.findActivity()

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(SoftWhite)
        .systemBarsPadding()
        .imePadding(),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier =
        Modifier.widthIn(max = 520.dp)
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      WowoBrandLogo(size = 68.dp)
      Spacer(modifier = Modifier.height(14.dp))
      Text(
        text = stringResource(id = R.string.auth_welcome_title),
        style = MaterialTheme.typography.headlineMedium,
        color = MidnightNavy,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(id = R.string.auth_welcome_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = SlateGrey,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(22.dp))

      // Three-method switcher: Email, Phone OTP, Google
      AuthMethodTabs(
        selectedTab = uiState.selectedTab,
        onSelectTab = viewModel::selectTab,
      )

      Spacer(modifier = Modifier.height(16.dp))

      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
      ) {
        Column(modifier = Modifier.padding(20.dp)) {
          if (uiState.errorMessage != null) {
            InfoBanner(text = uiState.errorMessage!!, isError = true)
            Spacer(modifier = Modifier.height(14.dp))
          }
          if (uiState.infoMessage != null) {
            InfoBanner(text = uiState.infoMessage!!, isError = false)
            Spacer(modifier = Modifier.height(14.dp))
          }

          when (uiState.selectedTab) {
            AuthMethodTab.EMAIL ->
              EmailAuthForm(
                uiState = uiState,
                onToggleMode = viewModel::toggleRegisterMode,
                onNameChanged = viewModel::onNameChanged,
                onEmailChanged = viewModel::onEmailChanged,
                onPasswordChanged = viewModel::onPasswordChanged,
                onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
                onSubmit = viewModel::submitEmailAuth,
                onForgotPassword = viewModel::sendPasswordReset,
              )

            AuthMethodTab.PHONE ->
              PhoneOtpAuthForm(
                uiState = uiState,
                onDisplayNameChanged = viewModel::onPhoneDisplayNameChanged,
                onCountrySelected = viewModel::onCountrySelected,
                onPhoneChanged = viewModel::onPhoneNumberChanged,
                onOtpChanged = viewModel::onOtpCodeChanged,
                onSendOtp = {
                  if (activity != null) viewModel.sendPhoneOtp(activity, isResend = false)
                  else viewModel.reportMissingActivity("Phone OTP")
                },
                onResendOtp = {
                  if (activity != null) viewModel.sendPhoneOtp(activity, isResend = true)
                  else viewModel.reportMissingActivity("Phone OTP resend")
                },
                onVerifyOtp = viewModel::verifyPhoneOtp,
                onChangeNumber = viewModel::resetPhoneFlow,
              )

            AuthMethodTab.GOOGLE ->
              GoogleSignInPanel(
                isLoading = uiState.isLoading,
                onContinueWithGoogle = {
                  if (activity != null) viewModel.signInWithGoogle(activity)
                  else viewModel.reportMissingActivity("Google Sign-In")
                },
              )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = "You can link Email, Phone, and Google to the same account anytime in Profile.",
        style = MaterialTheme.typography.bodySmall,
        color = SlateGrey,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 12.dp),
      )
    }
  }
}

@Composable
private fun AuthMethodTabs(
  selectedTab: AuthMethodTab,
  onSelectTab: (AuthMethodTab) -> Unit,
) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = PureWhite,
    border = BorderStroke(1.dp, DividerGrey),
  ) {
    Row(
      modifier = Modifier.padding(4.dp).fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      AuthTabChip(
        label = stringResource(R.string.auth_tab_email),
        icon = Icons.Outlined.Email,
        selected = selectedTab == AuthMethodTab.EMAIL,
        onClick = { onSelectTab(AuthMethodTab.EMAIL) },
        modifier = Modifier.weight(1f).testTag("auth_tab_email"),
      )
      AuthTabChip(
        label = stringResource(R.string.auth_tab_phone),
        icon = Icons.Outlined.Phone,
        selected = selectedTab == AuthMethodTab.PHONE,
        onClick = { onSelectTab(AuthMethodTab.PHONE) },
        modifier = Modifier.weight(1f).testTag("auth_tab_phone"),
      )
      AuthTabChip(
        label = stringResource(R.string.auth_tab_google),
        icon = Icons.Outlined.AccountCircle,
        selected = selectedTab == AuthMethodTab.GOOGLE,
        onClick = { onSelectTab(AuthMethodTab.GOOGLE) },
        modifier = Modifier.weight(1f).testTag("auth_tab_google"),
      )
    }
  }
}

@Composable
private fun AuthTabChip(
  label: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor = if (selected) MidnightNavy else PureWhite
  val contentColor = if (selected) PureWhite else SlateGrey
  Surface(
    modifier =
      modifier
        .height(48.dp)
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick),
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
      modifier = Modifier.padding(horizontal = 8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = contentColor,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun EmailAuthForm(
  uiState: AuthUiState,
  onToggleMode: (Boolean) -> Unit,
  onNameChanged: (String) -> Unit,
  onEmailChanged: (String) -> Unit,
  onPasswordChanged: (String) -> Unit,
  onConfirmPasswordChanged: (String) -> Unit,
  onSubmit: () -> Unit,
  onForgotPassword: () -> Unit,
) {
  var passwordVisible by remember { mutableStateOf(false) }

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .background(SoftWhite)
        .padding(4.dp),
  ) {
    ModePill(
      text = stringResource(R.string.auth_sign_in),
      selected = !uiState.isRegisterMode,
      onClick = { onToggleMode(false) },
      modifier = Modifier.weight(1f).testTag("auth_mode_login"),
    )
    ModePill(
      text = stringResource(R.string.auth_create_account),
      selected = uiState.isRegisterMode,
      onClick = { onToggleMode(true) },
      modifier = Modifier.weight(1f).testTag("auth_mode_register"),
    )
  }

  Spacer(modifier = Modifier.height(16.dp))

  if (uiState.isRegisterMode) {
    AuthTextField(
      value = uiState.name,
      onValueChange = onNameChanged,
      label = stringResource(R.string.auth_full_name),
      leadingIcon = Icons.Outlined.Person,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
      modifier = Modifier.testTag("auth_name_input"),
    )
    Spacer(modifier = Modifier.height(12.dp))
  }

  AuthTextField(
    value = uiState.email,
    onValueChange = onEmailChanged,
    label = stringResource(R.string.auth_email),
    leadingIcon = Icons.Outlined.Email,
    keyboardOptions =
      KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
    modifier = Modifier.testTag("auth_email_input"),
  )
  Spacer(modifier = Modifier.height(12.dp))

  AuthTextField(
    value = uiState.password,
    onValueChange = onPasswordChanged,
    label = stringResource(R.string.auth_password),
    leadingIcon = Icons.Outlined.Lock,
    visualTransformation =
      if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
    trailingIcon = {
      IconButton(onClick = { passwordVisible = !passwordVisible }) {
        Icon(
          imageVector =
            if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
          contentDescription = if (passwordVisible) "Hide password" else "Show password",
          tint = SlateGrey,
        )
      }
    },
    keyboardOptions =
      KeyboardOptions(
        keyboardType = KeyboardType.Password,
        imeAction = if (uiState.isRegisterMode) ImeAction.Next else ImeAction.Done,
      ),
    keyboardActions =
      if (uiState.isRegisterMode) KeyboardActions.Default
      else KeyboardActions(onDone = { onSubmit() }),
    modifier = Modifier.testTag("auth_password_input"),
  )

  if (uiState.isRegisterMode) {
    Spacer(modifier = Modifier.height(12.dp))
    AuthTextField(
      value = uiState.confirmPassword,
      onValueChange = onConfirmPasswordChanged,
      label = stringResource(R.string.auth_confirm_password),
      leadingIcon = Icons.Outlined.Lock,
      visualTransformation =
        if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
      keyboardOptions =
        KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { onSubmit() }),
      modifier = Modifier.testTag("auth_confirm_password_input"),
    )
  } else {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
      TextButton(onClick = onForgotPassword) {
        Text(
          text = stringResource(R.string.auth_forgot_password),
          color = ElectricBlue,
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }

  Spacer(modifier = Modifier.height(16.dp))
  Button(
    onClick = onSubmit,
    enabled = !uiState.isLoading,
    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_email_submit_button"),
    shape = RoundedCornerShape(14.dp),
    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
  ) {
    if (uiState.isLoading) {
      CircularProgressIndicator(
        modifier = Modifier.size(22.dp),
        color = PureWhite,
        strokeWidth = 2.dp,
      )
    } else {
      Text(
        text =
          if (uiState.isRegisterMode) stringResource(R.string.auth_create_account)
          else stringResource(R.string.auth_sign_in),
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
private fun ModePill(
  text: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.height(42.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
    shape = RoundedCornerShape(10.dp),
    color = if (selected) PureWhite else SoftWhite,
    shadowElevation = if (selected) 1.dp else 0.dp,
  ) {
    Box(contentAlignment = Alignment.Center) {
      Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) ElectricBlue else SlateGrey,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      )
    }
  }
}

@Composable
private fun PhoneOtpAuthForm(
  uiState: AuthUiState,
  onDisplayNameChanged: (String) -> Unit,
  onCountrySelected: (CountryCode) -> Unit,
  onPhoneChanged: (String) -> Unit,
  onOtpChanged: (String) -> Unit,
  onSendOtp: () -> Unit,
  onResendOtp: () -> Unit,
  onVerifyOtp: () -> Unit,
  onChangeNumber: () -> Unit,
) {
  var showCountryPicker by remember { mutableStateOf(false) }
  val codeSentState = uiState.phoneState as? PhoneVerificationState.CodeSent
  val errorWithCodeState =
    (uiState.phoneState as? PhoneVerificationState.Error)?.takeIf { !it.verificationId.isNullOrBlank() }
  val hasOtpSession = codeSentState != null || errorWithCodeState != null
  val isSending = uiState.phoneState is PhoneVerificationState.SendingCode
  val isVerifying = uiState.phoneState is PhoneVerificationState.Verifying

  if (!hasOtpSession && !isVerifying) {
    AuthTextField(
      value = uiState.phoneDisplayName,
      onValueChange = onDisplayNameChanged,
      label = "Display Name (for new accounts)",
      leadingIcon = Icons.Outlined.Person,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
      modifier = Modifier.testTag("auth_phone_name_input"),
    )
    Spacer(modifier = Modifier.height(12.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      CountryCodeSelectorChip(
        selectedCountry = uiState.selectedCountry,
        onClick = { showCountryPicker = true },
        testTag = "auth_country_selector",
      )
      OutlinedTextField(
        value = uiState.phoneNumber,
        onValueChange = { input -> onPhoneChanged(input.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }) },
        label = { Text(stringResource(R.string.auth_phone_number)) },
        placeholder = { Text(stringResource(R.string.auth_phone_hint), color = SlateGrey) },
        leadingIcon = { Icon(imageVector = Icons.Outlined.Phone, contentDescription = null, tint = SlateGrey) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onSendOtp() }),
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SoftWhite,
            unfocusedContainerColor = SoftWhite,
            focusedBorderColor = ElectricBlue,
            unfocusedBorderColor = DividerGrey,
            focusedTextColor = MidnightNavy,
            unfocusedTextColor = MidnightNavy,
          ),
        modifier = Modifier.weight(1f).testTag("auth_phone_input"),
      )
    }
    Spacer(modifier = Modifier.height(8.dp))
    val previewNormalized =
      com.example.domain.util.ValidationUtils.normalizePhoneNumber(
        uiState.phoneNumber,
        uiState.selectedCountry.dialCode,
      )
    Text(
      text =
        if (previewNormalized.isNotBlank()) {
          "OTP will be sent to $previewNormalized (${uiState.selectedCountry.name})."
        } else {
          "Selected country code is ${uiState.selectedCountry.dialCode} (${uiState.selectedCountry.name}). Enter your mobile number."
        },
      style = MaterialTheme.typography.bodySmall,
      color = SlateGrey,
    )
    Spacer(modifier = Modifier.height(16.dp))
    Button(
      onClick = onSendOtp,
      enabled = !isSending,
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_send_otp_button"),
      shape = RoundedCornerShape(14.dp),
      colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
    ) {
      if (isSending) {
        CircularProgressIndicator(
          modifier = Modifier.size(20.dp),
          color = PureWhite,
          strokeWidth = 2.dp,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = "Sending OTP…")
      } else {
        Text(text = stringResource(R.string.auth_send_otp))
      }
    }
    if (isSending) {
      Spacer(modifier = Modifier.height(6.dp))
      Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextButton(
          onClick = onChangeNumber,
          modifier = Modifier.testTag("auth_cancel_send_otp_button"),
        ) {
          Text("Cancel", color = OceanBlue)
        }
      }
    }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = "If a browser verification (reCAPTCHA) screen opens, complete it and wait for it to return automatically.",
      style = MaterialTheme.typography.bodySmall,
      color = SlateGrey,
    )
  } else {
    val targetPhone =
      codeSentState?.phoneNumber
        ?: errorWithCodeState?.phoneNumber?.takeIf { it.isNotBlank() }
        ?: uiState.phoneNumber
    Text(
      text = "Enter the 6-digit code sent to $targetPhone",
      style = MaterialTheme.typography.bodyMedium,
      color = MidnightNavy,
    )
    Spacer(modifier = Modifier.height(12.dp))
    AuthTextField(
      value = uiState.otpCode,
      onValueChange = onOtpChanged,
      label = stringResource(R.string.auth_otp_code),
      leadingIcon = Icons.Outlined.Sms,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
      keyboardActions = KeyboardActions(onDone = { onVerifyOtp() }),
      modifier = Modifier.testTag("auth_otp_input"),
    )
    Spacer(modifier = Modifier.height(16.dp))
    Button(
      onClick = onVerifyOtp,
      enabled = !isVerifying,
      modifier = Modifier.fillMaxWidth().height(50.dp).testTag("auth_verify_otp_button"),
      shape = RoundedCornerShape(14.dp),
      colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
    ) {
      if (isVerifying) {
        CircularProgressIndicator(
          modifier = Modifier.size(22.dp),
          color = PureWhite,
          strokeWidth = 2.dp,
        )
      } else {
        Text(text = stringResource(R.string.auth_verify_otp))
      }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(onClick = onChangeNumber, enabled = !isVerifying) {
        Text(
          text = stringResource(R.string.auth_change_phone),
          color = OceanBlue,
        )
      }
      val seconds = codeSentState?.resendSecondsRemaining ?: 0
      TextButton(
        onClick = onResendOtp,
        enabled = !isVerifying && seconds == 0,
        modifier = Modifier.testTag("auth_resend_otp_button"),
      ) {
        Text(
          text =
            if (seconds > 0) "Resend in ${seconds}s"
            else stringResource(R.string.auth_resend_otp),
          color = if (seconds == 0) ElectricBlue else SlateGrey,
        )
      }
    }
  }

  if (showCountryPicker) {
    CountryCodePickerDialog(
      selectedCountry = uiState.selectedCountry,
      onSelect = onCountrySelected,
      onDismiss = { showCountryPicker = false },
    )
  }
}

@Composable
private fun GoogleSignInPanel(
  isLoading: Boolean,
  onContinueWithGoogle: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Surface(
      modifier = Modifier.size(60.dp),
      shape = RoundedCornerShape(16.dp),
      color = ElectricBlueLight,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.AccountCircle,
          contentDescription = null,
          tint = ElectricBlue,
          modifier = Modifier.size(32.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(14.dp))
    Text(
      text = "Sign in with Google",
      style = MaterialTheme.typography.titleLarge,
      color = MidnightNavy,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = "Use your Google account via Android Credential Manager for fast, one-tap access.",
      style = MaterialTheme.typography.bodyMedium,
      color = SlateGrey,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(20.dp))
    OutlinedButton(
      onClick = onContinueWithGoogle,
      enabled = !isLoading,
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("auth_google_button"),
      shape = RoundedCornerShape(14.dp),
      border = BorderStroke(1.5.dp, ElectricBlue),
      colors = ButtonDefaults.outlinedButtonColors(containerColor = PureWhite, contentColor = MidnightNavy),
    ) {
      if (isLoading) {
        CircularProgressIndicator(
          modifier = Modifier.size(22.dp),
          color = ElectricBlue,
          strokeWidth = 2.dp,
        )
      } else {
        Icon(
          imageVector = Icons.Outlined.AccountCircle,
          contentDescription = null,
          tint = ElectricBlue,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
          text = stringResource(R.string.auth_continue_google),
          style = MaterialTheme.typography.labelLarge,
          color = MidnightNavy,
        )
      }
    }
  }
}

@Composable
private fun AuthTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  leadingIcon: androidx.compose.ui.graphics.vector.ImageVector,
  modifier: Modifier = Modifier,
  placeholder: String? = null,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  trailingIcon: @Composable (() -> Unit)? = null,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    placeholder = if (placeholder != null) { { Text(placeholder, color = SlateGrey) } } else null,
    leadingIcon = { Icon(imageVector = leadingIcon, contentDescription = null, tint = SlateGrey) },
    trailingIcon = trailingIcon,
    visualTransformation = visualTransformation,
    keyboardOptions = keyboardOptions,
    keyboardActions = keyboardActions,
    singleLine = true,
    shape = RoundedCornerShape(14.dp),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedContainerColor = SoftWhite,
        unfocusedContainerColor = SoftWhite,
        focusedBorderColor = ElectricBlue,
        unfocusedBorderColor = DividerGrey,
        focusedTextColor = MidnightNavy,
        unfocusedTextColor = MidnightNavy,
      ),
    modifier = modifier.fillMaxWidth(),
  )
}
