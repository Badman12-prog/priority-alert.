package com.priorityalert

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class AlertListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: LinearLayout? = null
    private var ringtone: Ringtone? = null
    private var previousFilter: Int? = null
    private var active = false

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val full = "$title $text".lowercase()

        val saved = getSharedPreferences("rules", Context.MODE_PRIVATE)
            .getString("keywords", "") ?: ""
        val keywords = saved.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        if (keywords.any { full.contains(it) }) {
            showAlert(title, text)
        }
    }

    private fun showAlert(title: String, text: String) {
        if (active) return
        active = true

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.isNotificationPolicyAccessGranted) {
            val current = nm.currentInterruptionFilter
            if (current != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
                previousFilter = current
            }
            nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        }

        startSound()

        if (Settings.canDrawOverlays(this)) {
            showOverlay(title, text)
        }

        handler.postDelayed({ dismiss() }, 60000)
    }

    private fun startSound() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val r = RingtoneManager.getRingtone(this, uri)
        r.audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        if (Build.VERSION.SDK_INT >= 28) {
            r.isLooping = true
        }
        r.play()
        ringtone = r
    }

    private fun showOverlay(title: String, text: String) {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundColor(Color.parseColor("#D32F2F"))
        box.setPadding(48, 96, 48, 48)

        val head = TextView(this)
        head.text = "PRIORITY ALERT"
        head.setTextColor(Color.WHITE)
        head.textSize = 14f
        box.addView(head)

        val body = TextView(this)
        body.text = "$title\n$text"
        body.setTextColor(Color.WHITE)
        body.textSize = 22f
        body.setPadding(0, 16, 0, 32)
        box.addView(body)

        val ok = Button(this)
        ok.text = "Dismiss"
        ok.setOnClickListener { dismiss() }
        box.addView(ok)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP

        wm.addView(box, params)
        overlayView = box
    }

    private fun dismiss() {
        handler.removeCallbacksAndMessages(null)

        ringtone?.stop()
        ringtone = null

        overlayView?.let {
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        overlayView = null

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        previousFilter?.let {
            if (nm.isNotificationPolicyAccessGranted) {
                nm.setInterruptionFilter(it)
            }
        }
        previousFilter = null
        active = false
    }

    override fun onDestroy() {
        dismiss()
        super.onDestroy()
    }
}
