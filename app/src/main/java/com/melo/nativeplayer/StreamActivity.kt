package com.melo.nativeplayer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.*
import android.widget.*

internal data class Stream(val source: String, val page: String, val embed: String)

internal fun parseStream(text: String): Stream? {
    val url = Regex("""https://[^\s]+""").find(text)?.value ?: return null
    val uri = Uri.parse(url)
    val parts = uri.pathSegments
    val host = uri.host?.lowercase()
    if (host !in listOf("youtu.be","youtube.com","www.youtube.com","music.youtube.com","m.youtube.com")) return null
    val id = when {
        host == "youtu.be" -> parts.firstOrNull()
        parts.firstOrNull() in listOf("embed","shorts","live") -> parts.getOrNull(1)
        parts.firstOrNull() == "watch" -> uri.getQueryParameter("v")
        else -> null
    }
    val list = uri.getQueryParameter("list")?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{10,100}")) }
    if (id == null && list != null)
        return Stream("YouTube", "https://www.youtube.com/playlist?list=$list", "https://www.youtube.com/embed/videoseries?list=$list")
    if (id == null || !id.matches(Regex("[a-zA-Z0-9_-]{11}"))) return null
    val suffix = list?.let { "&list=$it" }.orEmpty()
    return Stream("YouTube", "https://www.youtube.com/watch?v=$id$suffix", "https://www.youtube.com/embed/$id?playsinline=1$suffix")
}

class StreamActivity : Activity() {
    private lateinit var root: LinearLayout
    private var browser: WebView? = null
    private var youtubeVisible=false
    private var connection:com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.MediaController>?=null
    private fun dp(n: Int) = (resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        setPadding(0, dp(9), 0, dp(9))
    }
    private fun button(value: String, block: () -> Unit) = label(value, 16f).apply {
        gravity = Gravity.CENTER
        minHeight = dp(48)
        background = GradientDrawable().apply {
            setColor(0xff28262d.toInt())
            cornerRadius = dp(20).toFloat()
        }
        setOnClickListener { block() }
        layoutParams = LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(10) }
    }
    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this,"No compatible app or browser installed",Toast.LENGTH_LONG).show()
        }
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if(!YouTubeSearch(this).enabled){finish();return}
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16),dp(36),dp(16),dp(48))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xff111113.toInt())
            addView(root)
        })
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""
        val stream = parseStream(state?.getString("page") ?: shared)
        if (stream != null) show(stream)
        else form("YouTube", shared)
    }
    private fun header(source: String) {
        root.addView(label("‹   melo    /    $source",22f).apply {
            setTextColor(0xffdcff37.toInt())
            setTypeface(typeface,android.graphics.Typeface.BOLD)
            setOnClickListener { finish() }
        })
    }
    private fun form(source: String, shared: String) {
        header(source)
        val input = EditText(this).apply {
            hint = "Song, artist or $source link"
            setSingleLine()
            setText(shared)
        }
        root.addView(input)
        root.addView(button("Play link in Melo") {
            val item = parseStream(input.text.toString())
            if (item == null) input.error = "Paste a YouTube link"
            else show(item)
        })
        root.addView(button("Search on $source") {
            val q = input.text.toString().trim()
            if (q.isBlank() || q.contains("://")) input.error = "Enter a song or artist"
            else open("https://www.youtube.com/results?search_query=" + Uri.encode(q))
        })
        root.addView(label("Find a song on $source, then use Share → Melo to play it here.",16f))
    }
    private var page: String? = null
    override fun onSaveInstanceState(out: Bundle) {
        out.putString("page",page)
        super.onSaveInstanceState(out)
    }
    private fun show(item: Stream) {
        currentFocus?.let { getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken,0) }
        page = item.page
        root.removeAllViews()
        header(item.source)
        val youtube = item.source == "YouTube"
        youtubeVisible=youtube
        val slot=FrameLayout(this)
        slot.setBackgroundColor(Color.BLACK)
        slot.addView(label("Loading "+item.source+"…",15f).apply{gravity=Gravity.CENTER},-1,-1)
        root.addView(slot,LinearLayout.LayoutParams(-1,dp(if(youtube)240 else 352)))
        if(youtube&&parseStream(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty())?.page==item.page){
            intent.getStringExtra("trackTitle")?.takeIf{it.isNotBlank()}?.let{
                root.addView(label(it.take(200),21f).apply{setTypeface(typeface,android.graphics.Typeface.BOLD)})
            }
            intent.getStringExtra("channel")?.takeIf{it.isNotBlank()}?.let{root.addView(label(it.take(100),15f))}
        }
        val status=label("Tap the video to play. YouTube controls ads and availability. Keep this screen open for playback.",15f)
        status.setTextColor(0xffc5c3cd.toInt())
        root.addView(status)
        if(youtube){
            val id=Uri.parse(item.page).getQueryParameter("v")
            if(id!=null)root.addView(button("Open in YouTube Music"){
                if(!YouTubeSearch.open(this,id))open(item.page)
            })
        }
        root.addView(button("Open " + item.source) { open(item.page) })
        root.addView(button("Choose another link") {
            releasePlayer()
            page=null
            root.removeAllViews()
            form(item.source,"")
        })
        // Give the activity a first frame before initializing the WebView provider.
        slot.postOnAnimation{
            slot.post{
                if(slot.isAttachedToWindow&&!isFinishing&&page==item.page){
                    pauseNativePlayback()
                    attachPlayer(item,slot,status)
                }
            }
        }
    }
    private fun pauseNativePlayback(){
        val token=androidx.media3.session.SessionToken(this,android.content.ComponentName(this,PlaybackService::class.java))
        val pending=androidx.media3.session.MediaController.Builder(this,token).buildAsync()
        connection=pending
        pending.addListener({
            if(connection===pending&&page!=null&&!isDestroyed)runCatching{pending.get().pause()}
        },mainExecutor)
    }
    private fun attachPlayer(item:Stream,slot:FrameLayout,status:TextView){
        val view = WebView(this)
        browser = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
        }
        view.webChromeClient = object:WebChromeClient(){
            override fun onShowCustomView(custom:android.view.View,callback:CustomViewCallback){
                if(full!=null){callback.onCustomViewHidden();return}
                full=custom;exitCallback=callback
                custom.setBackgroundColor(Color.BLACK)
                addContentView(custom,ViewGroup.LayoutParams(-1,-1))
                immersive(true)
            }
            override fun onHideCustomView(){leaveFullscreen()}
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                if (request.hasGesture() && request.url.scheme == "https") open(request.url.toString())
                return true
            }
            override fun onReceivedError(v: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame || request.url.toString() == item.embed)
                    status.text = "Player unavailable. Check your connection or open " + item.source
            }
        }
        slot.removeAllViews()
        slot.addView(view,-1,-1)
        val embed=if(youtubeVisible)item.embed+"&enablejsapi=1&origin="+Uri.encode("https://$packageName") else item.embed
        val html = """<meta name="viewport" content="width=device-width,initial-scale=1">
            <body style="margin:0;background:#0a0e1b"><iframe title="${item.source}" width="100%" height="100%"
            style="border:0" referrerpolicy="strict-origin-when-cross-origin" allowfullscreen allow="encrypted-media; autoplay; fullscreen"
            src="$embed"></iframe></body>"""
        view.loadDataWithBaseURL("https://$packageName/",html,"text/html","UTF-8",null)
    }
    private var full:android.view.View?=null
    private var exitCallback:WebChromeClient.CustomViewCallback?=null
    private fun leaveFullscreen(){
        val custom=full?:return
        full=null
        (custom.parent as? ViewGroup)?.removeView(custom)
        immersive(false)
        val callback=exitCallback
        exitCallback=null
        callback?.onCustomViewHidden()
    }
    @Deprecated("Activity navigation")
    override fun onBackPressed(){if(full!=null)leaveFullscreen() else finish()}
    private fun releasePlayer() {
        leaveFullscreen()
        connection?.let{androidx.media3.session.MediaController.releaseFuture(it)}
        connection=null
        browser?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        browser = null
    }
    override fun onPause() {
        if(youtubeVisible)browser?.evaluateJavascript(
            """document.querySelector('iframe')?.contentWindow.postMessage(JSON.stringify({event:'command',func:'pauseVideo',args:[]}), 'https://www.youtube.com')""",null)
        browser?.onPause()
        super.onPause()
    }
    override fun onResume() { super.onResume(); browser?.onResume() }
    override fun onDestroy() { releasePlayer(); super.onDestroy() }
}
