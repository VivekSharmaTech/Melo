package com.melo.nativeplayer
import android.net.Uri

import android.content.Context
import android.content.Intent
import org.json.JSONObject

internal data class Video(val id:String, val title:String, val channel:String, val thumbnail:String){
    val url get()="https://www.youtube.com/watch?v=$id"
}

internal class YouTubeSearch(private val context:Context) {
    class Problem(message:String):Exception(message)
    private val file=java.io.File(context.noBackupFilesDir,"youtube-opt-in-v1")
    private val alias="melo.youtube.opt-in.v1"
    val enabled get()=file.isFile
    private fun key():javax.crypto.SecretKey{
        val store=java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (store.getKey(alias,null) as? javax.crypto.SecretKey)?.let{return it}
        val generator=javax.crypto.KeyGenerator.getInstance("AES","AndroidKeyStore")
        generator.init(android.security.keystore.KeyGenParameterSpec.Builder(alias,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
        return generator.generateKey()
    }
    fun save(value:String){
        val cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE,key())
        val payload=cipher.iv+cipher.doFinal(value.toByteArray())
        val atomic=android.util.AtomicFile(file)
        val out=atomic.startWrite()
        try{out.write(payload);atomic.finishWrite(out)}
        catch(e:Exception){atomic.failWrite(out);throw e}
    }
    fun disable(){
        android.util.AtomicFile(file).delete()
        runCatching{java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}}
    }
    private fun read():String{
        val bytes=file.readBytes()
        val cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE,key(),javax.crypto.spec.GCMParameterSpec(128,bytes,0,12))
        return cipher.doFinal(bytes,12,bytes.size-12).toString(Charsets.UTF_8)
    }
    fun search(query:String,token:String=read(),musicOnly:Boolean=true):List<Video>{
        val uri=Uri.parse("https://www.googleapis.com/youtube/v3/search").buildUpon()
            .appendQueryParameter("part","snippet").appendQueryParameter("type","video")
            .apply{if(musicOnly)appendQueryParameter("videoCategoryId","10")}
            .appendQueryParameter("maxResults","10")
            .appendQueryParameter("q",query).build()
        val c=java.net.URL(uri.toString()).openConnection() as javax.net.ssl.HttpsURLConnection
        try{
            c.instanceFollowRedirects=false
            c.connectTimeout=7000;c.readTimeout=9000
            c.setRequestProperty("X-Goog-Api-Key",token)
            c.setRequestProperty("X-Android-Package",context.packageName)
            val cert=context.packageManager.getPackageInfo(context.packageName,android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
            if(cert!=null)c.setRequestProperty("X-Android-Cert",java.security.MessageDigest.getInstance("SHA-1")
                .digest(cert.toByteArray()).joinToString(""){"%02X".format(it.toInt() and 255)})
            if(c.responseCode!=200)throw Problem("YouTube declined the request. Check your key, restrictions and quota.")
            return c.inputStream.bufferedReader().use{parse(it.readText())}
        }finally{c.disconnect()}
    }
    companion object{
        fun parse(json:String):List<Video>{
            val items=JSONObject(json).getJSONArray("items")
            return (0 until items.length()).mapNotNull{i->
                val item=items.optJSONObject(i)?:return@mapNotNull null
                val id=item.optJSONObject("id")?.optString("videoId")?:return@mapNotNull null
                if(!id.matches(Regex("[A-Za-z0-9_-]{11}")))return@mapNotNull null
                val data=item.optJSONObject("snippet")?:return@mapNotNull null
                val thumb=data.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url").orEmpty()
                val title=android.text.Html.fromHtml(data.optString("title"),0).toString()
                Video(id,title,data.optString("channelTitle"),thumb)
            }.distinctBy{it.id}
        }
        fun open(context:Context,id:String,regular:Boolean=false):Boolean{
            if(!id.matches(Regex("[A-Za-z0-9_-]{11}")))return false
            fun launch(host:String,pkg:String?):Boolean=try{
                context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://$host/watch?v=$id")).setPackage(pkg))
                true
            }catch(_:android.content.ActivityNotFoundException){false}
             catch(_:SecurityException){false}
            return (!regular&&launch("music.youtube.com","com.google.android.apps.youtube.music"))||
                launch("www.youtube.com","com.google.android.youtube")||launch("www.youtube.com",null)
        }
    }
}
