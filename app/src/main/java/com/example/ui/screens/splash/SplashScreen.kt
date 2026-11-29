package com.example.ui.screens.splash

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.repository.AuthRepository
import com.example.ui.components.WowoBrandLogo
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.OceanBlue
import com.example.ui.theme.PureWhite
import com.example.ui.theme.SoftWhite
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(
  authRepository: AuthRepository,
  onFinished: (Boolean) -> Unit,
) {
  val context = LocalContext.current

  LaunchedEffect(Unit) {
    // Attempt silent restoration/auto sign-in while showing branded splash briefly
    val silentResult = authRepository.attemptSilentGoogleSignIn(context)
    delay(650L)
    val isAuthenticated =
      silentResult.getOrNull() != null || authRepository.currentUser() != null
    onFinished(isAuthenticated)
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(MidnightNavy, OceanBlue)
          )
        )
        .systemBarsPadding()
        .padding(32.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      WowoBrandLogo(size = 88.dp)
      Spacer(modifier = Modifier.height(20.dp))
      Text(
        text = stringResource(id = R.string.app_name),
        style = MaterialTheme.typography.displaySmall,
        color = PureWhite,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = stringResource(id = R.string.app_tagline),
        style = MaterialTheme.typography.bodyMedium,
        color = SoftWhite.copy(alpha = 0.85f),
      )
      Spacer(modifier = Modifier.height(36.dp))
      CircularProgressIndicator(
        modifier = Modifier.size(28.dp),
        color = ElectricBlue,
        trackColor = PureWhite.copy(alpha = 0.2f),
        strokeWidth = 3.dp,
      )
    }
  }
}
