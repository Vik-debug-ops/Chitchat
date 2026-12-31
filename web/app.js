import { initializeApp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-app.js";
import { getAuth, signInWithCustomToken, onAuthStateChanged, signOut } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-auth.js";
import { getFirestore, collection, query, where, onSnapshot, doc, addDoc, updateDoc, serverTimestamp } from "https://www.gstatic.com/firebasejs/11.6.0/firebase-firestore.js";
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

const $ = (id) => document.getElementById(id);
let activeUser = null;
let stopLinkedSession = null;
let stopLinkedActivity = null;
let activeChat = null;
let stopChats = null;
let stopMessages = null;
let chatCache = [];
let activeQrSession = null;
let qrPollTimer = null;
let qrLoginStarting = false;
const WEB_LOGIN_ENDPOINT = "https://ndwmkmyhlozirclcuule.supabase.co/functions/v1/chitchat-web-login";
const SUPABASE_PUBLIC_KEY = "sb_publishable_lIW163RzKnd70VEKp6MNOg_VOTSKyYT";

$("refresh-login-qr").addEventListener("click", () => beginQrLogin(true));
$("sign-out").addEventListener("click", () => signOut(auth));
$("composer").addEventListener("submit", sendMessage);
function syncViewport(){const v=window.visualViewport;document.documentElement.style.setProperty("--visual-height",(v?.height||window.innerHeight)+"px");document.documentElement.style.setProperty("--keyboard-inset",Math.max(0,window.innerHeight-(v?.height||window.innerHeight)-(v?.offsetTop||0))+"px");}
window.visualViewport?.addEventListener("resize",syncViewport);window.visualViewport?.addEventListener("scroll",syncViewport);window.addEventListener("resize",syncViewport);syncViewport();

onAuthStateChanged(auth, (user) => {
  activeUser = user;
  stopLinkedSession?.();
  stopLinkedSession = null;
  stopLinkedActivity?.();
  stopLinkedActivity = null;
  $("login").classList.toggle("hidden", !!user);
  $("workspace").classList.toggle("hidden", !user);
  if (!user) {
    stopChats?.(); stopMessages?.();
    stopChats = stopMessages = null;
    activeChat = null; chatCache = [];
    $("chat-list").replaceChildren();
    $("messages").replaceChildren();
    $("chat-panel").classList.add("hidden");
    $("welcome").classList.remove("hidden");
    beginQrLogin();
    return;
  }
  const pendingSessionId = sessionStorage.getItem("chitchat-pending-web-session");
  if (pendingSessionId) {
    localStorage.setItem("chitchat-linked-session-" + user.uid, pendingSessionId);
    sessionStorage.removeItem("chitchat-pending-web-session");
  }
  const linkedSessionId = localStorage.getItem("chitchat-linked-session-" + user.uid);
  if (!linkedSessionId || !/^[a-f0-9]{64}$/.test(linkedSessionId)) {
    signOut(auth).catch(showError);
    return;
  }
  $("account-email").textContent = user.email || user.displayName || "Signed in";
  observeChats(user.uid);
  stopLinkedActivity = trackLinkedActivity(linkedSessionId);
  stopLinkedSession = onSnapshot(doc(db, "web_pairing", linkedSessionId), snapshot => {
    if (!snapshot.exists() || snapshot.data()?.uid !== user.uid || snapshot.data()?.status !== "linked") {
      localStorage.removeItem("chitchat-linked-session-" + user.uid);
      signOut(auth).catch(showError);
    }
  }, showError);
});

function trackLinkedActivity(sessionId) {
  const sessionRef = doc(db, "web_pairing", sessionId);
  const touch = () => {
    if (document.visibilityState !== "visible" || !auth.currentUser) return;
    updateDoc(sessionRef, { lastActiveAt: serverTimestamp() })
      .catch(error => console.warn("ChitChat Web activity update:", error));
  };
  touch();
  const timer = setInterval(touch, 60_000);
  document.addEventListener("visibilitychange", touch);
  window.addEventListener("focus", touch);
  return () => {
    clearInterval(timer);
    document.removeEventListener("visibilitychange", touch);
    window.removeEventListener("focus", touch);
  };
}

async function loginRequest(body) {
  const response = await fetch(WEB_LOGIN_ENDPOINT, {
    method: "POST",
    headers: { "Content-Type": "application/json", "apikey": SUPABASE_PUBLIC_KEY },
    body: JSON.stringify(body)
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.error || "QR login service is unavailable.");
  return data;
}
async function beginQrLogin(force = false) {
  if (activeUser || qrLoginStarting || (!force && activeQrSession)) return;
  qrLoginStarting = true;
  clearTimeout(qrPollTimer);
  activeQrSession = null;
  $("login-error").textContent = "";
  $("login-status").textContent = "Preparing secure login code…";
  $("refresh-login-qr").disabled = true;
  try {
    const session = await loginRequest({ action: "create-session" });
    activeQrSession = session;
    await QRCode.toCanvas($("login-qr"), "chitchat://web-login?session=" + session.sessionId,
      { width: 176, margin: 1, errorCorrectionLevel: "M" });
    $("login-status").textContent = "Scan this code with ChitChat on your phone.";
    const expiresAt = Date.parse(session.expiresAt);
    const poll = async () => {
      if (!activeQrSession || activeQrSession.sessionId !== session.sessionId) return;
      if (Date.now() >= expiresAt) {
        $("login-status").textContent = "QR expired. Tap Refresh QR code.";
        activeQrSession = null;
        return;
      }
      try {
        const result = await loginRequest({ action: "poll-session", sessionId: session.sessionId, pollSecret: session.pollSecret });
        if (result.status === "approved" && result.customToken) {
          $("login-status").textContent = "Phone approved. Signing you in…";
          sessionStorage.setItem("chitchat-pending-web-session", session.sessionId);
          activeQrSession = null;
          await signInWithCustomToken(auth, result.customToken);
          return;
        }
      } catch (error) {
        $("login-error").textContent = error.message || "QR login failed.";
        $("login-status").textContent = "Refresh the QR code to try again.";
        activeQrSession = null;
        return;
      }
      $("login-status").textContent = "Waiting for you to scan and approve on your phone…";
      qrPollTimer = setTimeout(poll, 1800);
    };
    qrPollTimer = setTimeout(poll, 1800);
  } catch (error) {
    $("login-error").textContent = error.message || "Could not prepare QR login.";
    $("login-status").textContent = "QR login is temporarily unavailable.";
  } finally {
    qrLoginStarting = false;
    $("refresh-login-qr").disabled = false;
  }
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
