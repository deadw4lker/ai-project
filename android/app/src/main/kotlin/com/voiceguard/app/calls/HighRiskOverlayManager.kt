package com.voiceguard.app.calls

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.voiceguard.app.BuildConfig
import com.voiceguard.app.MainActivity

/**
 * Optional High-risk incoming-call overlay using SYSTEM_ALERT_WINDOW.
 *
 * PLAY-POLICY RISK NOTICE:
 * SYSTEM_ALERT_WINDOW (TYPE_APPLICATION_OVERLAY) is heavily scrutinized on Google Play,
 * especially around call-screen overlays, and may require prominent disclosure or cause Play rejection.
 * Therefore:
 * - In the 'play' build flavor, BuildConfig.ALLOW_HIGH_RISK_OVERLAY is false (heads-up notification only).
 * - In the 'sideload' flavor, it is off by default, requires an explicit opt-in toggle + rationale,
 *   fires ONLY for HIGH-risk calls, and handles permission-denied gracefully.
 */
object HighRiskOverlayManager {

  private val mainHandler = Handler(Looper.getMainLooper())
  private var activeView: View? = null

  fun showHighRiskOverlayIfPermitted(
    context: Context,
    assessment: PreAnswerAssessment,
    overlayOptInEnabled: Boolean
  ) {
    if (!BuildConfig.ALLOW_HIGH_RISK_OVERLAY) return
    if (!overlayOptInEnabled) return
    if (assessment.level != CallRiskLevel.HIGH) return
    if (!Settings.canDrawOverlays(context)) return

    mainHandler.post {
      dismiss()
      runCatching {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val density = context.resources.displayMetrics.density
        val pad = (16 * density).toInt()

        val card = LinearLayout(context).apply {
          orientation = LinearLayout.VERTICAL
          setPadding(pad, pad, pad, pad)
          background = GradientDrawable().apply {
            setColor(Color.parseColor("#991B1B"))
            cornerRadius = 16 * density
          }
          elevation = 10 * density
        }

        val titleView = TextView(context).apply {
          text = "⚠ ${assessment.title}"
          setTextColor(Color.WHITE)
          textSize = 16f
          setTypeface(null, Typeface.BOLD)
        }
        val bodyView = TextView(context).apply {
          text = assessment.message
          setTextColor(Color.parseColor("#FEE2E2"))
          textSize = 13f
          setPadding(0, (6 * density).toInt(), 0, (12 * density).toInt())
        }

        val btnRow = LinearLayout(context).apply {
          orientation = LinearLayout.HORIZONTAL
        }
        val liveBtn = Button(context).apply {
          text = "Live Listen"
          setOnClickListener {
            dismiss(context)
            context.startActivity(
              Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(CallWarningNotifier.EXTRA_START_LIVE_LISTEN_FLOW, true)
              }
            )
          }
        }
        val dismissBtn = Button(context).apply {
          text = "Dismiss"
          setOnClickListener { dismiss(context) }
        }
        btnRow.addView(liveBtn)
        btnRow.addView(dismissBtn)

        card.addView(titleView)
        card.addView(bodyView)
        card.addView(btnRow)

        val params = WindowManager.LayoutParams(
          WindowManager.LayoutParams.MATCH_PARENT,
          WindowManager.LayoutParams.WRAP_CONTENT,
          WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
          WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
          PixelFormat.TRANSLUCENT
        ).apply {
          gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
          y = (48 * density).toInt()
        }

        wm.addView(card, params)
        activeView = card
      }
    }
  }

  fun dismiss(context: Context? = null) {
    val view = activeView ?: return
    activeView = null
    if (context != null) {
      runCatching {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm.removeView(view)
      }
    }
  }
}
