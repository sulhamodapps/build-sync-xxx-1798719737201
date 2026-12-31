package com.sync.xxx

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Pop-up pesan admin di atas aplikasi lain (SYSTEM_ALERT_WINDOW).
 * - Hanya tampil kalau user sudah memberi izin "Tampil di atas aplikasi lain".
 * - Tanpa izin: jadi notifikasi biasa. Pesan tetap ada di users/{uid}/overlays,
 *   jadi muncul di dalam app saat dibuka.
 * - Pesan ditutup dengan tombol Oke, lalu dihapus dari database.
 */
object OverlayHelper {
    private const val TAG = "OverlayHelper"
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Item>()
    private var shownView: View? = null
    private var wm: WindowManager? = null

    class Item(val uid: String, val key: String, val text: String)

    fun canDraw(ctx: Context): Boolean = Settings.canDrawOverlays(ctx)

    // Dipanggil dari ChatPoller (thread background)
    fun enqueue(ctx: Context, uid: String, key: String, text: String) {
        val app = ctx.applicationContext
        main.post {
            if (!canDraw(app)) {
                NotifHelper.showChat(app, "Pesan dari Admin", text, "admin_msg")
                return@post
            }
            queue.addLast(Item(uid, key, text))
            if (shownView == null) showNext(app)
        }
    }

    @SuppressLint("NewApi")
    private fun showNext(app: Context) {
        val item = queue.removeFirstOrNull() ?: return
        val w = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        try {
            val root = buildView(app, item)
            w.addView(root, lp)
            shownView = root
            wm = w
        } catch (e: Exception) {
            Log.w(TAG, "gagal menampilkan overlay: ${e.message}")
            NotifHelper.showChat(app, "Pesan dari Admin", item.text, "admin_msg")
            showNext(app)
        }
    }

    private fun buildView(app: Context, item: Item): View {
        val root = FrameLayout(app).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
        }
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = GradientDrawable().apply {
                setColor(0xF22C2C2E.toInt())
                cornerRadius = dp(app, 18).toFloat()
            }
        }
        val title = TextView(app).apply {
            text = "Pesan dari Admin"
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(app, 20), dp(app, 20), dp(app, 20), 0)
        }
        val body = TextView(app).apply {
            text = item.text
            setTextColor(0xFFDDDDDD.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(dp(app, 20), dp(app, 8), dp(app, 20), dp(app, 18))
        }
        val divider = View(app).apply { setBackgroundColor(0x33FFFFFF) }
        val ok = TextView(app).apply {
            text = "Oke"
            setTextColor(0xFF0A84FF.toInt())
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(app, 14), 0, dp(app, 14))
            isClickable = true
            setOnClickListener { dismiss(app, item) }
        }
        card.addView(title)
        card.addView(body)
        card.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(app, 1)))
        card.addView(ok, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(card, FrameLayout.LayoutParams(dp(app, 300), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        return root
    }

    private fun dismiss(app: Context, item: Item) {
        removeView()
        ChatPoller.ackOverlay(app, item.uid, item.key)
        showNext(app)
    }

    private fun removeView() {
        val v = shownView ?: return
        try { wm?.removeView(v) } catch (_: Exception) {}
        shownView = null
    }

    private fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
}
