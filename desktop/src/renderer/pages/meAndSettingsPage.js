import { el, safeImageUrl, svgIcon } from "../utils/dom.js";
import { renderCelebrationSettingsSection } from "../components/celebrationUi.js";

function createPasswordField({ id, placeholder, autocomplete = "current-password", disabled = false }) {
  const input = el("input", {
    id,
    type: "password",
    className: "form-input",
    placeholder,
    autocomplete,
    disabled,
  });

  let visible = false;
  const toggleBtn = el(
    "button",
    {
      type: "button",
      className: "password-toggle-btn",
      "aria-label": "Show password",
      "aria-pressed": "false",
      title: "Show password",
      onClick: () => {
        visible = !visible;
        input.type = visible ? "text" : "password";
        toggleBtn.setAttribute("aria-label", visible ? "Hide password" : "Show password");
        toggleBtn.setAttribute("aria-pressed", String(visible));
        toggleBtn.setAttribute("title", visible ? "Hide password" : "Show password");
        toggleBtn.replaceChildren(svgIcon(visible ? "eye_off" : "eye", 16));
      },
    },
    [svgIcon("eye", 16)]
  );

  const wrap = el("div", { className: "password-field-wrap" }, [input, toggleBtn]);
  return { wrap, input };
}

function toggleSwitch(isOn, label, onToggle) {
  return el("button", {
    type: "button",
    role: "switch",
    "aria-checked": String(Boolean(isOn)),
    "aria-label": label,
    className: `toggle-switch${isOn ? " on" : ""}`,
    onClick: () => onToggle(!isOn),
  });
}

function formatLocationSource(source) {
  const map = {
    windows_location: "Windows Location Services",
    geoip: "Country IP Geolocation",
    manual: "Manual Selection",
    cache: "Cached Region",
    timezone_locale: "Windows Region / Timezone",
  };
  return map[source] || "Auto-Detected";
}

function formatExpiryDate(ms) {
  if (!ms || Number(ms) <= 0) return "";
  try {
    return new Date(Number(ms)).toLocaleString(undefined, {
      year: "numeric",
      month: "short",
      day: "numeric",
      hour: "2-digit",
      minute: "2-digit",
    });
  } catch {
    return "";
  }
}

function getSwahiliPlanLabel(subscription) {
  const planId = String(subscription?.planId || "").toUpperCase();
  const rawTitle = String(subscription?.planTitle || "").trim();
  if (planId.includes("DAILY") || planId.includes("1000") || rawTitle.toLowerCase().includes("siku")) {
    return "Kifurushi cha Siku";
  }
  if (planId.includes("WEEKLY") || planId.includes("3000") || rawTitle.toLowerCase().includes("wiki")) {
    return "Kifurushi cha Wiki";
  }
  if (planId.includes("MONTHLY") || planId.includes("10000") || rawTitle.toLowerCase().includes("mwezi")) {
    return "Kifurushi cha Mwezi";
  }
  if (planId.includes("FOREVER") || planId.includes("LIFETIME")) {
    return "VIP Milele";
  }
  return rawTitle || "Kifurushi cha VIP";
}

function formatCompactCountdown(expiresAtMs) {
  const remainingMs = Math.max(0, Number(expiresAtMs || 0) - Date.now());
  if (remainingMs <= 0) return "Imeisha";
  const totalSec = Math.floor(remainingMs / 1000);
  const days = Math.floor(totalSec / 86400);
  const hours = Math.floor((totalSec % 86400) / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  const pad = (n) => String(n).padStart(2, "0");
  if (days > 0) {
    return `${days}d ${pad(hours)}h ${pad(mins)}m ${pad(secs)}s`;
  }
  return `${pad(hours)}:${pad(mins)}:${pad(secs)}`;
}

function computeStableGuestId(settings) {
  const seed = String(settings?.downloadFolder || "neliplay-desktop-pc");
  let hash = 7477341;
  for (let i = 0; i < seed.length; i += 1) {
    hash = ((hash << 5) - hash + seed.charCodeAt(i)) >>> 0;
  }
  return String(10000000 + (hash % 89999999));
}

function createGoogleLogoBadge() {
  return el(
    "span",
    {
      className: "me-google-g-badge",
      "aria-hidden": "true",
    },
    ["G"]
  );
}

function renderAuthPopupModal({
  authMode,
  authBusy,
  authError,
  authSuccess,
  authConfigStatus,
  onSetAuthMode,
  onEmailLogin,
  onEmailRegister,
  onPasswordReset,
  onGoogleSignIn,
  onCancelGoogleSignIn,
  onClose,
}) {
  const mode = authMode || "chooser";
  const backdrop = el("div", {
    className: "me-modal-overlay",
    role: "dialog",
    "aria-modal": "true",
    "aria-label": "Welcome to NeliPlay",
    onClick: (e) => {
      if (e.target === backdrop && !authBusy) onClose();
    },
  });

  const modal = el("div", { className: "me-auth-modal" });

  // Top bar with close X
  modal.appendChild(
    el("div", { className: "me-modal-top-bar" }, [
      mode !== "chooser"
        ? el(
            "button",
            {
              type: "button",
              className: "me-modal-back-btn",
              onClick: () => onSetAuthMode("chooser"),
            },
            [svgIcon("back", 16), el("span", { text: "Back" })]
          )
        : el("span"),
      el(
        "button",
        {
          type: "button",
          className: "me-modal-close-btn",
          "aria-label": "Close sign in dialog",
          disabled: Boolean(authBusy),
          onClick: onClose,
        },
        [svgIcon("close", 18)]
      ),
    ])
  );

  // Branded NeliPlay Header
  const logoSrc = safeImageUrl("../../assets/neliplay-logo.jpg");
  modal.appendChild(
    el("div", { className: "me-auth-brand-head" }, [
      el("div", { className: "me-auth-logo-ring" }, [
        logoSrc
          ? el("img", { src: logoSrc, alt: "NeliPlay logo", className: "me-auth-logo-img" })
          : el("span", { className: "me-auth-logo-fallback", text: "N" }),
      ]),
      el("h2", { className: "me-auth-title", text: "Welcome to NeliPlay" }),
      el("p", {
        className: "me-auth-subtitle",
        text: "Sync watchlist, history & VIP access across Mobile and Windows PC",
      }),
    ])
  );

  if (authError) {
    modal.appendChild(el("div", { className: "alert-box error", text: authError }));
  }
  if (authSuccess) {
    modal.appendChild(el("div", { className: "alert-box success", text: authSuccess }));
  }

  if (mode === "chooser") {
    // Primary Branded Chooser matching Mobile APK bottom sheet popup
    modal.appendChild(
      el(
        "button",
        {
          type: "button",
          className: "me-auth-pill-primary",
          disabled: Boolean(authBusy),
          onClick: () => onSetAuthMode("register"),
        },
        [svgIcon("mail", 18), el("span", { text: "Sign up with email" })]
      )
    );

    modal.appendChild(
      el(
        "button",
        {
          type: "button",
          className: "me-auth-pill-google",
          disabled: Boolean(authBusy),
          onClick: onGoogleSignIn,
        },
        [
          createGoogleLogoBadge(),
          el("span", {
            text: authBusy === "google" ? "Waiting for Google Sign-In..." : "Continue with Google",
          }),
        ]
      )
    );

    if (authBusy === "google") {
      modal.appendChild(
        el("button", {
          type: "button",
          className: "btn btn-danger btn-sm",
          style: "width:100%;margin-top:8px;",
          text: "Cancel Browser Sign-In",
          onClick: onCancelGoogleSignIn,
        })
      );
    }

    modal.appendChild(el("div", { className: "auth-divider", text: "OR" }));

    modal.appendChild(
      el("button", {
        type: "button",
        className: "me-auth-pill-secondary",
        disabled: Boolean(authBusy),
        text: "Log in",
        onClick: () => onSetAuthMode("login"),
      })
    );

    modal.appendChild(
      el("p", {
        className: "me-auth-legal",
        text: "By continuing, you agree to NeliPlay User Agreement and Privacy Policy.",
      })
    );
  } else {
    // Auth Mode Tabs: Email Login | Create Account | Reset Password
    modal.appendChild(
      el("div", { className: "auth-tab-bar", role: "tablist", "aria-label": "Email authentication options" }, [
        el("button", {
          type: "button",
          role: "tab",
          "aria-selected": String(mode === "login"),
          className: `auth-tab${mode === "login" ? " active" : ""}`,
          text: "Email Login",
          onClick: () => onSetAuthMode("login"),
        }),
        el("button", {
          type: "button",
          role: "tab",
          "aria-selected": String(mode === "register"),
          className: `auth-tab${mode === "register" ? " active" : ""}`,
          text: "Create Account",
          onClick: () => onSetAuthMode("register"),
        }),
        el("button", {
          type: "button",
          role: "tab",
          "aria-selected": String(mode === "forgot"),
          className: `auth-tab${mode === "forgot" ? " active" : ""}`,
          text: "Reset Password",
          onClick: () => onSetAuthMode("forgot"),
        }),
      ])
    );

    if (mode === "login") {
      const emailInput = el("input", {
        id: "auth-login-email",
        type: "text",
        className: "form-input",
        placeholder: "Email address or username",
        autocomplete: "username",
        disabled: Boolean(authBusy),
      });
      const passField = createPasswordField({
        id: "auth-login-password",
        placeholder: "Enter your password",
        autocomplete: "current-password",
        disabled: Boolean(authBusy),
      });

      modal.appendChild(
        el(
          "form",
          {
            onSubmit: (e) => {
              e.preventDefault();
              onEmailLogin({
                email: emailInput.value,
                password: passField.input.value,
              });
            },
          },
          [
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-login-email", text: "Email or Username" }),
              emailInput,
            ]),
            el("div", { className: "form-group" }, [
              el("div", { style: "display:flex;justify-content:space-between;align-items:center;margin-bottom:6px;" }, [
                el("label", {
                  className: "form-label",
                  for: "auth-login-password",
                  style: "margin-bottom:0;",
                  text: "Password",
                }),
                el("button", {
                  type: "button",
                  className: "link-btn",
                  text: "Forgot password?",
                  onClick: () => onSetAuthMode("forgot"),
                }),
              ]),
              passField.wrap,
            ]),
            el("button", {
              type: "submit",
              className: "me-auth-pill-primary",
              disabled: Boolean(authBusy),
              text: authBusy === "email_login" ? "Signing In..." : "Sign In with Email",
            }),
          ]
        )
      );
    } else if (mode === "register") {
      const nameInput = el("input", {
        id: "auth-reg-name",
        type: "text",
        className: "form-input",
        placeholder: "Full Name",
        autocomplete: "name",
        disabled: Boolean(authBusy),
      });
      const emailInput = el("input", {
        id: "auth-reg-email",
        type: "email",
        className: "form-input",
        placeholder: "you@example.com",
        autocomplete: "email",
        disabled: Boolean(authBusy),
      });
      const passField = createPasswordField({
        id: "auth-reg-password",
        placeholder: "At least 6 characters",
        autocomplete: "new-password",
        disabled: Boolean(authBusy),
      });
      const confirmField = createPasswordField({
        id: "auth-reg-confirm",
        placeholder: "Re-enter your password",
        autocomplete: "new-password",
        disabled: Boolean(authBusy),
      });

      modal.appendChild(
        el(
          "form",
          {
            onSubmit: (e) => {
              e.preventDefault();
              onEmailRegister({
                fullName: nameInput.value,
                email: emailInput.value,
                password: passField.input.value,
                confirmPassword: confirmField.input.value,
              });
            },
          },
          [
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-reg-name", text: "Full Name" }),
              nameInput,
            ]),
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-reg-email", text: "Email Address" }),
              emailInput,
            ]),
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-reg-password", text: "Password" }),
              passField.wrap,
            ]),
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-reg-confirm", text: "Confirm Password" }),
              confirmField.wrap,
            ]),
            el("button", {
              type: "submit",
              className: "me-auth-pill-primary",
              disabled: Boolean(authBusy),
              text: authBusy === "email_register" ? "Creating Account..." : "Create NeliPlay Account",
            }),
          ]
        )
      );
    } else {
      const resetEmailInput = el("input", {
        id: "auth-reset-email",
        type: "email",
        className: "form-input",
        placeholder: "Enter your registered email address",
        autocomplete: "email",
        disabled: Boolean(authBusy),
      });

      modal.appendChild(
        el(
          "form",
          {
            onSubmit: (e) => {
              e.preventDefault();
              onPasswordReset({ email: resetEmailInput.value });
            },
          },
          [
            el("div", { className: "form-group" }, [
              el("label", { className: "form-label", for: "auth-reset-email", text: "Registered Email" }),
              resetEmailInput,
            ]),
            el("button", {
              type: "submit",
              className: "me-auth-pill-primary",
              style: "margin-bottom:10px;",
              disabled: Boolean(authBusy),
              text: authBusy === "password_reset" ? "Sending Reset Link..." : "Send Password Reset Email",
            }),
            el("button", {
              type: "button",
              className: "link-btn",
              text: "← Back to Email Login",
              onClick: () => onSetAuthMode("login"),
            }),
          ]
        )
      );
    }

    modal.appendChild(el("div", { className: "auth-divider", text: "OR" }));
    modal.appendChild(
      el(
        "button",
        {
          type: "button",
          className: "me-auth-pill-google",
          disabled: Boolean(authBusy),
          onClick: onGoogleSignIn,
        },
        [
          createGoogleLogoBadge(),
          el("span", {
            text: authBusy === "google" ? "Waiting for Google Sign-In..." : "Continue with Google",
          }),
        ]
      )
    );
  }

  if (authConfigStatus && !authConfigStatus.googleDesktopClientConfigured) {
    modal.appendChild(
      el("div", {
        className: "alert-box info",
        style: "margin-top:12px;margin-bottom:0;font-size:11.5px;",
        text: "Google OAuth note: Configure NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID in the desktop release build for one-click Google Browser Sign-In.",
      })
    );
  }

  backdrop.appendChild(modal);
  return backdrop;
}

function renderPaymentPopupModal({
  region,
  paymentOptions,
  subscription,
  selectedPlanId,
  paymentBusy,
  paymentError,
  paymentSuccess,
  onSelectPlan,
  onInitiateTzPayment,
  onVerifyPaymentOrder,
  onCancelPendingPayment,
  onSyncSubscription,
  onOpenExternalUrl,
  onClose,
}) {
  const isVipActive = Boolean(
    subscription?.isVerified && Number(subscription.expiresAtMs || 0) > Date.now()
  );
  const plans = paymentOptions?.plans || [];
  const activePlanId = selectedPlanId || plans[1]?.id || "WEEKLY_3000";
  const tzMethod = (paymentOptions?.methods || []).find((m) => m.id === "harakapay_tz");
  const intlMethod = (paymentOptions?.methods || []).find((m) => m.id === "international_web_checkout");
  const pendingOrder = subscription?.pendingOrder || null;

  const backdrop = el("div", {
    className: "me-modal-overlay",
    role: "dialog",
    "aria-modal": "true",
    "aria-label": "VIP Subscription & Payments",
    onClick: (e) => {
      if (e.target === backdrop && !paymentBusy) onClose();
    },
  });

  const modal = el("div", { className: "me-sheet-modal" });

  modal.appendChild(
    el("div", { className: "me-sheet-header" }, [
      el("div", { style: "display:flex;align-items:center;gap:10px;" }, [
        el("div", { className: "me-menu-icon amber" }, [svgIcon("crown", 18)]),
        el("div", {}, [
          el("h2", { style: "margin:0;font-size:18px;font-weight:800;", text: "VIP Subscription & Payments" }),
          el("div", {
            style: "font-size:12px;color:var(--text-muted);",
            text: isVipActive ? "VIP Verified & Synced" : "Unlock Azam Live TV & Premium Access",
          }),
        ]),
      ]),
      el(
        "button",
        {
          type: "button",
          className: "me-modal-close-btn",
          "aria-label": "Close payment dialog",
          disabled: Boolean(paymentBusy),
          onClick: onClose,
        },
        [svgIcon("close", 18)]
      ),
    ])
  );

  const body = el("div", { className: "me-sheet-body" });

  if (isVipActive) {
    body.appendChild(
      el("div", {
        className: "alert-box success",
        text: `Active Plan: ${getSwahiliPlanLabel(subscription)} • Valid until ${
          formatExpiryDate(subscription.expiresAtMs) || "Active"
        }${subscription.phoneNumber ? ` • Linked: ${subscription.phoneNumber}` : ""}`,
      })
    );
  }

  if (paymentError) {
    body.appendChild(el("div", { className: "alert-box error", text: paymentError }));
  }
  if (paymentSuccess) {
    body.appendChild(el("div", { className: "alert-box success", text: paymentSuccess }));
  }

  if (pendingOrder && pendingOrder.orderId) {
    body.appendChild(
      el("div", { className: "alert-box info" }, [
        el("div", {
          style: "font-weight:700;margin-bottom:4px;",
          text: `Pending Mobile Money Order (${pendingOrder.planTitle || pendingOrder.planId})`,
        }),
        el("div", {
          style: "font-size:12px;margin-bottom:10px;",
          text: `Order: ${pendingOrder.orderId} • Phone: ${pendingOrder.phoneNumber}. Complete the USSD PIN prompt on your phone, then verify below.`,
        }),
        el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;" }, [
          el("button", {
            type: "button",
            className: "btn btn-primary btn-sm",
            disabled: paymentBusy,
            text: paymentBusy ? "Verifying..." : "Verify Payment Now",
            onClick: () => onVerifyPaymentOrder(pendingOrder.orderId),
          }),
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            disabled: paymentBusy,
            text: "Cancel Pending Order",
            onClick: onCancelPendingPayment,
          }),
        ]),
      ])
    );
  }

  if (plans.length > 0) {
    body.appendChild(
      el(
        "div",
        { className: "chip-bar", style: "margin-bottom:14px;" },
        plans.map((p) =>
          el("button", {
            type: "button",
            className: `chip${activePlanId === p.id ? " active" : ""}`,
            text: `${p.titleSwahili} • ${p.priceFormatted}`,
            onClick: () => onSelectPlan(p.id),
          })
        )
      )
    );
  }

  if (tzMethod) {
    const phoneInput = el("input", {
      type: "tel",
      className: "form-input",
      placeholder: "07XXXXXXXX or 06XXXXXXXX",
      style: "flex:1;min-width:180px;",
      value: subscription?.phoneNumber && subscription.phoneNumber !== "VIP" ? subscription.phoneNumber : "",
    });
    body.appendChild(
      el("div", { style: "margin-bottom:16px;" }, [
        el("div", { style: "font-size:13px;font-weight:700;margin-bottom:4px;", text: tzMethod.name }),
        el("div", {
          style: "font-size:12px;color:var(--text-muted);margin-bottom:10px;",
          text: tzMethod.description,
        }),
        tzMethod.directCollectReady
          ? el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;" }, [
              phoneInput,
              el("button", {
                type: "button",
                className: "btn btn-primary btn-sm",
                disabled: paymentBusy,
                text: paymentBusy ? "Sending USSD..." : "Pay via Mobile Money",
                onClick: () => onInitiateTzPayment({ planId: activePlanId, phone: phoneInput.value }),
              }),
            ])
          : el("button", {
              type: "button",
              className: "btn btn-primary btn-sm",
              style: "width:100%;",
              text: "Open Official NeliPlay Checkout (nelitv.online)",
              onClick: () => onOpenExternalUrl(tzMethod.webCheckoutUrl),
            }),
      ])
    );
  } else if (intlMethod) {
    body.appendChild(
      el("div", { style: "margin-bottom:16px;" }, [
        el("div", { style: "font-size:13px;font-weight:700;margin-bottom:4px;", text: intlMethod.name }),
        el("div", {
          style: "font-size:12px;color:var(--text-muted);margin-bottom:10px;",
          text: intlMethod.description,
        }),
        el("button", {
          type: "button",
          className: "btn btn-primary btn-sm",
          style: "width:100%;",
          text: `Continue to ${intlMethod.provider} Checkout`,
          onClick: () => onOpenExternalUrl(intlMethod.webCheckoutUrl),
        }),
      ])
    );
  } else {
    body.appendChild(
      el("div", {
        className: "alert-box info",
        style: "font-size:12px;",
        text: `Detected region: ${region?.countryName || "International"} (${
          region?.countryCode || "US"
        }). Mobile Money VIP subscriptions are currently active in Tanzania (TZ).`,
      })
    );
  }

  const restorePhoneInput = el("input", {
    type: "tel",
    className: "form-input",
    placeholder: "Paid TZ phone (e.g. 0712345678)",
    style: "flex:1;min-width:170px;",
  });
  body.appendChild(
    el("div", { style: "border-top:1px solid var(--border-subtle);padding-top:14px;margin-top:8px;" }, [
      el("div", {
        style: "font-size:12.5px;font-weight:700;color:var(--text-secondary);margin-bottom:8px;",
        text: "Verify / Restore Subscription from Backend",
      }),
      el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;" }, [
        restorePhoneInput,
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          disabled: paymentBusy,
          text: paymentBusy ? "Checking..." : "Verify Access",
          onClick: () => onSyncSubscription(restorePhoneInput.value),
        }),
      ]),
    ])
  );

  modal.appendChild(body);
  backdrop.appendChild(modal);
  return backdrop;
}

function renderSettingsPopupModal({
  appInfo,
  settings,
  region,
  supportedCountries,
  locationBusy,
  locationNotice,
  notificationCategories,
  windowsUpdate,
  updaterState,
  checkingUpdate,
  onDetectWindowsLocation,
  onSelectManualCountry,
  onUpdateSettings,
  onSendTestNotification,
  onChooseDownloadFolder,
  onClearWatchHistory,
  onClearSearchHistory,
  onCheckWindowsUpdate,
  onOpenWindowsUpdateModal,
  celebrationState,
  celebrationStudioData,
  onUpdateCelebrationPrefs,
  onSetCelebrationCountry,
  onResetCelebrationCountry,
  onPreviewCelebrationTheme,
  onRestoreOriginalCelebration,
  onTestCelebrationNotification,
  onAdminToggleCelebrationEvent,
  onAdminAddCelebrationHoliday,
  onAdminPublishCelebrationPromo,
  onAdminTerminateCelebrationPromo,
  onAdminSimulateCelebration,
  onAdminStopCelebrationSimulation,
  onClose,
}) {
  const notifCats = notificationCategories || [];
  const savedNotifPrefs = settings?.notificationCategories || {};
  const notificationsMasterOn = Boolean(settings?.notificationsEnabled);
  const countries = supportedCountries || [];
  const manualVal = settings?.locationMode === "manual" ? settings?.manualCountryCode || "" : "AUTO";

  const backdrop = el("div", {
    className: "me-modal-overlay",
    role: "dialog",
    "aria-modal": "true",
    "aria-label": "App Settings",
    onClick: (e) => {
      if (e.target === backdrop) onClose();
    },
  });

  const modal = el("div", { className: "me-sheet-modal me-settings-modal" });

  modal.appendChild(
    el("div", { className: "me-sheet-header" }, [
      el("div", { style: "display:flex;align-items:center;gap:10px;" }, [
        el("div", { className: "me-menu-icon pink" }, [svgIcon("settings", 18)]),
        el("div", {}, [
          el("h2", { style: "margin:0;font-size:18px;font-weight:800;", text: "App Settings" }),
          el("div", {
            style: "font-size:12px;color:var(--text-muted);",
            text: "Region, notifications, downloads, audio & themes",
          }),
        ]),
      ]),
      el(
        "button",
        {
          type: "button",
          className: "me-modal-close-btn",
          "aria-label": "Close settings",
          onClick: onClose,
        },
        [svgIcon("close", 18)]
      ),
    ])
  );

  const body = el("div", { className: "me-sheet-body" }, [
    // Location & Regional Content
    el("div", { className: "settings-row", style: "flex-direction:column;align-items:stretch;gap:10px;" }, [
      el("div", { style: "display:flex;justify-content:space-between;align-items:flex-start;gap:12px;flex-wrap:wrap;" }, [
        el("div", { style: "flex:1;min-width:220px;" }, [
          el("div", { style: "font-weight:700;font-size:14px;", text: "Location & Regional Content" }),
          el("div", {
            style: "font-size:12.5px;color:var(--text-muted);margin-top:3px;line-height:1.45;",
            text: region
              ? `Current Region: ${region.countryName} (${region.countryCode}) • Source: ${formatLocationSource(
                  region.source
                )} • ${
                  region.isTanzania
                    ? "Swahili Narrated & Azam Live TV enabled"
                    : region.isSwahiliRegion
                    ? "Swahili Narrated enabled • Azam Live TV is TZ-only"
                    : "International catalog • Azam Live TV is TZ-only"
                }`
              : "Detecting region...",
          }),
        ]),
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          disabled: locationBusy,
          text: locationBusy ? "Detecting..." : "Detect via Windows Location",
          onClick: onDetectWindowsLocation,
        }),
      ]),
      locationNotice
        ? el("div", {
            className: "alert-box info",
            style: "margin:0;font-size:12px;",
            text: locationNotice,
          })
        : null,
      el("div", { style: "display:flex;align-items:center;justify-content:space-between;gap:12px;flex-wrap:wrap;" }, [
        el("span", {
          style: "font-size:12.5px;color:var(--text-secondary);",
          text: "Country Override:",
        }),
        el(
          "select",
          {
            className: "form-select",
            style: "width:230px;",
            "aria-label": "Country selection",
            onChange: (e) => onSelectManualCountry(e.target.value),
          },
          [
            el("option", { value: "AUTO", selected: manualVal === "AUTO", text: "Auto-Detect (Recommended)" }),
            ...countries.map((c) =>
              el("option", {
                value: c.code,
                selected: manualVal === c.code,
                text: `${c.name} (${c.code})`,
              })
            ),
          ]
        ),
      ]),
    ]),

    // Native Windows Notifications
    el("div", { className: "settings-row", style: "flex-direction:column;align-items:stretch;gap:10px;" }, [
      el("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:12px;" }, [
        el("div", {}, [
          el("div", { style: "font-weight:700;font-size:14px;", text: "Native Windows Notifications" }),
          el("div", {
            style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
            text: "Deliver desktop alerts even when minimized to System Tray.",
          }),
        ]),
        el("div", { style: "display:flex;align-items:center;gap:10px;flex-shrink:0;" }, [
          el("button", {
            type: "button",
            className: "btn btn-secondary btn-sm",
            text: "Send Test",
            onClick: onSendTestNotification,
          }),
          toggleSwitch(notificationsMasterOn, "Enable Windows Notifications", (val) =>
            onUpdateSettings({ notificationsEnabled: val })
          ),
        ]),
      ]),
      notifCats.length > 0
        ? el(
            "div",
            { className: "notif-cat-grid" },
            notifCats.map((cat) => {
              const catEnabled = notificationsMasterOn && savedNotifPrefs[cat.id] !== false;
              return el("div", { className: "notif-cat-tile" }, [
                el("span", { text: cat.label }),
                toggleSwitch(catEnabled, cat.label, (val) =>
                  onUpdateSettings({
                    notificationsEnabled: val ? true : settings?.notificationsEnabled,
                    notificationCategories: {
                      ...savedNotifPrefs,
                      [cat.id]: val,
                    },
                  })
                ),
              ]);
            })
          )
        : null,
    ]),

    // Download folder
    el("div", { className: "settings-row" }, [
      el("div", { style: "min-width:0;flex:1;" }, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Download Location" }),
        el("div", {
          className: "folder-path",
          style: "margin-top:4px;",
          text: settings?.downloadFolder || "Default Downloads/NeliPlay",
        }),
      ]),
      el("button", {
        type: "button",
        className: "btn btn-secondary btn-sm",
        text: "Change Folder",
        onClick: onChooseDownloadFolder,
      }),
    ]),

    // System Tray
    el("div", { className: "settings-row" }, [
      el("div", {}, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Minimize to Windows System Tray" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text: "Keep NeliPlay available in the Windows taskbar tray when minimized.",
        }),
      ]),
      toggleSwitch(Boolean(settings?.systemTrayEnabled), "Enable Windows System Tray", (val) =>
        onUpdateSettings({ systemTrayEnabled: val })
      ),
    ]),

    // Preferred Audio Language
    el("div", { className: "settings-row" }, [
      el("div", {}, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Preferred Audio Language" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text: "Default audio selection when multiple sources exist.",
        }),
      ]),
      el(
        "select",
        {
          className: "form-select",
          style: "width:170px;",
          onChange: (e) => onUpdateSettings({ preferredAudio: e.target.value }),
        },
        [
          el("option", { value: "AUTO", selected: settings?.preferredAudio === "AUTO", text: "Auto" }),
          el("option", {
            value: "SWAHILI",
            selected: settings?.preferredAudio === "SWAHILI",
            text: "Swahili Narrated",
          }),
          el("option", {
            value: "ORIGINAL",
            selected: settings?.preferredAudio === "ORIGINAL",
            text: "Original Audio",
          }),
        ]
      ),
    ]),

    // Auto Updates
    el("div", { className: "settings-row" }, [
      el("div", { style: "flex:1;" }, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Windows Desktop Auto-Updates" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text:
            updaterState?.statusMessage ||
            windowsUpdate?.statusMessage ||
            `Current build v${appInfo?.version || "5.9.2"} • Checks GitHub Releases (baynith1/Nelitv).`,
        }),
      ]),
      el("div", { style: "display:flex;gap:8px;flex-shrink:0;" }, [
        windowsUpdate?.updateAvailable || updaterState?.stage === "available" || updaterState?.stage === "downloaded"
          ? el("button", {
              type: "button",
              className: "btn btn-primary btn-sm",
              text:
                updaterState?.stage === "downloaded"
                  ? "Install Ready Update"
                  : `Review v${windowsUpdate?.latestVersion || updaterState?.latestVersion || ""}`,
              onClick: onOpenWindowsUpdateModal,
            })
          : null,
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          disabled: checkingUpdate || updaterState?.stage === "downloading",
          text: checkingUpdate ? "Checking..." : "Check for Updates",
          onClick: onCheckWindowsUpdate,
        }),
      ]),
    ]),

    // Privacy & Local History
    el("div", { className: "settings-row" }, [
      el("div", {}, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Privacy & Local History" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text: "Clear Continue Watching, Watch History, or Search History stored on this PC.",
        }),
      ]),
      el("div", { style: "display:flex;gap:8px;flex-wrap:wrap;" }, [
        el("button", {
          type: "button",
          className: "btn btn-danger btn-sm",
          text: "Clear Watch History",
          onClick: onClearWatchHistory,
        }),
        el("button", {
          type: "button",
          className: "btn btn-secondary btn-sm",
          text: "Clear Search History",
          onClick: onClearSearchHistory,
        }),
      ]),
    ]),

    // Celebration Engine Settings
    celebrationState
      ? renderCelebrationSettingsSection({
          state: celebrationState,
          countries: supportedCountries || [],
          studioData: celebrationStudioData,
          onUpdatePrefs: onUpdateCelebrationPrefs,
          onSetCountry: onSetCelebrationCountry,
          onResetCountry: onResetCelebrationCountry,
          onPreviewTheme: onPreviewCelebrationTheme,
          onRestoreOriginal: onRestoreOriginalCelebration,
          onTestNotification: onTestCelebrationNotification,
          onAdminToggleEvent: onAdminToggleCelebrationEvent,
          onAdminAddHoliday: onAdminAddCelebrationHoliday,
          onAdminPublishPromo: onAdminPublishCelebrationPromo,
          onAdminTerminatePromo: onAdminTerminateCelebrationPromo,
          onAdminSimulate: onAdminSimulateCelebration,
          onAdminStopSimulation: onAdminStopCelebrationSimulation,
        })
      : null,
  ]);

  modal.appendChild(body);
  backdrop.appendChild(modal);
  return backdrop;
}

export function renderMeAndSettingsPage({
  appInfo,
  user,
  library,
  downloads,
  authMode,
  authBusy,
  authError,
  authSuccess,
  authConfigStatus,
  meAuthModalOpen,
  mePayModalOpen,
  meSettingsOpen,
  settings,
  region,
  supportedCountries,
  locationBusy,
  locationNotice,
  paymentOptions,
  subscription,
  selectedPlanId,
  paymentBusy,
  paymentError,
  paymentSuccess,
  notificationCategories,
  windowsUpdate,
  updaterState,
  checkingUpdate,
  onOpenAuthModal,
  onCloseAuthModal,
  onOpenPayModal,
  onClosePayModal,
  onOpenSettingsModal,
  onCloseSettingsModal,
  onOpenLibraryTab,
  onOpenQrPopup,
  onSetAuthMode,
  onEmailLogin,
  onEmailRegister,
  onPasswordReset,
  onGoogleSignIn,
  onCancelGoogleSignIn,
  onLogout,
  onSelectPlan,
  onInitiateTzPayment,
  onVerifyPaymentOrder,
  onCancelPendingPayment,
  onSyncSubscription,
  onOpenExternalUrl,
  onDetectWindowsLocation,
  onSelectManualCountry,
  onUpdateSettings,
  onSendTestNotification,
  onChooseDownloadFolder,
  onClearWatchHistory,
  onClearSearchHistory,
  onCheckWindowsUpdate,
  onOpenWindowsUpdateModal,
  celebrationState,
  celebrationStudioData,
  onUpdateCelebrationPrefs,
  onSetCelebrationCountry,
  onResetCelebrationCountry,
  onPreviewCelebrationTheme,
  onRestoreOriginalCelebration,
  onTestCelebrationNotification,
  onAdminToggleCelebrationEvent,
  onAdminAddCelebrationHoliday,
  onAdminPublishCelebrationPromo,
  onAdminTerminateCelebrationPromo,
  onAdminSimulateCelebration,
  onAdminStopCelebrationSimulation,
}) {
  const versionStr = appInfo?.version || "5.9.2";
  const isVipActive = Boolean(
    subscription?.isVerified && Number(subscription.expiresAtMs || 0) > Date.now()
  );
  const isTanzania = Boolean(region?.isTanzania);
  const historyCount = Array.isArray(library?.watchHistory) ? library.watchHistory.length : 0;
  const myListCount = Array.isArray(library?.favorites) ? library.favorites.length : 0;
  const downloadsCount = Array.isArray(downloads) ? downloads.length : 0;
  const hasUpdate = Boolean(
    windowsUpdate?.updateAvailable ||
      updaterState?.stage === "available" ||
      updaterState?.stage === "downloaded"
  );

  const page = el("div", { className: "me-mobile-shell" });

  // 1. Sleek Mobile-Matched Header Bar ("| Me" + QR & Settings circular icon buttons)
  page.appendChild(
    el("div", { className: "me-top-header" }, [
      el("div", { className: "me-title-cluster" }, [
        el("span", { className: "me-accent-bar", "aria-hidden": "true" }),
        el("h1", { className: "me-main-title", text: "Me" }),
      ]),
      el("div", { className: "me-header-actions" }, [
        el(
          "button",
          {
            type: "button",
            className: "me-circle-icon-btn pink",
            title: "Install NeliPlay Mobile APK (QR)",
            "aria-label": "Install NeliPlay Mobile App QR",
            onClick: () => onOpenQrPopup && onOpenQrPopup(),
          },
          [svgIcon("qr", 19)]
        ),
        el(
          "button",
          {
            type: "button",
            className: "me-circle-icon-btn orange",
            title: "App Settings",
            "aria-label": "Open App Settings",
            onClick: () => onOpenSettingsModal && onOpenSettingsModal(),
          },
          [svgIcon("settings", 19)]
        ),
      ]),
    ])
  );

  // 2. Hero Sign-In / Profile Card (identical visual hierarchy to Mobile APK Me page)
  const heroCard = el("section", { className: "me-hero-card" });
  if (user) {
    const photoSrc = safeImageUrl(user.photoUrl);
    const initials = (user.displayName || "N")
      .split(/\s+/)
      .map((p) => p[0])
      .join("")
      .slice(0, 2)
      .toUpperCase();
    const providerLabel =
      user.provider === "google.com"
        ? "Google Account"
        : user.provider === "free_forever_vip"
        ? "VIP Account"
        : "Email Account";

    heroCard.appendChild(
      el("div", { className: "me-hero-profile-row" }, [
        el("div", { className: "me-hero-avatar-box signed-in" }, [
          photoSrc
            ? el("img", { src: photoSrc, alt: user.displayName, className: "me-hero-avatar-img" })
            : el("span", { className: "me-hero-avatar-initials", text: initials }),
        ]),
        el("div", { className: "me-hero-text-col" }, [
          el("div", { className: "me-hero-heading", text: user.displayName || "NeliPlay Viewer" }),
          el("div", { className: "me-hero-sub", text: user.email || "Synced with NeliPlay" }),
          el("div", { className: "me-hero-badges" }, [
            el("span", { className: "me-id-chip", text: providerLabel }),
            el("span", { className: "badge pink", text: "AD-FREE PC" }),
            isVipActive ? el("span", { className: "badge live", text: "VIP ACTIVE" }) : null,
          ]),
        ]),
      ])
    );

    if (authSuccess) {
      heroCard.appendChild(el("div", { className: "alert-box success", style: "margin:14px 0 0;", text: authSuccess }));
    }

    heroCard.appendChild(
      el("div", { className: "me-hero-signed-actions" }, [
        el("button", {
          type: "button",
          className: "me-hero-logout-btn",
          text: "Log Out",
          onClick: onLogout,
        }),
      ])
    );
  } else {
    const guestId = computeStableGuestId(settings);
    heroCard.appendChild(
      el("div", { className: "me-hero-profile-row" }, [
        el("div", { className: "me-hero-avatar-box guest" }, [svgIcon("me", 30)]),
        el("div", { className: "me-hero-text-col" }, [
          el("div", { className: "me-hero-heading", text: "Sign in to NeliPlay" }),
          el("div", { className: "me-hero-sub", text: "Sync watchlist, history & VIP access" }),
          el("span", { className: "me-id-chip", text: `ID: ${guestId}` }),
        ]),
      ])
    );
    heroCard.appendChild(
      el("button", {
        type: "button",
        className: "me-hero-cta",
        text: "Log in / Sign up",
        onClick: () => onOpenAuthModal && onOpenAuthModal("chooser"),
      })
    );
  }
  page.appendChild(heroCard);

  // 3. Compact Tanzania-Only VIP Subscription & Live Countdown Card (between Hero Card & 3-Tile Bento Row)
  if (isTanzania) {
    const vipCard = el("button", {
      type: "button",
      className: `me-tz-vip-card${isVipActive ? " active" : ""}`,
      onClick: () => onOpenPayModal && onOpenPayModal(),
    });

    if (isVipActive) {
      const countdownEl = el("span", {
        className: "me-tz-countdown-pill",
        text: formatCompactCountdown(subscription.expiresAtMs),
      });

      // Self-cleaning 1-second live countdown ticker
      const expiresAtMs = Number(subscription.expiresAtMs || 0);
      if (expiresAtMs > Date.now()) {
        const timer = setInterval(() => {
          if (!countdownEl.isConnected) {
            clearInterval(timer);
            return;
          }
          countdownEl.textContent = formatCompactCountdown(expiresAtMs);
          if (Date.now() >= expiresAtMs) {
            clearInterval(timer);
          }
        }, 1000);
      }

      vipCard.appendChild(
        el("div", { className: "me-tz-vip-left" }, [
          el("div", { className: "me-tz-vip-icon active" }, [svgIcon("crown", 18)]),
          el("div", { className: "me-tz-vip-info" }, [
            el("div", { className: "me-tz-vip-title-row" }, [
              el("span", { className: "me-tz-vip-title", text: getSwahiliPlanLabel(subscription) }),
              el("span", { className: "me-tz-active-pill", text: "ACTIVE" }),
            ]),
            el("div", {
              className: "me-tz-vip-sub",
              text: subscription?.phoneNumber ? `IMEUNGANISHWA • ${subscription.phoneNumber}` : "VIP Tanzania Imethibitishwa",
            }),
          ]),
        ])
      );
      vipCard.appendChild(
        el("div", { className: "me-tz-vip-right" }, [
          countdownEl,
          svgIcon("chevron_right", 16),
        ])
      );
    } else {
      vipCard.appendChild(
        el("div", { className: "me-tz-vip-left" }, [
          el("div", { className: "me-tz-vip-icon" }, [svgIcon("crown", 18)]),
          el("div", { className: "me-tz-vip-info" }, [
            el("div", { className: "me-tz-vip-title-row" }, [
              el("span", { className: "me-tz-vip-title", text: "VIP Subscription" }),
              el("span", { className: "me-tz-tag-pill", text: "TZ" }),
            ]),
            el("div", { className: "me-tz-vip-sub", text: "Lipia Kwa Siku, Wiki au Mwezi" }),
          ]),
        ])
      );
      vipCard.appendChild(
        el("div", { className: "me-tz-vip-right" }, [
          el("span", { className: "me-tz-lipia-pill", text: "Lipia" }),
        ])
      );
    }

    page.appendChild(vipCard);
  }

  // 4. 3-Tile Quick Stats Bento Row: History | My List | Downloads
  page.appendChild(
    el("div", { className: "me-bento-grid" }, [
      el(
        "button",
        {
          type: "button",
          className: "me-bento-card",
          onClick: () => onOpenLibraryTab && onOpenLibraryTab("history"),
        },
        [
          el("div", { className: "me-bento-icon pink" }, [svgIcon("history", 20)]),
          el("div", { className: "me-bento-count", text: String(historyCount) }),
          el("div", { className: "me-bento-label", text: "History" }),
        ]
      ),
      el(
        "button",
        {
          type: "button",
          className: "me-bento-card",
          onClick: () => onOpenLibraryTab && onOpenLibraryTab("saved"),
        },
        [
          el("div", { className: "me-bento-icon orange" }, [svgIcon("bookmark", 20)]),
          el("div", { className: "me-bento-count", text: String(myListCount) }),
          el("div", { className: "me-bento-label", text: "My List" }),
        ]
      ),
      el(
        "button",
        {
          type: "button",
          className: "me-bento-card",
          onClick: () => onOpenLibraryTab && onOpenLibraryTab("downloads"),
        },
        [
          el("div", { className: "me-bento-icon blue" }, [svgIcon("download", 20)]),
          el("div", { className: "me-bento-count", text: String(downloadsCount) }),
          el("div", { className: "me-bento-label", text: "Downloads" }),
        ]
      ),
    ])
  );

  // 5. Section: PREFERENCES & TOOLS
  page.appendChild(
    el("div", { className: "me-section-heading" }, [
      el("span", { className: "me-section-dot", "aria-hidden": "true" }),
      el("span", { text: "PREFERENCES & TOOLS" }),
    ])
  );

  page.appendChild(
    el("div", { className: "me-menu-group" }, [
      el(
        "button",
        {
          type: "button",
          className: "me-menu-row",
          onClick: () => onOpenSettingsModal && onOpenSettingsModal(),
        },
        [
          el("div", { className: "me-menu-icon pink" }, [svgIcon("settings", 19)]),
          el("div", { className: "me-menu-copy" }, [
            el("div", { className: "me-menu-title", text: "App Settings" }),
            el("div", {
              className: "me-menu-sub",
              text: `${region?.countryName || "Auto Region"} • Notifications, downloads & audio`,
            }),
          ]),
          el("span", { className: "me-menu-chevron" }, [svgIcon("chevron_right", 18)]),
        ]
      ),
      el(
        "button",
        {
          type: "button",
          className: "me-menu-row",
          onClick: () => onOpenQrPopup && onOpenQrPopup(),
        },
        [
          el("div", { className: "me-menu-icon orange" }, [svgIcon("qr", 19)]),
          el("div", { className: "me-menu-copy" }, [
            el("div", { className: "me-menu-title-row" }, [
              el("span", { className: "me-menu-title", text: "Share NeliPlay APK & QR" }),
              el("span", { className: "me-share-pill", text: "SHARE" }),
            ]),
            el("div", { className: "me-menu-sub", text: "Install NeliPlay on Android phone via QR code" }),
          ]),
          el("span", { className: "me-menu-chevron" }, [svgIcon("chevron_right", 18)]),
        ]
      ),
      el(
        "button",
        {
          type: "button",
          className: "me-menu-row",
          disabled: checkingUpdate,
          onClick: hasUpdate ? onOpenWindowsUpdateModal : onCheckWindowsUpdate,
        },
        [
          el("div", { className: "me-menu-icon blue" }, [svgIcon("update", 19)]),
          el("div", { className: "me-menu-copy" }, [
            el("div", { className: "me-menu-title", text: "Check for Update" }),
            el("div", {
              className: "me-menu-sub",
              text: checkingUpdate ? "Checking GitHub Releases..." : `Current build v${versionStr}`,
            }),
          ]),
          el("div", { className: "me-menu-right-meta" }, [
            el("span", {
              className: `me-update-status-text${hasUpdate ? " new" : ""}`,
              text: checkingUpdate ? "Checking..." : hasUpdate ? "New" : "Latest",
            }),
            el("span", { className: "me-menu-chevron" }, [svgIcon("chevron_right", 18)]),
          ]),
        ]
      ),
    ])
  );

  // 6. Section: SUPPORT & LEGAL
  page.appendChild(
    el("div", { className: "me-section-heading" }, [
      el("span", { className: "me-section-dot", "aria-hidden": "true" }),
      el("span", { text: "SUPPORT & LEGAL" }),
    ])
  );

  page.appendChild(
    el("div", { className: "me-menu-group" }, [
      el(
        "button",
        {
          type: "button",
          className: "me-menu-row",
          onClick: () => onOpenPayModal && onOpenPayModal(),
        },
        [
          el("div", { className: "me-menu-icon amber" }, [svgIcon("crown", 19)]),
          el("div", { className: "me-menu-copy" }, [
            el("div", { className: "me-menu-title", text: "VIP Subscription & Billing" }),
            el("div", {
              className: "me-menu-sub",
              text: isVipActive
                ? `${getSwahiliPlanLabel(subscription)} active`
                : "Verify or restore paid access from backend",
            }),
          ]),
          el("span", { className: "me-menu-chevron" }, [svgIcon("chevron_right", 18)]),
        ]
      ),
      el("div", { className: "me-menu-row static" }, [
        el("div", { className: "me-menu-icon pink" }, [svgIcon("info", 19)]),
        el("div", { className: "me-menu-copy" }, [
          el("div", { className: "me-menu-title", text: "About NeliPlay for Windows" }),
          el("div", {
            className: "me-menu-sub",
            text: `${appInfo?.appName || "NeliPlay"} v${versionStr} • Ad-Free Dark Mode Desktop (${
              appInfo?.arch || "x64"
            }) • ${appInfo?.tagline || "Your Home of Swahili Entertainment."}`,
          }),
        ]),
      ]),
    ])
  );

  // 7. Branded Auth Popup Modal (opens when user clicks Log in / Sign up, or while auth flow is active)
  if (!user && (meAuthModalOpen || authBusy || authError)) {
    page.appendChild(
      renderAuthPopupModal({
        authMode,
        authBusy,
        authError,
        authSuccess,
        authConfigStatus,
        onSetAuthMode,
        onEmailLogin,
        onEmailRegister,
        onPasswordReset,
        onGoogleSignIn,
        onCancelGoogleSignIn,
        onClose: () => onCloseAuthModal && onCloseAuthModal(),
      })
    );
  }

  // 8. VIP Subscription & HarakaPay Payment Popup Modal
  if (mePayModalOpen) {
    page.appendChild(
      renderPaymentPopupModal({
        region,
        paymentOptions,
        subscription,
        selectedPlanId,
        paymentBusy,
        paymentError,
        paymentSuccess,
        onSelectPlan,
        onInitiateTzPayment,
        onVerifyPaymentOrder,
        onCancelPendingPayment,
        onSyncSubscription,
        onOpenExternalUrl,
        onClose: () => onClosePayModal && onClosePayModal(),
      })
    );
  }

  // 9. App Settings Popup Modal (all desktop settings preserved & accessible)
  if (meSettingsOpen) {
    page.appendChild(
      renderSettingsPopupModal({
        appInfo,
        settings,
        region,
        supportedCountries,
        locationBusy,
        locationNotice,
        notificationCategories,
        windowsUpdate,
        updaterState,
        checkingUpdate,
        onDetectWindowsLocation,
        onSelectManualCountry,
        onUpdateSettings,
        onSendTestNotification,
        onChooseDownloadFolder,
        onClearWatchHistory,
        onClearSearchHistory,
        onCheckWindowsUpdate,
        onOpenWindowsUpdateModal,
        celebrationState,
        celebrationStudioData,
        onUpdateCelebrationPrefs,
        onSetCelebrationCountry,
        onResetCelebrationCountry,
        onPreviewCelebrationTheme,
        onRestoreOriginalCelebration,
        onTestCelebrationNotification,
        onAdminToggleCelebrationEvent,
        onAdminAddCelebrationHoliday,
        onAdminPublishCelebrationPromo,
        onAdminTerminateCelebrationPromo,
        onAdminSimulateCelebration,
        onAdminStopCelebrationSimulation,
        onClose: () => onCloseSettingsModal && onCloseSettingsModal(),
      })
    );
  }

  return page;
}
