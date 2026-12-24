package com.example.model

import android.content.Context
import com.example.ui.tv.NeliTvDetector

/**
 * Unified NeliPlay platform identity shared conceptually across:
 * 1. Android Mobile (`ANDROID_MOBILE`)
 * 2. Android TV (`ANDROID_TV`)
 * 3. Windows PC Desktop (`WINDOWS_PC` — served by the standalone Electron app in `/desktop`)
 *
 * Ensures Windows PC-specific controls are never activated inside the Android APK
 * while preserving existing Android Mobile and Android TV detection unchanged.
 */
enum class NeliPlatform(val id: String, val displayName: String) {
    ANDROID_MOBILE("android_mobile", "NeliPlay Mobile"),
    ANDROID_TV("android_tv", "NeliPlay TV"),
    WINDOWS_PC("windows_pc", "NeliPlay PC");

    val isDesktop: Boolean get() = this == WINDOWS_PC
    val isTelevision: Boolean get() = this == ANDROID_TV
    val isMobile: Boolean get() = this == ANDROID_MOBILE
}

object NeliPlatformDetector {
    fun current(context: Context): NeliPlatform {
        return if (NeliTvDetector.isTelevision(context)) {
            NeliPlatform.ANDROID_TV
        } else {
            NeliPlatform.ANDROID_MOBILE
        }
    }
}
