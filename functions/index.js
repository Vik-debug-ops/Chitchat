const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { initializeApp } = require("firebase-admin/app");
const { getFirestore, Timestamp } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const logger = require("firebase-functions/logger");

initializeApp();

exports.sendIncomingCallPush = onDocumentCreated(
  {
    document: "calls/{callId}",
    region: "asia-south1",
    retry: true,
  },
  async (event) => {
    const call = event.data && event.data.data();
    const callId = event.params.callId;
    if (!call || call.status !== "ringing") return;

    const callerId = call.callerId;
    const calleeId = call.calleeId;
    const callType = call.callType;
    if (
      typeof callerId !== "string" || !callerId ||
      typeof calleeId !== "string" || !calleeId ||
      callerId === calleeId ||
      !["VOICE", "VIDEO"].includes(callType)
    ) {
      logger.warn("Ignoring malformed incoming call document", { callId });
      return;
    }

    const db = getFirestore();
    const [tokensSnapshot, callerSnapshot] = await Promise.all([
      db.collection("users").doc(calleeId).collection("fcmTokens").get(),
      db.collection("directory_profiles").doc(callerId).get(),
    ]);
    const tokens = [...new Set(tokensSnapshot.docs
      .map((doc) => doc.get("token"))
      .filter((token) => typeof token === "string" && token.length > 0))];

    if (tokens.length === 0) {
      logger.info("No registered FCM tokens for call recipient", { callId, calleeId });
      return;
    }

    const callerName = callerSnapshot.exists
      ? (callerSnapshot.get("displayName") || "ChitChat user")
      : "ChitChat user";
    const messaging = getMessaging();
    let sent = 0;
    let failed = 0;

    for (let offset = 0; offset < tokens.length; offset += 500) {
      const batch = tokens.slice(offset, offset + 500);
      const response = await messaging.sendEachForMulticast({
        tokens: batch,
        data: {
          type: "incoming_call",
          callId,
          callerId,
          callerName: String(callerName).slice(0, 80),
          callType,
        },
        android: {
          priority: "high",
          ttl: 60 * 1000,
          collapseKey: `call-${callId}`,
        },
      });
      sent += response.successCount;
      failed += response.failureCount;

      const staleTokenIds = [];
      response.responses.forEach((result, index) => {
        const code = result.error && result.error.code;
        if (
          code === "messaging/registration-token-not-registered" ||
          code === "messaging/invalid-registration-token"
        ) {
          staleTokenIds.push(batch[index]);
        }
      });
      if (staleTokenIds.length) {
        const staleDocs = await db.collection("users").doc(calleeId)
          .collection("fcmTokens").get();
        const staleSet = new Set(staleTokenIds);
        const deletions = staleDocs.docs
          .filter((doc) => staleSet.has(doc.get("token")))
          .map((doc) => doc.ref.delete());
        await Promise.all(deletions);
      }
    }

    logger.info("Incoming call push dispatch finished", { callId, sent, failed });
  }
);

const { onCall, HttpsError } = require("firebase-functions/v2/https");

// Creator-only deletion with Admin SDK recursive deletion of nested messages.
exports.deleteGroup = onCall({ region: "asia-south1" }, async (request) => {
  const uid = request.auth && request.auth.uid;
  if (!uid) throw new HttpsError("unauthenticated", "Sign in to delete this group.");
  const chatId = typeof request.data?.chatId === "string" ? request.data.chatId : "";
  if (!/^[A-Za-z0-9_-]{1,128}$/.test(chatId)) throw new HttpsError("invalid-argument", "Invalid group identifier.");
  const db = getFirestore();
  const groupRef = db.collection("chats").doc(chatId);
  const snapshot = await groupRef.get();
  if (!snapshot.exists) throw new HttpsError("not-found", "This group no longer exists.");
  if (snapshot.get("chatType") !== "GROUP") throw new HttpsError("failed-precondition", "Only groups can be deleted here.");
  if (snapshot.get("createdBy") !== uid) throw new HttpsError("permission-denied", "Only the group creator can delete this group.");
  await db.recursiveDelete(groupRef);
  logger.info("Group and nested messages deleted", { chatId, actor: uid });
  return { deleted: true };
});

 
// Remove messages whose sender enabled the 24-hour disappearing-message option.
exports.purgeExpiredMessages = onSchedule(
  { schedule: "every 60 minutes", timeZone: "UTC", region: "asia-south1" },
  async () => {
    const db = getFirestore();
    const expired = await db.collectionGroup("messages")
      .where("expiresAt", "<=", Timestamp.now())
      .limit(500)
      .get();
    if (expired.empty) return;
    const batch = db.batch();
    expired.docs.forEach((doc) => batch.delete(doc.ref));
    await batch.commit();
    logger.info("Expired messages purged", { deleted: expired.size });
  }
);
