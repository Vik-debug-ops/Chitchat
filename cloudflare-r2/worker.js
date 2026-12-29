const MAX_UPLOAD_BYTES = 25 * 1024 * 1024;

function corsHeaders(origin = "*") {
  return {
    "Access-Control-Allow-Origin": origin,
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type, X-File-Name",
    "Access-Control-Max-Age": "86400",
    "Vary": "Origin"
  };
}

function json(data, status = 200, origin = "*") {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders(origin), "Content-Type": "application/json; charset=utf-8" }
  });
}

async function verifyFirebaseUser(request, env) {
  const authorization = request.headers.get("Authorization") || "";
  const idToken = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
  if (!idToken) return null;

  const lookup = await fetch(
    `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${env.FIREBASE_WEB_API_KEY}`,
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ idToken })
    }
  );
  if (!lookup.ok) return null;
  const payload = await lookup.json();
  const user = payload.users?.[0];
  if (!user?.localId) return null;
  return { uid: user.localId, idToken };
}

async function isChatMember(chatId, user, env) {
  const url = `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents/chats/${encodeURIComponent(chatId)}`;
  const response = await fetch(url, {
    headers: { Authorization: `Bearer ${user.idToken}` }
  });
  if (!response.ok) return false;
  const document = await response.json();
  const members = document.fields?.memberUids?.arrayValue?.values || [];
  return members.some(item => item.stringValue === user.uid);
}

export default {
  async fetch(request, env) {
    const origin = request.headers.get("Origin") || "*";
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders(origin) });
    }

    const url = new URL(request.url);

    if (request.method === "POST" && url.pathname === "/upload") {
      if (!env.MEDIA_BUCKET || !env.FIREBASE_PROJECT_ID || !env.FIREBASE_WEB_API_KEY) {
        return json({ error: "Worker is not configured. Add MEDIA_BUCKET and Firebase environment variables." }, 503, origin);
      }

      const chatId = url.searchParams.get("chatId") || "";
      if (!/^[A-Za-z0-9_-]{1,150}$/.test(chatId)) {
        return json({ error: "Invalid chat." }, 400, origin);
      }

      const user = await verifyFirebaseUser(request, env);
      if (!user) return json({ error: "Please sign in again." }, 401, origin);
      if (!(await isChatMember(chatId, user, env))) {
        return json({ error: "You are not a member of this chat." }, 403, origin);
      }

      const size = Number(request.headers.get("Content-Length") || 0);
      if (!size || size > MAX_UPLOAD_BYTES) {
        return json({ error: "File must be smaller than 25 MB." }, 413, origin);
      }

      const contentType = (request.headers.get("Content-Type") || "application/octet-stream").split(";")[0].trim().toLowerCase();
      const allowed =
        contentType.startsWith("image/") ||
        contentType === "application/pdf" ||
        contentType === "text/plain" ||
        contentType === "application/zip" ||
        contentType === "application/msword" ||
        contentType === "application/vnd.openxmlformats-officedocument.wordprocessingml.document" ||
        contentType === "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" ||
        contentType === "application/vnd.openxmlformats-officedocument.presentationml.presentation";
      if (!allowed) return json({ error: "This file type is not supported." }, 415, origin);

      const rawName = request.headers.get("X-File-Name") || "attachment";
      const fileName = rawName.replace(/[\\/\\r\\n"]/g, "_").slice(0, 120) || "attachment";
      const key = `chats/${chatId}/${user.uid}/${crypto.randomUUID()}`;

      await env.MEDIA_BUCKET.put(key, request.body, {
        httpMetadata: { contentType, cacheControl: "public, max-age=31536000, immutable" },
        customMetadata: { chatId, uploaderUid: user.uid, fileName }
      });

      return json({
        url: `${url.origin}/media/${key.split("/").map(encodeURIComponent).join("/")}`,
        name: fileName,
        mimeType: contentType,
        size
      }, 201, origin);
    }

    if (request.method === "GET" && url.pathname.startsWith("/media/")) {
      const key = url.pathname.slice("/media/".length).split("/").map(decodeURIComponent).join("/");
      if (!key.startsWith("chats/") || key.includes("..")) {
        return new Response("Not found", { status: 404, headers: corsHeaders(origin) });
      }
      const object = await env.MEDIA_BUCKET?.get(key);
      if (!object) return new Response("Not found", { status: 404, headers: corsHeaders(origin) });
      const headers = new Headers(corsHeaders(origin));
      object.writeHttpMetadata(headers);
      headers.set("ETag", object.httpEtag);
      headers.set("Cache-Control", "public, max-age=31536000, immutable");
      headers.set("X-Content-Type-Options", "nosniff");
      return new Response(object.body, { headers });
    }

    return json({ error: "Not found" }, 404, origin);
  }
};
