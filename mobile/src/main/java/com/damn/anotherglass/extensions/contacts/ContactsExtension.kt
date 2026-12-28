package com.damn.anotherglass.extensions.contacts

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.damn.anotherglass.R
import com.damn.anotherglass.core.GlassService
import com.damn.anotherglass.extensions.contacts.ContactMatcher.Person
import com.damn.anotherglass.extensions.notifications.NotificationService
import com.damn.anotherglass.extensions.voice.VoiceCommand
import com.damn.anotherglass.logging.ALog
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.contacts.ContactsAPI
import com.damn.anotherglass.shared.contacts.OutgoingAnswerData
import com.damn.anotherglass.shared.contacts.OutgoingData
import com.damn.anotherglass.shared.contacts.OutgoingStatusData
import com.damn.anotherglass.shared.notifications.NotificationReplyData
import com.damn.anotherglass.shared.rpc.RPCMessage
import com.damn.anotherglass.utility.hasPermission
import com.damn.xray.core.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Calls and messages by voice. Glass has to confirm each of them, and only gets the names that
 * fit, and the number that it calls. Everything else stays on the phone. Main thread only.
 */
class ContactsExtension(private val service: GlassService, private val scope: CoroutineScope) {

    private val log = ALog(Logger.get(TAG))

    /** What Glass has been asked to confirm, a newer one replaces it. */
    private class Request(val id: Int, val kind: OutgoingData.Kind, val options: List<Person>)

    private var request: Request? = null
    private var lastId = 0

    /** [who] is a name, with the kind of number if there are several, or a number. */
    fun call(who: String) = ask(OutgoingData.Kind.Call, canCall(service), R.string.lbl_calls) {
        if (who.isEmpty()) return@ask pick(OutgoingData.Kind.Call, R.string.contacts_say_who_call)
        val entries = number(who) ?: ContactMatcher.find(who, load())
        when {
            entries.isEmpty() -> notFound(who)
            // Android doesn't let apps do that. Say so at once, it must not look like a call
            entries.all { isEmergency(it.number) } ->
                show(R.string.contacts_emergency_title, R.string.contacts_emergency)
            else -> confirm(OutgoingData.Kind.Call, entries, null)
        }
    }

    fun text(command: VoiceCommand.SendText) = ask(OutgoingData.Kind.Text, canText(service), R.string.lbl_texts) {
        val who = command.request
        when {
            who.isEmpty() -> pick(OutgoingData.Kind.Text, R.string.contacts_say_who_text)
            number(who) != null -> confirm(OutgoingData.Kind.Text, number(who)!!, command.message)
            command.isOnlyName -> ContactMatcher.findForText(who, load()).let {
                if (it.isEmpty()) notFound(who) else confirm(OutgoingData.Kind.Text, it, command.message)
            }
            else -> ContactMatcher.split(who, load()).let {
                if (it.entries.isEmpty()) notFound(who) else confirm(OutgoingData.Kind.Text, it.entries, it.message)
            }
        }
    }

    /** Calls and texts can be turned on separately. */
    fun showStarred() {
        val kind = when {
            canCall(service) && canText(service) -> OutgoingData.Kind.Any
            canText(service) -> OutgoingData.Kind.Text
            else -> OutgoingData.Kind.Call
        }
        ask(kind, canCall(service) || canText(service), R.string.lbl_calls) {
            pick(kind, R.string.contacts_no_starred_details)
        }
    }

    /** Nobody was named, so the wearer picks one. [hint] is for a phone without starred contacts. */
    private suspend fun pick(kind: OutgoingData.Kind, hint: Int) {
        val people = ContactMatcher.starred(load())
        if (people.isEmpty()) return show(R.string.contacts_no_starred, hint)
        confirm(kind, people, null, true)
    }

    private fun ask(kind: OutgoingData.Kind, isEnabled: Boolean, setting: Int, action: suspend () -> Unit) {
        request = null // an older one must not be confirmed by mistake
        if (!isEnabled) {
            log.w(TAG, "$kind is not turned on")
            return service.showOnGlass(
                service.getString(R.string.contacts_disabled),
                service.getString(R.string.contacts_turn_on, service.getString(setting))
            )
        }
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // the permission is gone, or there are no contacts on this phone
                log.e(TAG, "Can't read the contacts", e)
                show(R.string.contacts_failed, R.string.contacts_failed_details)
            }
        }
    }

    private suspend fun confirm(kind: OutgoingData.Kind, entries: List<PhoneEntry>, message: String?) =
        confirm(kind, entries.map { Person(it.name, it, it) }, message, false)

    private suspend fun confirm(kind: OutgoingData.Kind, people: List<Person>, message: String?, pick: Boolean) {
        val current = Request(++lastId, kind, people).also { request = it }
        log.i(TAG, "$kind, ${people.size} contacts")
        val photos = if (people.size > 1 || pick) loadPhotos(people) else emptyList()
        if (request !== current) return // there is a newer one
        service.send(RPCMessage(ContactsAPI.ID, OutgoingData().also {
            it.id = current.id
            it.kind = kind
            it.pick = pick
            it.options = people.mapIndexed { i, person ->
                // they can have different numbers for calls and texts
                val label = if (kind == OutgoingData.Kind.Text) person.forText.label else person.forCall.label
                OutgoingData.Option(person.name, if (kind == OutgoingData.Kind.Any) null else label)
                    .also { option -> option.photo = photos.getOrNull(i) }
            }.toMutableList()
            it.text = message?.replaceFirstChar(Char::uppercase)
        }))
    }

    fun onAnswer(answer: OutgoingAnswerData) {
        val current = request?.takeIf { it.id == answer.id }
        val person = current?.options?.getOrNull(answer.option)
        val kind = if (current?.kind == OutgoingData.Kind.Any) answer.kind else current?.kind
        val entry = when (kind) {
            OutgoingData.Kind.Call -> person?.forCall
            OutgoingData.Kind.Text -> person?.forText
            else -> null
        }
        request = null // only once
        service.keepAwake()
        if (current == null || entry == null) return report(answer.id, service.getString(R.string.contacts_too_late))
        scope.launch {
            // Glass doesn't take the sound of a call that the phone has dialed
            if (kind == OutgoingData.Kind.Call && answer.canDial &&
                !isEmergency(entry.number) && isGlassHeadset()
            ) {
                log.i(TAG, "Glass dials")
                return@launch send(OutgoingStatusData(answer.id, true, null).also {
                    it.dial = PhoneNumberUtils.extractNetworkPortion(entry.number)
                })
            }
            val error = try {
                if (kind == OutgoingData.Kind.Call) placeCall(entry.number)
                else sendText(entry.number, answer.text.orEmpty())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.e(TAG, "$kind failed: ${e.javaClass.simpleName}") // the message can have the number
                service.getString(R.string.contacts_not_sent)
            }
            report(answer.id, error)
        }
    }

    fun onReply(reply: NotificationReplyData) {
        service.keepAwake()
        val isSent = !reply.text.isNullOrBlank() && NotificationService.reply(reply.key, reply.text)
        report(reply.id, if (isSent) null else service.getString(R.string.contacts_reply_gone))
    }

    private fun report(id: Int, error: String?) {
        log.i(TAG, if (error == null) "Done" else "Failed")
        send(OutgoingStatusData(id, error == null, error))
    }

    private fun send(status: OutgoingStatusData) = service.send(RPCMessage(ContactsAPI.ID, status))

    /** Whether Glass is connected as a headset too, not only to this app. */
    @SuppressLint("MissingPermission") // the service doesn't start without it
    private suspend fun isGlassHeadset(): Boolean {
        val adapter = service.getSystemService(BluetoothManager::class.java)?.adapter ?: return false
        val devices = CompletableDeferred<List<BluetoothDevice>>()
        val isAsked = adapter.getProfileProxy(service, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                devices.complete(proxy.connectedDevices)
                adapter.closeProfileProxy(profile, proxy)
            }

            override fun onServiceDisconnected(profile: Int) = Unit
        }, BluetoothProfile.HEADSET)
        val connected = if (isAsked) withTimeoutOrNull(HEADSET_TIMEOUT_MS) { devices.await() } else null
        val name = service.connectedDevice.value?.name?.value
        // over WiFi only its address is known, but it is called "Glass" and a number
        return connected.orEmpty().any { it.name == name || it.name.orEmpty().startsWith("Glass ") }
    }

    private fun show(title: Int, text: Int) = service.showOnGlass(service.getString(title), service.getString(text))

    private fun notFound(who: String) {
        log.i(TAG, "No contact fits")
        service.showOnGlass(
            service.getString(R.string.contacts_not_found),
            service.getString(R.string.contacts_not_found_details, who)
        )
    }

    private fun number(spoken: String): List<PhoneEntry>? = ContactMatcher.asNumber(spoken)?.let {
        val formatted = PhoneNumberUtils.formatNumber(it, java.util.Locale.getDefault().country) ?: it
        listOf(PhoneEntry(0, formatted, it, PhoneType.Other, ""))
    }

    private suspend fun load(): List<PhoneEntry> = withContext(Dispatchers.IO) {
        val columns = arrayOf(
            Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL,
            Phone.STARRED, Phone.IS_SUPER_PRIMARY, Phone.PHOTO_THUMBNAIL_URI
        )
        val entries = ArrayList<PhoneEntry>()
        service.contentResolver.query(Phone.CONTENT_URI, columns, null, null, null)?.use {
            while (it.moveToNext()) {
                val name = it.getString(1)?.takeIf(String::isNotBlank) ?: continue
                val number = it.getString(2)?.takeIf(String::isNotBlank) ?: continue
                val type = it.getInt(3)
                entries += PhoneEntry(
                    it.getLong(0), name, number, when (type) {
                        Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE -> PhoneType.Mobile
                        Phone.TYPE_HOME -> PhoneType.Home
                        Phone.TYPE_WORK, Phone.TYPE_COMPANY_MAIN -> PhoneType.Work
                        else -> PhoneType.Other
                    },
                    Phone.getTypeLabel(service.resources, type, it.getString(4)).toString(),
                    it.getInt(5) != 0, it.getInt(6) != 0, it.getString(7)
                )
            }
        }
        entries
    }

    /** All together small enough to be there at once, those that don't fit are left out. */
    private suspend fun loadPhotos(people: List<Person>): List<BinaryData?> = withContext(Dispatchers.IO) {
        var left = MAX_PHOTOS_BYTES
        people.map { person ->
            val uri = person.forCall.photo ?: return@map null
            try {
                service.contentResolver.openInputStream(uri.toUri())?.use { it.readBytes() }
                    ?.takeIf { it.size <= left }
                    ?.let {
                        left -= it.size
                        BinaryData(it, "image/*")
                    }
            } catch (e: Exception) {
                log.w(TAG, "Can't read a photo: ${e.javaClass.simpleName}")
                null
            }
        }
    }

    /** Returns what went wrong, null if nothing. The sound stays on the phone. */
    @SuppressLint("MissingPermission") // canCall
    private fun placeCall(number: String): String? {
        // one of several that fit
        if (isEmergency(number)) return service.getString(R.string.contacts_emergency)
        service.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts("tel", number, null), null)
        return null
    }

    private fun isEmergency(number: String): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            service.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
        else @Suppress("DEPRECATION") PhoneNumberUtils.isEmergencyNumber(number)

    private suspend fun sendText(number: String, text: String): String? {
        if (text.isBlank()) return service.getString(R.string.contacts_not_sent)
        val manager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            service.getSystemService(SmsManager::class.java)
        else @Suppress("DEPRECATION") SmsManager.getDefault()

        val parts = manager.divideMessage(text)
        val result = CompletableDeferred<Boolean>()
        var left = parts.size
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (resultCode != android.app.Activity.RESULT_OK) {
                    log.w(TAG, "Message was not sent, code $resultCode")
                    result.complete(false)
                } else if (--left == 0) result.complete(true)
            }
        }
        val action = "$SMS_SENT.${System.nanoTime()}"
        ContextCompat.registerReceiver(service, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            val sent = parts.indices.map {
                PendingIntent.getBroadcast(
                    service, it, Intent(action).setPackage(service.packageName),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
                )
            }
            // Android adds it to the conversation, as this is not the app for messages
            manager.sendMultipartTextMessage(number, null, parts, ArrayList(sent), null)
            return when (withTimeoutOrNull(SMS_TIMEOUT_MS) { result.await() }) {
                true -> null
                false -> service.getString(R.string.contacts_not_sent)
                null -> service.getString(R.string.contacts_unknown) // it can still be sent later
            }
        } finally {
            service.unregisterReceiver(receiver)
        }
    }

    companion object {
        private const val TAG = "ContactsExtension"
        private const val SMS_SENT = "com.damn.anotherglass.SMS_SENT"
        private const val SMS_TIMEOUT_MS = 20_000L
        private const val HEADSET_TIMEOUT_MS = 2000L
        private const val MAX_PHOTOS_BYTES = 50_000

        val CALL_PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
        val TEXT_PERMISSIONS = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.SEND_SMS)

        fun canCall(service: GlassService) =
            service.settings.isCallsEnabled && CALL_PERMISSIONS.all(service::hasPermission)

        fun canText(service: GlassService) =
            service.settings.isTextsEnabled && TEXT_PERMISSIONS.all(service::hasPermission)
    }
}
