# ChitChat Web setup

The web client is a static GitHub Pages app and uses the existing Firebase Authentication and Firestore project. It does not need a paid hosting service or a server-side secret.

## One-time account settings

1. In GitHub, open **Vik-debug-ops/Chitchat → Settings → Pages**.
2. Under **Build and deployment**, set **Source** to **GitHub Actions** and save.
3. In Firebase Console, open **Authentication → Settings → Authorized domains** and add:
   `vik-debug-ops.github.io`
4. Confirm Google is enabled under **Authentication → Sign-in method**.

After Pages is enabled, the `Deploy ChitChat Web` workflow publishes the site at:

`https://vik-debug-ops.github.io/Chitchat/`

## QR linking

1. Sign in to ChitChat Web with the same Google account used in the Android app.
2. Choose **Link phone** to create a one-time QR code. It expires after two minutes.
3. In Android, open **Profile → Link a device** and scan the QR.
4. The Android app checks the session owner and expiry before approving it.

The QR contains only a random, short-lived pairing session ID and the account UID. It never contains a password, Firebase ID token, refresh token, or service-role key.

## Security notes

- Firestore rules scope pairing sessions to the authenticated account.
- Pairing documents expire after two minutes and only allow the pending-to-linked transition.
- Existing chat and message access rules remain in place.
- The Firebase web API key is a public client identifier. Access control is enforced by Firebase Authentication and Firestore Security Rules.
