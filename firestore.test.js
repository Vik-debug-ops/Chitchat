const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");
const { serverTimestamp } = require("firebase/firestore");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE = "alice_uid_1";
const BOB = "bob_uid_2";
const CAROL = "carol_uid_3";
const CHAT_AB = "alice_uid_1_bob_uid_2";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

const pastDate = (offsetMs = 5000) => new Date(Date.now() - offsetMs);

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE).get());
  await assertFails(unauth.collection("public_profiles").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("chats").where("memberUids", "array-contains", ALICE).get());
  await assertFails(unauth.collection("statuses").where("active", "==", true).get());
  await assertFails(
    unauth.collection("users").doc(ALICE).collection("calls").doc("call_1").get()
  );
});

test("Private user profile is strictly isolated to owner (PII protection)", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(2000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).set({
      userId: ALICE,
      displayName: "Alice Sharma",
      email: "alice@example.com",
      about: "Hey there! I am using ChitChat.",
      avatarColor: "#008069",
      createdAt: now,
      updatedAt: now,
    })
  );

  // The explicit display-name onboarding flag is part of the validated private profile.
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      nameSetupComplete: false,
      updatedAt: pastDate(700),
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      nameSetupComplete: true,
      updatedAt: pastDate(600),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      nameSetupComplete: "yes",
      updatedAt: pastDate(550),
    })
  );

  // Owner can read and update own private profile
  await assertSucceeds(aliceDb.collection("users").doc(ALICE).get());
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      about: "Busy building apps",
      updatedAt: pastDate(500),
    })
  );

  // Privacy preferences are owner-writable and validated.
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).update({
      lastSeenVisibility: "NOBODY",
      readReceiptsEnabled: false,
      disappearingMessagesEnabled: true,
      appLockEnabled: false,
      updatedAt: pastDate(400),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      lastSeenVisibility: "PUBLIC",
      updatedAt: pastDate(300),
    })
  );

  // Public read-receipt preference is owner-writable and validated.
  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE).set({
      userId: ALICE,
      displayName: "Alice Sharma",
      about: "Hey there! I am using ChitChat.",
      avatarColor: "#008069",
      discoverable: true,
      online: true,
      readReceiptsEnabled: false,
      lastSeenVisibility: "CONTACTS",
      lastSeenAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("public_profiles").doc(ALICE).update({
      readReceiptsEnabled: true,
      updatedAt: pastDate(500),
    })
  );

  // Existing message payloads may optionally carry a server-validated expiry timestamp.
  const chatRef = aliceDb.collection("chats").doc(CHAT_AB);
  const expiryChatTimestamp = pastDate(1000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("chats").doc(CHAT_AB).set({
      memberUids: [ALICE, BOB],
      memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
      memberColors: { [ALICE]: "#008069", [BOB]: "#008069" },
      chatType: "DIRECT",
      createdBy: ALICE,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageType: "TEXT",
      lastMessageAt: expiryChatTimestamp,
      unreadCounts: { [ALICE]: 0, [BOB]: 0 },
      createdAt: expiryChatTimestamp,
      updatedAt: expiryChatTimestamp,
    });
  });
  await assertSucceeds(
    chatRef.collection("messages").doc("expiring_message_1").set({
      chatId: CHAT_AB,
      senderId: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "This message expires",
      messageType: "TEXT",
      readBy: [ALICE],
      edited: false,
      deleted: false,
      expiresAt: new Date(Date.now() + 86400000),
      createdAt: expiryChatTimestamp,
      updatedAt: expiryChatTimestamp,
    })
  );

  // Another user CANNOT read or update Alice's private profile (email PII!)
  await assertFails(bobDb.collection("users").doc(ALICE).get());
  await assertFails(bobDb.collection("users").doc(ALICE).update({ about: "Hacked" }));

  // Reject ghost field & immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      createdAt: pastDate(100),
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE).update({
      isAdmin: true,
      updatedAt: pastDate(100),
    })
  );
});

test("Directory profiles are public-safe while legacy public profiles are owner-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(3000);

  await assertSucceeds(aliceDb.collection("directory_profiles").doc(ALICE).set({
    userId: ALICE,
    displayName: "Alice",
    about: "Available",
    avatarColor: "#008069",
    discoverable: true,
    updatedAt: serverTimestamp(),
  }));
  await assertSucceeds(
    bobDb.collection("directory_profiles").where("discoverable", "==", true).get()
  );
  await assertFails(
    bobDb.collection("directory_profiles").doc(ALICE).update({ online: true, updatedAt: serverTimestamp() })
  );

  await assertSucceeds(aliceDb.collection("public_profiles").doc(ALICE).set({
    userId: ALICE,
    displayName: "Alice",
    about: "Available",
    avatarColor: "#008069",
    discoverable: true,
    online: true,
    lastSeenVisibility: "NOBODY",
    lastSeenAt: now,
    updatedAt: now,
  }));
  await assertFails(bobDb.collection("public_profiles").doc(ALICE).get());
  await assertFails(bobDb.collection("public_profiles").where("discoverable", "==", true).get());
});

test("Chats and messages enforce participant isolation, replies, edits, and reactions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const now = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).set({
      memberUids: [ALICE, BOB],
      memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
      memberColors: { [ALICE]: "#008069", [BOB]: "#1E88E5" },
      chatType: "DIRECT",
      createdBy: ALICE,
      lastMessageText: "",
      lastMessageSenderId: ALICE,
      lastMessageType: "TEXT",
      lastMessageAt: now,
      unreadCounts: { [ALICE]: 0, [BOB]: 0 },
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered chats query works for Alice & Bob, unfiltered fails, Carol cannot read
  await assertSucceeds(
    bobDb.collection("chats").where("memberUids", "array-contains", BOB).get()
  );
  await assertFails(bobDb.collection("chats").get());
  await assertFails(carolDb.collection("chats").doc(CHAT_AB).get());

  // Alice sends a message
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").set({
      chatId: CHAT_AB,
      senderId: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "Namaste Bob!",
      messageType: "TEXT",
      readBy: [ALICE],
      edited: false,
      deleted: false,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update chat preview
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).update({
      lastMessageText: "Namaste Bob!",
      lastMessageSenderId: ALICE,
      lastMessageType: "TEXT",
      lastMessageAt: pastDate(2000),
      unreadCounts: { [ALICE]: 0, [BOB]: 1 },
      updatedAt: pastDate(2000),
    })
  );

  // Media messages are allowed only with bounded, well-formed attachment metadata.
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_media").set({
      chatId: CHAT_AB,
      senderId: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "photo.jpg",
      messageType: "MEDIA",
      mediaPath: CHAT_AB + "/" + ALICE + "/file-photo.jpg",
      mediaName: "photo.jpg",
      mediaMimeType: "image/jpeg",
      mediaSize: 1024,
      readBy: [ALICE],
      edited: false,
      deleted: false,
      createdAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );

  await assertFails(
    aliceDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_media_oversize").set({
      chatId: CHAT_AB,
      senderId: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "large.jpg",
      messageType: "MEDIA",
      mediaPath: CHAT_AB + "/" + ALICE + "/large.jpg",
      mediaName: "large.jpg",
      mediaMimeType: "image/jpeg",
      mediaSize: 52428801,
      readBy: [ALICE],
      edited: false,
      deleted: false,
      createdAt: pastDate(1500),
      updatedAt: pastDate(1500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).update({
      lastMessageText: "photo.jpg",
      lastMessageSenderId: ALICE,
      lastMessageType: "MEDIA",
      lastMessageAt: pastDate(1000),
      unreadCounts: { [ALICE]: 0, [BOB]: 1 },
      updatedAt: pastDate(1000),
    })
  );

  // Per-user hide and clear markers must remain valid chat updates.
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).update({
      hiddenFor: [ALICE],
      clearedAt: { [ALICE]: pastDate(800) },
      unreadCounts: { [ALICE]: 0, [BOB]: 1 },
      updatedAt: pastDate(800),
    })
  );

  // Carol cannot list Alice/Bob messages via unfiltered query, spoofed filter, or direct get
  await assertFails(
    carolDb.collection("chats").doc(CHAT_AB).collection("messages").get()
  );
  await assertFails(
    carolDb.collection("chats").doc(CHAT_AB).collection("messages")
      .where("memberUids", "array-contains", ALICE).get()
  );
  await assertFails(
    carolDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").get()
  );
  await assertFails(
    carolDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_x").set({
      chatId: CHAT_AB,
      senderId: CAROL,
      senderName: "Carol",
      memberUids: [ALICE, BOB, CAROL],
      text: "Sneaking in",
      messageType: "TEXT",
      readBy: [CAROL],
      edited: false,
      deleted: false,
      createdAt: pastDate(1000),
      updatedAt: pastDate(1000),
    })
  );

  // Bob can react and mark read, CANNOT edit Alice's text
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").update({
      reactions: { [BOB]: "❤️" },
      readBy: [ALICE, BOB],
      updatedAt: pastDate(500),
    })
  );

  // A participant may hide a message only for their own account.
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").update({
      deletedFor: [BOB],
      updatedAt: pastDate(400),
    })
  );
  await assertFails(
    bobDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").update({
      text: "Tampered",
      edited: true,
      updatedAt: pastDate(500),
    })
  );

  // Alice can edit her own message
  await assertSucceeds(
    aliceDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_1").update({
      text: "Namaste Bob! Kaise ho?",
      edited: true,
      updatedAt: pastDate(300),
    })
  );

  // Matching memberUids query succeeds for Bob
  await assertSucceeds(
    bobDb.collection("chats").doc(CHAT_AB).collection("messages")
      .where("memberUids", "array-contains", BOB).get()
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("chats").doc(CHAT_AB).collection("messages").doc("msg_future").set({
      chatId: CHAT_AB,
      senderId: ALICE,
      senderName: "Alice",
      memberUids: [ALICE, BOB],
      text: "From future",
      messageType: "TEXT",
      readBy: [ALICE],
      edited: false,
      deleted: false,
      createdAt: new Date(Date.now() + 120000),
      updatedAt: new Date(Date.now() + 120000),
    })
  );
});

test("Statuses support active feed, viewer tracking, and author-only edits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(2000);

  await assertSucceeds(
    aliceDb.collection("statuses").doc("st_1").set({
      userId: ALICE,
      authorName: "Alice",
      authorAvatarColor: "#008069",
      caption: "Chai time!",
      bgStyle: "EMERALD",
      viewerUids: [],
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(bobDb.collection("statuses").where("active", "==", true).get());
  await assertFails(bobDb.collection("statuses").get());

  // Bob can mark viewed, cannot edit caption
  await assertSucceeds(
    bobDb.collection("statuses").doc("st_1").update({
      viewerUids: [BOB],
      updatedAt: pastDate(500),
    })
  );
  await assertFails(
    bobDb.collection("statuses").doc("st_1").update({
      caption: "Spoofed!",
      updatedAt: pastDate(500),
    })
  );
  // Bob cannot delete Alice's status
  await assertFails(bobDb.collection("statuses").doc("st_1").delete());
});

test("Call logs are strictly owner-scoped", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE).collection("calls").doc("call_1").set({
      peerId: BOB,
      peerName: "Bob",
      peerAvatarColor: "#1E88E5",
      callType: "VOICE",
      direction: "OUTGOING",
      durationSeconds: 42,
      createdAt: pastDate(1000),
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE).collection("calls").get());
  await assertFails(bobDb.collection("users").doc(ALICE).collection("calls").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE).collection("calls").doc("call_2").set({
      peerId: ALICE,
      peerName: "Alice",
      peerAvatarColor: "#008069",
      callType: "VIDEO",
      direction: "INCOMING",
      durationSeconds: 10,
      createdAt: pastDate(1000),
    })
  );
});

test("WebRTC call signaling is restricted to caller and callee", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const callRef = aliceDb.collection("calls").doc("call_alice_bob");

  await assertSucceeds(callRef.set({
    callerId: ALICE,
    calleeId: BOB,
    callType: "VIDEO",
    status: "ringing",
    offerSdp: "offer-sdp-test",
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  }));

  // Only the intended callee can discover the ringing call.
  await assertSucceeds(
    bobDb.collection("calls")
      .where("calleeId", "==", BOB)
      .where("status", "==", "ringing").get()
  );
  await assertFails(carolDb.collection("calls").doc("call_alice_bob").get());
  await assertFails(
    carolDb.collection("calls").where("calleeId", "==", BOB).get()
  );

  // Callee accepts and publishes the answer.
  await assertSucceeds(
    bobDb.collection("calls").doc("call_alice_bob").update({
      status: "accepted",
      answerSdp: "answer-sdp-test",
      updatedAt: serverTimestamp(),
    })
  );

  // ICE candidates are shared only with call participants.
  await assertSucceeds(
    bobDb.collection("calls").doc("call_alice_bob")
      .collection("calleeCandidates").doc("candidate_1").set({
        candidate: "candidate:test",
        sdpMid: "0",
        sdpMLineIndex: 0,
        createdAt: serverTimestamp(),
      })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_alice_bob")
      .collection("calleeCandidates").get()
  );
  await assertFails(
    carolDb.collection("calls").doc("call_alice_bob")
      .collection("calleeCandidates").get()
  );
  await assertFails(
    carolDb.collection("calls").doc("call_alice_bob")
      .collection("callerCandidates").doc("spoofed").set({
        candidate: "candidate:spoofed",
        sdpMid: "0",
        sdpMLineIndex: 0,
        createdAt: serverTimestamp(),
      })
  );

  // Either participant can end an active call, but outsiders cannot.
  await assertFails(
    carolDb.collection("calls").doc("call_alice_bob").update({
      status: "ended",
      endedBy: CAROL,
      updatedAt: serverTimestamp(),
    })
  );
  await assertSucceeds(
    aliceDb.collection("calls").doc("call_alice_bob").update({
      status: "ended",
      endedBy: ALICE,
      updatedAt: serverTimestamp(),
    })
  );
});


test("Removed group members cannot read existing message history", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const groupId = "group_alice_bob";

  // Simulate the state after the admin removed Bob from the parent group.
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const adminDb = context.firestore();
    await adminDb.collection("chats").doc(groupId).set({
      memberUids: [ALICE],
      memberNames: { [ALICE]: "Alice" },
      memberColors: { [ALICE]: "#008069" },
      chatType: "GROUP",
      groupTitle: "Private group",
      createdBy: ALICE,
      lastMessageText: "Secret history",
      lastMessageSenderId: ALICE,
      lastMessageType: "TEXT",
      unreadCounts: { [ALICE]: 0 },
      createdAt: pastDate(5000),
      updatedAt: pastDate(1000),
    });
    await adminDb.collection("chats").doc(groupId)
      .collection("messages").doc("old_message").set({
        chatId: groupId,
        senderId: ALICE,
        memberUids: [ALICE, BOB],
        text: "This must no longer be visible to Bob.",
      });
  });

  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId)
      .collection("messages").doc("old_message").get()
  );
  await assertFails(
    bobDb.collection("chats").doc(groupId)
      .collection("messages").doc("old_message").get()
  );
  await assertFails(
    bobDb.collection("chats").doc(groupId)
      .collection("messages")
      .where("memberUids", "array-contains", BOB)
      .get()
  );
});


test("Group creator can delete messages from every member without Cloud Functions", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const now = pastDate(1000);
  const groupId = "group_delete_free";

  await assertSucceeds(aliceDb.collection("chats").doc(groupId).set({
    memberUids: [ALICE, BOB],
    memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
    memberColors: { [ALICE]: "#008069", [BOB]: "#1E88E5" },
    chatType: "GROUP",
    groupTitle: "Delete test",
    createdBy: ALICE,
    lastMessageText: "",
    lastMessageSenderId: "",
    lastMessageType: "TEXT",
    lastMessageAt: now,
    unreadCounts: { [ALICE]: 0, [BOB]: 0 },
    createdAt: now,
    updatedAt: now,
  }));

  const messages = aliceDb.collection("chats").doc(groupId).collection("messages");
  const bobMessages = bobDb.collection("chats").doc(groupId).collection("messages");
  await assertSucceeds(bobMessages.doc("bob_message").set({
    chatId: groupId,
    senderId: BOB,
    senderName: "Bob",
    memberUids: [ALICE, BOB],
    text: "Member message",
    messageType: "TEXT",
    readBy: [BOB],
    edited: false,
    deleted: false,
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(messages.doc("alice_message").set({
    chatId: groupId,
    senderId: ALICE,
    senderName: "Alice",
    memberUids: [ALICE, BOB],
    text: "Creator message",
    messageType: "TEXT",
    readBy: [ALICE],
    edited: false,
    deleted: false,
    createdAt: now,
    updatedAt: now,
  }));

  await assertFails(bobDb.collection("chats").doc(groupId)
    .collection("messages").doc("alice_message").delete());
  await assertSucceeds(messages.doc("bob_message").delete());
});

test("Chat members can clean up expired messages but cannot delete unexpired messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const chatId = "expiry_cleanup_chat";
  const now = pastDate(5000);
  const chatRef = aliceDb.collection("chats").doc(chatId);

  await assertSucceeds(chatRef.set({
    memberUids: [ALICE, BOB],
    memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
    memberColors: { [ALICE]: "#008069", [BOB]: "#1E88E5" },
    chatType: "DIRECT",
    createdBy: ALICE,
    lastMessageText: "",
    lastMessageSenderId: "",
    lastMessageType: "TEXT",
    lastMessageAt: now,
    unreadCounts: { [ALICE]: 0, [BOB]: 0 },
    createdAt: now,
    updatedAt: now,
  }));

  const aliceMessages = chatRef.collection("messages");
  await assertSucceeds(aliceMessages.doc("expired_by_alice").set({
    chatId,
    senderId: ALICE,
    senderName: "Alice",
    memberUids: [ALICE, BOB],
    text: "Expired",
    messageType: "TEXT",
    readBy: [ALICE],
    edited: false,
    deleted: false,
    expiresAt: pastDate(1000),
    createdAt: now,
    updatedAt: now,
  }));
  await assertSucceeds(aliceMessages.doc("not_expired").set({
    chatId,
    senderId: ALICE,
    senderName: "Alice",
    memberUids: [ALICE, BOB],
    text: "Still visible",
    messageType: "TEXT",
    readBy: [ALICE],
    edited: false,
    deleted: false,
    expiresAt: new Date(Date.now() + 60000),
    createdAt: now,
    updatedAt: now,
  }));

  const bobMessages = bobDb.collection("chats").doc(chatId).collection("messages");
  await assertSucceeds(bobMessages.doc("expired_by_alice").delete());
  await assertFails(bobMessages.doc("not_expired").delete());
});

test("Presence visibility follows Everyone, Contacts, and Nobody settings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const now = pastDate(1000);

  await assertSucceeds(aliceDb.collection("user_presence").doc(ALICE).set({
    userId: ALICE,
    online: true,
    lastSeenVisibility: "CONTACTS",
    lastSeenAt: now,
    updatedAt: serverTimestamp(),
  }));
  await assertFails(carolDb.collection("user_presence").doc(ALICE).get());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("chats").doc(CHAT_AB).set({
      memberUids: [ALICE, BOB],
      memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
      memberColors: { [ALICE]: "#008069", [BOB]: "#008069" },
      chatType: "DIRECT",
      createdBy: ALICE,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageType: "TEXT",
      lastMessageAt: now,
      unreadCounts: { [ALICE]: 0, [BOB]: 0 },
      createdAt: now,
      updatedAt: now,
    });
  });
  await assertSucceeds(bobDb.collection("user_presence").doc(ALICE).get());
  await assertSucceeds(aliceDb.collection("user_presence").doc(ALICE).update({
    lastSeenVisibility: "NOBODY",
    updatedAt: serverTimestamp(),
  }));
  await assertFails(bobDb.collection("user_presence").doc(ALICE).get());
  await assertSucceeds(aliceDb.collection("user_presence").doc(ALICE).update({
    lastSeenVisibility: "EVERYONE",
    updatedAt: serverTimestamp(),
  }));
  await assertSucceeds(carolDb.collection("user_presence").doc(ALICE).get());
});

test("Read-receipt preferences are visible only to direct chat peers", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL).firestore();
  const now = pastDate(1000);

  await assertSucceeds(aliceDb.collection("user_receipt_preferences").doc(ALICE).set({
    userId: ALICE,
    readReceiptsEnabled: false,
    updatedAt: serverTimestamp(),
  }));
  await assertFails(carolDb.collection("user_receipt_preferences").doc(ALICE).get());

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("chats").doc(CHAT_AB).set({
      memberUids: [ALICE, BOB],
      memberNames: { [ALICE]: "Alice", [BOB]: "Bob" },
      memberColors: { [ALICE]: "#008069", [BOB]: "#008069" },
      chatType: "DIRECT",
      createdBy: ALICE,
      lastMessageText: "",
      lastMessageSenderId: "",
      lastMessageType: "TEXT",
      lastMessageAt: now,
      unreadCounts: { [ALICE]: 0, [BOB]: 0 },
      createdAt: now,
      updatedAt: now,
    });
  });
  await assertSucceeds(bobDb.collection("user_receipt_preferences").doc(ALICE).get());
});

test("Web pairing sessions can only be linked and revoked by their owner", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE).firestore();
  const bobDb = testEnv.authenticatedContext(BOB).firestore();
  const sessionId = "a".repeat(64);
  const now = new Date();
  const expiresAt = new Date(Date.now() + 60_000);

  await assertSucceeds(aliceDb.collection("web_pairing").doc(sessionId).set({
    uid: ALICE,
    status: "pending",
    createdAt: serverTimestamp(),
    expiresAt,
    browserLabel: "Chrome on Android"
  }));

  await assertSucceeds(
    aliceDb.collection("web_pairing").where("uid", "==", ALICE).where("status", "==", "pending").get()
  );
  await assertFails(
    bobDb.collection("web_pairing").where("uid", "==", ALICE).get()
  );

  await assertSucceeds(aliceDb.collection("web_pairing").doc(sessionId).update({
    status: "linked",
    linkedAt: serverTimestamp(),
    deviceLabel: "Android device"
  }));

  await assertFails(bobDb.collection("web_pairing").doc(sessionId).update({
    status: "revoked",
    revokedAt: serverTimestamp()
  }));

  await assertSucceeds(aliceDb.collection("web_pairing").doc(sessionId).update({
    status: "revoked",
    revokedAt: serverTimestamp()
  }));

  await assertSucceeds(
    aliceDb.collection("web_pairing").where("uid", "==", ALICE).where("status", "==", "linked").get()
  );
});
