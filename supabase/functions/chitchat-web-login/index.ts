import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { createRemoteJWKSet, importPKCS8, jwtVerify, SignJWT } from "npm:jose@5";

const FIREBASE_PROJECT_ID = "chitchat-4b3c4";
const FIREBASE_AUDIENCE = "https://identitytoolkit.googleapis.com/google.identity.identitytoolkit.v1.IdentityToolkit";
const jwks = createRemoteJWKSet(new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"));
const cors = { "Access-Control-Allow-Origin": "https://vik-debug-ops.github.io", "Access-Control-Allow-Headers": "authorization, apikey, content-type", "Access-Control-Allow-Methods": "POST, OPTIONS", "Vary": "Origin", "Content-Type": "application/json" };
const reply = (status: number, body: Record<string, unknown>) => new Response(JSON.stringify(body), { status, headers: cors });
const randomHex = (bytes: number) => Array.from(crypto.getRandomValues(new Uint8Array(bytes)), b => b.toString(16).padStart(2, "0")).join("");
async function hash(value: string) {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value));
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, "0")).join("");
}
function adminClient() {
  const url = Deno.env.get("SUPABASE_URL"), key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) throw new Error("Login service is not configured");
  return createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
}
async function verifyFirebase(req: Request): Promise<string> {
  const match = (req.headers.get("Authorization") ?? "").match(/^Bearer\s+(.+)$/i);
  if (!match) throw new Error("Missing phone sign-in token");
  const verified = await jwtVerify(match[1], jwks, { issuer: "https://securetoken.google.com/" + FIREBASE_PROJECT_ID, audience: FIREBASE_PROJECT_ID, algorithms: ["RS256"] });
  const uid = verified.payload.sub;
  if (typeof uid !== "string" || !uid) throw new Error("Invalid Firebase user");
  return uid;
}
async function customToken(uid: string) {
  const raw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!raw) throw new Error("Firebase service account key is not configured in Supabase secrets");
  const account = JSON.parse(raw);
  if (!account.client_email || !account.private_key) throw new Error("Firebase service account JSON is invalid");
  const key = await importPKCS8(account.private_key, "RS256");
  return await new SignJWT({ uid }).setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(account.client_email).setSubject(account.client_email).setAudience(FIREBASE_AUDIENCE)
    .setIssuedAt().setExpirationTime("1h").sign(key);
}
Deno.serve(async req => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  try {
    const body = await req.json(), action = String(body?.action ?? ""), db = adminClient();
    if (action === "create-session") {
      const sessionId = randomHex(32), pollSecret = randomHex(32), expiresAt = new Date(Date.now() + 120000).toISOString();
      const result = await db.from("chitchat_web_login_sessions").insert({ session_id: sessionId, poll_secret_hash: await hash(pollSecret), status: "pending", expires_at: expiresAt });
      if (result.error) throw result.error;
      return reply(200, { sessionId, pollSecret, expiresAt });
    }
    if (action === "approve-session") {
      const uid = await verifyFirebase(req), sessionId = String(body?.sessionId ?? "");
      if (!/^[a-f0-9]{64}$/.test(sessionId)) return reply(400, { error: "Invalid QR session" });
      const found = await db.from("chitchat_web_login_sessions").select("status,expires_at").eq("session_id", sessionId).maybeSingle();
      if (found.error) throw found.error;
      if (!found.data || found.data.status !== "pending" || Date.parse(found.data.expires_at) <= Date.now()) return reply(410, { error: "QR expired or already used. Refresh the code." });
      const token = await customToken(uid);
      const updated = await db.from("chitchat_web_login_sessions")
        .update({ status: "approved", firebase_uid: uid, custom_token: token })
        .eq("session_id", sessionId)
        .eq("status", "pending")
        .select("session_id");
      if (updated.error) throw updated.error;
      if (!updated.data?.length) return reply(410, { error: "QR expired or already used. Refresh the code." });
      return reply(200, { approved: true });
    }
    if (action === "poll-session") {
      const sessionId = String(body?.sessionId ?? ""), pollSecret = String(body?.pollSecret ?? "");
      if (!/^[a-f0-9]{64}$/.test(sessionId) || !/^[a-f0-9]{64}$/.test(pollSecret)) return reply(400, { error: "Invalid login session" });
      const found = await db.from("chitchat_web_login_sessions").select("status,poll_secret_hash,custom_token,expires_at").eq("session_id", sessionId).maybeSingle();
      if (found.error) throw found.error;
      if (!found.data || found.data.poll_secret_hash !== await hash(pollSecret)) return reply(404, { error: "Login session not found" });
      if (Date.parse(found.data.expires_at) <= Date.now()) {
        await db.from("chitchat_web_login_sessions").update({ status: "expired", custom_token: null }).eq("session_id", sessionId);
        return reply(410, { error: "QR expired. Create a new code." });
      }
      if (found.data.status !== "approved" || !found.data.custom_token) return reply(200, { status: "pending" });
      const token = found.data.custom_token;
      const consumed = await db.from("chitchat_web_login_sessions")
        .update({ status: "consumed", custom_token: null, consumed_at: new Date().toISOString() })
        .eq("session_id", sessionId)
        .eq("status", "approved")
        .select("session_id");
      if (consumed.error) throw consumed.error;
      if (!consumed.data?.length) return reply(410, { error: "Login session has already been used. Create a new QR code." });
      return reply(200, { status: "approved", customToken: token });
    }
    return reply(400, { error: "Unknown action" });
  } catch (error) {
    const message = error instanceof Error ? error.message : "Request failed";
    return reply(/token|sign-in/i.test(message) ? 401 : 500, { error: message });
  }
});
