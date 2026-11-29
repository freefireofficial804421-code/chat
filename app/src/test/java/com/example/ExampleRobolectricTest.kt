package com.example

import android.app.Activity
import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.directory.DirectoryService
import com.example.domain.model.AuthUser
import com.example.domain.model.ChatAttachment
import com.example.domain.model.ChatMessage
import com.example.domain.model.ChatSummary
import com.example.domain.model.CountryCodes
import com.example.domain.model.DeviceContact
import com.example.domain.model.DirectoryCallOutcome
import com.example.domain.model.LiveLocationPoint
import com.example.domain.model.LiveLocationState
import com.example.domain.model.MatchedContact
import com.example.domain.model.OutgoingAttachmentRequest
import com.example.domain.model.PublicProfile
import com.example.domain.model.UserProfile
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.PhoneVerificationCallbacks
import com.example.domain.repository.UserRepository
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
import com.example.domain.util.ChatIdGenerator
import com.example.ui.theme.WOWOChatTheme
import com.google.firebase.Timestamp
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun appNameResource_isWowoChat() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("WOWO Chat", appName)
  }

  @Test
  fun authScreen_displaysAllThreeAuthTabsAndValidatesEmail() {
    val viewModel = AuthViewModel(FakeAuthRepository())
    composeTestRule.setContent {
      WOWOChatTheme {
        AuthScreen(viewModel = viewModel)
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_tab_email").assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_tab_phone").assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_tab_google").assertIsDisplayed()

    // Invalid email validation check
    composeTestRule.onNodeWithTag("auth_email_input").performTextInput("invalid-email")
    composeTestRule.onNodeWithTag("auth_email_submit_button").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule
      .onNodeWithText("Please enter a valid email address.")
      .performScrollTo()
      .assertIsDisplayed()

    // Switch to Phone OTP tab and verify +91 default country selector
    composeTestRule.onNodeWithTag("auth_tab_phone").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_country_selector").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText(CountryCodes.DEFAULT.compactLabel).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_phone_input").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("auth_send_otp_button").performScrollTo().assertIsDisplayed()

    // Switch to Google tab
    composeTestRule.onNodeWithTag("auth_tab_google").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_google_button").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun chatListScreen_displaysConversationsAndFiltersSearch() {
    val chats =
      listOf(
        ChatSummary(
          chatId = "u1_u2",
          participants = listOf("u1", "u2"),
          participantNames = mapOf("u1" to "Alice", "u2" to "Bob"),
          lastMessage = "See you at 5pm",
          lastMessageTime = Timestamp.now(),
          lastSenderId = "u2",
          unreadCounts = mapOf("u1" to 2L, "u2" to 0L),
        ),
        ChatSummary(
          chatId = "u1_u3",
          participants = listOf("u1", "u3"),
          participantNames = mapOf("u1" to "Alice", "u3" to "Charlie"),
          lastMessage = "Thanks!",
          lastMessageTime = Timestamp.now(),
          lastSenderId = "u1",
          unreadCounts = mapOf("u1" to 0L, "u3" to 0L),
        ),
      )
    val vm = ChatListViewModel(FakeChatRepository(chats = chats), FakeUserRepository(), "u1")

    composeTestRule.setContent {
      WOWOChatTheme {
        ChatListScreen(
          viewModel = vm,
          onOpenChat = { _, _ -> },
          onOpenContacts = {},
          onOpenProfile = {},
          onOpenSettings = {},
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_item_u1_u2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_item_u1_u3").assertIsDisplayed()

    composeTestRule.onNodeWithTag("chats_search_input").performTextInput("Bob")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_item_u1_u2").assertIsDisplayed()
    composeTestRule.onNodeWithTag("chat_item_u1_u3").assertDoesNotExist()
  }

  @Test
  fun contactsScreen_showsOptInDiscoveryRationaleExactLookupAndInviteSeparation() {
    val discoverable =
      listOf(
        PublicProfile(uid = "u2", name = "Bob", nameLower = "bob", discoverableByName = true),
        PublicProfile(uid = "u3", name = "Hidden", nameLower = "hidden", discoverableByName = false),
      )
    val directory =
      FakeDirectoryService(
        exactMatch =
          PublicProfile(
            uid = "u4",
            name = "Priya",
            nameLower = "priya",
            about = "Verified account",
            discoverableByName = false,
          ),
        matchedPhones =
          listOf(
            MatchedContact(
              contactName = "Rohan",
              normalizedPhone = "+919876500001",
              profile = PublicProfile(uid = "u5", name = "Rohan", nameLower = "rohan"),
            )
          ),
      )
    val vm =
      ContactsViewModel(
        userRepository = FakeUserRepository(discoverableProfiles = discoverable),
        directoryService = directory,
        contactsReader = null,
        currentUserId = "u1",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ContactsScreen(
          viewModel = vm,
          onNavigateBack = {},
          onSelectContact = { _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    // Only opt-in discoverable profile appears; non-discoverable profile never leaks
    composeTestRule.onNodeWithTag("contacts_share_invite_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_copy_invite_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasText("Bob"))
    composeTestRule.onNodeWithText("Bob").assertIsDisplayed()
    composeTestRule.onNodeWithText("Hidden").assertDoesNotExist()

    // Tapping Sync Phone Contacts shows rationale dialog first (never requests on launch)
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contacts_sync_button"))
    composeTestRule.onNodeWithTag("contacts_sync_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_rationale_dialog").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_rationale_dismiss").performClick()
    composeTestRule.waitForIdle()

    // Trigger contact sync with device contacts and verify Registered vs Invite split
    vm.syncPhoneContacts(
      preloadedContacts =
        listOf(
          DeviceContact("c1", "Rohan Local", "9876500001", "+919876500001"),
          DeviceContact("c2", "Unregistered Friend", "9876500002", "+919876500002"),
        )
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("section_registered_header"))
    composeTestRule.onNodeWithTag("section_registered_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasText("Rohan Local"))
    composeTestRule.onNodeWithText("Rohan Local").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("section_invite_header"))
    composeTestRule.onNodeWithTag("section_invite_header").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("invite_button_c2"))
    composeTestRule.onNodeWithText("Unregistered Friend").assertIsDisplayed()
    composeTestRule.onNodeWithTag("invite_button_c2").assertIsDisplayed()

    // Exact phone/email lookup displays match without PII leakage
    composeTestRule.onNodeWithTag("contacts_search_input").performTextInput("priya@example.com")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_exact_lookup_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("exact_match_card"))
    composeTestRule.onNodeWithTag("exact_match_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("Priya").assertIsDisplayed()
  }

  @Test
  fun profileScreen_togglesOptInDisplayNameDiscovery() {
    val fakeUserRepo = FakeUserRepository()
    val vm = ProfileViewModel(FakeAuthRepository(), fakeUserRepo, "u1")

    composeTestRule.setContent {
      WOWOChatTheme {
        ProfileScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("profile_discoverable_switch").performScrollTo().assertIsOff()
    composeTestRule.onNodeWithTag("profile_discoverable_switch").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("profile_discoverable_switch").performScrollTo().assertIsOn()
  }

  @Test
  fun chatDetailScreen_preventsEmptySendRendersE2eeMessagesAndShowsSafetyDialog() {
    val messages =
      listOf(
        ChatMessage(
          messageId = "m1",
          chatId = "u1_u2",
          senderId = "u2",
          receiverId = "u1",
          participants = listOf("u1", "u2"),
          messageText = "",
          e2eeVersion = 1,
          ciphertext = "cipher",
          decryptedText = "Hello from Bob",
          timestamp = Timestamp.now(),
        ),
        ChatMessage(
          messageId = "m2",
          chatId = "u1_u2",
          senderId = "u1",
          receiverId = "u2",
          participants = listOf("u1", "u2"),
          messageText = "Hi Bob!",
          timestamp = Timestamp.now(),
        ),
      )
    val vm =
      ChatDetailViewModel(
        chatRepository = FakeChatRepository(messages = messages),
        userRepository = FakeUserRepository(),
        currentUserId = "u1",
        chatId = "u1_u2",
        otherUserId = "u2",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ChatDetailScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Hello from Bob").assertIsDisplayed()
    composeTestRule.onNodeWithText("Hi Bob!").assertIsDisplayed()

    // Empty or whitespace-only message keeps Send disabled
    composeTestRule.onNodeWithTag("send_message_button").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("message_input").performTextInput("   ")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("send_message_button").assertIsNotEnabled()

    // Non-empty text enables Send
    composeTestRule.onNodeWithTag("message_input").performTextInput("Real message")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("send_message_button").assertIsEnabled()

    // Security info dialog displays E2EE details
    composeTestRule.onNodeWithTag("chat_security_info_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("End-to-End Encryption").assertIsDisplayed()
  }

  @Test
  fun chatDetailScreen_rendersPhase4TicksTypingQuoteFallbackAndActionMenuWindows() {
    val nowMs = System.currentTimeMillis()
    val recentTime = Timestamp(java.util.Date(nowMs - 60_000L))
    val expiredTime = Timestamp(java.util.Date(nowMs - 30L * 60L * 60L * 1000L)) // 30h ago
    val messages =
      listOf(
        ChatMessage(
          messageId = "m_recent_sent",
          chatId = "u1_u2",
          senderId = "u1",
          receiverId = "u2",
          participants = listOf("u1", "u2"),
          messageText = "",
          e2eeVersion = 1,
          ciphertext = "c1",
          decryptedText = "Recent editable message",
          replyInfo = com.example.domain.crypto.QuotedReplyInfo("m_missing", "Bob", "Quoted preview"),
          replyToMessageId = "m_missing",
          timestamp = recentTime,
          deliveryStatus = ChatMessage.STATUS_READ,
          isEdited = true,
        ),
        ChatMessage(
          messageId = "m_old_sent",
          chatId = "u1_u2",
          senderId = "u1",
          receiverId = "u2",
          participants = listOf("u1", "u2"),
          messageText = "",
          e2eeVersion = 1,
          ciphertext = "c2",
          decryptedText = "Old expired message",
          replyToMessageId = "m_unavailable_foreign",
          timestamp = expiredTime,
          deliveryStatus = ChatMessage.STATUS_DELIVERED,
        ),
        ChatMessage(
          messageId = "m_deleted",
          chatId = "u1_u2",
          senderId = "u2",
          receiverId = "u1",
          participants = listOf("u1", "u2"),
          messageText = "",
          e2eeVersion = 1,
          isDeletedForEveryone = true,
          timestamp = recentTime,
        ),
      )

    val fakeRepo = FakeChatRepository(messages = messages)
    fakeRepo.typingFlow.value =
      com.example.domain.TypingState(isTyping = true, updatedAt = Timestamp(java.util.Date(nowMs)))

    val vm =
      ChatDetailViewModel(
        chatRepository = fakeRepo,
        userRepository = FakeUserRepository(),
        currentUserId = "u1",
        chatId = "u1_u2",
        otherUserId = "u2",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ChatDetailScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    // Live typing indicator in header (inside clickable header Row, so query unmerged tree)
    composeTestRule.onNodeWithTag("chat_header_typing_status", useUnmergedTree = true).assertIsDisplayed()

    // Ensure top message bubble (which was scrolled above viewport by initial scroll-to-bottom) is scrolled into view
    composeTestRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(
      hasTestTag("message_bubble_m_recent_sent")
    )
    composeTestRule.waitForIdle()

    // Receipt ticks, edited badge, deleted placeholder, and missing quote fallback render cleanly
    composeTestRule.onNodeWithTag("message_ticks_m_recent_sent", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("message_edited_badge_m_recent_sent", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("Original message unavailable", useUnmergedTree = true).assertIsDisplayed()

    // Tapping a quote whose original message is absent shows safe fallback snackbar
    composeTestRule.onNodeWithTag("message_quote_m_recent_sent", useUnmergedTree = true).performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Original message is not in this conversation").assertIsDisplayed()

    // Scroll back down to verify the deleted-for-everyone placeholder bubble
    composeTestRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(
      hasTestTag("message_bubble_m_deleted")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("This message was deleted", useUnmergedTree = true).assertIsDisplayed()

    // In-chat search filters displayed messages
    composeTestRule.onNodeWithTag("chat_search_toggle_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_search_input").performTextInput("Recent editable")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Recent editable message", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithText("Old expired message", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  fun contactsScreen_looksUpContactByWowoUserId() {
    val nonDiscoverableProfile =
      PublicProfile(
        uid = "charlie_uid_003",
        name = "Charlie Direct",
        nameLower = "charlie direct",
        about = "Found by ID",
        discoverableByName = false,
      )
    val vm =
      ContactsViewModel(
        userRepository = FakeUserRepository(allProfiles = listOf(nonDiscoverableProfile)),
        directoryService = FakeDirectoryService(),
        contactsReader = null,
        currentUserId = "u1",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ContactsScreen(
          viewModel = vm,
          onNavigateBack = {},
          onSelectContact = { _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_search_input").performTextInput("charlie_uid_003")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_uid_lookup_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("exact_match_card"))
    composeTestRule.onNodeWithTag("exact_match_card").assertIsDisplayed()
    composeTestRule.onNodeWithText("Charlie Direct").assertIsDisplayed()
  }

  @Test
  fun profileScreen_rendersUploadRemovePhotoAndCopyUidControls() {
    val fakeUserRepo = FakeUserRepository()
    val vm = ProfileViewModel(FakeAuthRepository(), fakeUserRepo, "u1")

    composeTestRule.setContent {
      WOWOChatTheme {
        ProfileScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("profile_copy_uid_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithTag("profile_change_photo_button").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Upload Photo").assertIsDisplayed()
    composeTestRule.onNodeWithTag("profile_remove_photo_button").assertDoesNotExist()

    // Simulate uploaded Data URI avatar
    kotlinx.coroutines.runBlocking {
      fakeUserRepo.updateProfileImage("u1", "data:image/jpeg;base64,/9j/4AAQSkZJRg==")
    }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Change Photo").assertIsDisplayed()
    composeTestRule.onNodeWithTag("profile_remove_photo_button").performScrollTo().assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Upload Photo").assertIsDisplayed()
    composeTestRule.onNodeWithTag("profile_remove_photo_button").assertDoesNotExist()
  }

  @Test
  fun authScreen_keepsOtpFieldVisibleWhenResendFailsWithActiveVerificationId() {
    val fakeAuthRepo = FakeAuthRepository(failResend = true)
    val vm = AuthViewModel(fakeAuthRepo)
    val activity = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).create().get()

    composeTestRule.setContent {
      WOWOChatTheme {
        AuthScreen(viewModel = vm)
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_tab_phone").performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_phone_input").performScrollTo().performTextInput("9876543210")
    composeTestRule.waitForIdle()

    vm.sendPhoneOtp(activity, isResend = false)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_otp_input").performScrollTo().assertIsDisplayed()

    // Resend error preserves verificationId so OTP input remains usable
    vm.sendPhoneOtp(activity, isResend = true)
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("auth_otp_input").performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("SMS quota temporarily reached", substring = true).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun chatDetailScreen_attachmentMenuShowsGalleryCameraDocumentAndLocation() {
    val vm =
      ChatDetailViewModel(
        chatRepository = FakeChatRepository(),
        userRepository = FakeUserRepository(),
        currentUserId = "u1",
        chatId = "u1_u2",
        otherUserId = "u2",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ChatDetailScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("chat_attach_button").assertIsDisplayed().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("attachment_menu_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("attachment_option_gallery").assertIsDisplayed()
    composeTestRule.onNodeWithTag("attachment_option_camera").assertIsDisplayed()
    composeTestRule.onNodeWithTag("attachment_option_document").assertIsDisplayed()
    composeTestRule.onNodeWithTag("attachment_option_location").assertIsDisplayed()
  }

  @Test
  fun chatDetailScreen_rendersMediaDocumentLocationAndStopsLiveLocation() {
    val nowMs = System.currentTimeMillis()
    val futureExpMs = nowMs + 45L * 60L * 1000L
    val messages =
      listOf(
        ChatMessage(
          messageId = "m_doc",
          chatId = "u1_u2",
          senderId = "u2",
          receiverId = "u1",
          participants = listOf("u1", "u2"),
          e2eeVersion = 1,
          ciphertext = "c_doc",
          messageType = ChatMessage.TYPE_DOCUMENT,
          decryptedText = "Project Proposal",
          attachment =
            ChatAttachment(
              type = ChatMessage.TYPE_DOCUMENT,
              mediaId = "med_doc_1",
              fileName = "Proposal.pdf",
              mimeType = "application/pdf",
              byteSize = 154_000L,
              chunkCount = 1,
            ),
          timestamp = Timestamp.now(),
        ),
        ChatMessage(
          messageId = "m_loc",
          chatId = "u1_u2",
          senderId = "u2",
          receiverId = "u1",
          participants = listOf("u1", "u2"),
          e2eeVersion = 1,
          ciphertext = "c_loc",
          messageType = ChatMessage.TYPE_LOCATION,
          decryptedText = "",
          attachment =
            ChatAttachment(
              type = ChatMessage.TYPE_LOCATION,
              latitude = 28.6139,
              longitude = 77.2090,
              accuracyMeters = 10f,
              address = "Connaught Place, New Delhi",
            ),
          timestamp = Timestamp.now(),
        ),
        ChatMessage(
          messageId = "m_live",
          chatId = "u1_u2",
          senderId = "u1",
          receiverId = "u2",
          participants = listOf("u1", "u2"),
          e2eeVersion = 1,
          ciphertext = "c_live",
          messageType = ChatMessage.TYPE_LIVE_LOCATION,
          decryptedText = "",
          attachment =
            ChatAttachment(
              type = ChatMessage.TYPE_LIVE_LOCATION,
              latitude = 28.6139,
              longitude = 77.2090,
              accuracyMeters = 8f,
              address = "India Gate, New Delhi",
              liveDurationMinutes = 60,
              liveExpiresAtMs = futureExpMs,
            ),
          timestamp = Timestamp.now(),
        ),
      )

    val fakeRepo = FakeChatRepository(messages = messages)
    fakeRepo.myLiveLocationFlow.value =
      LiveLocationState(
        uid = "u1",
        isActive = true,
        expiresAtMs = futureExpMs,
        updatedAtMs = nowMs,
        point = LiveLocationPoint(28.6139, 77.2090, 8f, nowMs, "India Gate, New Delhi"),
      )

    val vm =
      ChatDetailViewModel(
        chatRepository = fakeRepo,
        userRepository = FakeUserRepository(),
        currentUserId = "u1",
        chatId = "u1_u2",
        otherUserId = "u2",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ChatDetailScreen(viewModel = vm, onNavigateBack = {})
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("active_live_location_banner").assertIsDisplayed()

    // Scroll to document bubble and verify Open/Save buttons
    composeTestRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(
      hasTestTag("message_bubble_m_doc")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Proposal.pdf", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("doc_open_button_m_doc", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("doc_save_button_m_doc", useUnmergedTree = true).assertIsDisplayed()

    // Scroll to location bubble
    composeTestRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(
      hasTestTag("message_bubble_m_loc")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Connaught Place, New Delhi", useUnmergedTree = true).assertIsDisplayed()
    composeTestRule.onNodeWithTag("location_open_maps_m_loc", useUnmergedTree = true).assertIsDisplayed()

    // Scroll to live location bubble and stop sharing
    composeTestRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(
      hasTestTag("message_bubble_m_live")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("live_location_stop_button_m_live", useUnmergedTree = true)
      .performScrollTo()
      .assertIsDisplayed()
      .performClick()
    composeTestRule.waitForIdle()
    assertEquals(1, fakeRepo.stopLiveLocationCalls)
  }

  @Test
  fun contactsScreen_liveSearchableFirestoreUsersAndStartsNewChat() {
    val initialProfiles =
      listOf(
        PublicProfile(
          uid = "u1",
          name = "Alice Self",
          nameLower = "alice self",
          discoverableByName = true,
        ),
        PublicProfile(
          uid = "u_ananya",
          name = "Ananya Verma",
          nameLower = "ananya verma",
          about = "Product Designer",
          discoverableByName = true,
        ),
        PublicProfile(
          uid = "u_hidden",
          name = "Secret User",
          nameLower = "secret user",
          discoverableByName = false,
        ),
      )
    val fakeUserRepo = FakeUserRepository(discoverableProfiles = initialProfiles)
    val existingChat =
      ChatSummary(
        chatId = ChatIdGenerator.generate("u1", "u_ananya"),
        participants = listOf("u1", "u_ananya"),
        participantNames = mapOf("u1" to "Alice", "u_ananya" to "Ananya Verma"),
      )
    val vm =
      ContactsViewModel(
        userRepository = fakeUserRepo,
        directoryService = FakeDirectoryService(),
        contactsReader = null,
        currentUserId = "u1",
        chatRepository = FakeChatRepository(chats = listOf(existingChat)),
      )

    var selectedChatId = ""
    var selectedOtherUid = ""

    composeTestRule.setContent {
      WOWOChatTheme {
        ContactsScreen(
          viewModel = vm,
          onNavigateBack = {},
          onSelectContact = { chatId, otherUid ->
            selectedChatId = chatId
            selectedOtherUid = otherUid
          },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Alice Self").assertDoesNotExist()
    composeTestRule.onNodeWithText("Secret User").assertDoesNotExist()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contact_item_u_ananya"))
    composeTestRule.onNodeWithText("Ananya Verma").assertIsDisplayed()
    composeTestRule.onNodeWithText("Open Chat", useUnmergedTree = true).assertIsDisplayed()

    // Real-time Firestore update adds a new discoverable user
    fakeUserRepo.setDiscoverableProfiles(
      initialProfiles +
        PublicProfile(
          uid = "u_karan",
          name = "Karan Mehta",
          nameLower = "karan mehta",
          about = "Building Android apps",
          discoverableByName = true,
        )
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contact_item_u_karan"))
    composeTestRule.onNodeWithText("Karan Mehta").assertIsDisplayed()
    composeTestRule.onNodeWithText("Start Chat", useUnmergedTree = true).assertIsDisplayed()

    // Filter live by name
    composeTestRule.onNodeWithTag("contacts_search_input").performTextInput("karan")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Karan Mehta").assertIsDisplayed()
    composeTestRule.onNodeWithText("Ananya Verma").assertDoesNotExist()

    // Tapping user opens/starts 1-to-1 chat with deterministic chatId
    composeTestRule.onNodeWithTag("contact_item_u_karan").performClick()
    composeTestRule.waitForIdle()
    assertEquals(ChatIdGenerator.generate("u1", "u_karan"), selectedChatId)
    assertEquals("u_karan", selectedOtherUid)

    // Non-matching search shows empty state with Clear Search recovery
    composeTestRule.onNodeWithTag("contacts_search_input").performTextInput("nomatchxyz")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasText("Clear Search"))
    composeTestRule.onNodeWithText("Clear Search").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contact_item_u_ananya"))
    composeTestRule.onNodeWithText("Ananya Verma").assertIsDisplayed()
  }

  @Test
  fun contactsScreen_directoryErrorShowsRetryAndRecovers() {
    val fakeUserRepo =
      FakeUserRepository(
        discoverableProfiles =
          listOf(
            PublicProfile(
              uid = "u_neha",
              name = "Neha Kapoor",
              nameLower = "neha kapoor",
              discoverableByName = true,
            )
          ),
        failDirectoryInitially = true,
      )
    val vm =
      ContactsViewModel(
        userRepository = fakeUserRepo,
        directoryService = FakeDirectoryService(),
        contactsReader = null,
        currentUserId = "u1",
      )

    composeTestRule.setContent {
      WOWOChatTheme {
        ContactsScreen(
          viewModel = vm,
          onNavigateBack = {},
          onSelectContact = { _, _ -> },
        )
      }
    }

    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contacts_directory_error"))
    composeTestRule.onNodeWithTag("contacts_directory_error").assertIsDisplayed()
    composeTestRule.onNodeWithTag("contacts_retry_button").performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("contacts_lazy_column").performScrollToNode(hasTestTag("contact_item_u_neha"))
    composeTestRule.onNodeWithText("Neha Kapoor").assertIsDisplayed()
  }
}

private class FakeAuthRepository(
  private val failResend: Boolean = false,
) : AuthRepository {
  private val state = MutableStateFlow<AuthUser?>(null)
  private var phoneAttemptCount = 0
  override val authState: Flow<AuthUser?> = state

  override fun currentUser(): AuthUser? = state.value

  override suspend fun reloadUser(): Result<AuthUser?> = Result.success(state.value)

  override suspend fun attemptSilentGoogleSignIn(context: Context): Result<AuthUser?> =
    Result.success(null)

  override suspend fun signInWithGoogle(activity: Activity, linkToCurrent: Boolean): Result<AuthUser> =
    Result.failure(UnsupportedOperationException())

  override suspend fun signInWithEmail(email: String, password: String): Result<AuthUser> =
    Result.failure(UnsupportedOperationException())

  override suspend fun registerWithEmail(
    name: String,
    email: String,
    password: String,
    linkToCurrent: Boolean,
  ): Result<AuthUser> = Result.failure(UnsupportedOperationException())

  override suspend fun sendEmailVerification(): Result<Unit> = Result.success(Unit)

  override suspend fun sendPasswordReset(email: String): Result<Unit> = Result.success(Unit)

  override fun startPhoneVerification(
    activity: Activity,
    rawPhoneNumber: String,
    resendToken: PhoneAuthProvider.ForceResendingToken?,
    callbacks: PhoneVerificationCallbacks,
  ) {
    phoneAttemptCount += 1
    if (failResend && phoneAttemptCount > 1) {
      callbacks.onVerificationFailed("SMS quota temporarily reached. Wait briefly before retrying.")
    } else {
      callbacks.onCodeSent("verif_123", resendToken)
    }
  }

  override suspend fun verifyPhoneOtp(
    verificationId: String,
    code: String,
    displayName: String?,
    linkToCurrent: Boolean,
  ): Result<AuthUser> = Result.failure(UnsupportedOperationException())

  override suspend fun signInWithPhoneCredential(
    credential: PhoneAuthCredential,
    displayName: String?,
    linkToCurrent: Boolean,
  ): Result<AuthUser> = Result.failure(UnsupportedOperationException())

  override suspend fun signOut(context: Context) {
    state.value = null
  }
}

private class FakeUserRepository(
  discoverableProfiles: List<PublicProfile> = emptyList(),
  private val allProfiles: List<PublicProfile> = discoverableProfiles,
  private var failDirectoryInitially: Boolean = false,
) : UserRepository {
  private val discoverableFlow = MutableStateFlow(discoverableProfiles)
  private val currentUserFlow =
    MutableStateFlow<UserProfile?>(
      UserProfile(uid = "u1", name = "Alice", email = "alice@example.com", discoverableByName = false)
    )

  fun setDiscoverableProfiles(profiles: List<PublicProfile>) {
    discoverableFlow.value = profiles
  }

  override suspend fun ensureUserProfile(authUser: AuthUser, fallbackName: String?): Result<Unit> =
    Result.success(Unit)

  override fun observeCurrentUser(uid: String): Flow<UserProfile?> = currentUserFlow

  override fun observePublicProfile(uid: String): Flow<PublicProfile?> =
    flowOf(
      allProfiles.firstOrNull { it.uid == uid }
        ?: PublicProfile(uid = uid, name = if (uid == "u2") "Bob" else "Alice", nameLower = "user")
    )

  override suspend fun getUserById(uid: String): Result<UserProfile?> =
    Result.success(UserProfile(uid = uid, name = if (uid == "u2") "Bob" else "Alice"))

  override suspend fun getPublicProfile(uid: String): Result<PublicProfile?> =
    Result.success(allProfiles.firstOrNull { it.uid == uid })

  override fun observeDiscoverableProfiles(currentUserId: String): Flow<List<PublicProfile>> =
    flow {
      if (failDirectoryInitially) {
        failDirectoryInitially = false
        throw IllegalStateException("Temporary Firestore directory outage")
      }
      discoverableFlow
        .map { list -> list.filter { it.uid != currentUserId && it.discoverableByName } }
        .collect { emit(it) }
    }

  override suspend fun searchDiscoverableProfiles(
    currentUserId: String,
    nameQuery: String,
  ): Result<List<PublicProfile>> {
    val trimmed = nameQuery.trim().lowercase()
    return Result.success(
      discoverableFlow.value.filter {
        it.uid != currentUserId &&
          it.discoverableByName &&
          (trimmed.isEmpty() ||
            it.name.lowercase().contains(trimmed) ||
            it.about.lowercase().contains(trimmed))
      }
    )
  }

  override suspend fun updateProfileName(uid: String, newName: String): Result<Unit> {
    currentUserFlow.value = currentUserFlow.value?.copy(name = newName)
    return Result.success(Unit)
  }

  override suspend fun updateProfileAbout(uid: String, newAbout: String): Result<Unit> {
    currentUserFlow.value = currentUserFlow.value?.copy(about = newAbout)
    return Result.success(Unit)
  }

  override suspend fun updateProfileImage(uid: String, imageDataUri: String): Result<Unit> {
    currentUserFlow.value = currentUserFlow.value?.copy(profileImage = imageDataUri)
    return Result.success(Unit)
  }

  override suspend fun updateDiscoverableByName(uid: String, discoverable: Boolean): Result<Unit> {
    currentUserFlow.value = currentUserFlow.value?.copy(discoverableByName = discoverable)
    return Result.success(Unit)
  }
}

private class FakeDirectoryService(
  private val exactMatch: PublicProfile? = null,
  private val matchedPhones: List<MatchedContact> = emptyList(),
) : DirectoryService {
  override suspend fun syncVerifiedDirectory(): DirectoryCallOutcome<Unit> =
    DirectoryCallOutcome.Success(Unit)

  override suspend fun unlinkDirectoryEntry(type: String): DirectoryCallOutcome<Unit> =
    DirectoryCallOutcome.Success(Unit)

  override suspend fun matchPhoneContacts(
    normalizedPhones: List<String>,
    defaultDialCode: String,
  ): DirectoryCallOutcome<List<MatchedContact>> =
    DirectoryCallOutcome.Success(
      matchedPhones.filter { it.normalizedPhone in normalizedPhones }
    )

  override suspend fun lookupExactUser(
    query: String,
    defaultDialCode: String,
  ): DirectoryCallOutcome<PublicProfile?> = DirectoryCallOutcome.Success(exactMatch)
}

private class FakeChatRepository(
  private val chats: List<ChatSummary> = emptyList(),
  private val messages: List<ChatMessage> = emptyList(),
) : ChatRepository {
  val sentMessages = mutableListOf<String>()
  val editedMessages = mutableListOf<Pair<String, String>>()
  val deletedForEveryoneIds = mutableListOf<String>()
  val deletedForMeIds = mutableListOf<String>()
  val starredFlow = MutableStateFlow<Set<String>>(emptySet())
  val typingFlow = MutableStateFlow<com.example.domain.TypingState?>(null)
  val myLiveLocationFlow = MutableStateFlow<LiveLocationState?>(null)
  val otherLiveLocationFlow = MutableStateFlow<LiveLocationState?>(null)
  var stopLiveLocationCalls = 0

  override fun observeUserChats(currentUserId: String): Flow<List<ChatSummary>> = flowOf(chats)

  override fun observeChatSummary(chatId: String): Flow<ChatSummary?> = flowOf(chats.firstOrNull())

  override fun observeMessages(
    chatId: String,
    currentUserId: String,
    limit: Int,
  ): Flow<List<ChatMessage>> = flowOf(messages)

  override suspend fun loadOlderMessages(
    chatId: String,
    currentUserId: String,
    beforeTimestamp: Timestamp,
    limit: Int,
  ): Result<List<ChatMessage>> = Result.success(emptyList())

  override suspend fun sendMessage(
    sender: UserProfile,
    receiver: UserProfile,
    rawText: String,
    replyTo: com.example.domain.crypto.QuotedReplyInfo?,
    isForwarded: Boolean,
  ): Result<Unit> {
    sentMessages += rawText
    return Result.success(Unit)
  }

  override suspend fun sendAttachmentMessage(
    sender: UserProfile,
    receiver: UserProfile,
    request: OutgoingAttachmentRequest,
    replyTo: com.example.domain.crypto.QuotedReplyInfo?,
    isForwarded: Boolean,
    onProgress: (Float) -> Unit,
  ): Result<String> {
    onProgress(1f)
    return Result.success("msg_att_${sentMessages.size}")
  }

  override suspend fun downloadAttachmentBytes(
    chatId: String,
    attachment: ChatAttachment,
    onProgress: (Float) -> Unit,
  ): Result<ByteArray> {
    onProgress(1f)
    return Result.success(ByteArray(0))
  }

  override suspend fun publishLiveLocation(
    chatId: String,
    sender: UserProfile,
    receiver: UserProfile,
    point: LiveLocationPoint,
    expiresAtMs: Long,
  ): Result<Unit> = Result.success(Unit)

  override suspend fun stopLiveLocation(chatId: String, currentUserId: String): Result<Unit> {
    stopLiveLocationCalls += 1
    myLiveLocationFlow.value =
      myLiveLocationFlow.value?.copy(isActive = false, updatedAtMs = System.currentTimeMillis())
    return Result.success(Unit)
  }

  override fun observeLiveLocation(
    chatId: String,
    targetUserId: String,
    currentUserId: String,
  ): Flow<LiveLocationState?> =
    if (targetUserId == "u1") myLiveLocationFlow else otherLiveLocationFlow

  override suspend fun markChatAsRead(chatId: String, currentUserId: String): Result<Unit> =
    Result.success(Unit)

  override suspend fun migrateLegacyChatPreviewIfNeeded(chatId: String): Result<Unit> =
    Result.success(Unit)

  override suspend fun markMessagesDelivered(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit> = Result.success(Unit)

  override suspend fun acknowledgeChatDelivery(chatId: String, currentUserId: String): Result<Unit> =
    Result.success(Unit)

  override suspend fun markMessagesRead(
    chatId: String,
    currentUserId: String,
    messages: List<ChatMessage>,
  ): Result<Unit> = Result.success(Unit)

  override suspend fun editMessage(
    chatId: String,
    currentUserId: String,
    receiver: UserProfile,
    message: ChatMessage,
    newRawText: String,
  ): Result<Unit> {
    editedMessages += message.messageId to newRawText
    return Result.success(Unit)
  }

  override suspend fun deleteMessageForEveryone(
    chatId: String,
    currentUserId: String,
    message: ChatMessage,
  ): Result<Unit> {
    deletedForEveryoneIds += message.messageId
    return Result.success(Unit)
  }

  override suspend fun deleteMessageForMe(
    chatId: String,
    currentUserId: String,
    messageId: String,
  ): Result<Unit> {
    deletedForMeIds += messageId
    return Result.success(Unit)
  }

  override suspend fun setTypingState(
    chatId: String,
    currentUserId: String,
    isTyping: Boolean,
  ): Result<Unit> = Result.success(Unit)

  override fun observeTypingState(
    chatId: String,
    otherUserId: String,
  ): Flow<com.example.domain.TypingState?> = typingFlow

  override suspend fun toggleStarMessage(
    currentUserId: String,
    chatId: String,
    messageId: String,
    star: Boolean,
  ): Result<Unit> {
    starredFlow.value =
      if (star) starredFlow.value + messageId else starredFlow.value - messageId
    return Result.success(Unit)
  }

  override fun observeStarredMessageIds(currentUserId: String, chatId: String): Flow<Set<String>> =
    starredFlow
}
