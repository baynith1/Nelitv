const crypto = require("crypto");
const http = require("http");
const os = require("os");
const { loadFirebaseClientConfig } = require("./platformConfig");

const FREE_FOREVER_EMAILS = new Set([
  "user1@login.com",
  "user2@login.com",
  "user3@login.com",
  "user4@login.com",
  "user5@login.com",
]);
const FREE_FOREVER_PASSWORD = process.env.NELIPLAY_FREE_VIP_PASS || "";
const SPECIAL_AD_FREE_EMAILS = new Set(["alexbaineth@gmail.com"]);

function normalizeUsernameKey(username) {
  return String(username || "")
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9._-]/g, "_");
}

function isValidEmail(email) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(String(email || "").trim());
}

function deriveDisplayNameFromEmail(email) {
  const local = String(email || "")
    .split("@")[0]
    .replace(/[._-]+/g, " ")
    .trim();
  if (!local) return "Neli Viewer";
  return local
    .split(/\s+/)
    .map((p) => p.charAt(0).toUpperCase() + p.slice(1).toLowerCase())
    .join(" ");
}

function base64UrlEncode(buffer) {
  return buffer
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/, "");
}

function escapeHtml(str) {
  return String(str || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function mapFirebaseErrorMessage(code) {
  const clean = String(code || "").trim();
  if (clean.startsWith("EMAIL_EXISTS")) {
    return "This email address is already registered. Please sign in or use Google Sign-In.";
  }
  if (clean.startsWith("WEAK_PASSWORD")) {
    return "Password is too weak. Please use at least 6 characters.";
  }
  if (clean.startsWith("INVALID_EMAIL")) {
    return "Please enter a valid email address.";
  }
  if (
    clean.startsWith("INVALID_LOGIN_CREDENTIALS") ||
    clean.startsWith("INVALID_PASSWORD") ||
    clean.startsWith("EMAIL_NOT_FOUND")
  ) {
    return "Incorrect email or password. If you signed up with Google, please use Continue with Google.";
  }
  if (clean.startsWith("USER_DISABLED")) {
    return "This account has been disabled. Contact support@nelitv.online for help.";
  }
  if (clean.startsWith("TOO_MANY_ATTEMPTS_TRY_LATER")) {
    return "Too many attempts. Please wait a few minutes and try again.";
  }
  if (clean.startsWith("OPERATION_NOT_ALLOWED")) {
    return "Email/Password sign-in is disabled on the Firebase project. Enable it in Firebase Console.";
  }
  if (clean.startsWith("MISSING_EMAIL")) {
    return "Please enter your registered email address.";
  }
  return clean || "Authentication failed. Please check your internet connection and try again.";
}

function createAuthService({ store, openExternalUrl, fetchImpl = global.fetch }) {
  const firebase = loadFirebaseClientConfig();
  let activeGoogleFlowAbort = null;

  function requireFirebaseApiKey() {
    if (!firebase.apiKey) {
      throw new Error(
        "Firebase Web API key is missing. Ensure app/google-services.json is bundled or FIREBASE_API_KEY is configured."
      );
    }
    return firebase.apiKey;
  }

  async function postJson(url, payload, extraHeaders = {}) {
    const res = await fetchImpl(url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Accept: "application/json",
        ...extraHeaders,
      },
      body: JSON.stringify(payload),
    });
    const text = await res.text();
    let json = {};
    try {
      json = text ? JSON.parse(text) : {};
    } catch {
      json = {};
    }
    return { ok: res.ok, status: res.status, json };
  }

  async function syncProfileToCloud(user) {
    if (!user || !user.uid || !user.email) return;
    const now = Date.now();
    const isAdFreeVip =
      FREE_FOREVER_EMAILS.has(user.email.toLowerCase()) ||
      SPECIAL_AD_FREE_EMAILS.has(user.email.toLowerCase());

    // 1. Firestore /users/{uid} (same collection used by Android Mobile & TV)
    if (user.idToken) {
      try {
        const fsUrl = `https://firestore.googleapis.com/v1/projects/${firebase.projectId}/databases/(default)/documents/users/${encodeURIComponent(
          user.uid
        )}?updateMask.fieldPaths=name&updateMask.fieldPaths=displayName&updateMask.fieldPaths=email`;
        await fetchImpl(fsUrl, {
          method: "PATCH",
          headers: {
            "Content-Type": "application/json",
            Authorization: `Bearer ${user.idToken}`,
          },
          body: JSON.stringify({
            fields: {
              name: { stringValue: user.displayName },
              displayName: { stringValue: user.displayName },
              email: { stringValue: user.email },
            },
          }),
        });
      } catch {
        // Best-effort profile sync
      }
    }

    // 2. Realtime Database /nelitv_users, /nelitv_usernames, /presence (same paths as Android AuthRepository.kt)
    const authParam = user.idToken ? `?auth=${encodeURIComponent(user.idToken)}` : "";
    try {
      await fetchImpl(
        `${firebase.databaseUrl}/nelitv_users/${encodeURIComponent(user.uid)}.json${authParam}`,
        {
          method: "PUT",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({
            uid: user.uid,
            username: user.displayName,
            displayName: user.displayName,
            email: user.email,
            platform: "windows_pc",
            isAdFreeVip,
            verifiedPinkTick: isAdFreeVip,
            updatedAtMs: now,
          }),
        }
      );
      const nameKey = normalizeUsernameKey(user.displayName);
      if (nameKey) {
        await fetchImpl(
          `${firebase.databaseUrl}/nelitv_usernames/${encodeURIComponent(nameKey)}.json${authParam}`,
          {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              uid: user.uid,
              username: user.displayName,
              email: user.email,
              updatedAtMs: now,
            }),
          }
        );
      }
      if (user.idToken) {
        await fetchImpl(
          `${firebase.databaseUrl}/presence/${encodeURIComponent(user.uid)}.json${authParam}`,
          {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              online: true,
              name: user.displayName,
              platform: "windows_pc",
              updatedAt: now,
            }),
          }
        );
      }
    } catch {
      // Best-effort RTDB sync
    }
  }

  async function fetchRemoteProfileName(uid, idToken) {
    if (!uid || !idToken) return "";
    try {
      const url = `https://firestore.googleapis.com/v1/projects/${firebase.projectId}/databases/(default)/documents/users/${encodeURIComponent(
        uid
      )}`;
      const res = await fetchImpl(url, {
        headers: { Authorization: `Bearer ${idToken}` },
      });
      if (!res.ok) return "";
      const doc = await res.json();
      return (
        doc?.fields?.displayName?.stringValue ||
        doc?.fields?.name?.stringValue ||
        ""
      );
    } catch {
      return "";
    }
  }

  async function resolveLoginIdentifierToEmail(rawIdentifier) {
    const clean = String(rawIdentifier || "").trim();
    if (!clean) return "";
    const lower = clean.toLowerCase();
    if (isValidEmail(lower)) return lower;
    if (/^user[1-5]$/.test(lower)) return `${lower}@login.com`;

    // Lookup username in shared Firebase RTDB username index (cross-platform with Android)
    const key = normalizeUsernameKey(clean);
    if (!key) return "";
    try {
      const res = await fetchImpl(
        `${firebase.databaseUrl}/nelitv_usernames/${encodeURIComponent(key)}.json`
      );
      if (!res.ok) return "";
      const data = await res.json();
      const email = String(data?.email || "").trim().toLowerCase();
      return isValidEmail(email) ? email : "";
    } catch {
      return "";
    }
  }

  async function getRestoredSession() {
    const saved = store.loadSession();
    if (!saved || !saved.uid) return null;

    // Refresh Firebase ID token via SecureToken REST API if refreshToken is present
    if (saved.refreshToken && firebase.apiKey) {
      try {
        const res = await postJson(
          `https://securetoken.googleapis.com/v1/token?key=${encodeURIComponent(firebase.apiKey)}`,
          {
            grant_type: "refresh_token",
            refresh_token: saved.refreshToken,
          }
        );
        if (res.ok && res.json.id_token) {
          const refreshed = {
            ...saved,
            idToken: res.json.id_token,
            refreshToken: res.json.refresh_token || saved.refreshToken,
            lastRefreshedAtMs: Date.now(),
          };
          store.saveSession(refreshed);
          return sanitizePublicUser(refreshed);
        }
      } catch {
        // Offline or transient network error — retain saved authenticated session
      }
    }
    return sanitizePublicUser(saved);
  }

  function sanitizePublicUser(session) {
    if (!session) return null;
    return {
      uid: session.uid,
      displayName: session.displayName,
      email: session.email,
      photoUrl: session.photoUrl || "",
      provider: session.provider || "password",
      emailVerified: Boolean(session.emailVerified),
      isVip:
        FREE_FOREVER_EMAILS.has(String(session.email || "").toLowerCase()) ||
        SPECIAL_AD_FREE_EMAILS.has(String(session.email || "").toLowerCase()),
      createdAtMs: session.createdAtMs || Date.now(),
      lastLoginAtMs: session.lastLoginAtMs || Date.now(),
    };
  }

  /**
   * Real Email Registration via Firebase Auth (`neliplay`) + profile displayName + Firestore/RTDB sync.
   */
  async function registerWithEmail({ fullName, email, password, confirmPassword }) {
    const cleanName = String(fullName || "").trim();
    const cleanEmail = String(email || "").trim().toLowerCase();
    const cleanPassword = String(password || "");
    const cleanConfirm = String(confirmPassword || "");

    if (cleanName.length < 2) {
      return { ok: false, error: "Please enter your full name (at least 2 characters)." };
    }
    if (!isValidEmail(cleanEmail)) {
      return { ok: false, error: "Please enter a valid email address." };
    }
    if (cleanPassword.length < 6) {
      return { ok: false, error: "Password must be at least 6 characters long." };
    }
    if (cleanPassword !== cleanConfirm) {
      return { ok: false, error: "Passwords do not match. Please re-enter both passwords." };
    }

    if (FREE_FOREVER_EMAILS.has(cleanEmail) && FREE_FOREVER_PASSWORD) {
      return loginWithEmail({ email: cleanEmail, password: cleanPassword });
    }

    let apiKey;
    let signUpRes;
    try {
      apiKey = requireFirebaseApiKey();
      signUpRes = await postJson(
        `https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=${encodeURIComponent(apiKey)}`,
        {
          email: cleanEmail,
          password: cleanPassword,
          returnSecureToken: true,
        }
      );
    } catch (err) {
      return {
        ok: false,
        error: err?.message || "Network error while creating account. Please check your internet connection.",
      };
    }

    if (!signUpRes.ok) {
      const code = signUpRes.json?.error?.message || "";
      return { ok: false, error: mapFirebaseErrorMessage(code) };
    }

    const uid = signUpRes.json.localId;
    const idToken = signUpRes.json.idToken;
    const refreshToken = signUpRes.json.refreshToken || "";

    // Set official displayName on Firebase Auth user
    await postJson(
      `https://identitytoolkit.googleapis.com/v1/accounts:update?key=${encodeURIComponent(apiKey)}`,
      {
        idToken,
        displayName: cleanName,
        returnSecureToken: false,
      }
    ).catch(() => {});

    // Trigger Firebase email verification link (non-blocking)
    postJson(
      `https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${encodeURIComponent(apiKey)}`,
      {
        requestType: "VERIFY_EMAIL",
        idToken,
      }
    ).catch(() => {});

    const session = {
      uid,
      displayName: cleanName,
      email: cleanEmail,
      photoUrl: "",
      provider: "password",
      emailVerified: false,
      idToken,
      refreshToken,
      createdAtMs: Date.now(),
      lastLoginAtMs: Date.now(),
    };

    store.saveSession(session);
    syncProfileToCloud(session).catch(() => {});

    return {
      ok: true,
      user: sanitizePublicUser(session),
      message: "Account created! A verification link has been sent to your email.",
    };
  }

  /**
   * Real Email / Username Login via Firebase Auth (`neliplay`), compatible with existing Mobile & TV accounts.
   */
  async function loginWithEmail({ email, password }) {
    const rawIdentifier = String(email || "").trim();
    const cleanPassword = String(password || "");
    if (!rawIdentifier) {
      return { ok: false, error: "Please enter your email address or username." };
    }
    if (!cleanPassword) {
      return { ok: false, error: "Please enter your password." };
    }

    const cleanEmail = await resolveLoginIdentifierToEmail(rawIdentifier);
    if (!cleanEmail) {
      return {
        ok: false,
        error: `No account found for "${rawIdentifier}". Check your email or register a new account.`,
      };
    }

    // Existing NeliPlay Free Forever VIP accounts (only when env password is explicitly configured)
    if (FREE_FOREVER_EMAILS.has(cleanEmail) && FREE_FOREVER_PASSWORD) {
      if (cleanPassword !== FREE_FOREVER_PASSWORD) {
        return { ok: false, error: "Incorrect email or password. Please try again." };
      }
      const idx = Number(cleanEmail.charAt(4)) || 1;
      const uid = `free_forever_user_${idx}`;
      const session = {
        uid,
        displayName: `Free Forever VIP ${idx}`,
        email: cleanEmail,
        photoUrl: "",
        provider: "free_forever_vip",
        emailVerified: true,
        idToken: "",
        refreshToken: "",
        createdAtMs: Date.now(),
        lastLoginAtMs: Date.now(),
      };
      store.saveSession(session);
      syncProfileToCloud(session).catch(() => {});
      return { ok: true, user: sanitizePublicUser(session) };
    }

    let apiKey;
    let loginRes;
    try {
      apiKey = requireFirebaseApiKey();
      loginRes = await postJson(
        `https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${encodeURIComponent(
          apiKey
        )}`,
        {
          email: cleanEmail,
          password: cleanPassword,
          returnSecureToken: true,
        }
      );
    } catch (err) {
      return {
        ok: false,
        error: err?.message || "Network error while signing in. Please check your internet connection.",
      };
    }

    if (!loginRes.ok) {
      const code = loginRes.json?.error?.message || "";
      return { ok: false, error: mapFirebaseErrorMessage(code) };
    }

    const uid = loginRes.json.localId;
    const idToken = loginRes.json.idToken;
    const refreshToken = loginRes.json.refreshToken || "";
    const remoteProfileName = await fetchRemoteProfileName(uid, idToken);
    const displayName =
      loginRes.json.displayName || remoteProfileName || deriveDisplayNameFromEmail(cleanEmail);

    const session = {
      uid,
      displayName,
      email: cleanEmail,
      photoUrl: loginRes.json.profilePicture || "",
      provider: "password",
      emailVerified: Boolean(loginRes.json.emailVerified),
      idToken,
      refreshToken,
      createdAtMs: Date.now(),
      lastLoginAtMs: Date.now(),
    };

    store.saveSession(session);
    syncProfileToCloud(session).catch(() => {});

    return { ok: true, user: sanitizePublicUser(session) };
  }

  /**
   * Real Password Reset email via Firebase IdentityToolkit (`accounts:sendOobCode`).
   */
  async function sendPasswordReset({ email }) {
    const cleanEmail = String(email || "").trim().toLowerCase();
    if (!isValidEmail(cleanEmail)) {
      return { ok: false, error: "Please enter a valid registered email address." };
    }
    let res;
    try {
      const apiKey = requireFirebaseApiKey();
      res = await postJson(
        `https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=${encodeURIComponent(apiKey)}`,
        {
          requestType: "PASSWORD_RESET",
          email: cleanEmail,
        }
      );
    } catch (err) {
      return {
        ok: false,
        error: err?.message || "Network error while sending reset email. Please check your connection.",
      };
    }
    if (!res.ok) {
      const code = res.json?.error?.message || "";
      return { ok: false, error: mapFirebaseErrorMessage(code) };
    }
    return {
      ok: true,
      message: `Password reset email sent to ${cleanEmail}. Check your inbox and spam folder.`,
    };
  }

  /**
   * Real Desktop Google Sign-In using System Browser + OAuth 2.0 Authorization Code Flow + PKCE (S256)
   * + State Verification via ephemeral loopback `http://127.0.0.1:<port>/oauth/callback`,
   * then exchanges the verified Google ID token with Firebase Auth (`neliplay` `signInWithIdp`).
   * Zero confidential OAuth client secrets are embedded in the desktop client.
   */
  async function signInWithGoogle() {
    let apiKey;
    try {
      apiKey = requireFirebaseApiKey();
    } catch (err) {
      return { ok: false, error: err?.message || "Firebase configuration is missing." };
    }
    const clientId = firebase.desktopGoogleClientId || firebase.webGoogleClientId;
    if (!clientId) {
      return {
        ok: false,
        error:
          "Google OAuth Client ID is not configured. Create a Desktop OAuth 2.0 Client ID in Google Cloud Console (project 'neliplay') and set NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID.",
      };
    }

    // Cancel any previous pending browser OAuth flow
    if (typeof activeGoogleFlowAbort === "function") {
      activeGoogleFlowAbort();
    }

    const codeVerifier = base64UrlEncode(crypto.randomBytes(32));
    const codeChallenge = base64UrlEncode(
      crypto.createHash("sha256").update(codeVerifier).digest()
    );
    const expectedState = base64UrlEncode(crypto.randomBytes(24));

    return new Promise((resolve) => {
      let settled = false;
      let timeoutHandle = null;

      const server = http.createServer(async (req, res) => {
        try {
          const reqUrl = new URL(req.url, "http://127.0.0.1");
          if (reqUrl.pathname !== "/oauth/callback") {
            res.writeHead(404, { "Content-Type": "text/plain" });
            res.end("Not Found");
            return;
          }

          const returnedError = reqUrl.searchParams.get("error");
          const returnedState = reqUrl.searchParams.get("state");
          const authCode = reqUrl.searchParams.get("code");

          const sendHtml = (title, message) => {
            const safeTitle = escapeHtml(title);
            const safeMessage = escapeHtml(message);
            res.writeHead(200, { "Content-Type": "text/html; charset=utf-8" });
            res.end(
              `<!doctype html><html><head><title>${safeTitle}</title><style>body{background:#040712;color:#fff;font-family:Segoe UI,sans-serif;display:flex;align-items:center;justify-content:center;height:100vh;margin:0}.card{background:#0A1022;border:1px solid #1D2C4F;border-radius:16px;padding:32px;max-width:440px;text-align:center}h1{color:#FF2A85;margin-top:0}p{color:#BCC6DD;line-height:1.5}</style></head><body><div class="card"><h1>${safeTitle}</h1><p>${safeMessage}</p></div></body></html>`
            );
          };

          if (returnedError) {
            sendHtml("Sign-In Cancelled", "You can close this browser tab and return to NeliPlay.");
            finish({
              ok: false,
              cancelled: returnedError === "access_denied",
              error:
                returnedError === "access_denied"
                  ? "Google Sign-In was cancelled."
                  : `Google Sign-In failed: ${returnedError}`,
            });
            return;
          }

          if (!returnedState || returnedState !== expectedState) {
            sendHtml("Security Verification Failed", "Invalid OAuth state token. Please try again from NeliPlay.");
            finish({ ok: false, error: "OAuth state validation failed. Please try again." });
            return;
          }

          if (!authCode) {
            sendHtml("Sign-In Incomplete", "No authorization code received. Please try again.");
            finish({ ok: false, error: "Google did not return an authorization code." });
            return;
          }

          const addr = server.address();
          const redirectUri = `http://127.0.0.1:${addr.port}/oauth/callback`;

          // Exchange authorization code + PKCE verifier for Google ID token (no client secret needed for Desktop/PKCE)
          const tokenBody = new URLSearchParams({
            client_id: clientId,
            code: authCode,
            code_verifier: codeVerifier,
            grant_type: "authorization_code",
            redirect_uri: redirectUri,
          });
          const tokenResp = await fetchImpl("https://oauth2.googleapis.com/token", {
            method: "POST",
            headers: { "Content-Type": "application/x-www-form-urlencoded" },
            body: tokenBody.toString(),
          });
          const tokenJson = await tokenResp.json().catch(() => ({}));

          if (!tokenResp.ok || !tokenJson.id_token) {
            const detail =
              tokenJson.error_description ||
              tokenJson.error ||
              "Ensure a Desktop OAuth 2.0 Client ID (which supports loopback PKCE without a client secret) is set via NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID.";
            sendHtml("Configuration Needed", "Return to NeliPlay to see the sign-in details.");
            finish({ ok: false, error: `Google token exchange failed: ${detail}` });
            return;
          }

          // Sign into the shared Firebase Auth project (`neliplay`) using the real Google ID token
          const idpRes = await postJson(
            `https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=${encodeURIComponent(
              apiKey
            )}`,
            {
              postBody: `id_token=${encodeURIComponent(tokenJson.id_token)}&providerId=google.com`,
              requestUri: redirectUri,
              returnIdpCredential: true,
              returnSecureToken: true,
            }
          );

          if (!idpRes.ok || !idpRes.json.localId) {
            const code = idpRes.json?.error?.message || "";
            sendHtml("Sign-In Error", "Could not complete Firebase Sign-In. Return to NeliPlay.");
            finish({ ok: false, error: mapFirebaseErrorMessage(code) });
            return;
          }

          const email = String(idpRes.json.email || "").trim().toLowerCase();
          const displayName =
            String(idpRes.json.displayName || idpRes.json.fullName || "").trim() ||
            deriveDisplayNameFromEmail(email);

          const session = {
            uid: idpRes.json.localId,
            displayName,
            email,
            photoUrl: idpRes.json.photoUrl || "",
            provider: "google.com",
            emailVerified: Boolean(idpRes.json.emailVerified ?? true),
            idToken: idpRes.json.idToken,
            refreshToken: idpRes.json.refreshToken || "",
            createdAtMs: Date.now(),
            lastLoginAtMs: Date.now(),
          };

          store.saveSession(session);
          syncProfileToCloud(session).catch(() => {});

          sendHtml(
            "Signed in to NeliPlay",
            "Authentication complete! You can now close this tab and enjoy NeliPlay on Windows."
          );
          finish({ ok: true, user: sanitizePublicUser(session) });
        } catch (err) {
          finish({ ok: false, error: err?.message || "Google Sign-In encountered an error." });
        }
      });

      function finish(result) {
        if (settled) return;
        settled = true;
        if (timeoutHandle) clearTimeout(timeoutHandle);
        activeGoogleFlowAbort = null;
        try {
          server.close();
        } catch {
          // ignore
        }
        resolve(result);
      }

      activeGoogleFlowAbort = () =>
        finish({ ok: false, cancelled: true, error: "Google Sign-In was cancelled." });

      server.on("error", (err) => {
        finish({ ok: false, error: `Could not start local OAuth callback listener: ${err.message}` });
      });

      server.listen(0, "127.0.0.1", () => {
        const addr = server.address();
        const redirectUri = `http://127.0.0.1:${addr.port}/oauth/callback`;
        const authUrl = new URL("https://accounts.google.com/o/oauth2/v2/auth");
        authUrl.searchParams.set("client_id", clientId);
        authUrl.searchParams.set("redirect_uri", redirectUri);
        authUrl.searchParams.set("response_type", "code");
        authUrl.searchParams.set("scope", "openid email profile");
        authUrl.searchParams.set("state", expectedState);
        authUrl.searchParams.set("code_challenge", codeChallenge);
        authUrl.searchParams.set("code_challenge_method", "S256");
        authUrl.searchParams.set("prompt", "select_account");

        timeoutHandle = setTimeout(() => {
          finish({
            ok: false,
            cancelled: true,
            error: "Google Sign-In timed out. Please try again.",
          });
        }, 120_000);

        Promise.resolve(openExternalUrl(authUrl.toString())).catch((err) => {
          finish({ ok: false, error: `Failed to open system browser: ${err.message}` });
        });
      });
    });
  }

  function cancelGoogleSignIn() {
    if (typeof activeGoogleFlowAbort === "function") {
      activeGoogleFlowAbort();
    }
  }

  async function logout() {
    const saved = store.loadSession();
    if (saved && saved.uid && saved.idToken) {
      // Mark offline in RTDB presence best-effort
      try {
        await fetchImpl(
          `${firebase.databaseUrl}/presence/${encodeURIComponent(saved.uid)}.json?auth=${encodeURIComponent(
            saved.idToken
          )}`,
          {
            method: "PUT",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              online: false,
              platform: "windows_pc",
              hostname: os.hostname(),
              updatedAt: Date.now(),
            }),
          }
        );
      } catch {
        // ignore
      }
    }
    store.clearSession();
    return { ok: true };
  }

  return {
    getRestoredSession,
    registerWithEmail,
    loginWithEmail,
    sendPasswordReset,
    signInWithGoogle,
    cancelGoogleSignIn,
    logout,
    getAuthConfigurationStatus() {
      return {
        firebaseProjectId: firebase.projectId,
        firebaseConfigured: Boolean(firebase.apiKey),
        googleDesktopClientConfigured: Boolean(firebase.desktopGoogleClientId),
        googleClientIdInUse: firebase.desktopGoogleClientId
          ? "desktop"
          : firebase.webGoogleClientId
          ? "web_fallback"
          : "missing",
      };
    },
  };
}

module.exports = {
  isValidEmail,
  normalizeUsernameKey,
  deriveDisplayNameFromEmail,
  mapFirebaseErrorMessage,
  createAuthService,
};
