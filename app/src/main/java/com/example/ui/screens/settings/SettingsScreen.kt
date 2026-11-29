package com.example.ui.screens.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.repository.AuthRepository
import com.example.ui.theme.DividerGrey
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SlateGrey
import com.example.ui.theme.SoftWhite
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  authRepository: AuthRepository,
  onNavigateBack: () -> Unit,
  onOpenProfile: () -> Unit,
) {
  val context = LocalContext.current
  val clipboardManager = LocalClipboardManager.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val authUser by
    authRepository.authState.collectAsStateWithLifecycle(
      initialValue = authRepository.currentUser()
    )
  var showLogoutConfirm by remember { mutableStateOf(false) }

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
            modifier = Modifier.testTag("settings_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.cd_back),
            )
          }
        },
        title = {
          Text(
            text = stringResource(R.string.settings_title),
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
        // Account Information
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Text(
              text = "Account",
              style = MaterialTheme.typography.titleMedium,
              color = MidnightNavy,
            )
            Spacer(modifier = Modifier.height(12.dp))
            SettingsInfoRow(
              icon = Icons.Outlined.Person,
              title = "Manage Profile & Sign-In Methods",
              subtitle =
                authUser?.email?.takeIf { it.isNotBlank() }
                  ?: authUser?.phoneNumber?.takeIf { it.isNotBlank() }
                  ?: "View account details and link providers",
              onClick = onOpenProfile,
              trailing = {
                Icon(
                  imageVector = Icons.Outlined.ChevronRight,
                  contentDescription = null,
                  tint = SlateGrey,
                )
              },
            )
            HorizontalDivider(color = DividerGrey, modifier = Modifier.padding(vertical = 10.dp))
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Account ID: ${authUser?.uid.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = SlateGrey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = {
                  val uid = authUser?.uid.orEmpty()
                  if (uid.isNotBlank()) {
                    clipboardManager.setText(AnnotatedString(uid))
                    scope.launch { snackbarHostState.showSnackbar("Account ID copied") }
                  }
                },
                modifier = Modifier.testTag("settings_copy_uid_button"),
              ) {
                Icon(
                  imageVector = Icons.Outlined.ContentCopy,
                  contentDescription = "Copy Account ID",
                  tint = ElectricBlue,
                )
              }
            }
          }
        }

        // Application Information
        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = PureWhite),
          elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        ) {
          Column(modifier = Modifier.padding(18.dp)) {
            Text(
              text = "Application",
              style = MaterialTheme.typography.titleMedium,
              color = MidnightNavy,
            )
            Spacer(modifier = Modifier.height(12.dp))
            SettingsInfoRow(
              icon = Icons.Outlined.Info,
              title = stringResource(R.string.app_name),
              subtitle = "${stringResource(R.string.app_version_label)} • One-to-one real-time messaging",
            )
            HorizontalDivider(color = DividerGrey, modifier = Modifier.padding(vertical = 10.dp))
            SettingsInfoRow(
              icon = Icons.Outlined.Shield,
              title = "End-to-End Encryption & Access Control",
              subtitle =
                "Private messages use on-device ECDH P-256 + AES-256-GCM encryption on top of TLS and participant-scoped Cloud Firestore rules.",
            )
          }
        }

        OutlinedButton(
          onClick = { showLogoutConfirm = true },
          modifier = Modifier.fillMaxWidth().height(50.dp).testTag("settings_logout_button"),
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

  if (showLogoutConfirm) {
    AlertDialog(
      onDismissRequest = { showLogoutConfirm = false },
      title = { Text(stringResource(R.string.logout_confirm_title)) },
      text = { Text(stringResource(R.string.logout_confirm_body)) },
      confirmButton = {
        Button(
          onClick = {
            showLogoutConfirm = false
            scope.launch { authRepository.signOut(context) }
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
private fun SettingsInfoRow(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  title: String,
  subtitle: String,
  onClick: (() -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(imageVector = icon, contentDescription = null, tint = OceanBlue)
    Spacer(modifier = Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, style = MaterialTheme.typography.titleSmall, color = MidnightNavy)
      Spacer(modifier = Modifier.height(2.dp))
      Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = SlateGrey)
    }
    if (trailing != null) {
      Spacer(modifier = Modifier.width(8.dp))
      trailing()
    }
  }
}
