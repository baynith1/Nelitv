package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receives scheduled daily notification alarms in East Africa Time (EAT) and ongoing bar Next Movie actions.
 * Does NOT auto-start on device boot.
 */
class DailyNotificationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action.orEmpty()
        when (action) {
            NeliNotificationScheduler.ACTION_NEXT_ONGOING_MOVIE -> {
                NeliNotificationScheduler.showOrRotateOngoingSpotlightBar(context, advanceIndex = true)
            }

            NeliNotificationScheduler.ACTION_DAILY_NOTIFICATION -> {
                val slotId = intent?.getIntExtra(
                    NeliNotificationScheduler.EXTRA_SLOT_ID,
                    NeliNotificationScheduler.SLOT_MORNING_MOVIE_SERIES
                ) ?: NeliNotificationScheduler.SLOT_MORNING_MOVIE_SERIES
                val pendingResult = try {
                    goAsync()
                } catch (_: Throwable) {
                    null
                }
                NeliNotificationScheduler.dispatchNotificationForSlot(
                    context = context,
                    slotId = slotId,
                    onComplete = {
                        runCatching {
                            com.example.celebration.NeliCelebrationEngine.initialize(context)
                            com.example.celebration.NeliCelebrationEngine.deliverCatchUpIfRelevant(context)
                        }
                        pendingResult?.finish()
                    }
                )
            }
        }
    }
}
