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

export function renderMeAndSettingsPage({
  appInfo,
  user,
  authMode,
  authBusy,
  authError,
  authSuccess,
  authConfigStatus,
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
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Me & Settings" }),
        el("p", {
          className: "page-subtitle",
          text: "Google and Email account sync, regional content & payment status, native Windows notifications, and desktop preferences.",
        }),
      ]),
    ])
  );

  // LEFT COLUMN: Full Account Card (Google + Email Login + Registration + Password Reset) + Subscription & Payments Card
  const leftColumn = el("div", { style: "display:flex;flex-direction:column;gap:20px;" });

  // 1. Account Card (Google OAuth PKCE + Email Login + Email Registration + Forgot Password)
  const accountCard = el("section", { className: "panel-card" });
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

    accountCard.appendChild(
      el("div", { style: "display:flex;align-items:center;gap:16px;margin-bottom:18px;" }, [
        el(
          "div",
          {
            className: "avatar-circle",
            style: "width:64px;height:64px;font-size:22px;flex-shrink:0;",
          },
          [photoSrc ? el("img", { src: photoSrc, alt: user.displayName }) : initials]
        ),
        el("div", { style: "min-width:0;" }, [
          el("div", { style: "font-size:20px;font-weight:800;", text: user.displayName }),
          el("div", {
            style: "font-size:13px;color:var(--text-secondary);word-break:break-all;",
            text: user.email,
          }),
          el("div", { style: "display:flex;gap:6px;margin-top:6px;flex-wrap:wrap;" }, [
            el("span", { className: "badge muted", text: providerLabel }),
            el("span", { className: "badge pink", text: "AD-FREE PC" }),
            subscription?.isVerified && Number(subscription.expiresAtMs || 0) > Date.now()
              ? el("span", { className: "badge live", text: "VIP ACTIVE" })
              : null,
          ]),
        ]),
      ])
    );

    if (authSuccess) {
      accountCard.appendChild(el("div", { className: "alert-box success", text: authSuccess }));
    } else {
      accountCard.appendChild(
        el("div", {
          className: "alert-box success",
          text: `Signed in via ${providerLabel} (${authConfigStatus?.firebaseProjectId || "neliplay"}). Session tokens are encrypted with Windows DPAPI and synced with NeliPlay Mobile.`,
        })
      );
    }

    accountCard.appendChild(
      el("button", {
        type: "button",
        className: "btn btn-danger",
        style: "width:100%;",
        text: "Log Out",
        onClick: onLogout,
      })
    );
  } else {
    const mode = authMode || "login";
    accountCard.appendChild(
      el("h2", { style: "margin:0 0 6px;font-size:20px;font-weight:800;", text: "NeliPlay Account" })
    );
    accountCard.appendChild(
      el("p", {
        style: "margin:0 0 14px;font-size:13px;color:var(--text-muted);line-height:1.5;",
        text: "Sign in with Google or your NeliPlay email account to sync your profile and VIP status across Windows PC and Android Mobile.",
      })
    );

    if (authError) {
      accountCard.appendChild(el("div", { className: "alert-box error", text: authError }));
    }
    if (authSuccess) {
      accountCard.appendChild(el("div", { className: "alert-box success", text: authSuccess }));
    }

    // Google Sign-In button (real browser OAuth 2.0 + PKCE)
    accountCard.appendChild(
      el("button", {
        type: "button",
        className: "btn btn-primary",
        style: "width:100%;",
        disabled: authBusy,
        text: authBusy === "google" ? "Waiting for Google Sign-In in Browser..." : "Continue with Google",
        onClick: onGoogleSignIn,
      })
    );

    if (authBusy === "google") {
      accountCard.appendChild(
        el("button", {
          type: "button",
          className: "btn btn-danger btn-sm",
          style: "width:100%;margin-top:8px;",
          text: "Cancel Browser Sign-In",
          onClick: onCancelGoogleSignIn,
        })
      );
    }

    accountCard.appendChild(el("div", { className: "auth-divider", text: "or continue with email" }));

    // Auth Mode Tabs: Email Login | Create Account | Reset Password
    accountCard.appendChild(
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

      const loginForm = el(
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
            className: "btn btn-secondary",
            style: "width:100%;",
            disabled: Boolean(authBusy),
            text: authBusy === "email_login" ? "Signing In..." : "Sign In with Email",
          }),
        ]
      );
      accountCard.appendChild(loginForm);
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

      const registerForm = el(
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
            className: "btn btn-secondary",
            style: "width:100%;",
            disabled: Boolean(authBusy),
            text: authBusy === "email_register" ? "Creating Account..." : "Create NeliPlay Account",
          }),
        ]
      );
      accountCard.appendChild(registerForm);
    } else {
      const resetEmailInput = el("input", {
        id: "auth-reset-email",
        type: "email",
        className: "form-input",
        placeholder: "Enter your registered email address",
        autocomplete: "email",
        disabled: Boolean(authBusy),
      });

      const resetForm = el(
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
            className: "btn btn-secondary",
            style: "width:100%;margin-bottom:8px;",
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
      );
      accountCard.appendChild(resetForm);
    }

    if (authConfigStatus && !authConfigStatus.googleDesktopClientConfigured) {
      accountCard.appendChild(
        el("div", {
          className: "alert-box info",
          style: "margin-top:12px;margin-bottom:0;font-size:12px;",
          text: "Google OAuth note: Set NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID (Desktop OAuth Client ID from Firebase project 'neliplay') before publishing so Google Browser OAuth completes seamlessly.",
        })
      );
    }
  }
  leftColumn.appendChild(accountCard);

  // 2. Subscription & Regional Payments Card (reuses existing NeliPlay backend)
  const isVipActive = Boolean(
    subscription?.isVerified && Number(subscription.expiresAtMs || 0) > Date.now()
  );
  const plans = paymentOptions?.plans || [];
  const activePlanId = selectedPlanId || plans[1]?.id || "WEEKLY_3000";
  const tzMethod = (paymentOptions?.methods || []).find((m) => m.id === "harakapay_tz");
  const intlMethod = (paymentOptions?.methods || []).find((m) => m.id === "international_web_checkout");
  const pendingOrder = subscription?.pendingOrder || null;

  const paymentCard = el("section", { className: "panel-card" }, [
    el("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:10px;margin-bottom:10px;" }, [
      el("h2", { style: "margin:0;font-size:18px;font-weight:800;", text: "VIP Subscription & Payments" }),
      el("span", {
        className: `badge ${isVipActive ? "pink" : "muted"}`,
        text: isVipActive ? "VIP VERIFIED" : "FREE TIER",
      }),
    ]),
    el("p", {
      style: "margin:0 0 14px;font-size:12.5px;color:var(--text-muted);line-height:1.5;",
      text: "NeliPlay Desktop is always ad-free. VIP subscriptions unlock paid channels and sync across Mobile, TV, and PC after backend verification.",
    }),
  ]);

  if (isVipActive) {
    paymentCard.appendChild(
      el("div", {
        className: "alert-box success",
        text: `Active Plan: ${subscription.planTitle || subscription.planId} • Valid until ${
          formatExpiryDate(subscription.expiresAtMs) || "Active"
        }${subscription.phoneNumber ? ` • Linked: ${subscription.phoneNumber}` : ""}`,
      })
    );
  }

  if (paymentError) {
    paymentCard.appendChild(el("div", { className: "alert-box error", text: paymentError }));
  }
  if (paymentSuccess) {
    paymentCard.appendChild(el("div", { className: "alert-box success", text: paymentSuccess }));
  }

  // Pending Order Verification Box
  if (pendingOrder && pendingOrder.orderId) {
    paymentCard.appendChild(
      el("div", { className: "alert-box info" }, [
        el("div", {
          style: "font-weight:700;margin-bottom:4px;",
          text: `Pending Mobile Money Order (${pendingOrder.planTitle || pendingOrder.planId})`,
        }),
        el("div", {
          style: "font-size:12px;margin-bottom:10px;",
          text: `Order: ${pendingOrder.orderId} • Phone: ${pendingOrder.phoneNumber}. Complete the USSD PIN prompt on your phone, then verify with the backend.`,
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

  // Existing NeliPlay Plans selector
  if (plans.length > 0) {
    paymentCard.appendChild(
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

  // Regional checkout flow (Tanzania HarakaPay or Backend-Configured International Provider)
  if (tzMethod) {
    const phoneInput = el("input", {
      type: "tel",
      className: "form-input",
      placeholder: "07XXXXXXXX or 06XXXXXXXX",
      value: subscription?.phoneNumber && subscription.phoneNumber !== "VIP" ? subscription.phoneNumber : "",
    });
    paymentCard.appendChild(
      el("div", { style: "margin-bottom:14px;" }, [
        el("div", {
          style: "font-size:12.5px;font-weight:700;margin-bottom:6px;",
          text: tzMethod.name,
        }),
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
                onClick: () =>
                  onInitiateTzPayment({ planId: activePlanId, phone: phoneInput.value }),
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
    paymentCard.appendChild(
      el("div", { style: "margin-bottom:14px;" }, [
        el("div", {
          style: "font-size:12.5px;font-weight:700;margin-bottom:6px;",
          text: intlMethod.name,
        }),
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
    paymentCard.appendChild(
      el("div", {
        className: "alert-box info",
        style: "font-size:12px;",
        text: `Detected region: ${region?.countryName || "International"} (${
          region?.countryCode || "US"
        }). Tanzania Mobile Money (HarakaPay) is active for Tanzania (TZ). International card checkout has not been configured on the NeliPlay backend yet.`,
      })
    );
  }

  // Authoritative Backend Restore / Verification by Phone or Google Account
  const restorePhoneInput = el("input", {
    type: "tel",
    className: "form-input",
    placeholder: "Paid TZ phone (optional, e.g. 0712345678)",
    style: "flex:1;min-width:170px;",
  });
  paymentCard.appendChild(
    el(
      "div",
      { style: "border-top:1px solid var(--border-subtle);padding-top:12px;margin-top:8px;" },
      [
        el("div", {
          style: "font-size:12px;font-weight:700;color:var(--text-secondary);margin-bottom:8px;",
          text: "Verify / Restore Subscription from Backend (Supabase & Firebase)",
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
      ]
    )
  );
  leftColumn.appendChild(paymentCard);

  // RIGHT COLUMN: Desktop Settings, Location, Notifications (8 categories), Auto-Updates, Privacy & About
  const notifCats = notificationCategories || [];
  const savedNotifPrefs = settings?.notificationCategories || {};
  const notificationsMasterOn = Boolean(settings?.notificationsEnabled);
  const countries = supportedCountries || [];
  const manualVal = settings?.locationMode === "manual" ? settings?.manualCountryCode || "" : "AUTO";

  const rightSettingsPanel = el("section", { className: "panel-card" }, [
    el("h2", { style: "margin:0 0 12px;font-size:20px;font-weight:800;", text: "Settings" }),

    // Location & Regional Content Distribution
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
          text: "Country Selection (used when Windows Location is disabled or for manual override):",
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

    // Native Windows Notifications (Master + All 8 Categories + Test Notification)
    el("div", { className: "settings-row", style: "flex-direction:column;align-items:stretch;gap:10px;" }, [
      el("div", { style: "display:flex;justify-content:space-between;align-items:center;gap:12px;" }, [
        el("div", {}, [
          el("div", { style: "font-weight:700;font-size:14px;", text: "Native Windows Notifications" }),
          el("div", {
            style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
            text: "Deliver native Windows alerts (including while minimized or in System Tray). Click any alert to jump straight to the relevant page.",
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

    // Download folder location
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

    // Optional System Tray
    el("div", { className: "settings-row" }, [
      el("div", {}, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Minimize to Windows System Tray" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text: "When enabled, minimizing keeps NeliPlay in the Windows taskbar tray with Restore & Exit actions.",
        }),
      ]),
      toggleSwitch(Boolean(settings?.systemTrayEnabled), "Enable Windows System Tray", (val) =>
        onUpdateSettings({ systemTrayEnabled: val })
      ),
    ]),

    // Playback preferred audio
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

    // Independent Windows PC Auto-Updates (non-blocking — NO force update popup)
    el("div", { className: "settings-row" }, [
      el("div", { style: "flex:1;" }, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "Windows Desktop Auto-Updates" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:2px;",
          text:
            updaterState?.statusMessage ||
            windowsUpdate?.statusMessage ||
            "Checks GitHub Releases (baynith1/Nelitv) strictly for compatible Windows .exe installers. Always asks your approval before downloading or installing.",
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

    // Privacy controls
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

    // Global Celebration Engine Settings & Authorized Admin Celebration Studio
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

    // About NeliPlay
    el("div", { className: "settings-row" }, [
      el("div", {}, [
        el("div", { style: "font-weight:700;font-size:14px;", text: "About NeliPlay for Windows" }),
        el("div", {
          style: "font-size:12.5px;color:var(--text-muted);margin-top:4px;line-height:1.55;",
          text: `${appInfo?.appName || "NeliPlay"} (${appInfo?.executableName || "NeliPlay.exe"}) • Version ${
            appInfo?.version || "5.7.0"
          } • ${appInfo?.tagline || "Your Home of Swahili Entertainment."} • Ad-Free Dark Mode Desktop Edition (${
            appInfo?.arch || "x64"
          }) • Auto-start on Windows boot disabled.`,
        }),
      ]),
    ]),
  ]);

  wrapper.appendChild(el("div", { className: "me-layout" }, [leftColumn, rightSettingsPanel]));
  return wrapper;
}
