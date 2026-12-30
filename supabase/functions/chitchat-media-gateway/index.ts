import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, jwtVerify } from "npm:jose@5";

const FIREBASE_PROJECT_ID = "chitchat-4b3c4";
const BUCKET = "chitchat-media";
const PROFILE_BUCKET = "chitchat-profile-images";
const STATUS_BUCKET = "chitchat-status-media";
const STATUS_MAX_BYTES = 30 * 1024 * 1024;
const statusTypes = new Set(["image/jpeg","image/png","image/webp","image/gif","video/mp4","video/quicktime","video/3gpp"]);
const PROFILE_MAX_BYTES = 5 * 1024 * 1024;
const profileTypes = new Set(["image/jpeg", "image/png", "image/webp"]);
const MAX_BYTES = 50 * 1024 * 1024;
const jwks = createRemoteJWKSet(new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"));
const allowedTypes = new Set([
  "image/jpeg", "image/png", "image/webp", "image/gif",
  "video/mp4", "video/quicktime", "video/3gpp",
  "audio/mp4", "audio/aac", "audio/3gpp",
  "application/pdf", "text/plain", "application/msword",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  "application/vnd.ms-excel",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  "application/vnd.ms-powerpoint",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation"
]);
const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json"
};
function reply(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), { status, headers: corsHeaders });
}
function safeName(input: string): string {
  const cleaned = input.normalize("NFKC").replace(/[^a-zA-Z0-9._-]/g, "_").slice(-100);
  return cleaned || "attachment";
}
async function authenticate(req: Request): Promise<{ uid: string; token: string }> {
  const match = (req.headers.get("Authorization") ?? "").match(/^Bearer\s+(.+)$/i);
  if (!match) throw new Error("Missing Firebase sign-in token");
  const token = match[1];
  const verified = await jwtVerify(token, jwks, {
    issuer: "https://securetoken.google.com/" + FIREBASE_PROJECT_ID,
    audience: FIREBASE_PROJECT_ID,
    algorithms: ["RS256"]
  });
  const uid = verified.payload.sub;
  if (typeof uid !== "string" || !uid) throw new Error("Invalid Firebase user");
  return { uid, token };
}
async function checkMember(chatId: string, uid: string, token: string) {
  if (!/^[a-zA-Z0-9_-]{1,128}$/.test(chatId)) throw new Error("Invalid chat");
  const url = "https://firestore.googleapis.com/v1/projects/" + FIREBASE_PROJECT_ID +
    "/databases/(default)/documents/chats/" + encodeURIComponent(chatId);
  const result = await fetch(url, { headers: { Authorization: "Bearer " + token } });
  if (!result.ok) throw new Error("Chat membership could not be verified");
  const doc = await result.json();
  const members = doc?.fields?.memberUids?.arrayValue?.values ?? [];
  if (!Array.isArray(members) || !members.some((v: any) => v?.stringValue === uid)) {
    throw new Error("You are not a member of this chat");
  }
}
Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  try {
    const auth = await authenticate(req);
    const body = await req.json();
    const action = body?.action;
    const url = Deno.env.get("SUPABASE_URL");
    const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!url || !key) throw new Error("Storage service is not configured");
    const admin = createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });

    // Profile photos are public profile assets, but only the authenticated owner
    // can create an upload path for their own UID.
    if (action === "create-profile-upload") {
      const filename = safeName(String(body?.filename ?? "profile-photo"));
      const contentType = String(body?.contentType ?? "");
      const size = Number(body?.size ?? 0);
      if (!profileTypes.has(contentType)) return reply(415, { error: "Choose a JPG, PNG or WEBP image" });
      if (!Number.isSafeInteger(size) || size <= 0 || size > PROFILE_MAX_BYTES) {
        return reply(413, { error: "Profile photo must be 5 MB or smaller" });
      }
      const objectPath = auth.uid + "/" + crypto.randomUUID() + "-" + filename;
      const created = await admin.storage.from(PROFILE_BUCKET).createSignedUploadUrl(objectPath, { upsert: false });
      if (created.error || !created.data) throw new Error(created.error?.message ?? "Could not create profile photo upload link");
      const publicUrl = admin.storage.from(PROFILE_BUCKET).getPublicUrl(objectPath).data.publicUrl;
      return reply(200, { path: objectPath, signedUrl: created.data.signedUrl, publicUrl, bucket: PROFILE_BUCKET });
    }

    if (action === "create-status-upload") {
      const filename = safeName(String(body?.filename ?? "status-media"));
      const contentType = String(body?.contentType ?? "");
      const size = Number(body?.size ?? 0);
      if (!statusTypes.has(contentType)) return reply(415, { error: "Choose an image or MP4/MOV video" });
      if (!Number.isSafeInteger(size) || size <= 0 || size > STATUS_MAX_BYTES) {
        return reply(413, { error: "Status media must be 30 MB or smaller" });
      }
      const objectPath = auth.uid + "/" + crypto.randomUUID() + "-" + filename;
      const created = await admin.storage.from(STATUS_BUCKET).createSignedUploadUrl(objectPath, { upsert: false });
      if (created.error || !created.data) throw new Error(created.error?.message ?? "Could not create status upload link");
      const publicUrl = admin.storage.from(STATUS_BUCKET).getPublicUrl(objectPath).data.publicUrl;
      return reply(200, { path: objectPath, signedUrl: created.data.signedUrl, publicUrl, bucket: STATUS_BUCKET });
    }

    const chatId = String(body?.chatId ?? "");
    await checkMember(chatId, auth.uid, auth.token);

    if (action === "create-upload") {
      const filename = safeName(String(body?.filename ?? "attachment"));
      const contentType = String(body?.contentType ?? "application/octet-stream");
      const size = Number(body?.size ?? 0);
      if (!allowedTypes.has(contentType)) return reply(415, { error: "This file type is not supported" });
      if (!Number.isSafeInteger(size) || size <= 0 || size > MAX_BYTES) {
        return reply(413, { error: "File must be between 1 byte and 50 MB" });
      }
      const objectPath = chatId + "/" + auth.uid + "/" + crypto.randomUUID() + "-" + filename;
      const created = await admin.storage.from(BUCKET).createSignedUploadUrl(objectPath, { upsert: false });
      if (created.error || !created.data) throw new Error(created.error?.message ?? "Could not create upload link");
      return reply(200, { path: objectPath, token: created.data.token, signedUrl: created.data.signedUrl, bucket: BUCKET });
    }
    if (action === "create-download") {
      const objectPath = String(body?.path ?? "");
      if (!objectPath.startsWith(chatId + "/")) return reply(400, { error: "Invalid media path" });
      const created = await admin.storage.from(BUCKET).createSignedUrl(objectPath, 900);
      if (created.error || !created.data) throw new Error(created.error?.message ?? "Could not create download link");
      return reply(200, { signedUrl: created.data.signedUrl, expiresIn: 900 });
    }
    if (action === "delete-upload") {
      const objectPath = String(body?.path ?? "");
      if (!objectPath.startsWith(chatId + "/" + auth.uid + "/")) {
        return reply(403, { error: "You can only clean up your own unreferenced uploads" });
      }
      if (objectPath.length > 500) return reply(400, { error: "Invalid media path" });
      const removed = await admin.storage.from(BUCKET).remove([objectPath]);
      if (removed.error) throw new Error(removed.error.message);
      return reply(200, { deleted: true });
    }
    return reply(400, { error: "Unknown action" });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Request failed";
    const status = /token|sign-in/i.test(message) ? 401 : /member|chat/i.test(message) ? 403 : 400;
    return reply(status, { error: message });
  }
});