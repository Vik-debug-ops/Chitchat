import { initializeApp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js";
import { getAuth, GoogleAuthProvider, signInWithPopup, onAuthStateChanged, signOut } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js";
import { getFirestore, collection, query, where, onSnapshot, doc, addDoc, setDoc, updateDoc, serverTimestamp, Timestamp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js";
import QRCode from "https://cdn.jsdelivr.net/npm/qrcode@1.5.4/+esm";

const firebaseConfig = {
  apiKey: "AIzaSyDH1BrfNBZWTePhFnBv66s8cpOX0XruZcg",
  authDomain: "chitchat-4b3c4.firebaseapp.com",
  projectId: "chitchat-4b3c4",
  storageBucket: "chitchat-4b3c4.firebasestorage.app",
  messagingSenderId: "114578930396",
};
const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);
const provider = new GoogleAuthProvider();
provider.setCustomParameters({ prompt: "select_account" });

const $ = (id) => document.getElementById(id);
let activeUser = null;
let activeChat = null;
let stopChats = null;
let stopMessages = null;
let chatCache = [];

$("sign-in").addEventListener("click", async () => {
  $("login-error").textContent = "";
  $("sign-in").disabled = true;
  try { await signInWithPopup(auth, provider); }
  catch (error) { $("login-error").textContent = friendlyError(error); }
  finally { $("sign-in").disabled = false; }
});
$("sign-out").addEventListener("click", () => signOut(auth));
$("show-link").addEventListener("click", createPairingQr);
$("composer").addEventListener("submit", sendMessage);
function syncViewport(){const v=window.visualViewport;document.documentElement.style.setProperty("--visual-height",(v?.height||window.innerHeight)+"px");document.documentElement.style.setProperty("--keyboard-inset",Math.max(0,window.innerHeight-(v?.height||window.innerHeight)-(v?.offsetTop||0))+"px");}
window.visualViewport?.addEventListener("resize",syncViewport);window.visualViewport?.addEventListener("scroll",syncViewport);window.addEventListener("resize",syncViewport);syncViewport();

onAuthStateChanged(auth, (user) => {
  activeUser = user;
  stopLinkedSession?.();
  stopLinkedSession = null;
  $("login").classList.toggle("hidden", !!user);
  $("workspace").classList.toggle("hidden", !user);
  if (!user) {
    stopChats?.(); stopMessages?.(); stopPairing?.(); clearTimeout(pairingTimer);
    stopChats = stopMessages = null;
    activeChat = null; chatCache = [];
    $("chat-list").replaceChildren();
    $("messages").replaceChildren();
    $("chat-panel").classList.add("hidden");
    $("welcome").classList.remove("hidden");
    return;
  }
  $("account-email").textContent = user.email || user.displayName || "Signed in";
  observeChats(user.uid);
  const linkedSessionId = localStorage.getItem("chitchat-linked-session-" + user.uid);
  if (linkedSessionId && /^[a-f0-9]{64}$/.test(linkedSessionId)) {
    stopLinkedSession = onSnapshot(doc(db, "web_pairing", linkedSessionId), snapshot => {
      if (!snapshot.exists() || snapshot.data()?.uid !== user.uid || snapshot.data()?.status !== "linked") {
        localStorage.removeItem("chitchat-linked-session-" + user.uid);
        signOut(auth).catch(showError);
      }
    }, showError);
  }
});

let stopPairing = null;
let stopLinkedSession = null;
let pairingTimer = null;
async function createPairingQr() {
  if (!activeUser) return;
  stopPairing?.();
  clearTimeout(pairingTimer);
  const sessionId = Array.from(
    crypto.getRandomValues(new Uint8Array(32)),
    value => value.toString(16).padStart(2, "0")
  ).join("");
  await setDoc(doc(db, "web_pairing", sessionId), {
    uid: activeUser.uid,
    status: "pending",
    createdAt: serverTimestamp(),
    expiresAt: Timestamp.fromMillis(Date.now() + 120000),
    browserLabel: (navigator.userAgent || "Browser").slice(0, 120)
  });
  const payload = "chitchat://link?session=" + sessionId + "&uid=" + activeUser.uid;
  const modal = document.createElement("div");
  modal.className = "qr-backdrop";
  modal.innerHTML = '<section class="qr-card" role="dialog" aria-modal="true" aria-labelledby="qr-title"><button class="qr-close" aria-label="Close">×</button><div class="qr-brand">C</div><h2 id="qr-title">Link a device</h2><p>Open ChitChat on your phone, go to Profile and scan this code.</p><div class="qr-frame"><canvas id="pair-qr"></canvas></div><strong id="pair-status" aria-live="polite">Waiting for phone approval…</strong><small>This code expires in 2 minutes. Keep it private.</small></section>';
  document.body.append(modal);
  modal.querySelector(".qr-close").addEventListener("click", () => {
    stopPairing?.();
    stopPairing = null;
    clearTimeout(pairingTimer);
    modal.remove();
  });
  await QRCode.toCanvas(modal.querySelector("#pair-qr"), payload, { width: 176, margin: 1, errorCorrectionLevel: "M" });
  stopPairing = onSnapshot(doc(db, "web_pairing", sessionId), snapshot => {
    if (snapshot.data()?.status === "linked") {
      localStorage.setItem("chitchat-linked-session-" + activeUser.uid, sessionId);
      stopLinkedSession?.();
      stopLinkedSession = onSnapshot(doc(db, "web_pairing", sessionId), linkedSnapshot => {
        if (!linkedSnapshot.exists() || linkedSnapshot.data()?.status !== "linked") {
          localStorage.removeItem("chitchat-linked-session-" + activeUser.uid);
          signOut(auth).catch(showError);
        }
      }, showError);
      modal.querySelector("#pair-status").textContent = "Phone linked successfully.";
      modal.querySelector("small").textContent = "This browser is now linked to your ChitChat account.";
      clearTimeout(pairingTimer);
    }
  }, showError);
  pairingTimer = setTimeout(() => {
    modal.querySelector("#pair-status").textContent = "QR expired. Close and create a new code.";
    stopPairing?.();
    stopPairing = null;
  }, 120000);
}
function observeChats(uid) {
  stopChats?.();
  const q = query(collection(db, "chats"), where("memberUids", "array-contains", uid));
  stopChats = onSnapshot(q, (snapshot) => {
    chatCache = snapshot.docs.map(d => ({ id: d.id, ...d.data() }))
      .filter(c => !(c.hiddenFor || []).includes(uid))
      .sort((a,b) => (b.lastMessageAt?.toMillis?.() || 0) - (a.lastMessageAt?.toMillis?.() || 0));
    renderChats();
  }, (error) => showError(error));
}
function chatName(chat) {
  if (chat.chatType === "GROUP") return chat.groupTitle || "Group";
  const other = (chat.memberUids || []).find(id => id !== activeUser.uid);
  return chat.memberNames?.[other] || (other === activeUser.uid ? "You" : "ChitChat contact");
}
function renderChats() {
  const list = $("chat-list"); list.replaceChildren();
  if (!chatCache.length) {
    const empty = document.createElement("p"); empty.className = "chat-preview";
    empty.style.padding = "16px"; empty.textContent = "No conversations yet. Start a chat in the Android app.";
    list.append(empty); return;
  }
  chatCache.forEach(chat => {
    const button = document.createElement("button"); button.className = "chat-item" + (activeChat?.id === chat.id ? " active" : "");
    const avatar = document.createElement("div"); avatar.className = "avatar"; avatar.textContent = chatName(chat).trim().slice(0,1).toUpperCase();
    const meta = document.createElement("div"); meta.className = "chat-meta";
    const name = document.createElement("div"); name.className = "chat-name"; name.textContent = chatName(chat);
    const preview = document.createElement("div"); preview.className = "chat-preview"; preview.textContent = chat.lastMessageText || "No messages yet";
    meta.append(name, preview); button.append(avatar, meta);
    button.addEventListener("click", () => openChat(chat)); list.append(button);
  });
}
function openChat(chat) {
  activeChat = chat; renderChats();
  $("welcome").classList.add("hidden"); $("chat-panel").classList.remove("hidden");
  $("chat-title").textContent = chatName(chat);
  stopMessages?.();
  const q = query(collection(db, "chats", chat.id, "messages"), where("memberUids", "array-contains", activeUser.uid));
  stopMessages = onSnapshot(q, (snapshot) => {
    const messages = snapshot.docs.map(d => ({ id:d.id, ...d.data() }))
      .filter(m => !(m.deletedFor || []).includes(activeUser.uid))
      .sort((a, b) => (a.createdAt?.toMillis?.() || 0) - (b.createdAt?.toMillis?.() || 0));
    renderMessages(messages);
  }, showError);
}
function renderMessages(messages) {
  const box = $("messages"); box.replaceChildren();
  for (const message of messages) {
    const bubble = document.createElement("div");
    bubble.className = "bubble" + (message.senderId === activeUser.uid ? " mine" : "");
    bubble.textContent = message.deleted ? "This message was deleted" : (message.text || (message.messageType === "MEDIA" ? "Media attachment. Open ChitChat on Android to view." : ""));
    const time = document.createElement("small");
    const date = message.createdAt?.toDate?.();
    time.textContent = date ? date.toLocaleTimeString([], {hour:"2-digit",minute:"2-digit"}) : " ";
    bubble.append(time); box.append(bubble);
  }
  box.scrollTo({ top: box.scrollHeight, behavior: "smooth" });
}
async function sendMessage(event) {
  event.preventDefault();
  const text = $("message-input").value.trim();
  if (!text || !activeChat || !activeUser) return;
  const button = $("composer").querySelector("button");
  button.disabled = true;
  try {
    const messageRef = await addDoc(collection(db, "chats", activeChat.id, "messages"), {
      chatId: activeChat.id, senderId: activeUser.uid,
      senderName: activeUser.displayName || activeUser.email || "ChitChat User",
      memberUids: activeChat.memberUids, text, messageType: "TEXT",
      readBy: [activeUser.uid], edited: false, deleted: false,
      createdAt: serverTimestamp(), updatedAt: serverTimestamp()
    });
    const unread = {...(activeChat.unreadCounts || {})};
    for (const memberId of activeChat.memberUids) if (memberId !== activeUser.uid) unread[memberId] = (unread[memberId] || 0) + 1;
    unread[activeUser.uid] = 0;
    await updateDoc(doc(db, "chats", activeChat.id), {
      lastMessageText: text.slice(0,500), lastMessageSenderId: activeUser.uid,
      lastMessageType: "TEXT", lastMessageAt: serverTimestamp(),
      unreadCounts: unread, updatedAt: serverTimestamp()
    });
    $("message-input").value = "";
  } catch (error) { showError(error); }
  finally { button.disabled = false; }
}
function friendlyError(error) {
  if (error?.code === "auth/unauthorized-domain") return "This website domain is not yet authorized in Firebase Authentication.";
  if (error?.code === "auth/popup-blocked") return "Allow pop-ups for this site and try again.";
  return error?.message || "Something went wrong. Please try again.";
}
function showError(error) {
  console.error("ChitChat Web:", error);
  alert(friendlyError(error));
}
