import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createRemoteJWKSet, importPKCS8, jwtVerify, SignJWT } from "npm:jose@5";

const PROJECT_ID = "chitchat-4b3c4";
const jwks = createRemoteJWKSet(new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"));
const headers = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json",
};
const reply = (status: number, body: Record<string, unknown>) =>
  new Response(JSON.stringify(body), { status, headers });

async function verifyCaller(req: Request): Promise<string> {
  const token = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
  if (!token) throw new Error("Missing Firebase ID token");
  const verified = await jwtVerify(token, jwks, {
    issuer: "https://securetoken.google.com/" + PROJECT_ID,
    audience: PROJECT_ID,
    algorithms: ["RS256"],
  });
  const uid = verified.payload.sub;
  if (typeof uid !== "string" || !uid) throw new Error("Invalid Firebase user");
  return uid;
}

async function getAccessToken(): Promise<string> {
  const raw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!raw) throw new Error("Firebase service account secret is missing");
  const account = JSON.parse(raw);
  if (account.project_id !== PROJECT_ID || !account.client_email || !account.private_key) {
    throw new Error("Firebase service account does not match the configured project");
  }
  const key = await importPKCS8(account.private_key, "RS256");
  const assertion = await new SignJWT({
    scope: "https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore",
  }).setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(account.client_email)
    .setSubject(account.client_email)
    .setAudience("https://oauth2.googleapis.com/token")
    .setIssuedAt()
    .setExpirationTime("1h")
    .sign(key);

  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  const payload = await response.json();
  if (!response.ok || typeof payload.access_token !== "string") {
    throw new Error("Could not obtain Firebase access token");
  }
  return payload.access_token;
}

async function firestoreGet(path: string, accessToken: string) {
  const url = `https://firestore.googleapis.com/v1/projects/${PROJECT_ID}/databases/(default)/documents/${path}`;
  const response = await fetch(url, { headers: { Authorization: `Bearer ${accessToken}` } });
  if (response.status === 404) return null;
  const body = await response.json();
  if (!response.ok) throw new Error("Firestore lookup failed");
  return body;
}

function stringField(doc: any, field: string): string {
  return String(doc?.fields?.[field]?.stringValue ?? "");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers });
  if (req.method !== "POST") return reply(405, { error: "Method not allowed" });
  try {
    const callerId = await verifyCaller(req);
    const body = await req.json();
    const callId = String(body?.callId ?? "");
    if (!/^[A-Za-z0-9_-]{1,128}$/.test(callId)) return reply(400, { error: "Invalid call identifier" });

    const accessToken = await getAccessToken();
    const call = await firestoreGet(`calls/${encodeURIComponent(callId)}`, accessToken);
    if (!call) return reply(404, { error: "Call not found" });
    const actualCaller = stringField(call, "callerId");
    const calleeId = stringField(call, "calleeId");
    const callType = stringField(call, "callType");
    const status = stringField(call, "status");
    if (actualCaller !== callerId) return reply(403, { error: "Only the call creator can send this notification" });
    if (status !== "ringing" || !calleeId || calleeId === callerId || !["VOICE", "VIDEO"].includes(callType)) {
      return reply(409, { error: "Call is no longer ringing" });
    }

    const [tokensDoc, callerProfile] = await Promise.all([
      firestoreGet(`users/${encodeURIComponent(calleeId)}/fcmTokens?pageSize=500`, accessToken),
      firestoreGet(`directory_profiles/${encodeURIComponent(callerId)}`, accessToken),
    ]);
    const tokenDocs = Array.isArray(tokensDoc?.documents) ? tokensDoc.documents : [];
    const tokens = [...new Set(tokenDocs.map((doc: any) => stringField(doc, "token")).filter((v: string) => v.length > 0))];
    if (!tokens.length) return reply(200, { sent: 0, failed: 0, reason: "no_registered_devices" });

    const callerName = stringField(callerProfile, "displayName") || "ChitChat user";
    let sent = 0;
    let failed = 0;
    for (const token of tokens) {
      const response = await fetch(`https://fcm.googleapis.com/v1/projects/${PROJECT_ID}/messages:send`, {
        method: "POST",
        headers: { Authorization: `Bearer ${accessToken}`, "Content-Type": "application/json" },
        body: JSON.stringify({
          message: {
            token,
            data: {
              type: "incoming_call",
              callId,
              callerId,
              callerName: callerName.slice(0, 80),
              callType,
            },
            android: { priority: "HIGH", ttl: "60s", collapseKey: `call-${callId}` },
          },
        }),
      });
      if (response.ok) sent++;
      else failed++;
    }
    return reply(200, { sent, failed });
  } catch (error) {
    console.error("Call push dispatch failed", error);
    return reply(400, { error: error instanceof Error ? error.message : "Call notification failed" });
  }
});
