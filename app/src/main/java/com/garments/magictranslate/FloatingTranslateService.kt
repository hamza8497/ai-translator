package com.garments.magictranslate

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread
import kotlin.math.abs

class FloatingTranslateService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var barView: View
    private lateinit var params: WindowManager.LayoutParams
    private val activeOverlays = mutableListOf<View>()
    private var overlaysVisible = false

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("magic_ch", "Magic Translate", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            val notif = Notification.Builder(this, "magic_ch")
                .setContentTitle("Magic Translate Active")
                .setContentText("AI & অ/A floating buttons are ready")
                .setSmallIcon(R.drawable.ic_launcher_magic)
                .build()
            startForeground(101, notif)
        }

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        barView = LayoutInflater.from(this).inflate(R.layout.floating_bubble, null)

        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getMetrics(metrics)
        val screenWidth = metrics.widthPixels

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = screenWidth - 60
        params.y = 350
        wm.addView(barView, params)

        val edgeLine = barView.findViewById<View>(R.id.thinEdgeLine)
        val panel = barView.findViewById<View>(R.id.buttonsPanel)
        val btnAi = barView.findViewById<View>(R.id.btnSmallAi)
        val btnTr = barView.findViewById<View>(R.id.btnSmallTranslate)
        val autoHideHandler = Handler(Looper.getMainLooper())
        var onRightEdge = true

        fun snapToEdge() {
            barView.post {
                params.x = if (onRightEdge) (screenWidth - barView.width).coerceAtLeast(0) else 0
                try { wm.updateViewLayout(barView, params) } catch (_: Exception) {}
            }
        }

        val hideRunnable = Runnable {
            panel.visibility = View.GONE
            snapToEdge()
        }

        fun showButtonsBriefly() {
            panel.visibility = View.VISIBLE
            snapToEdge()
            autoHideHandler.removeCallbacks(hideRunnable)
            autoHideHandler.postDelayed(hideRunnable, 5000)
        }

        attachDragAndClick(edgeLine, screenWidth, { right -> onRightEdge = right }) {
            if (panel.visibility == View.VISIBLE) {
                autoHideHandler.removeCallbacks(hideRunnable)
                panel.visibility = View.GONE
                snapToEdge()
            } else {
                showButtonsBriefly()
            }
        }

        btnAi.setOnClickListener {
            autoHideHandler.removeCallbacks(hideRunnable)
            panel.visibility = View.GONE
            snapToEdge()
            writeAiReplyInsideChatBox()
        }

        btnTr.setOnClickListener {
            autoHideHandler.removeCallbacks(hideRunnable)
            panel.visibility = View.GONE
            snapToEdge()
            val typed = ScreenTextAccessibilityService.getEditableText()
            if (typed.isNotBlank()) {
                translateInsideChatBox(typed)
            } else {
                if (overlaysVisible) clearOverlays() else translateInPlace()
            }
        }
    }

    private fun attachDragAndClick(target: View, screenWidth: Int, onEdgeChanged: (Boolean) -> Unit, onClick: () -> Unit) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    wm.updateViewLayout(barView, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dx = abs(event.rawX - initialTouchX)
                    val dy = abs(event.rawY - initialTouchY)
                    val isRight = event.rawX >= screenWidth / 2f
                    onEdgeChanged(isRight)
                    params.x = if (isRight) (screenWidth - barView.width).coerceAtLeast(0) else 0
                    wm.updateViewLayout(barView, params)
                    if (dx < 35 && dy < 35) onClick()
                    true
                }
                else -> false
            }
        }
    }

    private fun showMsg(msg: String) {
        barView.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun writeAiReplyInsideChatBox() {
        ScreenTextAccessibilityService.refreshLive()
        val userDraft = ScreenTextAccessibilityService.getEditableText()
        val lastMsg = ScreenTextAccessibilityService.visibleBlocks.lastOrNull()?.text ?: ""
        if (ScreenTextAccessibilityService.instance == null) {
            showMsg("Accessibility Service চালু নেই")
            return
        }
        if (userDraft.isBlank() && lastMsg.isBlank()) {
            showMsg("চ্যাট ওপেন করে বা বক্সে লিখে আবার চাপুন")
            return
        }
        showMsg("AI উত্তর লিখছে...")
        thread {
            val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
            val buyerLang = prefs.getString("buyer_lang", "en") ?: "en"
            val reply = if (userDraft.isNotBlank()) {
                polishUserInstruction(userDraft, lastMsg, buyerLang)
            } else {
                generateAiReply(lastMsg, buyerLang)
            }
            barView.post {
                val ok = ScreenTextAccessibilityService.setEditableText(reply)
                if (!ok) showMsg("টাইপিং বক্স পাওয়া যায়নি")
            }
        }
    }

    private fun translateInsideChatBox(bnText: String) {
        showMsg("অনুবাদ হচ্ছে...")
        thread {
            val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
            val toLang = prefs.getString("buyer_lang", "en") ?: "en"
            val translated = callTranslate(bnText, "bn", toLang)
            barView.post {
                val ok = ScreenTextAccessibilityService.setEditableText(translated)
                if (!ok) showMsg("টাইপিং বক্স পাওয়া যায়নি")
            }
        }
    }

    private fun callGemini(prompt: String): String? {
        val prefs = getSharedPreferences("magic_prefs", MODE_PRIVATE)
        val geminiKey = prefs.getString("gemini_key", "")?.trim() ?: ""
        if (geminiKey.isEmpty()) return null
        val models = listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.0-flash")
        for (model in models) {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=${URLEncoder.encode(geminiKey, "UTF-8")}")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 8000
                    readTimeout = 12000
                    doOutput = true
                }
                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().readText()
                    val out = JSONObject(body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                    if (out.isNotBlank()) return out.trim()
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun polishUserInstruction(userNote: String, buyerMsg: String, langCode: String): String {
        val prompt = "You are an experienced garments merchandiser and business communicator. Read the user's note/points: '$userNote' and the buyer's last message: '$buyerMsg'. Write a detailed, well-structured, warm, and persuasive reply formatted into clear paragraphs in language code '$langCode'. Output ONLY the final message:"
        return callGemini(prompt) ?: callTranslate(userNote, "bn", langCode)
    }

    private fun generateAiReply(buyerMsg: String, langCode: String): String {
        val prompt = "You are an experienced garments merchandiser and business communicator. Read this buyer message and write a detailed, polite reply formatted into clear paragraphs in language code '$langCode'. Output ONLY the final message:\n\n$buyerMsg"
        val ai = callGemini(prompt)
        if (ai != null) return ai
        val enReply = "Thank you for your message! We have noted your request and will share the complete update shortly."
        return if (langCode == "en") enReply else callTranslate(enReply, "en", langCode)
    }

    private fun clearOverlays() {
        activeOverlays.forEach { try { wm.removeView(it) } catch (_: Exception) {} }
        activeOverlays.clear()
        overlaysVisible = false
    }

    private fun translateInPlace() {
        ScreenTextAccessibilityService.refreshLive()
        if (ScreenTextAccessibilityService.instance == null) {
            showMsg("Accessibility Service চালু নেই")
            return
        }
        val blocks = ScreenTextAccessibilityService.visibleBlocks.takeLast(10)
        if (blocks.isEmpty()) {
            showMsg("স্ক্রিনে অনুবাদ করার মতো মেসেজ পাওয়া যায়নি")
            return
        }
        overlaysVisible = true
        showMsg("বাংলা করা হচ্ছে...")

        blocks.forEach { block ->
            thread {
                val bn = callTranslate(block.text, "auto", "bn")
                barView.post {
                    if (!overlaysVisible) return@post
                    val tv = TextView(this).apply {
                        text = bn
                        textSize = 13f
                        setTextColor(Color.parseColor("#111827"))
                        setPadding(16, 10, 16, 10)
                        background = GradientDrawable().apply {
                            setColor(Color.parseColor("#F5FFFFFF"))
                            cornerRadius = 18f
                        }
                        setOnClickListener { clearOverlays() }
                    }
                    val lp = WindowManager.LayoutParams(
                        block.bounds.width().coerceAtLeast(180),
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        x = block.bounds.left
                        y = block.bounds.top
                    }
                    try {
                        wm.addView(tv, lp)
                        activeOverlays.add(tv)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun callTranslate(text: String, from: String, to: String): String {
        val gUrl = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=${URLEncoder.encode(from, "UTF-8")}&tl=${URLEncoder.encode(to, "UTF-8")}&dt=t&q=${URLEncoder.encode(text.take(600), "UTF-8")}"
        try {
            val conn = (URL(gUrl).openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "Mozilla/5.0")
                connectTimeout = 6000
                readTimeout = 8000
            }
            val body = conn.inputStream.bufferedReader().readText()
            val arr = JSONArray(body).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) {
                sb.append(arr.getJSONArray(i).getString(0))
            }
            val res = sb.toString().trim()
            if (res.isNotEmpty()) return res
        } catch (_: Exception) {}

        return try {
            val sl = if (from == "auto") "en" else from
            val url = URL("https://api.mymemory.translated.net/get?q=${URLEncoder.encode(text.take(400), "UTF-8")}&langpair=${URLEncoder.encode(sl, "UTF-8")}|${URLEncoder.encode(to, "UTF-8")}")
            val conn = url.openConnection() as HttpURLConnection
            val body = conn.inputStream.bufferedReader().readText()
            JSONObject(body).getJSONObject("responseData").getString("translatedText")
        } catch (_: Exception) {
            text
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        clearOverlays()
        wm.removeView(barView)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
