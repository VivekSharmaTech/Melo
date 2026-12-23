package com.melo.nativeplayer

import android.app.Activity
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import androidx.media3.session.MediaController
import androidx.media3.ui.PlayerView
import kotlin.math.*

internal fun Activity.immersive(on:Boolean){
    requestedOrientation=if(on)ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    window.insetsController?.apply{
        systemBarsBehavior=WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(on)hide(WindowInsets.Type.systemBars()) else show(WindowInsets.Type.systemBars())
    }
}

// A video session keeps the music queue intact while the local video has focus.
class LocalVideoService:MediaSessionService(){
    private lateinit var session:MediaSession
    override fun onCreate(){
        super.onCreate()
        val engine=ExoPlayer.Builder(this).build().apply{
            setAudioAttributes(AudioAttributes.DEFAULT,true)
            setHandleAudioBecomingNoisy(true)
        }
        session=MediaSession.Builder(this,engine).setId("MeloVideo").build()
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo)=session
    override fun onDestroy(){
        session.player.release()
        session.release()
        super.onDestroy()
    }
}

@androidx.media3.common.util.UnstableApi
class LocalVideoActivity:Activity(){
    private lateinit var screen:PlayerView
    private lateinit var root:LinearLayout
    private lateinit var top:LinearLayout
    private lateinit var info:LinearLayout
    private lateinit var display:FrameLayout
    private lateinit var hint:TextView
    private var controller:MediaController?=null
    private var connection:com.google.common.util.concurrent.ListenableFuture<MediaController>?=null
    private var full=false
    private val hide=Runnable{hint.visibility=View.GONE}
    private fun dp(n:Int)=(resources.displayMetrics.density*n).roundToInt()
    private fun text(value:String,size:Int,color:Int=Color.WHITE)=TextView(this).apply{
        text=value;textSize=size.toFloat();setTextColor(color)
        typeface=android.graphics.Typeface.create(resources.getFont(R.font.jakarta),if(size>17)800 else 500,false)
        setPadding(dp(18),dp(10),dp(18),dp(10))
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val uri=intent.data
        if(uri==null||uri.scheme!="content"){finish();return}
        val title=intent.getStringExtra("title")?:"Video"
        root=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            setBackgroundColor(0xff101012.toInt())
            setOnApplyWindowInsetsListener{v,w->
                val bars=w.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                if(full)v.setPadding(0,0,0,0) else v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
                w
            }
        }
        top=LinearLayout(this).apply{
            gravity=Gravity.CENTER_VERTICAL
            addView(Glyph(this@LocalVideoActivity,"Left",-1).apply{contentDescription="Back";setOnClickListener{finish()}},dp(52),dp(54))
            addView(text("Video",19),LinearLayout.LayoutParams(0,-2,1f))
            addView(text("melo",24))
        }
        root.addView(top,-1,-2)
        screen=PlayerView(this).apply{
            setShowNextButton(false);setShowPreviousButton(false)
            setFullscreenButtonClickListener{expand(!full)}
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShowSubtitleButton(true)
        }
        display=FrameLayout(this)
        display.addView(screen,-1,-1)
        hint=text("",16).apply{
            visibility=View.GONE
            background=GradientDrawable().apply{setColor(0xdd18181a.toInt());cornerRadius=dp(22).toFloat()}
        }
        display.addView(hint,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        root.addView(display)
        info=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL
            addView(text(title.substringBeforeLast("."),23).apply{maxLines=2})
            addView(text("Full screen   ↗",17,0xffdbff37.toInt()).apply{setOnClickListener{expand(true)}})
            addView(text("Double-tap left or right to skip 10 seconds. Swipe across to seek.",15,0xffc2c2ca.toInt()))
            addView(text("Swipe up or down on the left for brightness or on the right for volume.",15,0xffc2c2ca.toInt()))
            addView(text("Press Home for background audio. Back stops the video.",14,0xffa5a5ac.toInt()))
        }
        root.addView(ScrollView(this).apply{addView(info)},-1,0)
        setContentView(root)
        layoutVideo()
        gestures()
        val future=MediaController.Builder(this,SessionToken(this,ComponentName(this,LocalVideoService::class.java))).buildAsync()
        connection=future
        future.addListener({
            if(isFinishing||isDestroyed)return@addListener
            val p=runCatching{future.get()}.getOrNull()?:return@addListener errorMessage()
            controller=p
            p.addListener(object:Player.Listener{
                override fun onPlayerError(error:PlaybackException){errorMessage()}
            })
            screen.player=p
            if(p.currentMediaItem?.mediaId!=uri.toString()||p.playbackState==Player.STATE_ENDED){
                p.setMediaItem(MediaItem.Builder().setUri(uri).setMediaId(uri.toString())
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build())
                p.prepare()
            }
            if(p.playbackState==Player.STATE_IDLE)p.prepare()
            if(state==null)p.play()
        },mainExecutor)
    }
    private fun errorMessage(){
        Toast.makeText(this,"Cannot play this video. Check the file and format.",Toast.LENGTH_LONG).show()
    }
    private fun expand(on:Boolean){
        full=on
        immersive(on)
        layoutVideo()
    }
    override fun onConfigurationChanged(newConfig:Configuration){
        super.onConfigurationChanged(newConfig)
        layoutVideo()
    }
    private fun layoutVideo(){
        val footer=root.getChildAt(2)
        val landscape=resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE
        top.visibility=if(full)View.GONE else View.VISIBLE
        footer.visibility=if(full||landscape)View.GONE else View.VISIBLE
        footer.layoutParams=LinearLayout.LayoutParams(-1,0,1f)
        display.layoutParams=if(full||landscape)LinearLayout.LayoutParams(-1,0,1f)
            else LinearLayout.LayoutParams(-1,(resources.displayMetrics.widthPixels*9/16).coerceAtLeast(dp(215)))
        root.requestApplyInsets()
    }
    private fun feedback(value:String){
        hint.text=value;hint.visibility=View.VISIBLE
        hint.removeCallbacks(hide);hint.postDelayed(hide,850)
    }
    private fun gestures(){
        var start=0L
        var target=-1L
        var axis=0
        var brightness=.5f
        var volume=1f
        val detector=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:MotionEvent):Boolean{
                start=controller?.currentPosition?:0L;axis=0;target=-1
                volume=controller?.volume?:1f
                brightness=window.attributes.screenBrightness.takeIf{it>=0}?:.5f
                return true
            }
            override fun onSingleTapConfirmed(e:MotionEvent):Boolean{
                screen.performClick()
                return true
            }
            override fun onDoubleTap(e:MotionEvent):Boolean{
                val p=controller?:return false
                val forward=e.x>screen.width/2
                if(p.duration>0)p.seekTo((p.currentPosition+(if(forward)10000L else -10000L)).coerceIn(0L,p.duration))
                feedback(if(forward)"+10 s" else "−10 s")
                return true
            }
            override fun onScroll(first:MotionEvent?,e:MotionEvent,dx:Float,dy:Float):Boolean{
                val down=first?:return false
                val p=controller?:return false
                val x=e.x-down.x;val y=down.y-e.y
                if(axis==0)axis=if(abs(x)>abs(y))1 else if(down.x<screen.width/2)2 else 3
                val delta=y/screen.height
                when(axis){
                    1->if(p.duration>0){
                        target=(start+(x/screen.width*min(p.duration,120000L)).toLong()).coerceIn(0L,p.duration)
                        feedback("%d:%02d".format(target/60000,target/1000%60))
                    }
                    2->{
                        val level=(brightness+delta).coerceIn(.02f,1f)
                        window.attributes=window.attributes.apply{screenBrightness=level}
                        feedback("Brightness  ${(level*100).roundToInt()}%")
                    }
                    3->{
                        val level=(volume+delta).coerceIn(0f,1f)
                        p.volume=level
                        feedback("Video volume  ${(level*100).roundToInt()}%")
                    }
                }
                return true
            }
        })
        screen.setOnTouchListener{_,e->
            detector.onTouchEvent(e)
            if(e.actionMasked==MotionEvent.ACTION_UP&&target>=0)controller?.seekTo(target)
            true
        }
    }
    @Deprecated("Activity navigation")
    override fun onBackPressed(){if(full)expand(false) else finish()}
    override fun onDestroy(){
        if(isFinishing)controller?.stop()
        if(::screen.isInitialized)screen.player=null
        connection?.let{MediaController.releaseFuture(it)}
        super.onDestroy()
    }
}
