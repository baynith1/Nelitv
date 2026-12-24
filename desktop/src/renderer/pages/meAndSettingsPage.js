import { el, safeImageUrl } from "../utils/dom.js";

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
}) {
  const wrapper = el("div");

  wrapper.appendChild(
    el("div", { className: "page-header" }, [
      el("div", {}, [
        el("h1", { className: "page-title", text: "Me & Settings" }),
        el("p", {
          className: "page-subtitle",
          text: "Google account sync, regional content & payment status, native Windows notifications, and desktop preferences. Ad-free on Windows PC.",
        }),
      ]),
    ])
  );

  // LEFT COLUMN: Google-Only Account Card + Subscription & Payments Card
  const leftColumn = el("div", { style: "display:flex;flex-direction:column;gap:20px;" });

  // 1. Account Card (Google Sign-In ONLY on Windows PC)
  const accountCard = el("section", { className: "panel-card" });
  if (user) {
    const photoSrc = safeImageUrl(user.photoUrl);
    const initials = (user.displayName || "N")
      .split(/\s+/)
      .map((p) => p[0])
      .join("")
      .slice(0, 2)
      .toUpperCase();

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
            el("span", { className: "badge muted", text: "Google Account" }),
            el("span", { className: "badge pink", text: "AD-FREE PC" }),
            subscription?.isVerified && Number(subscription.expiresAtMs || 0) > Date.now()
              ? el("span", { className: "badge live", text: "VIP ACTIVE" })
              : null,
          ]),
        ]),
      ])
    );

    accountCard.appendChild(
      el("div", {
        className: "alert-box success",
        text: `Signed in with Google (${authConfigStatus?.firebaseProjectId || "neliplay"}). Session tokens are encrypted with Windows DPAPI and shared with NeliPlay Android Mobile & TV.`,
      })
    );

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
    accountCard.appendChild(
      el("h2", { style: "margin:0 0 6px;font-size:20px;font-weight:800;", text: "Sign In with Google" })
    );
    accountCard.appendChild(
      el("p", {
        style: "margin:0 0 16px;font-size:13px;color:var(--text-muted);line-height:1.5;",
        text: "Use your Google account to sync your NeliPlay profile and VIP status across Android Mobile, Android TV, and Windows PC.",
      })
    );

    if (authError) {
      accountCard.appendChild(el("div", { className: "alert-box error", text: authError }));
    }
    if (authSuccess) {
      accountCard.appendChild(el("div", { className: "alert-box success", text: authSuccess }));
    }

    accountCard.appendChild(
      el("button", {
        type: "button",
        className: "btn btn-primary",
        style: "width:100%;margin-bottom:10px;",
        disabled: authBusy,
        text: authBusy ? "Waiting for Google Sign-In in Browser..." : "Continue with Google",
        onClick: onGoogleSignIn,
      })
    );

    if (authBusy) {
      accountCard.appendChild(
        el("button", {
          type: "button",
          className: "btn btn-danger btn-sm",
          style: "width:100%;margin-bottom:10px;",
          text: "Cancel Browser Sign-In",
          onClick: onCancelGoogleSignIn,
        })
      );
    }

    if (authConfigStatus && !authConfigStatus.googleDesktopClientConfigured) {
      accountCard.appendChild(
        el("div", {
          className: "alert-box info",
          style: "margin-top:8px;margin-bottom:0;font-size:12px;",
          text: "Setup note: Set NELIPLAY_GOOGLE_DESKTOP_CLIENT_ID (Desktop OAuth Client ID from Firebase project 'neliplay') before publishing so Google Browser OAuth completes seamlessly.",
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
            {
              style:
                "display:grid;grid-template-columns:repeat(auto-fill,minmax(230px,1fr));gap:8px;padding-top:6px;",
            },
            notifCats.map((cat) => {
              const catEnabled = notificationsMasterOn && savedNotifPrefs[cat.id] !== false;
              return el(
                "div",
                {
                  style:
                    "display:flex;align-items:center;justify-content:space-between;gap:8px;padding:8px 10px;border-radius:10px;background:#070d1d;border:1px solid var(--border-subtle);",
                },
                [
                  el("span", { style: "font-size:12.5px;color:var(--text-secondary);", text: cat.label }),
                  toggleSwitch(catEnabled, cat.label, (val) =>
                    onUpdateSettings({
                      notificationsEnabled: val ? true : settings?.notificationsEnabled,
                      notificationCategories: {
                        ...savedNotifPrefs,
                        [cat.id]: val,
                      },
                    })
                  ),
                ]
              );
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
