package com.example.domain.util

object ChatIdGenerator {
  fun generate(uidA: String, uidB: String): String {
    val first = uidA.trim()
    val second = uidB.trim()
    require(first.isNotEmpty() && second.isNotEmpty()) { "Participant UIDs must not be blank" }
    require(first != second) { "Cannot create a chat with the same user" }
    return sortedParticipants(first, second).joinToString("_")
  }

  fun sortedParticipants(uidA: String, uidB: String): List<String> =
    listOf(uidA.trim(), uidB.trim()).sorted()
}
