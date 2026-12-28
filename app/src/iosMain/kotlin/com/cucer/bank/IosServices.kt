package com.cucer.bank

import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.NSDateComponents
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter
import kotlinx.datetime.number

/** The model of Apple Intelligence as the Swift shell offers it, since Apple's framework speaks Swift only. */
interface AppleModel {
    /** Whether the model on this device is there and ready. */
    fun isReady(): Boolean

    /** Answers on the device. [done] hears null when it cannot. It may be called on any thread. */
    fun reply(rules: String, text: String, options: List<String>, done: (String?) -> Unit)
}

/** Apple's own model, on iPhones and iPads with Apple Intelligence and iOS 26. The system downloads it, not the app. */
internal class AppleIntelligence(private val model: AppleModel) : PlainModel {
    override val name = "Apple Intelligence"
    override suspend fun state() = if (model.isReady()) PlainModel.State.Ready else PlainModel.State.Unavailable
    override suspend fun fetch() = Unit
    override suspend fun reply(rules: String, text: String, options: List<String>): String? {
        val answer = suspendCancellableCoroutine { result -> model.reply(rules, text, options) { if (result.isActive) result.resume(it) } }
        return withContext(Dispatchers.Main) { answer }
    }
}

/** Notifications that the iPhone keeps and shows by itself. */
internal object PhoneReminders : Reminders {
    /** The morning is early enough to act and late enough not to wake anybody. */
    private const val HOUR = 10L

    override suspend fun allow(): Boolean {
        val yes = suspendCancellableCoroutine { result ->
            UNUserNotificationCenter.currentNotificationCenter()
                .requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { yes, _ -> result.resume(yes) }
        }
        return withContext(Dispatchers.Main) { yes }
    }

    override fun plan(notes: List<Note>) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllPendingNotificationRequests()
        for ((index, note) in notes.withIndex()) {
            val day = NSDateComponents().apply { year = note.on.year.toLong(); month = note.on.month.number.toLong(); day = note.on.day.toLong(); hour = HOUR }
            val content = UNMutableNotificationContent().apply { setTitle(note.title); setBody(note.text) }
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier("note-$index", content, UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(day, repeats = false)), null)
        }
    }
}
