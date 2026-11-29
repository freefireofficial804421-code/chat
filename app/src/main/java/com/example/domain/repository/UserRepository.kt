package com.example.domain.repository

import com.example.domain.model.AuthUser
import com.example.domain.model.PublicProfile
import com.example.domain.model.UserProfile
import kotlinx.coroutines.flow.Flow

interface UserRepository {
  suspend fun ensureUserProfile(authUser: AuthUser, fallbackName: String? = null): Result<Unit>

  fun observeCurrentUser(uid: String): Flow<UserProfile?>

  fun observePublicProfile(uid: String): Flow<PublicProfile?>

  suspend fun getUserById(uid: String): Result<UserProfile?>

  suspend fun getPublicProfile(uid: String): Result<PublicProfile?>

  fun observeDiscoverableProfiles(currentUserId: String): Flow<List<PublicProfile>>

  suspend fun searchDiscoverableProfiles(
    currentUserId: String,
    nameQuery: String,
  ): Result<List<PublicProfile>>

  suspend fun updateProfileName(uid: String, newName: String): Result<Unit>

  suspend fun updateProfileAbout(uid: String, newAbout: String): Result<Unit>

  suspend fun updateProfileImage(uid: String, imageDataUri: String): Result<Unit>

  suspend fun updateDiscoverableByName(uid: String, discoverable: Boolean): Result<Unit>
}
