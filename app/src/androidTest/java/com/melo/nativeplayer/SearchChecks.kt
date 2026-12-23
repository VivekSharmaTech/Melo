package com.melo.nativeplayer

import android.app.Activity
import android.app.Instrumentation
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle

/** Offline checks run on Android, without signing in or changing installed apps. */
class SearchChecks : Instrumentation() {
    override fun onCreate(arguments:Bundle?){super.onCreate(arguments);start()}
    override fun onStart(){
        val result=Bundle()
        try{
            check(!YouTubeSearch(targetContext).enabled)
            check(parseStream("https://soundcloud.com/artist/track")==null)
            check(parseStream("https://open.spotify.com/track/1234567890123456789012")==null)
            val videoId="M7lc1UVf-VE"
            for(url in listOf("https://youtu.be/$videoId","https://www.youtube.com/watch?v=$videoId","https://music.youtube.com/watch?v=$videoId","https://youtube.com/shorts/$videoId")){
                val stream=checkNotNull(parseStream(url))
                check(stream.embed=="https://www.youtube.com/embed/$videoId?playsinline=1")
            }
            check(parseStream("https://notyoutube.com/watch?v=$videoId")==null)
            check(parseStream("https://www.youtube.com/playlist?list=PLabcdefghijk")?.embed?.contains("videoseries")==true)
            val item="""{"id":{"videoId":"$videoId"},"snippet":{"title":"One &amp; Two","channelTitle":"Example","thumbnails":{"medium":{"url":"https://i.ytimg.com/vi/$videoId/mqdefault.jpg"}}}}"""
            val video=YouTubeSearch.parse("""{"items":[{},$item,$item]}""").single()
            check(video.title=="One & Two" && video.channel=="Example" && video.thumbnail.contains(videoId))
            check(YouTubeSearch.parse("""{"items":[]}""").isEmpty())
            val attempts=mutableListOf<Intent>()
            var missing=0
            val fake=object:ContextWrapper(targetContext){
                override fun startActivity(intent:Intent){
                    attempts.add(intent)
                    if(attempts.size<=missing)throw ActivityNotFoundException()
                }
            }
            for(count in 0..3){
                attempts.clear()
                missing=count
                check(YouTubeSearch.open(fake,videoId)==(count<3))
                check(attempts.map{it.`package`}==listOf("com.google.android.apps.youtube.music","com.google.android.youtube",null).take(count+1))
                check(attempts.all{it.data?.getQueryParameter("v")==videoId})
            }
            attempts.clear()
            missing=0
            check(YouTubeSearch.open(fake,videoId,true))
            check(attempts.single().`package`=="com.google.android.youtube")
            check(!YouTubeSearch.open(fake,"bad&id=1"))
            check(attempts.size==1)
            result.putString("stream","PASS: Offline default, YouTube parsing and app fallback checks.")
            finish(Activity.RESULT_OK,result)
        }catch(e:Throwable){
            result.putString("stream","FAILED: "+e.stackTraceToString())
            finish(Activity.RESULT_CANCELED,result)
        }
    }
}
