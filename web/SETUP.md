# ChitChat Web setup

The web client is a static GitHub Pages app. It uses the existing Firebase Authentication and Firestore project.

## 1. Enable GitHub Pages

1. Open **Vik-debug-ops/Chitchat → Settings → Pages**.
2. Under **Build and deployment**, set **Source** to **GitHub Actions** and save.
3. The site URL is `https://vik-debug-ops.github.io/Chitchat/`.
4. The repository's Deploy ChitChat Web workflow publishes the `web/` directory after a push.

The connected GitHub access cannot change the repository's Pages administration setting, so this step must be enabled by a repository administrator.

## 2. Authorize the web domain in Firebase

1. Open Firebase Console for project **chitchat-4b3c**.
2. Go to **Authentication → Settings → Authorized domains**.
3. Add `vik-debug-ops.github.io`.
4. Under **Authentication → Sign-in method**, confirm Google sign-in is enabled.

## 3. Configure the QR login service secret in Supabase

The QR login Edge Function is already deployed in the ChitChat Supabase project. It needs the Firebase service-account JSON to mint a short-lived Firebase custom token after the phone approves a QR session.

1. Open the [ChitChat Supabase project](https://supabase.com/dashboard/project/ndwmkmyhlozirclcuule).
2. Go to **Project Settings → Edge Functions → Secrets** (the Secrets section may also appear under Edge Functions).
3. Add a secret named exactly `FIREBASE_SERVICE_ACCOUNT_JSON`.
4. Set its value to the complete JSON contents of the Firebase service-account key for project `chitchat-4b3c`. Keep the JSON intact, including the `private_key` newlines.
5. Save the secret. Supabase makes updated secrets available to Edge Functions; if the current function instance does not pick it up, redeploy `chitchat-web-login`.

Do not put this JSON in `web/app.js`, the Android app, or any public repository file. The Supabase function uses the project's built-in `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` environment variables; do not add those to the browser.

## 4. Optional automatic Firebase deployment from GitHub

The repository now has deploy steps for Firebase Cloud Functions and Firestore rules. To enable them:

1. In Firebase Console, create or use a service account for project `chitchat-4b3c` with the required Firebase deployment permissions.
2. In GitHub, open **Vik-debug-ops/Chitchat → Settings → Secrets and variables → Actions**.
3. Add a repository secret named exactly `FIREBASE_SERVICE_ACCOUNT_JSON` and paste the complete service-account JSON.
4. The Functions and Firestore Rules workflows will run tests first, then deploy on pushes to `main`.

This GitHub secret is separate from the Supabase Edge Function secret in section 3. The same service-account JSON may be used in both places if it has the required permissions. Never share the private key in chat or commit it to Git.

## 5. QR linking

1. Open `https://vik-debug-ops.github.io/Chitchat/` after the Pages deployment succeeds.
2. Sign in to ChitChat Web with the same Google account used in the Android app.
3. Choose **Link phone** to create a one-time QR code. It expires after two minutes.
4. In Android, open **Profile → Link a device** and scan the QR.
5. The Android app checks the session owner and expiry before approving it.

The QR contains only a random, short-lived pairing session ID. It does not contain a password, Firebase ID token, refresh token, or service-role key.

## Current web client scope

The current web client provides Google sign-in, chat list, text messaging, and QR-based Android approval. It is not yet full WhatsApp Web parity: web media upload, voice/video calling, device revocation management, and other advanced chat controls are not implemented.

## Security notes

- The QR login Edge Function verifies the phone's Firebase ID token before approving a session.
- Pairing sessions expire after two minutes and the poll secret is stored as a hash.
- The Supabase session table has Row Level Security enabled with no public table policies; the Edge Function uses its server-side service role.
- Existing Firestore chat and message access rules remain in place.
- The Firebase web API key is a public client identifier. Access control is enforced by Firebase Authentication and Firestore Security Rules.
