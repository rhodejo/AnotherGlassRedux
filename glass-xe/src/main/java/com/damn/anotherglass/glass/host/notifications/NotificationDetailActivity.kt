package com.damn.anotherglass.glass.host.notifications

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.damn.anotherglass.glass.host.R
import com.damn.anotherglass.glass.host.contacts.OutgoingActivity
import com.damn.anotherglass.shared.BinaryData
import com.damn.anotherglass.shared.notifications.NotificationData
import com.damn.glass.shared.notifications.NotificationController
import com.damn.glass.shared.notifications.NotificationId
import com.google.android.glass.media.Sounds
import com.google.android.glass.touchpad.Gesture
import com.google.android.glass.touchpad.GestureDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Shows the full notification in a scrollable view: every message with its photo.
 *
 * Swipe on the touchpad to scroll. Tap to reply if the app takes one. Otherwise a tap closes it
 * and clears the notification on the phone too, as swiping down always does. It stays if the
 * screen just turns off.
 * The notification is looked up by id, so images never travel through the launching Intent.
 */
class NotificationDetailActivity : Activity() {

    private lateinit var container: LinearLayout
    private var notificationId: NotificationId? = null
    private var gestureDetector: GestureDetector? = null

    // we cant use latest lifecycle due to API levels, so use coroutines directly
    private val scope = CoroutineScope(Job() + Dispatchers.Main)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val id = intent.getSerializableExtra(EXTRA_ID) as? NotificationId
        if (id == null) {
            finish()
            return
        }
        notificationId = id

        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(PADDING, PADDING, PADDING, PADDING)
        }
        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(container)
        }
        setContentView(scrollView)

        gestureDetector = GestureDetector(this).apply {
            setScrollListener { _, delta, _ ->
                scrollView.scrollBy(0, delta.toInt())
                true
            }
            setBaseListener { gesture ->
                if (gesture == Gesture.TAP) {
                    if (!reply()) clearAndClose()
                    true
                } else {
                    false
                }
            }
        }

        // Photos can arrive after the text, and the notification can be cleared on the phone.
        scope.launch {
            NotificationController.instance.notifications
                .map { NotificationController.instance.find(id) }
                .distinctUntilChanged { old, new -> old === new }
                .collect { if (it == null) finish() else show(it) }
        }
    }

    // Glass reports a swipe down as the back button
    override fun onBackPressed() = clearAndClose()

    private fun clearAndClose() {
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(Sounds.DISMISSED)
        notificationId?.let { NotificationController.instance.dismissByUser(it) }
        finish()
    }

    /** False if the app doesn't take an answer in its notification. */
    private fun reply(): Boolean {
        val data = notificationId?.let { NotificationController.instance.find(it) } ?: return false
        val key = data.key
        if (!data.canReply || key == null) return false
        (getSystemService(AUDIO_SERVICE) as? AudioManager)?.playSoundEffect(Sounds.TAP)
        startActivityForResult(
            OutgoingActivity.reply(this, key, NotificationViewBuilder.header(data).orEmpty()), REQUEST_REPLY
        )
        return true
    }

    // the app that got the reply clears or updates its notification
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_REPLY && resultCode == RESULT_OK) finish()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean =
        gestureDetector?.onMotionEvent(event) ?: super.onGenericMotionEvent(event)

    private fun show(data: NotificationData) {
        container.removeAllViews()
        addHeader(data)
        val messages = data.messages.orEmpty()
        messages.forEach { message ->
            addIcon(message.senderIcon)
            addText(message.sender, R.dimen.text_footnote, R.color.text_secondary)
            addText(message.text)
            addPhoto(message.image)
        }
        if (messages.isEmpty()) addText(data.text)
        addPhoto(data.image)
        addText(
            if (data.canReply) getString(R.string.notification_reply_hint, data.appName) else data.appName,
            R.dimen.text_footnote, R.color.text_secondary
        )
    }

    /** The icon, and the title next to it. */
    private fun addHeader(data: NotificationData) {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        decode(data.icon)?.let {
            row.addView(
                ImageView(this).apply { setImageBitmap(it) },
                LinearLayout.LayoutParams(HEADER_ICON_SIZE, HEADER_ICON_SIZE).apply { rightMargin = SPACING }
            )
        }
        val title = textView(NotificationViewBuilder.header(data), R.dimen.text_title, R.color.text_primary)
        row.addView(title.apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        })
        container.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = SPACING })
    }

    private fun addText(value: String?, size: Int = R.dimen.text_body, color: Int = R.color.text_primary) {
        if (value.isNullOrBlank()) return
        container.addView(textView(value, size, color), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = if (size == R.dimen.text_body) SPACING else SPACING / 2 })
    }

    private fun textView(value: String?, size: Int, color: Int) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(size))
        @Suppress("DEPRECATION")
        setTextColor(resources.getColor(color))
        typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        setLineSpacing(0f, 1.15f)
    }

    private fun addIcon(icon: BinaryData?) = addImage(icon, ICON_SIZE, ICON_SIZE)

    // whole photo fits the screen
    private fun addPhoto(photo: BinaryData?) = addImage(photo, MATCH_PARENT, PHOTO_HEIGHT)

    private fun addImage(image: BinaryData?, width: Int, height: Int) {
        val bitmap = decode(image) ?: return
        container.addView(ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(width, height).apply { bottomMargin = SPACING })
    }

    private fun decode(image: BinaryData?): Bitmap? =
        image?.bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }

    companion object {
        private const val PADDING = 40
        private const val SPACING = 20
        private const val ICON_SIZE = 90
        private const val HEADER_ICON_SIZE = 64
        private const val PHOTO_HEIGHT = 320
        private const val REQUEST_REPLY = 1
        const val EXTRA_ID = "notification_id"
    }
}
