package com.despertar.gameturbo.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.despertar.gameturbo.DespertarApp

/**
 * Optional NotificationListenerService strictly for counting/managing distracting alerts
 * when the user explicitly activates Modo Concentración and grants notification access.
 */
class DespertarNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val prefs = DespertarApp.instance.prefs
        if (!prefs.focusModeActive || !prefs.focusMuteNotifications) return
        if (sbn.packageName == packageName || sbn.isOngoing) return
        prefs.focusSuppressedCount = prefs.focusSuppressedCount + 1
    }
}
