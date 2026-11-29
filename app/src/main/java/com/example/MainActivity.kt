package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.navigation.WowoChatRoot
import com.example.ui.theme.WOWOChatTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val appContainer = (application as WowoChatApplication).container
    setContent {
      WOWOChatTheme {
        WowoChatRoot(appContainer = appContainer)
      }
    }
  }
}
