package com.example.di

import android.content.Context
import com.example.R
import com.example.data.auth.FirebaseAuthRepository
import com.example.data.contacts.DeviceContactsReader
import com.example.data.crypto.AndroidKeyStoreIdentityKeyStore
import com.example.data.crypto.IdentityKeyStore
import com.example.data.directory.CloudFunctionsDirectoryService
import com.example.data.directory.DirectoryService
import com.example.data.firestore.FirestoreChatRepository
import com.example.data.firestore.FirestoreUserRepository
import com.example.data.local.DeletedMessagesStore
import com.example.data.location.LiveLocationManager
import com.example.domain.repository.AuthRepository
import com.example.domain.repository.ChatRepository
import com.example.domain.repository.UserRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class AppContainer(context: Context) {
  val appContext: Context = context.applicationContext

  val auth: FirebaseAuth = Firebase.auth

  // Mandatory custom named Firestore database instance from firebase_applet_config.xml
  val firestore: FirebaseFirestore =
    FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))

  val identityKeyStore: IdentityKeyStore = AndroidKeyStoreIdentityKeyStore(appContext)

  val deletedMessagesStore: DeletedMessagesStore = DeletedMessagesStore(appContext)

  val deviceContactsReader: DeviceContactsReader = DeviceContactsReader(appContext)

  val directoryService: DirectoryService = CloudFunctionsDirectoryService(appContext, auth)

  val userRepository: UserRepository =
    FirestoreUserRepository(firestore, auth, identityKeyStore)

  val authRepository: AuthRepository =
    FirebaseAuthRepository(auth, userRepository, directoryService)

  val chatRepository: ChatRepository =
    FirestoreChatRepository(firestore, auth, identityKeyStore, deletedMessagesStore)

  val liveLocationManager: LiveLocationManager =
    LiveLocationManager(appContext, chatRepository)
}
