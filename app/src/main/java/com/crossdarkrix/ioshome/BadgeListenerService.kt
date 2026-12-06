package com.crossdarkrix.ioshome

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Counts active notifications per package for the launcher's icon
 * badges. Requires the user to grant notification access in the
 * system settings; until then the system never binds this service
 * and [counts] simply stays empty.
 */
class BadgeListenerService : NotificationListenerService() {

    companion object {
        /** Latest per-package notification counts (group summaries and
         *  the launcher's own notifications excluded). */
        @Volatile
        var counts: Map<String, Int> = emptyMap()

        /** Set by MainActivity; invoked on the main thread after every
         *  recount so the visible badges can refresh. */
        var onChanged: (() -> Unit)? = null

        /** The bound service instance, for the notification center. */
        @Volatile
        var instance: BadgeListenerService? = null
    }

    override fun onListenerConnected() {
        instance = this
        recount()
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = recount()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = recount()

    private fun recount() {
        val map = mutableMapOf<String, Int>()
        try {
            for (sbn in activeNotifications) {
                if (sbn.packageName == packageName) continue
                if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
                map[sbn.packageName] = (map[sbn.packageName] ?: 0) + 1
            }
        } catch (e: Exception) {
            // Not connected yet, or the list raced a removal.
        }
        counts = map
        onChanged?.invoke()
    }
}
