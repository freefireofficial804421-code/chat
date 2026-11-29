package com.example.ui.screens.profile

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.PhoneVerificationState
import com.example.domain.model.UserProfile
import com.example.domain.util.ValidationUtils
import com.example.ui.components.CountryCodePickerDialog
import com.example.ui.components.CountryCodeSelectorChip
import com.example.ui.components.InfoBanner
import com.example.ui.components.UserAvatar
import com.example.ui.components.findActivity
import kotlinx.coroutines.launch
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueLight
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.OnlineGreen
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
  viewModel: ProfileViewModel,
  onNavigateBack: () -> Unit,
) {
  val profile by viewModel.userProfile.collectAsStateWithLifecycle()
  val authUser by viewModel.authUser.collectAsStateWithLifecycle()
  val actionState by viewModel.actionState.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val activity = context.findActivity()
  val clipboardManager = LocalClipboardManager.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  val photoPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        viewModel.uploadProfilePhoto(context, uri)
      }
    }

  var showEditNameDialog by remember { mutableStateOf(false) }
  var showEditAboutDialog by remember { mutableStateOf(false) }
  var showLinkEmailDialog by remember { mutableStateOf(false) }
  var showLinkPhoneDialog by remember { mutableStateOf(false) }
  var showCountryPicker by remember { mutableStateOf(false) }
  var showLogoutConfirm by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    viewModel.refreshAuthUser()
  }

  LaunchedEffect(actionState.linkSuccessCount) {
    if (actionState.linkSuccessCount > 0) {
      showLinkEmailDialog = false
      showLinkPhoneDialog = false
    }
  }

  val displayName =
    profile?.name?.takeIf { it.isNotBlank() }
      ?: authUser?.displayName?.takeIf { it.isNotBlank() }
      ?: "WOWO User"
  val aboutText =
    profile?.about?.takeIf { it.isNotBlank() } ?: UserProfile.DEFAULT_ABOUT
  val email =
    profile?.email?.takeIf { it.isNotBlank() }
      ?: authUser?.email.orEmpty()
  val phone =
    profile?.phoneNumber?.takeIf { it.isNotBlank() }
      ?: authUser?.phoneNumber.orEmpty()
  val photoUrl =
    profile?.let { it.profileImage }
      ?: authUser?.photoUrl.orEmpty()
  val linkedProviders = authUser?.linkedProviders ?: emptySet()
  val emailVerified = authUser?.emailVerified ?: false
  val discoverableByName = profile?.discoverableByName ?: false
  val keyFingerprint = profile?.keyFingerprint.orEmpty()

  val memberSinceText =
    remember(profile?.createdAt) {
      profile?.createdAt?.toDate()?.let {
        SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(it)
      } ?: "Just joined"
    }

  Scaffold(
    containerColor = SoftWhite,
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MidnightNavy,
            titleContentColor = PureWhite,
            navigationIconContentColor = PureWhite,
          ),
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.testTag("profile_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.profile_title),
            style = MaterialTheme.typography.titleLarge,
            color = PureWhite,
          )
        },
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier.fillMaxSize().padding(innerPadding).background(SoftWhite),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier.widthIn(max = 600.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        if (actionState.errorMessage != null) {
          InfoBanner(text = actionState.errorMessage!!, isError = true)
        }
        if (actionState.statusMessage != null) {
          InfoBanner(text = actionState.statusMessage!!, isError = false)
        }

        // Identity header card
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(contentAlignment = Alignment.Center) {
              UserAvatar(name = displayName, photoUrl = photoUrl, size = 88.dp)
              if (actionState.isUpdatingPhoto) {
                CircularProgressIndicator(
                  modifier = Modifier.size(32.dp),
                  color = ElectricBlue,
                  strokeWidth = 3.dp,
                )
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              TextButton(
                onClick = {
                  photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                  )
                },
                enabled = !actionState.isUpdatingPhoto,
                modifier = Modifier.testTag("profile_change_photo_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.PhotoCamera,
                  contentDescription = null,
                  tint = ElectricBlue,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = if (photoUrl.isBlank()) "Upload Photo" else "Change Photo",
                  color = ElectricBlue,
                )
              }
              if (photoUrl.isNotBlank()) {
                TextButton(
                  onClick = viewModel::removeProfilePhoto,
                  enabled = !actionState.isUpdatingPhoto,
                  modifier = Modifier.testTag("profile_remove_photo_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = null,
                    tint = ErrorRed,
                    modifier = Modifier.size(18.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(text = "Remove", color = ErrorRed)
                }
              }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(
                text = displayName,
                style = MaterialTheme.typography.headlineSmall,
                color = MidnightNavy,
              )
              Spacer(modifier = Modifier.width(6.dp))
              IconButton(
                onClick = { showEditNameDialog = true },
                modifier = Modifier.testTag("profile_edit_name_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.Edit,
                  contentDescription = "Edit display name",
                  tint = ElectricBlue,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            if (email.isNotBlank()) {
              Text(text = email, style = MaterialTheme.typography.bodyMedium, color = SlateGrey)
              if (linkedProviders.contains("password") && !emailVerified) {
                TextButton(
                  onClick = viewModel::sendEmailVerification,
                  modifier = Modifier.testTag("profile_verify_email_button"),
                ) {
                  Text(
                    text = "Verify email address",
                    style = MaterialTheme.typography.labelMedium,
                    color = ElectricBlue,
                  )
                }
              }
            }
            if (phone.isNotBlank()) {
              Text(text = phone, style = MaterialTheme.typography.bodyMedium, color = SlateGrey)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = ElectricBlueLight,
              ) {
                Text(
                  text = "Member since $memberSinceText",
                  style = MaterialTheme.typography.labelMedium,
                  color = OceanBlue,
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
              }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = SoftWhite,
              border = BorderStroke(1.dp, DividerGrey),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "WOWO User ID",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateGrey,
                  )
                  Text(
                    text = viewModel.currentUserId,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MidnightNavy,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = {
                    clipboardManager.setText(AnnotatedString(viewModel.currentUserId))
                    scope.launch { snackbarHostState.showSnackbar("WOWO User ID copied") }
                  },
                  modifier = Modifier.testTag("profile_copy_uid_button"),
                ) {
                  Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy WOWO User ID",
                    tint = ElectricBlue,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }

        // About / Status Bio card
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "About",
                style = MaterialTheme.typography.labelMedium,
                color = SlateGrey,
              )
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = aboutText,
                style = MaterialTheme.typography.bodyMedium,
                color = MidnightNavy,
              )
            }
            IconButton(
              onClick = { showEditAboutDialog = true },
              modifier = Modifier.testTag("profile_edit_about_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = "Edit About bio",
                tint = ElectricBlue,
              )
            }
          }
        }

        // End-to-End Encryption Security Card
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = OnlineGreen,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "End-to-End Encryption Identity",
                style = MaterialTheme.typography.titleMedium,
                color = MidnightNavy,
              )
            }
            Text(
              text =
                "Your private ECDH P-256 decryption key is stored exclusively inside this device's Android Keystore.",
              style = MaterialTheme.typography.bodySmall,
              color = SlateGrey,
            )
            if (keyFingerprint.isNotBlank()) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = SoftWhite,
                border = BorderStroke(1.dp, DividerGrey),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = keyFingerprint,
                  style = MaterialTheme.typography.labelMedium,
                  fontFamily = FontFamily.Monospace,
                  color = OceanBlue,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }
        }

        // Discovery & Privacy Controls Card
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector = Icons.Outlined.Visibility,
                  contentDescription = null,
                  tint = ElectricBlue,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = "Discoverable by Display Name",
                  style = MaterialTheme.typography.titleMedium,
                  color = MidnightNavy,
                )
              }
              Spacer(modifier = Modifier.height(6.dp))
              Text(
                text =
                  "Allow signed-in WOWO Chat users to find your name in search. Your email and phone number are never shown publicly.",
                style = MaterialTheme.typography.bodySmall,
                color = SlateGrey,
              )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Switch(
              checked = discoverableByName,
              onCheckedChange = viewModel::toggleDiscoverableByName,
              enabled = !actionState.isSavingProfile,
              modifier = Modifier.testTag("profile_discoverable_switch"),
              colors =
                SwitchDefaults.colors(
                  checkedThumbColor = PureWhite,
                  checkedTrackColor = ElectricBlue,
                ),
            )
          }
        }

        // Connected sign-in methods card (provider linking)
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(20.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Text(
              text = "Connected Sign-In Methods",
              style = MaterialTheme.typography.titleMedium,
              color = MidnightNavy,
            )
            Text(
              text = "Link multiple methods to this account to avoid duplicate profiles.",
              style = MaterialTheme.typography.bodySmall,
              color = SlateGrey,
            )

            ProviderLinkRow(
              icon = Icons.Outlined.AccountCircle,
              label = "Google Sign-In",
              isLinked = linkedProviders.contains("google.com"),
              isBusy = actionState.isLinkingProvider,
              onLink = {
                if (activity != null) viewModel.linkGoogleAccount(activity)
                else viewModel.reportMissingActivity("Google account linking")
              },
              testTag = "link_google_button",
            )
            ProviderLinkRow(
              icon = Icons.Outlined.Email,
              label = "Email & Password",
              isLinked = linkedProviders.contains("password"),
              isBusy = actionState.isLinkingProvider,
              onLink = {
                viewModel.clearMessages()
                showLinkEmailDialog = true
              },
              testTag = "link_email_button",
            )
            ProviderLinkRow(
              icon = Icons.Outlined.Phone,
              label = "Mobile Number (OTP)",
              isLinked = linkedProviders.contains("phone"),
              isBusy = actionState.isLinkingProvider,
              onLink = {
                viewModel.resetPhoneLinkState()
                showLinkPhoneDialog = true
              },
              testTag = "link_phone_button",
            )
          }
        }

        // Log Out action
        OutlinedButton(
          onClick = { showLogoutConfirm = true },
          modifier = Modifier.fillMaxWidth().height(50.dp).testTag("profile_logout_button"),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, ErrorRed),
          colors = ButtonDefaults.outlinedButtonColors(contentColor = ErrorRed, containerColor = PureWhite),
        ) {
          Icon(imageVector = Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.action_log_out))
        }
      }
    }
  }

  if (showEditNameDialog) {
    var editedName by remember(displayName) { mutableStateOf(displayName) }
    AlertDialog(
      onDismissRequest = { showEditNameDialog = false },
      title = { Text("Edit Display Name") },
      text = {
        OutlinedTextField(
          value = editedName,
          onValueChange = { editedName = it },
          label = { Text("Display Name") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateDisplayName(editedName)
            showEditNameDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showEditAboutDialog) {
    var editedAbout by remember(aboutText) { mutableStateOf(aboutText) }
    AlertDialog(
      onDismissRequest = { showEditAboutDialog = false },
      title = { Text("Edit About Bio") },
      text = {
        OutlinedTextField(
          value = editedAbout,
          onValueChange = { if (it.length <= ValidationUtils.MAX_ABOUT_LENGTH) editedAbout = it },
          label = { Text("About (max ${ValidationUtils.MAX_ABOUT_LENGTH} chars)") },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.updateAbout(editedAbout)
            showEditAboutDialog = false
          },
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEditAboutDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showLinkEmailDialog) {
    var linkEmail by remember { mutableStateOf(email) }
    var linkPassword by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = {
        if (!actionState.isLinkingProvider) {
          viewModel.clearMessages()
          showLinkEmailDialog = false
        }
      },
      title = { Text("Link Email & Password") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (actionState.dialogErrorMessage != null) {
            InfoBanner(text = actionState.dialogErrorMessage!!, isError = true)
          }
          OutlinedTextField(
            value = linkEmail,
            onValueChange = { linkEmail = it },
            label = { Text("Email Address") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            enabled = !actionState.isLinkingProvider,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = linkPassword,
            onValueChange = { linkPassword = it },
            label = { Text("Password (min 6 chars)") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            enabled = !actionState.isLinkingProvider,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = { viewModel.linkEmailPassword(linkEmail, linkPassword) },
          enabled = !actionState.isLinkingProvider,
          colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
        ) {
          Text(if (actionState.isLinkingProvider) "Linking…" else "Link")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            viewModel.clearMessages()
            showLinkEmailDialog = false
          },
          enabled = !actionState.isLinkingProvider,
        ) {
          Text("Cancel")
        }
      },
    )
  }

  if (showLinkPhoneDialog) {
    var linkPhone by remember { mutableStateOf("") }
    var linkOtp by remember { mutableStateOf("") }
    val phoneState = actionState.phoneLinkState
    val codeSent = phoneState as? PhoneVerificationState.CodeSent
    val isVerifying = phoneState is PhoneVerificationState.Verifying
    val isSending = phoneState is PhoneVerificationState.SendingCode

    AlertDialog(
      onDismissRequest = {
        if (!isVerifying && !isSending) {
          viewModel.resetPhoneLinkState()
          showLinkPhoneDialog = false
        }
      },
      title = { Text("Link Mobile Number") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          if (actionState.dialogErrorMessage != null) {
            InfoBanner(text = actionState.dialogErrorMessage!!, isError = true)
          }
          if (codeSent == null && !isVerifying) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              CountryCodeSelectorChip(
                selectedCountry = actionState.selectedCountry,
                onClick = { showCountryPicker = true },
                testTag = "profile_link_country_selector",
              )
              OutlinedTextField(
                value = linkPhone,
                onValueChange = { linkPhone = it.filter { ch -> ch.isDigit() || ch == '+' } },
                label = { Text("Mobile Number") },
                placeholder = { Text("9876543210") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
          } else {
            Text(
              text = "Enter the 6-digit OTP sent to ${codeSent?.phoneNumber.orEmpty()}",
              style = MaterialTheme.typography.bodySmall,
              color = SlateGrey,
            )
            OutlinedTextField(
              value = linkOtp,
              onValueChange = { linkOtp = it.filter(Char::isDigit).take(6) },
              label = { Text("6-Digit OTP") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              singleLine = true,
              enabled = !isVerifying,
              modifier = Modifier.fillMaxWidth(),
            )
            val sec = codeSent?.resendSecondsRemaining ?: 0
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              TextButton(
                onClick = { viewModel.resetPhoneLinkState() },
                enabled = !isVerifying,
              ) {
                Text("Change number", color = OceanBlue)
              }
              TextButton(
                onClick = {
                  if (activity != null) viewModel.startPhoneLink(activity, linkPhone, isResend = true)
                  else viewModel.reportMissingActivity("Phone OTP resend")
                },
                enabled = !isVerifying && sec == 0,
              ) {
                Text(
                  text = if (sec > 0) "Resend in ${sec}s" else "Resend OTP",
                  color = if (sec == 0) ElectricBlue else SlateGrey,
                )
              }
            }
          }
        }
      },
      confirmButton = {
        if (codeSent == null && !isVerifying) {
          Button(
            onClick = {
              if (activity != null) viewModel.startPhoneLink(activity, linkPhone)
              else viewModel.reportMissingActivity("Phone number linking")
            },
            enabled = !isSending,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
          ) {
            Text(if (isSending) "Sending…" else "Send OTP")
          }
        } else {
          Button(
            onClick = { viewModel.verifyPhoneLinkOtp(linkOtp) },
            enabled = !isVerifying,
            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = PureWhite),
          ) {
            Text(if (isVerifying) "Verifying…" else "Verify & Link")
          }
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            viewModel.resetPhoneLinkState()
            showLinkPhoneDialog = false
          },
          enabled = !isVerifying && !isSending,
        ) {
          Text("Cancel")
        }
      },
    )
  }

  if (showCountryPicker) {
    CountryCodePickerDialog(
      selectedCountry = actionState.selectedCountry,
      onSelect = viewModel::onCountrySelected,
      onDismiss = { showCountryPicker = false },
    )
  }

  if (showLogoutConfirm) {
    AlertDialog(
      onDismissRequest = { showLogoutConfirm = false },
      title = { Text(stringResource(R.string.logout_confirm_title)) },
      text = { Text(stringResource(R.string.logout_confirm_body)) },
      confirmButton = {
        Button(
          onClick = {
            showLogoutConfirm = false
            viewModel.signOut(context)
          },
          colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = PureWhite),
        ) {
          Text(stringResource(R.string.action_log_out))
        }
      },
      dismissButton = {
        TextButton(onClick = { showLogoutConfirm = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun ProviderLinkRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  isLinked: Boolean,
  isBusy: Boolean,
  onLink: () -> Unit,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = SoftWhite,
    border = BorderStroke(1.dp, DividerGrey),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(imageVector = icon, contentDescription = null, tint = OceanBlue)
      Spacer(modifier = Modifier.width(12.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MidnightNavy,
        modifier = Modifier.weight(1f),
      )
      if (isLinked) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = "Connected",
            tint = OnlineGreen,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "Connected",
            style = MaterialTheme.typography.labelMedium,
            color = OnlineGreen,
          )
        }
      } else {
        TextButton(
          onClick = onLink,
          enabled = !isBusy,
          modifier = Modifier.testTag(testTag),
        ) {
          if (isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Text(text = "Link", color = ElectricBlue)
          }
        }
      }
    }
  }
}
