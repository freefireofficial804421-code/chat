package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class DeletedMessagesStore(
  context: Context,
) {
  private val appContext = context.applicationContext
  private val stateByKey = mutableMapOf<String, MutableStateFlow<Set<String>>>()

  private fun prefsForUser(uid: String): SharedPreferences =
    appContext.getSharedPreferences("wowo_deleted_for_me_$uid", Context.MODE_PRIVATE)

  private fun flowFor(uid: String, chatId: String): MutableStateFlow<Set<String>> {
    val compositeKey = "$uid|$chatId"
    return synchronized(this) {
      stateByKey.getOrPut(compositeKey) {
        val stored = prefsForUser(uid).getStringSet(chatId, emptySet())?.toSet().orEmpty()
        MutableStateFlow(stored)
      }
    }
  }

  fun observeDeletedIds(currentUserId: String, chatId: String): Flow<Set<String>> =
    flowFor(currentUserId, chatId).map { it }

  fun getDeletedIds(currentUserId: String, chatId: String): Set<String> =
    flowFor(currentUserId, chatId).value

  fun markDeletedForMe(currentUserId: String, chatId: String, messageId: String) {
    if (messageId.isBlank()) return
    val flow = flowFor(currentUserId, chatId)
    val updated = flow.value + messageId
    prefsForUser(currentUserId).edit().putStringSet(chatId, updated).apply()
    flow.value = updated
  }
}
