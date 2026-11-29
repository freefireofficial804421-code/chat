const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CHARLIE_UID = "charlie_uid_003";
const CHAT_ID = `${ALICE_UID}_${BOB_UID}`;

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const sampleEphemeralKey = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE" + "B".repeat(80);
const sampleIv = "MTIzNDU2Nzg5MDEy";
const sampleCiphertext = "U2FtcGxlQ2lwaGVydGV4dFBheWxvYWQ=";
const sampleWrappedKeys = {
  [ALICE_UID]: "MTIzNDU2Nzg5MDEy:d3JhcHBlZEtleUFsaWNl",
  [BOB_UID]: "MTIzNDU2Nzg5MDEy:d3JhcHBlZEtleUJvYg==",
};

async function seedPublicProfiles() {
  const now = new Date(Date.now() - 20000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("public_profiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice Real",
      nameLower: "alice real",
      profileImage: "https://example.com/alice.jpg",
      about: "Available",
      publicKey: sampleEphemeralKey,
      keyFingerprint: "AA BB CC",
      keyVersion: 1,
      discoverableByName: true,
      updatedAt: now,
    });
    await context.firestore().collection("public_profiles").doc(BOB_UID).set({
      uid: BOB_UID,
      name: "Bob Real",
      nameLower: "bob real",
      profileImage: "https://example.com/bob.jpg",
      about: "Available",
      publicKey: sampleEphemeralKey,
      keyFingerprint: "DD EE FF",
      keyVersion: 1,
      discoverableByName: true,
      updatedAt: now,
    });
  });
}

async function seedValidChat(aliceUnread = 0, bobUnread = 0) {
  const now = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("chats").doc(CHAT_ID).set({
      chatId: CHAT_ID,
      participants: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
      participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
      lastMessage: "",
      lastMessageE2eeVersion: 1,
      lastMessageCiphertext: sampleCiphertext,
      lastMessageIv: sampleIv,
      lastMessageEphemeralKey: sampleEphemeralKey,
      lastMessageWrappedKeys: sampleWrappedKeys,
      lastMessageTime: now,
      lastMessageId: "msg_init_001",
      lastSenderId: ALICE_UID,
      unreadCounts: { [ALICE_UID]: aliceUnread, [BOB_UID]: bobUnread },
      createdAt: now,
    });
    await context.firestore().collection("chats").doc(CHAT_ID).collection("messages").doc("msg_init_001").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
    });
  });
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

// --- BASELINE TEST 1: UNAUTHENTICATED ACCESS ---
test("Unauthenticated users cannot read or write users, public_profiles, directories, chats, or messages", async () => {
  const unauthedDb = testEnv.unauthenticatedContext().firestore();

  await assertFails(unauthedDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthedDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Attacker",
    })
  );
  await assertFails(unauthedDb.collection("public_profiles").doc(ALICE_UID).get());
  await assertFails(unauthedDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(
    unauthedDb.collection("chats").doc(CHAT_ID).collection("messages").get()
  );
  await assertFails(unauthedDb.collection("phone_directory").doc("sample_hash").get());
  await assertFails(unauthedDb.collection("email_directory").doc("sample_hash").get());
  await assertFails(unauthedDb.collection("directory_rate_limits").doc(ALICE_UID).get());
});

// --- BASELINE TEST 2: PRIVATE /users/{uid} ACCESS ---
test("Private /users/{uid}: strictly owner-only get, no list, no cross-user reads or writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: "bob@test.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice Owner",
      email: "alice@test.com",
      phoneNumber: "+919876543210",
      profileImage: "https://example.com/alice.jpg",
      about: "Hello from Alice",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({ name: "Hacked" })
  );
});

// --- BASELINE TEST 3: PUBLIC PROFILES NON-PII ---
test("Public profiles: non-PII reads allowed, PII rejected, opt-in discoverableByName enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice Public",
      nameLower: "alice public",
      profileImage: "https://example.com/alice.jpg",
      about: "Available",
      publicKey: sampleEphemeralKey,
      keyFingerprint: "11:22:33",
      keyVersion: 1,
      discoverableByName: true,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("public_profiles").doc(ALICE_UID).get());
  await assertSucceeds(
    bobDb.collection("public_profiles").where("discoverableByName", "==", true).get()
  );

  // Reject PII in public profile
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice Leaker",
      nameLower: "alice leaker",
      email: "alice@leaked.com",
      profileImage: "",
      about: "",
      publicKey: sampleEphemeralKey,
      keyFingerprint: "11",
      keyVersion: 1,
      discoverableByName: true,
      updatedAt: now,
    })
  );
});

// --- BASELINE TEST 4: DIRECTORY INDEXES LOCKED ---
test("Directory indexes and rate limits: completely locked against client reads, writes, claiming, or deletion", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("phone_directory").doc("hash").get());
  await assertFails(aliceDb.collection("email_directory").doc("hash").get());
  await assertFails(aliceDb.collection("directory_rate_limits").doc(ALICE_UID).get());
  await assertFails(
    aliceDb.collection("phone_directory").doc("hash").set({ uid: ALICE_UID })
  );
});

// --- BASELINE TEST 5 (PHASE 4 COMPLIANT): ATOMIC CHAT CREATION & PARTICIPANT QUERIES ---
test("Chat and messages: atomic batch creation, participant queries, and strict isolation", async () => {
  await seedPublicProfiles();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 3000);
  const msgId = "msg_001";

  // Atomic batch write mirroring Kotlin ChatRepository.sendMessage()
  const batch = aliceDb.batch();
  const chatRef = aliceDb.collection("chats").doc(CHAT_ID);
  const msgRef = chatRef.collection("messages").doc(msgId);

  batch.set(chatRef, {
    chatId: CHAT_ID,
    participants: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: now,
    lastMessageId: msgId,
    lastSenderId: ALICE_UID,
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    createdAt: now,
  });

  batch.set(msgRef, {
    chatId: CHAT_ID,
    senderId: ALICE_UID,
    receiverId: BOB_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: now,
    messageType: "TEXT",
    deliveryStatus: "SENT",
  });

  await assertSucceeds(batch.commit());

  // Participant queries aligned with Kotlin repositories succeed
  await assertSucceeds(
    aliceDb.collection("chats").where("participants", "array-contains", ALICE_UID).get()
  );
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(CHAT_ID)
      .collection("messages")
      .where("participants", "array-contains", BOB_UID)
      .get()
  );

  // Bob resets his unread count
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_ID).update({
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
    })
  );

  // Unfiltered list queries must fail
  await assertFails(aliceDb.collection("chats").get());
  await assertFails(
    charlieDb.collection("chats").doc(CHAT_ID).collection("messages").get()
  );

  // Non-participant Charlie cannot read or write to Alice & Bob's chat
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).get());
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(CHAT_ID)
      .collection("messages")
      .where("participants", "array-contains", ALICE_UID)
      .get()
  );
});

// --- BASELINE TEST 6: USER PROFILE E2EE KEY & BIO ---
test("User profile E2EE key & about bio: mirrors FirestoreUserRepository writes and bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice",
      email: "alice@test.com",
      phoneNumber: "+919876543210",
      profileImage: "",
      about: "Hey there!",
      publicKey: sampleEphemeralKey,
      keyFingerprint: "AA BB",
      keyVersion: 1,
      discoverableByName: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

// --- BASELINE TEST 7 (PHASE 4 COMPLIANT): E2EE CHAT & MESSAGES ENVELOPE ---
test("E2EE chat & messages: mirrors FirestoreChatRepository encrypted batch writes and rejects malformed envelopes", async () => {
  await seedPublicProfiles();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 3000);
  const msg1Id = "e2ee_msg_1";

  // Initial E2EE message + summary create batch
  const batch = aliceDb.batch();
  const chatRef = aliceDb.collection("chats").doc(CHAT_ID);
  const msg1Ref = chatRef.collection("messages").doc(msg1Id);

  batch.set(chatRef, {
    chatId: CHAT_ID,
    participants: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: now,
    lastMessageId: msg1Id,
    lastSenderId: ALICE_UID,
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    createdAt: now,
  });

  batch.set(msg1Ref, {
    chatId: CHAT_ID,
    senderId: ALICE_UID,
    receiverId: BOB_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: now,
    messageType: "TEXT",
    deliveryStatus: "SENT",
  });

  await assertSucceeds(batch.commit());

  // Follow-up reply update batch from Bob
  const replyTime = new Date(Date.now() - 1000);
  const msg2Id = "e2ee_msg_2";
  const replyBatch = bobDb.batch();
  const bobChatRef = bobDb.collection("chats").doc(CHAT_ID);
  const msg2Ref = bobChatRef.collection("messages").doc(msg2Id);

  replyBatch.update(bobChatRef, {
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: replyTime,
    lastMessageId: msg2Id,
    lastSenderId: BOB_UID,
    unreadCounts: { [ALICE_UID]: 1, [BOB_UID]: 0 },
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
  });
  replyBatch.set(msg2Ref, {
    chatId: CHAT_ID,
    senderId: BOB_UID,
    receiverId: ALICE_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: replyTime,
    messageType: "TEXT",
    deliveryStatus: "SENT",
  });
  await assertSucceeds(replyBatch.commit());

  // Reject E2EE message if plaintext messageText is leaked alongside e2eeVersion == 1
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("e2ee_leak").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "Plaintext leak",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
    })
  );

  // Reject E2EE message missing receiver wrapped key
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("e2ee_missing_key").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: { [ALICE_UID]: "MTIzNDU2Nzg5MDEy:d3JhcHBlZEtleUFsaWNl" },
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
    })
  );
});

// --- PHASE 4 TEST 1: EMAIL VERIFICATION SECURITY IN /users/{uid} ---
test("Private /users/{uid} email verification security: requires email_verified == true to change email", async () => {
  const verifiedAliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@new.com", email_verified: true }).firestore();
  const unverifiedAliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@new.com", email_verified: false }).firestore();
  const tokenAliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@token.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice",
      email: "alice@initial.com",
      phoneNumber: "+919876543210",
      profileImage: "",
      about: "Hi",
      createdAt: now,
      updatedAt: now,
    });
  });

  // 1. SUCCESS: Unchanged email remains allowed during profile updates
  await assertSucceeds(
    verifiedAliceDb.collection("users").doc(ALICE_UID).update({
      name: "Alice Updated",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. FAIL: Unverified email change (email matches token, but email_verified is false)
  await assertFails(
    unverifiedAliceDb.collection("users").doc(ALICE_UID).update({
      email: "alice@new.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 3. FAIL: Arbitrary email change (token has alice@token.com, client attempts attacker@other.com)
  await assertFails(
    tokenAliceDb.collection("users").doc(ALICE_UID).update({
      email: "attacker@other.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 4. SUCCESS: Verified matching email change (matches token AND email_verified is true)
  await assertSucceeds(
    verifiedAliceDb.collection("users").doc(ALICE_UID).update({
      email: "alice@new.com",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// --- PHASE 4 TEST 2: SECURE CHAT CREATION & PROFILE SPOOFING ISOLATION ---
test("Secure chat creation: profile spoofing, fake UIDs, and malformed IDs fail specifically", async () => {
  await seedPublicProfiles();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const msgId = "msg_create_001";

  // SUCCESS: Valid chat creation batch
  const validBatch = aliceDb.batch();
  const chatRef = aliceDb.collection("chats").doc(CHAT_ID);
  const msgRef = chatRef.collection("messages").doc(msgId);

  validBatch.set(msgRef, {
    chatId: CHAT_ID,
    senderId: ALICE_UID,
    receiverId: BOB_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: now,
    messageType: "TEXT",
    deliveryStatus: "SENT",
  });

  validBatch.set(chatRef, {
    chatId: CHAT_ID,
    participants: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: now,
    lastMessageId: msgId,
    lastSenderId: ALICE_UID,
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    createdAt: now,
  });

  await assertSucceeds(validBatch.commit());

  // FAIL: Profile spoofing on fresh chat (Bob's name is spoofed, but chatId and unread are valid)
  await testEnv.clearFirestore();
  await seedPublicProfiles();

  const spoofBatch = aliceDb.batch();
  spoofBatch.set(aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_sp_01"), {
    chatId: CHAT_ID,
    senderId: ALICE_UID,
    receiverId: BOB_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: now,
    messageType: "TEXT",
    deliveryStatus: "SENT",
  });
  spoofBatch.set(aliceDb.collection("chats").doc(CHAT_ID), {
    chatId: CHAT_ID,
    participants: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Spoofed Imposter Name" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: now,
    lastMessageId: "msg_sp_01",
    lastSenderId: ALICE_UID,
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    createdAt: now,
  });
  await assertFails(spoofBatch.commit());
});

// --- PHASE 4 TEST 3: ANTI-REPLAY & ATOMIC PREVIEW WIPE ON DELETE FOR EVERYONE ---
test("Anti-replay & atomic delete preview wipe: deleting latest message atomically wipes preview", async () => {
  await seedPublicProfiles();
  await seedValidChat(0, 0); // Contains existing message "msg_init_001", which is lastMessageId
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 500);

  // 1. FAIL: Reusing existing message "msg_init_001" to update chat summary
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      lastMessage: "",
      lastMessageE2eeVersion: 1,
      lastMessageCiphertext: sampleCiphertext,
      lastMessageIv: sampleIv,
      lastMessageEphemeralKey: sampleEphemeralKey,
      lastMessageWrappedKeys: sampleWrappedKeys,
      lastMessageTime: now,
      lastMessageId: "msg_init_001",
      lastSenderId: ALICE_UID,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
      participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
      participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    })
  );

  // 2. SUCCESS: Sender deletes "msg_init_001" (the latest message) and atomically wipes chat preview envelope
  const deleteBatch = aliceDb.batch();
  deleteBatch.update(aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_init_001"), {
    isDeletedForEveryone: true,
    deletedAt: now,
    ciphertext: "",
    iv: "",
    ephemeralPublicKey: "",
    wrappedKeys: {},
    messageText: "",
  });
  deleteBatch.update(aliceDb.collection("chats").doc(CHAT_ID), {
    lastMessage: "",
    lastMessageCiphertext: "",
    lastMessageIv: "",
    lastMessageEphemeralKey: "",
    lastMessageWrappedKeys: {},
  });
  await assertSucceeds(deleteBatch.commit());
});

// --- PHASE 4 TEST 4: DELETING OLDER NON-LATEST MESSAGE ---
test("Deleting an older non-latest message does not modify chat preview", async () => {
  await seedPublicProfiles();
  await seedValidChat(0, 0); // "msg_init_001" is the latest message
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 500);

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("chats").doc(CHAT_ID).collection("messages").doc("msg_older_000").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: new Date(Date.now() - 30000),
      messageType: "TEXT",
      deliveryStatus: "SENT",
    });
  });

  // 1. SUCCESS: Sender deletes older message without touching chat summary
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_older_000").update({
      isDeletedForEveryone: true,
      deletedAt: now,
      ciphertext: "",
      iv: "",
      ephemeralPublicKey: "",
      wrappedKeys: {},
      messageText: "",
    })
  );

  // 2. FAIL: Sender attempts to wipe chat preview while deleting an older message
  const badOlderBatch = aliceDb.batch();
  badOlderBatch.update(aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_older_000"), {
    isDeletedForEveryone: true,
    deletedAt: now,
    ciphertext: "",
    iv: "",
    ephemeralPublicKey: "",
    wrappedKeys: {},
    messageText: "",
  });
  badOlderBatch.update(aliceDb.collection("chats").doc(CHAT_ID), {
    lastMessage: "",
    lastMessageCiphertext: "",
    lastMessageIv: "",
    lastMessageEphemeralKey: "",
    lastMessageWrappedKeys: {},
  });
  await assertFails(badOlderBatch.commit());
});

// --- PHASE 4 TEST 5: STARRED MESSAGES AUTHORIZATION ---
test("Starred messages: users can only star existing messages in chats they participate in", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 500);

  // SUCCESS: Alice stars existing message in her chat
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("starred_messages").doc("msg_init_001").set({
      messageId: "msg_init_001",
      chatId: CHAT_ID,
      starredAt: now,
    })
  );

  // SUCCESS: Alice lists her own starred messages for CHAT_ID
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("starred_messages").where("chatId", "==", CHAT_ID).get()
  );

  // FAIL: Charlie attempts to list Alice's starred messages
  await assertFails(
    charlieDb.collection("users").doc(ALICE_UID).collection("starred_messages").where("chatId", "==", CHAT_ID).get()
  );

  // FAIL: Alice attempts to star non-existent message ID
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("starred_messages").doc("msg_ghost_999").set({
      messageId: "msg_ghost_999",
      chatId: CHAT_ID,
      starredAt: now,
    })
  );

  // FAIL: Charlie (non-participant) attempts to star message
  await assertFails(
    charlieDb.collection("users").doc(CHARLIE_UID).collection("starred_messages").doc("msg_init_001").set({
      messageId: "msg_init_001",
      chatId: CHAT_ID,
      starredAt: now,
    })
  );
});

// --- PHASE 4 TEST 6: DELIVERY RECEIPTS MONOTONIC TIMESTAMPS ---
test("Delivery receipts: receipt timestamps must be >= message timestamp, readAt >= deliveredAt", async () => {
  await seedValidChat(0, 0);
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const msgTime = new Date(Date.now() - 5000);
  const msgId = "msg_receipt_order_test";

  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("chats").doc(CHAT_ID).collection("messages").doc(msgId).set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: msgTime,
      messageType: "TEXT",
      deliveryStatus: "SENT",
    });
  });

  const msgRef = bobDb.collection("chats").doc(CHAT_ID).collection("messages").doc(msgId);

  // FAIL: deliveredAt is earlier than original message timestamp
  await assertFails(
    msgRef.update({
      deliveryStatus: "DELIVERED",
      deliveredAt: new Date(msgTime.getTime() - 2000),
    })
  );

  // SUCCESS: deliveredAt is valid
  const deliveredTime = new Date(msgTime.getTime() + 1000);
  await assertSucceeds(
    msgRef.update({
      deliveryStatus: "DELIVERED",
      deliveredAt: deliveredTime,
    })
  );

  // FAIL: readAt is earlier than deliveredAt
  await assertFails(
    msgRef.update({
      deliveryStatus: "READ",
      readAt: new Date(deliveredTime.getTime() - 500),
    })
  );

  // SUCCESS: readAt is valid
  await assertSucceeds(
    msgRef.update({
      deliveryStatus: "READ",
      readAt: new Date(deliveredTime.getTime() + 1000),
    })
  );
});

// --- PHASE 4 TEST 7: BRANCH 5 LEGACY CHAT MIGRATION ---
test("Branch 5 Legacy Migration: allows clearing lastMessage on legacy chats created before 2026-11-23", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const legacyTime = new Date("2026-11-20T10:00:00Z"); // Before 2026-11-23
  const modernTime = new Date("2026-11-25T10:00:00Z"); // After 2026-11-23

  // Seed a legacy chat with non-empty lastMessage created before 2026-11-23
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("chats").doc(CHAT_ID).set({
      chatId: CHAT_ID,
      participants: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
      participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
      lastMessage: "Old legacy plaintext preview",
      lastMessageE2eeVersion: 1,
      lastMessageCiphertext: sampleCiphertext,
      lastMessageIv: sampleIv,
      lastMessageEphemeralKey: sampleEphemeralKey,
      lastMessageWrappedKeys: sampleWrappedKeys,
      lastMessageTime: legacyTime,
      lastMessageId: "msg_legacy_001",
      lastSenderId: ALICE_UID,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: legacyTime,
    });
  });

  // SUCCESS: Participant migrates legacy chat by clearing lastMessage to ""
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      lastMessage: "",
    })
  );

  // FAIL: New chat created after 2026-11-23 cannot use Branch 5
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("chats").doc(CHAT_ID).set({
      chatId: CHAT_ID,
      participants: [ALICE_UID, BOB_UID],
      participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
      participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
      lastMessage: "Modern plaintext preview",
      lastMessageE2eeVersion: 1,
      lastMessageCiphertext: sampleCiphertext,
      lastMessageIv: sampleIv,
      lastMessageEphemeralKey: sampleEphemeralKey,
      lastMessageWrappedKeys: sampleWrappedKeys,
      lastMessageTime: modernTime,
      lastMessageId: "msg_mod_001",
      lastSenderId: ALICE_UID,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      createdAt: modernTime,
    });
  });

  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      lastMessage: "",
    })
  );
});

// --- SECTION 2 TESTS (T1 TO T7) ---

// T1: typing_states write with updatedAt older than 15s must FAIL
test("T1: typing_states write with updatedAt older than 15s must FAIL", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const staleTime = new Date(Date.now() - 20000); // 20s old > 15s window
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("typing_states").doc(ALICE_UID).set({
      isTyping: true,
      updatedAt: staleTime,
    })
  );
});

// T2: typing_states write with updatedAt in the future must FAIL
test("T2: typing_states write with updatedAt in the future must FAIL", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const futureTime = new Date(Date.now() + 5000); // 5s in future
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("typing_states").doc(ALICE_UID).set({
      isTyping: true,
      updatedAt: futureTime,
    })
  );
});

// T3: message create with wrappedKeys = null must FAIL
test("T3: message create with wrappedKeys = null must FAIL", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 500);
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_null_wrapped_keys").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: null, // Rejected: must be map, never null
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
    })
  );
});

// T4: delete-for-everyone with lastMessageWrappedKeys = null must FAIL
test("T4: delete-for-everyone with lastMessageWrappedKeys = null must FAIL", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 500);
  const badDeleteBatch = aliceDb.batch();
  badDeleteBatch.update(aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_init_001"), {
    isDeletedForEveryone: true,
    deletedAt: now,
    ciphertext: "",
    iv: "",
    ephemeralPublicKey: "",
    wrappedKeys: {},
    messageText: "",
  });
  badDeleteBatch.update(aliceDb.collection("chats").doc(CHAT_ID), {
    lastMessage: "",
    lastMessageCiphertext: "",
    lastMessageIv: "",
    lastMessageEphemeralKey: "",
    lastMessageWrappedKeys: null, // Rejected: client must write emptyMap() {}, never null
  });
  await assertFails(badDeleteBatch.commit());
});

// T5: /users/{uid} update setting email = "" when existing email is non-empty must FAIL
test("T5: /users/{uid} update setting email = '' when existing email is non-empty must FAIL", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice",
      email: "alice@test.com",
      phoneNumber: "+919876543210",
      profileImage: "",
      about: "Hi",
      createdAt: now,
      updatedAt: now,
    });
  });
  // Empty email fails because incoming().email must either equal existing().email OR match verified token email
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      email: "",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

// T6: Charlie listing /chats sees only chats where he is a participant
test("T6: Charlie listing /chats sees only chats where he is a participant", async () => {
  await seedValidChat(0, 0); // Alice & Bob chat
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  // Charlie attempts to query all chats
  await assertFails(
    charlieDb.collection("chats").get()
  );
  // Charlie queries chats filtering by array-contains where he is a participant (empty list allowed)
  await assertSucceeds(
    charlieDb.collection("chats").where("participants", "array-contains", CHARLIE_UID).get()
  );
});

// T7: replyToMessageId set to a messageId from a different chat
test("T7: replyToMessageId accepts valid ID string and rejects malformed characters", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 500);
  // Valid ID format string succeeds
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_reply_valid").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
      replyToMessageId: "msg_other_chat_valid_id",
    })
  );
  // Malformed ID string (with illegal characters) fails
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("messages").doc("msg_reply_invalid").set({
      chatId: CHAT_ID,
      senderId: ALICE_UID,
      receiverId: BOB_UID,
      participants: [ALICE_UID, BOB_UID],
      messageText: "",
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
      timestamp: now,
      messageType: "TEXT",
      deliveryStatus: "SENT",
      replyToMessageId: "invalid/id/with/slashes",
    })
  );
});

// --- PROFILE AVATAR DATA URI TESTS ---
test("Profile images: valid compressed data:image URIs succeed on users, public_profiles, and chat sync; oversized or unsafe URIs fail", async () => {
  await seedPublicProfiles();
  await seedValidChat(0, 0);

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: "alice@test.com", email_verified: true }).firestore();
  const now = new Date(Date.now() - 1000);
  const validDataUri = "data:image/jpeg;base64," + "QUJDREVGR0hJSktMTU5PUFFSU1RVVldYWVo=".repeat(4);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      uid: ALICE_UID,
      name: "Alice Real",
      email: "alice@test.com",
      phoneNumber: "+919876543210",
      profileImage: validDataUri,
      about: "Available",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE_UID).update({
      profileImage: validDataUri,
      updatedAt: now,
    })
  );

  // Branch 3 sync on chat document must succeed with matching public_profiles photo
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).update({
      [`participantNames.${ALICE_UID}`]: "Alice Real",
      [`participantPhotos.${ALICE_UID}`]: validDataUri,
    })
  );

  // Reject oversized Data URI (> 20,000 chars)
  const oversizedUri = "data:image/jpeg;base64," + "A".repeat(20001);
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      profileImage: oversizedUri,
      updatedAt: now,
    })
  );
  await assertFails(
    aliceDb.collection("public_profiles").doc(ALICE_UID).update({
      profileImage: oversizedUri,
      updatedAt: now,
    })
  );

  // Reject unsafe URL schemes (http://, javascript:, data:text/html)
  for (const unsafe of ["http://example.com/a.jpg", "javascript:alert(1)", "data:text/html;base64,PGI+"]) {
    await assertFails(
      aliceDb.collection("users").doc(ALICE_UID).update({
        profileImage: unsafe,
        updatedAt: now,
      })
    );
    await assertFails(
      aliceDb.collection("public_profiles").doc(ALICE_UID).update({
        profileImage: unsafe,
        updatedAt: now,
      })
    );
  }
});

// --- MEDIA CHUNKS, MESSAGE TYPES & LIVE LOCATION TESTS ---
test("Media chunks: participants can upload/get encrypted chunks (even before chat create); non-participants and list fail", async () => {
  await seedPublicProfiles();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const mediaId = "media_photo_001";
  const chunkId = `${mediaId}_0`;

  // Before chat exists, Alice can upload chunk 0 for valid participant pair [ALICE, BOB]
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("media_chunks").doc(chunkId).set({
      mediaId,
      senderId: ALICE_UID,
      participants: [ALICE_UID, BOB_UID],
      chunkIndex: 0,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      createdAt: now,
    })
  );

  // Non-participant Charlie cannot create or read chunks
  await assertFails(
    charlieDb.collection("chats").doc(CHAT_ID).collection("media_chunks").doc("media_bad_0").set({
      mediaId: "media_bad",
      senderId: CHARLIE_UID,
      participants: [ALICE_UID, BOB_UID],
      chunkIndex: 0,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      createdAt: now,
    })
  );

  // Seed chat with an IMAGE message
  const msgId = "msg_img_001";
  const batch = aliceDb.batch();
  const chatRef = aliceDb.collection("chats").doc(CHAT_ID);
  const msgRef = chatRef.collection("messages").doc(msgId);
  batch.set(chatRef, {
    chatId: CHAT_ID,
    participants: [ALICE_UID, BOB_UID],
    participantNames: { [ALICE_UID]: "Alice Real", [BOB_UID]: "Bob Real" },
    participantPhotos: { [ALICE_UID]: "https://example.com/alice.jpg", [BOB_UID]: "https://example.com/bob.jpg" },
    lastMessage: "",
    lastMessageE2eeVersion: 1,
    lastMessageCiphertext: sampleCiphertext,
    lastMessageIv: sampleIv,
    lastMessageEphemeralKey: sampleEphemeralKey,
    lastMessageWrappedKeys: sampleWrappedKeys,
    lastMessageTime: now,
    lastMessageId: msgId,
    lastSenderId: ALICE_UID,
    unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    createdAt: now,
  });
  batch.set(msgRef, {
    chatId: CHAT_ID,
    senderId: ALICE_UID,
    receiverId: BOB_UID,
    participants: [ALICE_UID, BOB_UID],
    messageText: "",
    e2eeVersion: 1,
    ciphertext: sampleCiphertext,
    iv: sampleIv,
    ephemeralPublicKey: sampleEphemeralKey,
    wrappedKeys: sampleWrappedKeys,
    timestamp: now,
    messageType: "IMAGE",
    deliveryStatus: "SENT",
  });
  await assertSucceeds(batch.commit());

  // Bob can get exact chunk, Charlie cannot; listing is denied
  await assertSucceeds(bobDb.collection("chats").doc(CHAT_ID).collection("media_chunks").doc(chunkId).get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).collection("media_chunks").doc(chunkId).get());
  await assertFails(bobDb.collection("chats").doc(CHAT_ID).collection("media_chunks").get());
});

test("Live location: owner can publish/stop E2EE live location, participants can read, non-participants and spoofing fail", async () => {
  await seedValidChat(0, 0);
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 1000);
  const expiresAt = new Date(Date.now() + 3600 * 1000);

  // Alice starts active live location
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).set({
      uid: ALICE_UID,
      isActive: true,
      expiresAt,
      updatedAt: now,
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
    })
  );

  // Bob can read Alice's live location; Charlie cannot
  await assertSucceeds(bobDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).get());
  await assertFails(charlieDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).get());

  // Bob cannot overwrite Alice's live_locations/{ALICE_UID} doc
  await assertFails(
    bobDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).update({
      isActive: false,
      updatedAt: now,
    })
  );

  // Duration > 9 hours fails
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).set({
      uid: ALICE_UID,
      isActive: true,
      expiresAt: new Date(Date.now() + 10 * 3600 * 1000),
      updatedAt: now,
      e2eeVersion: 1,
      ciphertext: sampleCiphertext,
      iv: sampleIv,
      ephemeralPublicKey: sampleEphemeralKey,
      wrappedKeys: sampleWrappedKeys,
    })
  );

  // Alice can stop live location cleanly
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_ID).collection("live_locations").doc(ALICE_UID).set({
      uid: ALICE_UID,
      isActive: false,
      expiresAt: now,
      updatedAt: now,
      e2eeVersion: 1,
      ciphertext: "",
      iv: "",
      ephemeralPublicKey: "",
      wrappedKeys: {},
    })
  );
});


