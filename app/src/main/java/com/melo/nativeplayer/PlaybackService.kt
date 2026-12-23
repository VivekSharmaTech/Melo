package com.melo.nativeplayer
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import kotlin.math.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val prefs by lazy { getSharedPreferences("MainActivity", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())
    private var incoming: ExoPlayer? = null
    private var start = -1L
    private var failed = false
    private var lastSong=""
    private fun recordPlay(){
        val id=player.currentMediaItem?.mediaId?:return
        if(!player.isPlaying||id==lastSong)return
        lastSong=id
        if(prefs.getBoolean("history",true)){
            val edit=prefs.edit().putLong("recent:"+id,System.currentTimeMillis())
                .putInt("plays:"+id,prefs.getInt("plays:"+id,0)+1)
            player.currentMediaItem?.mediaMetadata?.genre?.toString()?.takeIf{it.isNotBlank()}?.let{
                val key="genrePlays:"+it
                edit.putInt(key,prefs.getInt(key,0)+1)
            }
            edit.apply()
        }
    }
    private fun resetMix() {
        incoming?.release()
        incoming = null
        start = -1
        player.volume = 1f
    }
    private val events = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) resetMix()
        }
        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            failed = false
            resetMix()
        }
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                resetMix()
            }
        }
    }

    // Prebuffer the next item without taking audio focus away from the session.
    private fun mix() {
        val old = player
        val sleep = prefs.getLong("sleep", 0L)
        if (sleep > 0 && System.currentTimeMillis() >= sleep) {
            prefs.edit().remove("sleep").apply()
            old.pause()
        }
        val duration = old.duration
        val fade = min(prefs.getInt("fade", 4) * 1000L, duration / 2)
        val next = old.nextMediaItemIndex
        val left = duration - old.currentPosition
        if (!old.isPlaying || fade <= 0 || old.repeatMode == Player.REPEAT_MODE_ONE ||
            next < 0 || next == old.currentMediaItemIndex || left > fade + 3000 || failed) {
            if (incoming != null) resetMix()
            return
        }
        val second = incoming ?: ExoPlayer.Builder(this).build().also { engine ->
            incoming = engine
            engine.volume = 0f
            engine.repeatMode = old.repeatMode
            engine.shuffleModeEnabled = old.shuffleModeEnabled
            engine.setMediaItems(List(old.mediaItemCount) { old.getMediaItemAt(it) }, next, 0L)
            engine.prepare()
        }
        if (second.playerError != null || second.currentMediaItemIndex != next ||
            second.repeatMode != old.repeatMode || second.shuffleModeEnabled != old.shuffleModeEnabled ||
            (start >= 0 && second.playbackState != Player.STATE_READY)) {
            failed = true
            resetMix()
            return
        }
        if (second.playbackState != Player.STATE_READY || left > min(fade,second.duration / 2)) return
        if (start < 0) {
            if (left < 350) return
            start = old.currentPosition
            second.play()
            android.util.Log.d("MeloMix","Overlap started at remaining ms = " + left)
        }
        val x = (1.0 - left.toDouble() / (duration - start).coerceAtLeast(1)).coerceIn(0.0,1.0)
        old.volume = cos(x * PI / 2).toFloat()
        second.volume = sin(x * PI / 2).toFloat()
        if (left <= 120) {
            incoming = null
            start = -1
            old.removeListener(events)
            old.pause()
            second.setAudioAttributes(AudioAttributes.DEFAULT,true)
            second.volume = 1f
            player = second
            second.addListener(events)
            session.setPlayer(second)
            old.release()
            android.util.Log.d("MeloMix","Session switched at ms = " + second.currentPosition)
        }
    }
    private val clock = object : Runnable {
        override fun run() {
            mix()
            recordPlay()
            handler.postDelayed(this, if (incoming != null) 25L else 250L)
        }
    }
    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this).build()
        player.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        session = MediaSession.Builder(this, player).build()
        player.addListener(events)
        handler.post(clock)
    }
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }
    override fun onDestroy() {
        handler.removeCallbacks(clock)
        resetMix()
        player.removeListener(events)
        session.release()
        player.release()
        super.onDestroy()
    }
}
