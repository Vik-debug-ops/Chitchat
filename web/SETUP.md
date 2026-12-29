# ChitChat Web setup

The web client is a static GitHub Pages app and uses the existing Firebase Authentication and Firestore project. It does not need a paid hosting service or a server-side secret.

## One-time account settings

### 1. Enable GitHub Pages

1. Open **Vik-debug-ops/Chitchat → Settings → Pages**.
2. Under **Build and deployment**, set **Source** to **GitHub Actions** and save.
3. The repository workflow will then publish the site at:
   `https://vik-debug-ops.github.io/Chitchat/`

The connected GitHub access cannot change the repository's Pages administration setting, so this step must be enabled by a repository administrator.

### 2. Authorize the web domain in Firebase

1. Open Firebase Console for project **chitchat-4b3c**.
2. Go to **Authentication → Settings → Authorized domains**.
3. Add `vik-debug-ops.github.io`.
4. Under **Authentication → Sign-in method**, confirm Google sign-in is enabled.

### 3. Publish the Firestore security rules

The Android QR approval and browser pairing flow require the latest repository rules to be published. The automated Firebase deploy is not configured because this repository has no Firebase service-account secret.

1. Open **Firestore Database → Rules** in Firebase Console.
2. Open the repository file `firestore.rules`:
   https://github.com/Vik-debug-ops/Chitchat/blob/main/firestore.rules
3. Copy the complete file contents into the Rules editor and click **Publish**.
4. Do not replace the rules with permissive test rules.

The repository's Firestore Rules emulator tests pass on the current main branch. Publishing in the Firebase Console is still required for production.

## QR linking

1. Open `https://vik-debug-ops.github.io/Chitchat/` after the Pages deployment succeeds.
2. Sign in to ChitChat Web with the same Google account used in the Android app.
3. Choose **Link phone** to create a one-time QR code. It expires after two minutes.
4. In Android, open **Profile → Link a device** and scan the QR.
5. The Android app checks the session owner and expiry before approving it.

The QR contains only a random, short-lived pairing session ID and the account UID. It never contains a password, Firebase ID token, refresh token, or service-role key.

## Current web client scope

The current web client provides Google sign-in, chat list, text messaging, and QR-based Android approval. It is not yet full WhatsApp Web parity: web media upload, voice/video calling, device revocation management, and other advanced chat controls are not implemented.

## Security notes

- Firestore rules scope pairing sessions to the authenticated account.
- Pairing documents expire after two minutes and only allow the pending-to-linked transition.
- Existing chat and message access rules remain in place.
- The Firebase web API key is a public client identifier. Access control is enforced by Firebase Authentication and Firestore Security Rules.
