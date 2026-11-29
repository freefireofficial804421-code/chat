package com.example.ui.screens.contacts

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.contacts.DeviceContactsReader
import com.example.data.directory.DirectoryService
import com.example.data.firestore.toUserFriendlyFirestoreMessage
import com.example.domain.model.CountryCode
import com.example.domain.model.CountryCodes
import com.example.domain.model.DeviceContact
import com.example.domain.model.DirectoryCallOutcome
import com.example.domain.model.MatchedContact
import com.example.domain.model.PublicProfile
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.UserRepository
import com.example.domain.util.ValidationUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ContactsUiState(
  val searchQuery: String = "",
  val selectedCountry: CountryCode = CountryCodes.DEFAULT,
  val isLoadingDiscoverable: Boolean = true,
  val isLookingUpExact: Boolean = false,
  val isSyncingContacts: Boolean = false,
  val hasSyncedContacts: Boolean = false,
  val contactsPermissionDenied: Boolean = false,
  val allDiscoverableUsers: List<PublicProfile> = emptyList(),
  val discoverableUsers: List<PublicProfile> = emptyList(),
  val existingChatUserIds: Set<String> = emptySet(),
  val exactLookupProfile: PublicProfile? = null,
  val exactLookupAttempted: Boolean = false,
  val syncedRegistered: List<MatchedContact> = emptyList(),
  val syncedInviteList: List<DeviceContact> = emptyList(),
  val backendNotice: String? = null,
  val discoverableError: String? = null,
  val errorMessage: String? = null,
)

class ContactsViewModel(
  private val userRepository: UserRepository,
  private val directoryService: DirectoryService,
  private val contactsReader: DeviceContactsReader?,
  val currentUserId: String,
  private val chatRepository: ChatRepository? = null,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ContactsUiState())
  val uiState: StateFlow<ContactsUiState> = _uiState.asStateFlow()

  private var discoverableJob: Job? = null

  init {
    startObservingDiscoverableUsers()
    observeExistingChats()
  }

  fun refresh() {
    startObservingDiscoverableUsers()
  }

  fun hasContactsPermission(): Boolean = contactsReader?.hasContactsPermission() == true

  fun onSearchQueryChange(query: String) {
    _uiState.update { state ->
      state.copy(
        searchQuery = query,
        discoverableUsers = filterDiscoverableProfiles(state.allDiscoverableUsers, query),
        exactLookupProfile = null,
        exactLookupAttempted = false,
        errorMessage = null,
      )
    }
  }

  fun clearSearch() {
    onSearchQueryChange("")
  }

  fun onCountrySelected(country: CountryCode) {
    _uiState.update { it.copy(selectedCountry = country, errorMessage = null) }
  }

  fun canPerformExactLookup(rawQuery: String = _uiState.value.searchQuery): Boolean {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty()) return false
    return ValidationUtils.isValidEmail(trimmed) ||
      ValidationUtils.isValidPhoneNumber(trimmed, _uiState.value.selectedCountry.dialCode)
  }

  fun canLookupUserId(rawQuery: String = _uiState.value.searchQuery): Boolean {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty() || trimmed.contains("@")) return false
    if (trimmed.all { it.isDigit() || it == '+' || it == '-' || it == ' ' }) return false
    return ValidationUtils.isValidUserId(trimmed)
  }

  fun lookupUserById(rawUid: String = _uiState.value.searchQuery) {
    val targetUid = rawUid.trim()
    if (!ValidationUtils.isValidUserId(targetUid)) {
      _uiState.update {
        it.copy(errorMessage = "Enter a valid WOWO User ID.")
      }
      return
    }
    if (targetUid == currentUserId) {
      _uiState.update {
        it.copy(
          exactLookupProfile = null,
          exactLookupAttempted = false,
          errorMessage = "That is your own WOWO User ID. Share it with someone else so they can message you.",
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isLookingUpExact = true,
          exactLookupProfile = null,
          exactLookupAttempted = false,
          backendNotice = null,
          errorMessage = null,
        )
      }
      userRepository.getPublicProfile(targetUid).fold(
        onSuccess = { profile ->
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupProfile = profile?.takeIf { p -> p.uid != currentUserId },
              exactLookupAttempted = true,
            )
          }
        },
        onFailure = { err ->
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupAttempted = false,
              errorMessage = err.toUserFriendlyFirestoreMessage("Unable to look up WOWO User ID."),
            )
          }
        },
      )
    }
  }

  fun lookupExactUser() {
    val state = _uiState.value
    val raw = state.searchQuery.trim()
    val dialCode = state.selectedCountry.dialCode
    val isEmail = raw.contains("@")
    val normalizedTarget =
      when {
        isEmail && ValidationUtils.isValidEmail(raw) -> raw.lowercase()
        !isEmail && ValidationUtils.isValidPhoneNumber(raw, dialCode) ->
          ValidationUtils.normalizePhoneNumber(raw, dialCode)
        else -> {
          _uiState.update {
            it.copy(
              errorMessage =
                "Enter a valid email address or mobile number (${state.selectedCountry.dialCode})."
            )
          }
          return
        }
      }

    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isLookingUpExact = true,
          exactLookupProfile = null,
          exactLookupAttempted = false,
          backendNotice = null,
          errorMessage = null,
        )
      }
      when (val outcome = directoryService.lookupExactUser(normalizedTarget, dialCode)) {
        is DirectoryCallOutcome.Success -> {
          val found = outcome.data?.takeIf { it.uid != currentUserId }
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupProfile = found,
              exactLookupAttempted = true,
            )
          }
        }
        is DirectoryCallOutcome.BackendUnavailable -> {
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupAttempted = false,
              backendNotice = outcome.message,
            )
          }
        }
        is DirectoryCallOutcome.RateLimited -> {
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupAttempted = false,
              errorMessage = outcome.message,
            )
          }
        }
        is DirectoryCallOutcome.Error -> {
          _uiState.update {
            it.copy(
              isLookingUpExact = false,
              exactLookupAttempted = false,
              errorMessage = outcome.message,
            )
          }
        }
      }
    }
  }

  fun onContactsPermissionDenied() {
    _uiState.update {
      it.copy(
        contactsPermissionDenied = true,
        isSyncingContacts = false,
      )
    }
  }

  fun syncPhoneContacts(preloadedContacts: List<DeviceContact>? = null) {
    val dialCode = _uiState.value.selectedCountry.dialCode
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isSyncingContacts = true,
          contactsPermissionDenied = false,
          backendNotice = null,
          errorMessage = null,
        )
      }

      val contactsResult =
        if (preloadedContacts != null) {
          Result.success(preloadedContacts)
        } else {
          contactsReader?.readPhoneContacts(dialCode)
            ?: Result.failure(IllegalStateException("Contacts reader unavailable."))
        }

      val deviceContacts =
        contactsResult.getOrElse { err ->
          _uiState.update {
            it.copy(
              isSyncingContacts = false,
              errorMessage = err.message ?: "Unable to read phone contacts on this device.",
            )
          }
          return@launch
        }

      if (deviceContacts.isEmpty()) {
        _uiState.update {
          it.copy(
            isSyncingContacts = false,
            hasSyncedContacts = true,
            syncedRegistered = emptyList(),
            syncedInviteList = emptyList(),
          )
        }
        return@launch
      }

      val phones = deviceContacts.map { it.normalizedPhone }
      when (val outcome = directoryService.matchPhoneContacts(phones, dialCode)) {
        is DirectoryCallOutcome.Success -> {
          val matchByPhone = outcome.data.associateBy { it.normalizedPhone }
          val matched = mutableListOf<MatchedContact>()
          val unmatched = mutableListOf<DeviceContact>()
          val seenUids = mutableSetOf<String>()

          for (contact in deviceContacts) {
            val match = matchByPhone[contact.normalizedPhone]
            if (match != null && match.profile.uid != currentUserId && seenUids.add(match.profile.uid)) {
              matched +=
                MatchedContact(
                  contactName = contact.displayName.ifBlank { match.profile.name },
                  normalizedPhone = contact.normalizedPhone,
                  profile = match.profile,
                )
            } else if (match == null) {
              unmatched += contact
            }
          }

          _uiState.update {
            it.copy(
              isSyncingContacts = false,
              hasSyncedContacts = true,
              syncedRegistered = matched.sortedBy { c -> c.contactName.lowercase() },
              syncedInviteList = unmatched,
            )
          }
        }
        is DirectoryCallOutcome.BackendUnavailable -> {
          _uiState.update {
            it.copy(
              isSyncingContacts = false,
              hasSyncedContacts = true,
              syncedRegistered = emptyList(),
              syncedInviteList = deviceContacts,
              backendNotice = outcome.message,
            )
          }
        }
        is DirectoryCallOutcome.RateLimited -> {
          _uiState.update {
            it.copy(
              isSyncingContacts = false,
              hasSyncedContacts = true,
              syncedInviteList = deviceContacts,
              errorMessage = outcome.message,
            )
          }
        }
        is DirectoryCallOutcome.Error -> {
          _uiState.update {
            it.copy(
              isSyncingContacts = false,
              hasSyncedContacts = true,
              syncedInviteList = deviceContacts,
              errorMessage = outcome.message,
            )
          }
        }
      }
    }
  }

  private fun startObservingDiscoverableUsers() {
    discoverableJob?.cancel()
    if (currentUserId.isBlank()) {
      _uiState.update {
        it.copy(
          isLoadingDiscoverable = false,
          allDiscoverableUsers = emptyList(),
          discoverableUsers = emptyList(),
          discoverableError = null,
        )
      }
      return
    }
    _uiState.update { it.copy(isLoadingDiscoverable = true, discoverableError = null) }
    discoverableJob =
      viewModelScope.launch {
        try {
          userRepository
            .observeDiscoverableProfiles(currentUserId)
            .collect { profiles ->
              val sanitized =
                profiles
                  .filter { it.uid.isNotBlank() && it.uid != currentUserId && it.discoverableByName }
                  .sortedBy { it.nameLower.ifBlank { it.name.lowercase() } }
              _uiState.update { state ->
                state.copy(
                  isLoadingDiscoverable = false,
                  allDiscoverableUsers = sanitized,
                  discoverableUsers = filterDiscoverableProfiles(sanitized, state.searchQuery),
                  discoverableError = null,
                )
              }
            }
        } catch (error: Throwable) {
          val firestoreError =
            generateSequence(error) { it.cause }.firstOrNull { it is FirebaseFirestoreException }
          if (firestoreError == null && error is CancellationException) throw error
          val cause = firestoreError ?: error
          Log.w(TAG, "Error observing discoverable profiles", cause)
          _uiState.update { state ->
            state.copy(
              isLoadingDiscoverable = false,
              discoverableError =
                cause.toUserFriendlyFirestoreMessage("Unable to load WOWO Chat user directory."),
            )
          }
        }
      }
  }

  private fun observeExistingChats() {
    val repo = chatRepository ?: return
    if (currentUserId.isBlank()) return
    viewModelScope.launch {
      repo
        .observeUserChats(currentUserId)
        .catch { /* non-critical badge enrichment; ignore stream errors */ }
        .collect { chats ->
          val partnerIds =
            chats.mapNotNull { chat -> chat.otherParticipantId(currentUserId).takeIf { it.isNotBlank() } }.toSet()
          _uiState.update { it.copy(existingChatUserIds = partnerIds) }
        }
    }
  }

  private fun filterDiscoverableProfiles(
    profiles: List<PublicProfile>,
    query: String,
  ): List<PublicProfile> {
    val trimmed = query.trim().lowercase()
    if (trimmed.isEmpty()) return profiles
    return profiles.filter { profile ->
      profile.name.lowercase().contains(trimmed) ||
        profile.nameLower.lowercase().contains(trimmed) ||
        profile.about.lowercase().contains(trimmed) ||
        profile.uid.lowercase().contains(trimmed)
    }
  }

  override fun onCleared() {
    super.onCleared()
    discoverableJob?.cancel()
  }

  private companion object {
    const val TAG = "ContactsVM"
  }
}
