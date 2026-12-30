package com.example.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Listens for Android's [Intent.ACTION_MY_PACKAGE_REPLACED] broadcast right after the user taps
 * "Install / Sanikisha" and Android finishes updating NeliPlay.
 *
 * Immediately:
 * 1. Promotes the newly installed release metadata & versionCode so an update loop can NEVER occur.
 * 2. Deletes all downloaded update APKs and `.part` files automatically to free device storage.
 * 3. Clears all update notifications so the updated app launches straight into NeliPlay cleanly.
 */
class NeliPackageReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val appCtx = context.applicationContext ?: context
        runCatching {
            NeliAppUpdateManager.onPackageReplacedPostInstall(appCtx)
        }
    }
}
