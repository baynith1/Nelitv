const { DEFAULT_NOTIFICATION_PREFS } = require("./secureStore");

const NOTIFICATION_CATEGORIES = Object.freeze([
  { id: "download_completed", label: "Downloads Completed", defaultRoute: "library", defaultTab: "downloads" },
  { id: "download_failed", label: "Downloads Failed", defaultRoute: "library", defaultTab: "downloads" },
  { id: "new_content", label: "New Content Announcements", defaultRoute: "home", defaultTab: "" },
  { id: "payment_success", label: "Successful Payments", defaultRoute: "me", defaultTab: "" },
  { id: "payment_issue", label: "Pending or Failed Payments", defaultRoute: "me", defaultTab: "" },
  { id: "subscription_reminder", label: "Subscription Reminders", defaultRoute: "me", defaultTab: "" },
  { id: "app_update", label: "Windows Application Updates", defaultRoute: "me", defaultTab: "", action: "open_windows_update" },
  { id: "account", label: "Important Account Alerts", defaultRoute: "me", defaultTab: "" },
]);

const CATEGORY_MAP = Object.fromEntries(NOTIFICATION_CATEGORIES.map((c) => [c.id, c]));

/**
 * Native Windows Notification Engine with:
 * - All 8 required categories and per-category user preferences
 * - Delivery even when NeliPlay is minimized or in the Windows System Tray
 * - Deduplication & cooldown throttling to prevent spam
 * - Click action routing back to the relevant page/tab inside NeliPlay
 */
function createNotificationService({
  store,
  NotificationCtor = null,
  resolveIcon = () => undefined,
  onRendererPush = () => {},
  onNotificationClick = () => {},
  dedupeWindowMs = 60_000,
}) {
  const recentKeys = new Map();
  const history = [];

  function pruneOldKeys(now) {
    for (const [k, ts] of recentKeys.entries()) {
      if (now - ts > dedupeWindowMs) recentKeys.delete(k);
    }
  }

  function isSupported() {
    return Boolean(NotificationCtor && typeof NotificationCtor.isSupported === "function" && NotificationCtor.isSupported());
  }

  function isCategoryEnabled(kind) {
    const settings = store.getSettings();
    if (!settings.notificationsEnabled) return false;
    const cats = { ...DEFAULT_NOTIFICATION_PREFS, ...(settings.notificationCategories || {}) };
    return cats[kind] !== false;
  }

  function notify({
    kind = "account",
    title = "NeliPlay",
    body = "",
    dedupeKey = "",
    targetRoute = "",
    targetTab = "",
    action = "",
  }) {
    const now = Date.now();
    pruneOldKeys(now);

    const effectiveKey = dedupeKey || `${kind}::${title}::${body}`;
    if (recentKeys.has(effectiveKey)) {
      return { sent: false, suppressed: "duplicate" };
    }
    recentKeys.set(effectiveKey, now);

    const catMeta = CATEGORY_MAP[kind] || CATEGORY_MAP.account;
    const record = {
      id: `notif_${now}_${Math.random().toString(36).slice(2, 6)}`,
      kind,
      categoryLabel: catMeta.label,
      title: String(title || "NeliPlay"),
      body: String(body || ""),
      targetRoute: targetRoute || catMeta.defaultRoute,
      targetTab: targetTab || catMeta.defaultTab || "",
      action: action || catMeta.action || "",
      timestampMs: now,
    };

    history.unshift(record);
    if (history.length > 40) history.length = 40;
    onRendererPush(record);

    if (!isCategoryEnabled(kind)) {
      return { sent: false, suppressed: "category_disabled", record };
    }

    if (!isSupported()) {
      return { sent: false, suppressed: "os_unsupported", record };
    }

    try {
      const cleanTitle = record.title.startsWith("NeliPlay")
        ? record.title
        : `NeliPlay — ${record.title}`;
      const nativeNotif = new NotificationCtor({
        title: cleanTitle,
        subtitle: "NeliPlay Desktop",
        body: record.body,
        icon: resolveIcon(),
        silent: false,
      });
      nativeNotif.on("click", () => {
        onNotificationClick({
          route: record.targetRoute,
          tab: record.targetTab,
          action: record.action,
          record,
        });
      });
      nativeNotif.show();
      return { sent: true, record };
    } catch (err) {
      return { sent: false, suppressed: "os_error", error: err?.message || "Notification error", record };
    }
  }

  return {
    NOTIFICATION_CATEGORIES,
    isSupported,
    isCategoryEnabled,
    notify,
    getHistory: () => [...history],
  };
}

module.exports = {
  NOTIFICATION_CATEGORIES,
  createNotificationService,
};
