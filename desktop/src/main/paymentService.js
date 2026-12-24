const { APP_IDENTITY, loadFirebaseClientConfig } = require("./platformConfig");

/**
 * Exact NeliPlay Subscription Plans & Pricing (identical to Android `NeliSubscriptionManager.kt`).
 * Never creates a separate PC-only pricing model.
 */
const SUBSCRIPTION_PLANS = Object.freeze([
  {
    id: "DAILY_1000",
    title: "Kwa Siku (Daily Pass)",
    titleSwahili: "Kwa Siku",
    description: "Unlock all VIP Live TV channels & features for 24 full hours.",
    amountTzs: 1000,
    priceFormatted: "1,000 TSh",
    currency: "TZS",
    daysCount: 1,
    durationMs: 1 * 24 * 60 * 60 * 1000,
    badge: "24 HOURS",
  },
  {
    id: "WEEKLY_3000",
    title: "Kwa Wiki (Weekly Pass)",
    titleSwahili: "Kwa Wiki",
    description: "Full VIP access for 7 full days (168 hours).",
    amountTzs: 3000,
    priceFormatted: "3,000 TSh",
    currency: "TZS",
    daysCount: 7,
    durationMs: 7 * 24 * 60 * 60 * 1000,
    badge: "POPULAR • 7 DAYS",
  },
  {
    id: "MONTHLY_10000",
    title: "Kwa Mwezi (Monthly Pass)",
    titleSwahili: "Kwa Mwezi",
    description: "Full VIP access for 30 full days (720 hours).",
    amountTzs: 10000,
    priceFormatted: "10,000 TSh",
    currency: "TZS",
    daysCount: 30,
    durationMs: 30 * 24 * 60 * 60 * 1000,
    badge: "BEST VALUE • 30 DAYS",
  },
]);

function getPlanById(planId) {
  const upper = String(planId || "").toUpperCase();
  return (
    SUBSCRIPTION_PLANS.find((p) => p.id === upper) ||
    (upper.includes("MONTH")
      ? SUBSCRIPTION_PLANS[2]
      : upper.includes("WEEK")
      ? SUBSCRIPTION_PLANS[1]
      : SUBSCRIPTION_PLANS[0])
  );
}

/**
 * Normalizes Tanzanian mobile phone numbers into `07XXXXXXXX` / `06XXXXXXXX`
 * matching Android `PaymentService.normalizePhoneNumber`.
 */
function normalizeTzPhoneNumber(rawPhone) {
  const digits = String(rawPhone || "").replace(/\D/g, "");
  if (digits.startsWith("255") && digits.length === 12) return `0${digits.slice(3)}`;
  if (digits.length === 9 && (digits.startsWith("7") || digits.startsWith("6"))) return `0${digits}`;
  return digits;
}

function isValidTzPhoneNumber(rawPhone) {
  const n = normalizeTzPhoneNumber(rawPhone);
  return n.length === 10 && (n.startsWith("07") || n.startsWith("06"));
}

function getPhoneVariants(rawPhone) {
  const normalized = normalizeTzPhoneNumber(rawPhone);
  const variants = new Set();
  if (normalized) variants.add(normalized);
  if (normalized.startsWith("0") && normalized.length === 10) {
    variants.add(`255${normalized.slice(1)}`);
    variants.add(`+255${normalized.slice(1)}`);
  }
  return Array.from(variants);
}

function isCompletedPaymentStatus(status) {
  const s = String(status || "").trim().toLowerCase();
  return s === "completed" || s === "paid" || s === "success";
}

function isFailedOrCancelledPaymentStatus(status) {
  const s = String(status || "").trim().toLowerCase();
  return ["failed", "cancelled", "canceled", "expired", "rejected"].includes(s);
}

/**
 * Reuses NeliPlay's existing payment & subscription backend:
 * - Backend config from `nelitv.web.app` / Firebase RTDB for available regional & international methods
 * - Tanzania Mobile Money (HarakaPay USSD push via configured backend proxy or env API key — ZERO hardcoded secrets in desktop source!)
 * - Authoritative server-side verification against HarakaPay status endpoint AND/OR Supabase `public.nelitv_subscriptions`
 *   & Firebase RTDB `nelitv_subscriptions`
 * - NEVER unlocks paid access based on a frontend message alone.
 */
function createPaymentService({
  store,
  locationService,
  onNotify = () => {},
  fetchImpl = global.fetch,
}) {
  const firebase = loadFirebaseClientConfig();

  // Never embed payment provider secrets in client source!
  // Supports either a NeliPlay server-side payment proxy URL OR an operator-configured env var.
  function getPaymentRuntimeConfig() {
    const proxyBaseUrl = (process.env.NELIPLAY_PAYMENT_BACKEND_URL || "").trim().replace(/\/+$/, "");
    const harakaApiKey = (process.env.HARAKAPAY_API_KEY || "").trim();
    const harakaBaseUrl = (process.env.HARAKAPAY_BASE_URL || "https://harakapay.net")
      .trim()
      .replace(/\/+$/, "");
    return {
      proxyBaseUrl,
      harakaApiKey:
        harakaApiKey && !harakaApiKey.startsWith("YOUR_") ? harakaApiKey : "",
      harakaBaseUrl,
    };
  }

  /**
   * Queries NeliPlay's existing backend (`nelitv.web.app` & Firebase RTDB `config/payments`)
   * to determine available payment methods for the user's current region without inventing rules.
   */
  async function getAvailablePaymentOptions() {
    const region = locationService.getCurrentRegion();
    const runtime = getPaymentRuntimeConfig();
    let backendPaymentConfig = null;

    // Check Firebase RTDB `config/payments` (existing backend source of truth)
    try {
      const res = await fetchImpl(`${firebase.databaseUrl}/config/payments.json`);
      if (res.ok) {
        const data = await res.json();
        if (data && typeof data === "object") backendPaymentConfig = data;
      }
    } catch {
      // ignore offline
    }

    const methods = [];

    // 1. Tanzania Mobile Money (HarakaPay — M-Pesa, Mixx by Yas / Tigo Pesa, Airtel Money, Halopesa)
    if (region.isTanzania) {
      const directCollectReady = Boolean(runtime.proxyBaseUrl || runtime.harakaApiKey);
      methods.push({
        id: "harakapay_tz",
        name: "Tanzania Mobile Money (M-Pesa, Tigo Pesa, Airtel Money, Halopesa)",
        provider: "HarakaPay",
        currency: "TZS",
        regionRestriction: "TZ",
        mode: directCollectReady ? "ussd_push" : "web_checkout",
        directCollectReady,
        webCheckoutUrl:
          backendPaymentConfig?.tzCheckoutUrl ||
          `${APP_IDENTITY.officialWebsiteUrl}`,
        description: directCollectReady
          ? "Instant USSD prompt sent directly to your Tanzanian phone number, verified on the backend."
          : "Complete mobile money checkout on the official NeliPlay payment portal and verify instantly by phone number.",
      });
    }

    // 2. International payment methods ONLY if configured on the existing NeliPlay backend
    const intlCheckoutUrl =
      backendPaymentConfig?.internationalCheckoutUrl ||
      backendPaymentConfig?.cardCheckoutUrl ||
      "";
    if (intlCheckoutUrl && /^https:\/\//i.test(intlCheckoutUrl)) {
      methods.push({
        id: "international_web_checkout",
        name: backendPaymentConfig?.internationalProviderName || "International Card / Online Checkout",
        provider: backendPaymentConfig?.internationalProviderName || "NeliPlay Billing",
        currency: backendPaymentConfig?.internationalCurrency || "USD",
        regionRestriction: "GLOBAL",
        mode: "web_checkout",
        directCollectReady: true,
        webCheckoutUrl: intlCheckoutUrl,
        description: "Secure browser checkout verified on the NeliPlay backend before unlocking.",
      });
    }

    return {
      region,
      plans: SUBSCRIPTION_PLANS,
      methods,
      hasInternationalProvider: Boolean(intlCheckoutUrl),
      canRestoreByPhone: true,
    };
  }

  /**
   * Initiates a Tanzania Mobile Money USSD Push payment through the NeliPlay backend / HarakaPay API.
   * Strictly enforces Tanzania region and valid TZ phone number.
   */
  async function initiateTanzaniaMobilePayment({ planId, phone }) {
    const region = locationService.getCurrentRegion();
    if (!region.isTanzania) {
      return {
        ok: false,
        status: "unavailable",
        error: "Tanzania Mobile Money (HarakaPay) is only available in Tanzania (TZ).",
      };
    }

    const normalizedPhone = normalizeTzPhoneNumber(phone);
    if (!isValidTzPhoneNumber(normalizedPhone)) {
      return {
        ok: false,
        status: "invalid_input",
        error: "Please enter a valid Tanzanian phone number (e.g. 0712345678 or 0655123456).",
      };
    }

    const plan = getPlanById(planId);
    const runtime = getPaymentRuntimeConfig();

    if (!runtime.proxyBaseUrl && !runtime.harakaApiKey) {
      return {
        ok: false,
        status: "requires_web_checkout",
        checkoutUrl: APP_IDENTITY.officialWebsiteUrl,
        error:
          "Direct USSD API credentials are kept off-client for security. Complete payment on the official NeliPlay web checkout and click 'Verify Paid Number' to unlock after backend confirmation.",
      };
    }

    const endpoint = runtime.proxyBaseUrl
      ? `${runtime.proxyBaseUrl}/api/v1/collect`
      : `${runtime.harakaBaseUrl}/api/v1/collect`;
    const headers = {
      "Content-Type": "application/json",
      Accept: "application/json",
    };
    if (!runtime.proxyBaseUrl && runtime.harakaApiKey) {
      headers["X-API-Key"] = runtime.harakaApiKey;
    }

    try {
      const res = await fetchImpl(endpoint, {
        method: "POST",
        headers,
        body: JSON.stringify({
          phone: normalizedPhone,
          amount: plan.amountTzs,
          description: `NeliPlay Premium (${plan.titleSwahili})`,
        }),
      });
      const json = await res.json().catch(() => ({}));
      const orderId = String(json.order_id || json.orderId || "").trim();

      if (!res.ok || !json.success || !orderId) {
        const errMsg = json.error || json.message || `Payment initiation failed (HTTP ${res.status}).`;
        onNotify({
          kind: "payment_issue",
          title: "Payment Not Started",
          body: errMsg,
          targetRoute: "me",
        });
        return { ok: false, status: "failed", error: errMsg };
      }

      // Persist pending order ONLY (never unlocks VIP yet!)
      const currentSub = store.getSubscription();
      store.saveSubscription({
        ...currentSub,
        pendingOrder: {
          orderId,
          planId: plan.id,
          planTitle: plan.titleSwahili,
          amountTzs: plan.amountTzs,
          phoneNumber: normalizedPhone,
          createdAtMs: Date.now(),
        },
      });

      onNotify({
        kind: "payment_issue",
        title: "Payment Pending Confirmation",
        body: `USSD prompt sent to ${normalizedPhone}. Enter your PIN to confirm ${plan.priceFormatted}.`,
        targetRoute: "me",
      });

      return {
        ok: true,
        status: "pending",
        orderId,
        plan,
        phoneNumber: normalizedPhone,
        message: json.message || `USSD push sent to ${normalizedPhone}. Approve on your phone, then verify.`,
      };
    } catch (err) {
      return {
        ok: false,
        status: "failed",
        error: `Network error contacting payment service: ${err?.message || "Check connection"}`,
      };
    }
  }

  /**
   * Authoritative backend verification of a pending HarakaPay order.
   * NEVER unlocks VIP unless the backend confirms status == completed/paid/success.
   */
  async function verifyOrderPaymentStatus({ orderId, user } = {}) {
    const currentSub = store.getSubscription();
    const targetOrderId = String(orderId || currentSub.pendingOrder?.orderId || "").trim();
    if (!targetOrderId) {
      return { ok: false, status: "missing_order", error: "No pending order ID to verify." };
    }

    const runtime = getPaymentRuntimeConfig();
    if (!runtime.proxyBaseUrl && !runtime.harakaApiKey) {
      return {
        ok: false,
        status: "backend_unconfigured",
        error: "Backend verification endpoint is not configured in this build.",
      };
    }

    const endpoint = runtime.proxyBaseUrl
      ? `${runtime.proxyBaseUrl}/api/v1/status/${encodeURIComponent(targetOrderId)}`
      : `${runtime.harakaBaseUrl}/api/v1/status/${encodeURIComponent(targetOrderId)}`;
    const headers = { Accept: "application/json" };
    if (!runtime.proxyBaseUrl && runtime.harakaApiKey) {
      headers["X-API-Key"] = runtime.harakaApiKey;
    }

    try {
      const res = await fetchImpl(endpoint, { headers });
      const json = await res.json().catch(() => ({}));
      const paymentObj = json.payment || json;
      const statusStr = String(paymentObj.status || "pending").trim().toLowerCase();

      if (!res.ok) {
        return {
          ok: false,
          status: "error",
          error: json.error || json.message || `Could not verify order (HTTP ${res.status}).`,
        };
      }

      if (isCompletedPaymentStatus(statusStr)) {
        const pending = currentSub.pendingOrder || {};
        const plan = getPlanById(pending.planId || "DAILY_1000");
        const now = Date.now();
        const isExtending = currentSub.isVerified && Number(currentSub.expiresAtMs || 0) > now;
        const baseStart = isExtending ? Number(currentSub.expiresAtMs) : now;
        const expiresAtMs = baseStart + plan.durationMs;

        const activated = store.saveSubscription({
          isVerified: true,
          planId: plan.id,
          planTitle: plan.titleSwahili,
          amountTzs: plan.amountTzs,
          currency: "TZS",
          phoneNumber: pending.phoneNumber || currentSub.phoneNumber || "",
          orderId: targetOrderId,
          activatedAtMs: isExtending ? currentSub.activatedAtMs : now,
          expiresAtMs,
          linkedUserUid: user?.uid || currentSub.linkedUserUid || "",
          linkedUserEmail: user?.email || currentSub.linkedUserEmail || "",
          provider: "harakapay",
          pendingOrder: null,
        });

        await syncVerifiedSubscriptionToFirebase(activated, user).catch(() => {});

        onNotify({
          kind: "payment_success",
          title: "Payment Verified — VIP Unlocked",
          body: `${plan.titleSwahili} (${plan.priceFormatted}) is now active across your NeliPlay account.`,
          targetRoute: "me",
        });

        return { ok: true, status: "completed", subscription: activated };
      }

      if (isFailedOrCancelledPaymentStatus(statusStr)) {
        store.saveSubscription({ ...currentSub, pendingOrder: null });
        onNotify({
          kind: "payment_issue",
          title: "Payment Failed or Cancelled",
          body: `Order ${targetOrderId} was ${statusStr}. No VIP access was unlocked.`,
          targetRoute: "me",
        });
        return {
          ok: false,
          status: statusStr,
          error: `Payment ${statusStr}. You can try again anytime.`,
        };
      }

      return {
        ok: true,
        status: "pending",
        message: "Payment is still pending confirmation on your phone. Please complete the USSD prompt and verify again.",
      };
    } catch (err) {
      return {
        ok: false,
        status: "network_error",
        error: `Could not verify payment status: ${err?.message || "Network error"}`,
      };
    }
  }

  function cancelPendingOrder() {
    const current = store.getSubscription();
    const updated = store.saveSubscription({ ...current, pendingOrder: null });
    return { ok: true, status: "cancelled", subscription: updated };
  }

  /**
   * Authoritative backend check against NeliPlay's shared Supabase (`public.nelitv_subscriptions`)
   * and Firebase RTDB (`nelitv_subscriptions`) so payments completed on Android Mobile, Android TV,
   * or nelitv.online automatically unlock VIP on Windows PC.
   */
  async function syncSubscriptionFromBackend({ user, phoneNumber } = {}) {
    const now = Date.now();
    const current = store.getSubscription();

    // 1. Check VIP / Free Forever accounts (same rule as Android NeliSubscriptionManager)
    const cleanEmail = String(user?.email || current.linkedUserEmail || "").trim().toLowerCase();
    if (
      cleanEmail === "alexbaineth@gmail.com" ||
      /^user[1-5]@login\.com$/.test(cleanEmail)
    ) {
      const vip = store.saveSubscription({
        isVerified: true,
        planId: "special_ad_free",
        planTitle: "VIP Account",
        amountTzs: 0,
        currency: "TZS",
        phoneNumber: "VIP",
        orderId: "VIP-ACCOUNT",
        activatedAtMs: now,
        expiresAtMs: now + 365 * 24 * 60 * 60 * 1000,
        linkedUserUid: user?.uid || "",
        linkedUserEmail: cleanEmail,
        provider: "neliplay_vip",
        pendingOrder: null,
      });
      return { ok: true, active: true, subscription: vip };
    }

    // 2. Verify against shared Supabase `public.nelitv_subscriptions` by phone number or email
    const supabaseKey = APP_IDENTITY.supabasePublishableKey;
    const supabaseUrl = APP_IDENTITY.supabaseUrl;
    if (supabaseUrl && supabaseKey) {
      const queries = [];
      if (phoneNumber && isValidTzPhoneNumber(phoneNumber)) {
        const variants = getPhoneVariants(phoneNumber);
        queries.push(
          `${supabaseUrl}/rest/v1/nelitv_subscriptions?phone_number=in.(${variants
            .map((v) => encodeURIComponent(v))
            .join(",")})&order=expires_at.desc&limit=1`
        );
      }
      if (cleanEmail) {
        queries.push(
          `${supabaseUrl}/rest/v1/nelitv_subscriptions?user_email=eq.${encodeURIComponent(
            cleanEmail
          )}&order=expires_at.desc&limit=1`
        );
      }

      for (const qUrl of queries) {
        try {
          const res = await fetchImpl(qUrl, {
            headers: {
              apikey: supabaseKey,
              Authorization: `Bearer ${supabaseKey}`,
              Accept: "application/json",
            },
          });
          if (!res.ok) continue;
          const rows = await res.json();
          const row = Array.isArray(rows) ? rows[0] : null;
          if (!row) continue;

          const expiresAtMs = Date.parse(row.expires_at || "") || 0;
          const activatedAtMs = Date.parse(row.activated_at || "") || now;
          const isActive =
            String(row.premium_status || "").toLowerCase() === "active" && expiresAtMs > now;
          if (isActive) {
            const plan = getPlanById(row.plan_id);
            const verifiedSub = store.saveSubscription({
              isVerified: true,
              planId: plan.id,
              planTitle: plan.titleSwahili,
              amountTzs: Number(row.amount_paid || plan.amountTzs),
              currency: "TZS",
              phoneNumber: String(row.phone_number || phoneNumber || ""),
              orderId: `SUPABASE-${row.phone_number || "SYNC"}`,
              activatedAtMs,
              expiresAtMs,
              linkedUserUid: user?.uid || row.user_id || "",
              linkedUserEmail: cleanEmail || row.user_email || "",
              provider: "supabase_verified",
              pendingOrder: null,
            });
            return { ok: true, active: true, subscription: verifiedSub, source: "supabase" };
          }
        } catch {
          // try next query
        }
      }
    }

    // 3. Verify against Firebase RTDB `nelitv_subscriptions/{uid}` when signed in
    if (user?.uid) {
      try {
        const res = await fetchImpl(
          `${firebase.databaseUrl}/nelitv_subscriptions/${encodeURIComponent(user.uid)}.json`
        );
        if (res.ok) {
          const rec = await res.json();
          const expiresAtMs = Number(rec?.expiresAtMs || 0);
          if (rec && rec.isVerified && expiresAtMs > now) {
            const plan = getPlanById(rec.planId);
            const verifiedSub = store.saveSubscription({
              isVerified: true,
              planId: plan.id,
              planTitle: rec.planTitle || plan.titleSwahili,
              amountTzs: Number(rec.amountTzs || plan.amountTzs),
              currency: "TZS",
              phoneNumber: String(rec.phoneNumber || ""),
              orderId: String(rec.orderId || "FIREBASE-SYNC"),
              activatedAtMs: Number(rec.activatedAtMs || now),
              expiresAtMs,
              linkedUserUid: user.uid,
              linkedUserEmail: cleanEmail,
              provider: "firebase_verified",
              pendingOrder: null,
            });
            return { ok: true, active: true, subscription: verifiedSub, source: "firebase" };
          }
        }
      } catch {
        // ignore
      }
    }

    // Expire stale local subscription if past expiresAtMs
    if (current.isVerified && Number(current.expiresAtMs || 0) <= now) {
      const expired = store.saveSubscription({ ...current, isVerified: false });
      return { ok: true, active: false, subscription: expired };
    }

    return {
      ok: true,
      active: Boolean(current.isVerified && Number(current.expiresAtMs || 0) > now),
      subscription: current,
    };
  }

  async function syncVerifiedSubscriptionToFirebase(sub, user) {
    if (!user?.uid || !sub?.isVerified) return;
    const savedSession = store.loadSession();
    const authParam = savedSession?.idToken ? `?auth=${encodeURIComponent(savedSession.idToken)}` : "";
    await fetchImpl(
      `${firebase.databaseUrl}/nelitv_subscriptions/${encodeURIComponent(user.uid)}.json${authParam}`,
      {
        method: "PUT",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          isVerified: true,
          planId: sub.planId,
          planTitle: sub.planTitle,
          amountTzs: sub.amountTzs,
          phoneNumber: sub.phoneNumber,
          orderId: sub.orderId,
          activatedAtMs: sub.activatedAtMs,
          expiresAtMs: sub.expiresAtMs,
          linkedUserUid: user.uid,
          linkedUserEmail: user.email || "",
          platform: "windows_pc",
          updatedAtMs: Date.now(),
        }),
      }
    );
  }

  function checkSubscriptionExpiryReminder() {
    const sub = store.getSubscription();
    if (!sub.isVerified || !sub.expiresAtMs) return false;
    const remainingMs = sub.expiresAtMs - Date.now();
    if (remainingMs > 0 && remainingMs <= 24 * 60 * 60 * 1000) {
      const hoursLeft = Math.max(1, Math.round(remainingMs / (60 * 60 * 1000)));
      onNotify({
        kind: "subscription_reminder",
        dedupeKey: `sub_exp_${sub.orderId}_${Math.floor(hoursLeft / 6)}`,
        title: "Subscription Expiring Soon",
        body: `Your NeliPlay ${sub.planTitle || "VIP"} pass expires in about ${hoursLeft} hour${
          hoursLeft === 1 ? "" : "s"
        }.`,
        targetRoute: "me",
      });
      return true;
    }
    return false;
  }

  return {
    SUBSCRIPTION_PLANS,
    getCurrentSubscription: () => store.getSubscription(),
    getAvailablePaymentOptions,
    initiateTanzaniaMobilePayment,
    verifyOrderPaymentStatus,
    cancelPendingOrder,
    syncSubscriptionFromBackend,
    checkSubscriptionExpiryReminder,
  };
}

module.exports = {
  SUBSCRIPTION_PLANS,
  getPlanById,
  normalizeTzPhoneNumber,
  isValidTzPhoneNumber,
  isCompletedPaymentStatus,
  isFailedOrCancelledPaymentStatus,
  createPaymentService,
};
