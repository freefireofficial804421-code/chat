package com.example.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.di.AppContainer
import com.example.domain.model.AuthUser
import com.example.ui.screens.auth.AuthScreen
import com.example.ui.screens.auth.AuthViewModel
import com.example.ui.screens.chat.ChatDetailScreen
import com.example.ui.screens.chat.ChatDetailViewModel
import com.example.ui.screens.chatlist.ChatListScreen
import com.example.ui.screens.chatlist.ChatListViewModel
import com.example.ui.screens.contacts.ContactsScreen
import com.example.ui.screens.contacts.ContactsViewModel
import com.example.ui.screens.profile.ProfileScreen
import com.example.ui.screens.profile.ProfileViewModel
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.splash.SplashScreen

object WowoRoutes {
  const val CHAT_LIST = "chat_list"
  const val CONTACTS = "contacts"
  const val CHAT_DETAIL = "chat_detail/{chatId}/{otherUserId}"
  const val PROFILE = "profile"
  const val SETTINGS = "settings"

  fun chatDetail(chatId: String, otherUserId: String): String =
    "chat_detail/${Uri.encode(chatId)}/${Uri.encode(otherUserId)}"
}

@Composable
fun WowoChatRoot(appContainer: AppContainer) {
  var showSplash by remember { mutableStateOf(true) }
  val currentUser by
    appContainer.authRepository.authState.collectAsStateWithLifecycle(
      initialValue = appContainer.authRepository.currentUser()
    )

  if (showSplash) {
    SplashScreen(
      authRepository = appContainer.authRepository,
      onFinished = { showSplash = false },
    )
    return
  }

  val user = currentUser
  if (user == null || user.uid.isBlank()) {
    // Unauthenticated gate: feature ViewModels and Firestore listeners are NOT composed here
    val authViewModel: AuthViewModel =
      viewModel(
        key = "unauthenticated_auth",
        factory = viewModelFactory { initializer { AuthViewModel(appContainer.authRepository) } },
      )
    AuthScreen(viewModel = authViewModel)
  } else {
    // Authenticated gate: key by UID so switching accounts resets all state and listeners cleanly
    key(user.uid) {
      AuthenticatedWowoNavHost(
        appContainer = appContainer,
        currentUser = user,
      )
    }
  }
}

@Composable
private fun AuthenticatedWowoNavHost(
  appContainer: AppContainer,
  currentUser: AuthUser,
) {
  val currentUserId = currentUser.uid
  val navController = rememberNavController()

  LaunchedEffect(currentUser.uid, currentUser.displayName, currentUser.email, currentUser.phoneNumber) {
    appContainer.userRepository.ensureUserProfile(currentUser)
  }

  NavHost(
    navController = navController,
    startDestination = WowoRoutes.CHAT_LIST,
  ) {
    composable(WowoRoutes.CHAT_LIST) {
      val chatListViewModel: ChatListViewModel =
        viewModel(
          key = "chat_list_$currentUserId",
          factory =
            viewModelFactory {
              initializer {
                ChatListViewModel(
                  chatRepository = appContainer.chatRepository,
                  userRepository = appContainer.userRepository,
                  currentUserId = currentUserId,
                )
              }
            },
        )
      ChatListScreen(
        viewModel = chatListViewModel,
        onOpenChat = { chatId, otherUserId ->
          navController.navigate(WowoRoutes.chatDetail(chatId, otherUserId))
        },
        onOpenContacts = { navController.navigate(WowoRoutes.CONTACTS) },
        onOpenProfile = { navController.navigate(WowoRoutes.PROFILE) },
        onOpenSettings = { navController.navigate(WowoRoutes.SETTINGS) },
      )
    }

    composable(WowoRoutes.CONTACTS) {
      val contactsViewModel: ContactsViewModel =
        viewModel(
          key = "contacts_$currentUserId",
          factory =
            viewModelFactory {
              initializer {
                ContactsViewModel(
                  userRepository = appContainer.userRepository,
                  directoryService = appContainer.directoryService,
                  contactsReader = appContainer.deviceContactsReader,
                  currentUserId = currentUserId,
                  chatRepository = appContainer.chatRepository,
                )
              }
            },
        )
      ContactsScreen(
        viewModel = contactsViewModel,
        onNavigateBack = { navController.popBackStack() },
        onSelectContact = { chatId, otherUserId ->
          navController.navigate(WowoRoutes.chatDetail(chatId, otherUserId)) {
            popUpTo(WowoRoutes.CONTACTS) { inclusive = true }
          }
        },
      )
    }

    composable(
      route = WowoRoutes.CHAT_DETAIL,
      arguments =
        listOf(
          navArgument("chatId") { type = NavType.StringType },
          navArgument("otherUserId") { type = NavType.StringType },
        ),
    ) { backStackEntry ->
      val chatId = backStackEntry.arguments?.getString("chatId").orEmpty()
      val otherUserId = backStackEntry.arguments?.getString("otherUserId").orEmpty()
      val chatDetailViewModel: ChatDetailViewModel =
        viewModel(
          key = "chat_${currentUserId}_$chatId",
          factory =
            viewModelFactory {
              initializer {
                ChatDetailViewModel(
                  chatRepository = appContainer.chatRepository,
                  userRepository = appContainer.userRepository,
                  currentUserId = currentUserId,
                  chatId = chatId,
                  otherUserId = otherUserId,
                  liveLocationManager = appContainer.liveLocationManager,
                )
              }
            },
        )
      ChatDetailScreen(
        viewModel = chatDetailViewModel,
        onNavigateBack = { navController.popBackStack() },
      )
    }

    composable(WowoRoutes.PROFILE) {
      val profileViewModel: ProfileViewModel =
        viewModel(
          key = "profile_$currentUserId",
          factory =
            viewModelFactory {
              initializer {
                ProfileViewModel(
                  authRepository = appContainer.authRepository,
                  userRepository = appContainer.userRepository,
                  currentUserId = currentUserId,
                )
              }
            },
        )
      ProfileScreen(
        viewModel = profileViewModel,
        onNavigateBack = { navController.popBackStack() },
      )
    }

    composable(WowoRoutes.SETTINGS) {
      SettingsScreen(
        authRepository = appContainer.authRepository,
        onNavigateBack = { navController.popBackStack() },
        onOpenProfile = { navController.navigate(WowoRoutes.PROFILE) },
      )
    }
  }
}
