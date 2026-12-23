package com.melo.nativeplayer

import android.app.Activity
import android.graphics.*
import android.widget.*

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

class MainActivity : Activity() {
    private var future: ListenableFuture<MediaController>? = null
    private var player: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())
    private var dragging = false


    private data class Palette(val bg: String, val panel: String, val accent: String, val ink: String, val muted: String, val glow: String)
    private val names = arrayOf("Gloss Dark", "Ocean Blue", "Cyberpunk", "Pearl", "Studio Green", "Melo", "Midnight Cinema", "Pearl Luxury")
    private val palettes = arrayOf(
        Palette("#090D19", "#1B2233", "#A79BFF", "#F7F6FF", "#A2ACC2", "#4F4C92"),
        Palette("#071629", "#132E48", "#60C9FF", "#F1FAFF", "#93BDD4", "#206AAB"),
        Palette("#110A1D", "#2B1538", "#FF5DD8", "#FFF1FA", "#D2A4C9", "#6A21A0"),
        Palette("#F6EFEE", "#FFFFFF", "#6077C4", "#121014", "#585259", "#E8CCD0"),
        Palette("#0B1511", "#1B3026", "#75D6A3", "#F5FFF8", "#9FBEAB", "#2B7952"),
        Palette("#09090C", "#151518", "#FF996C", "#FFFFFF", "#AAA8B1", "#8D493D"),
        Palette("#121112","#252122","#DBFF2C","#FFFDFC","#CFBFBA","#62341F"),
        Palette("#F9F4EE","#FFFAF4","#506400","#100F0E","#625854","#DECDC0")
    )
    private var chosen = 0
    private val lightTheme get()=chosen==3||chosen==7
    private val colors get() = palettes[chosen]
    private fun color(value: String) = Color.parseColor(value)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 500) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(0) {
                back()
            }
        }
        chosen = getPreferences(MODE_PRIVATE).getInt("theme", 5).coerceIn(0, palettes.lastIndex)
        if(!prefs.contains("display"))page=5
        if(page!=5&&savedInstanceState?.containsKey("search.text")==true){
            page=1
            previousPage=savedInstanceState.getInt("search.origin")
            searchMode=savedInstanceState.getInt("search.mode")
            videoMode=savedInstanceState.getBoolean("video.mode")
            initialSearch=savedInstanceState.getString("search.text").orEmpty()
            restoredVideos=savedInstanceState.getStringArrayList("search.rows").orEmpty()
                .chunked(4).filter{it.size==4}.map{Video(it[0],it[1],it[2],it[3])}
        }
        if(savedInstanceState==null&&android.animation.ValueAnimator.areAnimatorsEnabled()){
            // Decode the artwork in parallel with the handwriting, off the UI thread.
            images.execute{
                scenes
                if(flag("companion")&&flag("mini"))Muse.warm(applicationContext)
            }
            MeloIntro(this).play(shell,playerHost){
                if(!isDestroyed&&!isFinishing)startPlayerUi()
            }
        }else{
            startPlayerUi()
        }
    }
    private fun startPlayerUi(){
        render()
        if(flag("scan"))scan(false)
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val connection = MediaController.Builder(this, token).buildAsync()
        future = connection
        connection.addListener({
            if (!isDestroyed) runCatching { connection.get() }.onSuccess { player = it; if (it.mediaItemCount == 0) restoreQueue(it); refresh() }
                .onFailure { Toast.makeText(this, "Player could not connect", Toast.LENGTH_LONG).show() }
        }, ContextCompat.getMainExecutor(this))
        handler.post(ticker)
    }
    override fun onSaveInstanceState(outState:Bundle){
        super.onSaveInstanceState(outState)
        if(page==1){
            outState.putString("search.text",searchText)
            outState.putInt("search.mode",searchMode)
            outState.putBoolean("video.mode",videoMode)
            outState.putInt("search.origin",previousPage)
            outState.putStringArrayList("search.rows",ArrayList(searchRows.flatMap{listOf(it.id,it.title,it.channel,it.thumbnail)}))
        }
    }
    override fun onResume(){
        super.onResume()
        if(leaving){
            leaving=false
            shell.animate().cancel()
            shell.animate().alpha(1f).translationY(0f).setDuration(240).start()
        }
        if(future!=null&&flag("scan")&&prefs.contains("asked"))scan(false)
    }
    override fun onPause(){
        super.onPause()
    }
    private var leaving=false
    private fun leaveMelo(){
        if(leaving)return
        if(!android.animation.ValueAnimator.areAnimatorsEnabled()){
            moveTaskToBack(true)
            return
        }
        leaving=true
        shell.animate().translationY(dp(54).toFloat()).alpha(.64f).setDuration(185)
            .withEndAction{
                if(leaving&&!isFinishing&&!isDestroyed&&!moveTaskToBack(true)){
                    leaving=false
                    shell.alpha=1f
                    shell.translationY=0f
                }
            }.start()
    }
    override fun onDestroy() {
        images.shutdownNow()
        foregroundArt.shutdownNow()
        worker.shutdownNow()
        handler.removeCallbacks(ticker)
        future?.let { MediaController.releaseFuture(it) }
        player = null
        super.onDestroy()
    }


    private fun surface(first: String, second: String = first, radius: Int = 24): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(color(first), color(second))).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), Color.argb(45, 255, 255, 255))
        }
    private val jakarta by lazy { resources.getFont(R.font.jakarta) }
    private val weights=mutableMapOf<Int,Typeface>()
    private fun font(weight:Int) = weights.getOrPut(weight){Typeface.create(jakarta,weight,false)}
    private fun label(value:String,size:Float,tint:String=colors.ink,bold:Boolean=false) =
        TextView(this).apply {
            text=value; textSize=size; setTextColor(color(tint))
            typeface=font(if(bold) if(size>=23f)800 else 700 else 500)
            includeFontPadding=false
            letterSpacing=if(size>=20f)-.034f else -.014f
        }
    private fun TextView.oneLine()=apply{maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
    private fun logo(tint:String=colors.ink) = label("melo",27f,tint,true).apply{
        typeface=font(800);letterSpacing=-.06f;scaleX=1.06f;setPadding(dp(4),0,dp(4),0)
        if(page==0||page==10||page==5){
            val mark=getDrawable(R.drawable.melo_mark)!!.mutate()
            if(lightTheme&&page==5)mark.setTint(color(colors.ink))
            mark.setBounds(0,0,dp(32),dp(20))
            compoundDrawablePadding=dp(5)
            setCompoundDrawablesRelative(mark,null,null,null)
        }
    }
    private fun LinearLayout.pageTitle(title:String,back:Boolean=false){
        addView(row().apply{
            if(back)icon("Left",colors.ink,38){go(4)}
            flex(label(title,if(back)27f else 33f,colors.ink,true).oneLine())
            addView(logo())
        },-1,dp(68))
    }
    private val displayWidth get()=resources.configuration.screenWidthDp.coerceIn(310,540)
    private val displayHeight get()=resources.configuration.screenHeightDp
    private fun LinearLayout.section(title:String,space:Int=16){
        spacer(this,space);addView(label(title,21f,colors.ink,true));spacer(this,10)
    }
    private fun border(first:String,second:String,r:Int,edge:String)=surface(first,second,r).apply{
        setStroke((resources.displayMetrics.density*.8f).toInt().coerceAtLeast(1),color(edge))
    }
    private fun column(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun spacer(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }
    private fun action(value: String, block: () -> Unit): TextView = label(value, 15f, colors.ink, true).apply {
        gravity = Gravity.CENTER; background = surface(colors.panel, colors.bg, 18)
        setPadding(dp(16), dp(12), dp(16), dp(12)); setOnClickListener { block() }
    }
    private fun sheet(title:String,compact:Boolean=false,build:LinearLayout.(android.app.Dialog)->Unit):android.app.Dialog{
        val d=android.app.Dialog(this)
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val box=column().apply {
            background=if(lightTheme)border("#FFFDFD","#F4EBEC",25,"#90FFFFFF")
                else if(chosen==5)border("#392B37","#17151E",27,"#63FFFFFF") else surface(colors.panel,colors.bg,28)
            setPadding(dp(21),dp(if(compact)13 else 12),dp(21),dp(if(compact)9 else 28))
            if(!compact){
                addView(View(this@MainActivity).apply {background=surface(colors.muted)},LinearLayout.LayoutParams(dp(48),dp(6)).apply{gravity=Gravity.CENTER_HORIZONTAL})
                spacer(this,16)
            }
            if(title.isNotEmpty()){
                addView(label(title,25f,colors.ink,true));spacer(this,12)
            }
            build(d)
        }
        d.setContentView(ScrollView(this).apply {isVerticalScrollBarEnabled=false;addView(box)})
        d.window?.apply {
            setWindowAnimations(R.style.MeloSheet)
            setBackgroundDrawableResource(android.R.color.transparent)
            setGravity(if(compact)Gravity.CENTER else Gravity.BOTTOM)
            setLayout(if(compact)dp(displayWidth-38) else -1,-2)
            if(compact)attributes=attributes.apply{y=dp(53)}
            setDimAmount(if(compact).12f else .40f)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        d.setCanceledOnTouchOutside(true)
        d.show()
        if(!compact){
            val behind=window.decorView.findViewById<View>(android.R.id.content)
            behind.setRenderEffect(RenderEffect.createBlurEffect(dp(3).toFloat(),dp(3).toFloat(),Shader.TileMode.CLAMP))
            d.setOnDismissListener{behind.setRenderEffect(null)}
        }
        return d
    }
    private fun LinearLayout.entry(title:String,detail:String="›",glyph:String="More",block:()->Unit){
        addView(row().apply{
            if(glyph!="More"){
                addView(Glyph(this@MainActivity,glyph,color(if(glyph=="Plugins")accent else colors.ink)),dp(42),dp(42))
            }
            flex(label(title,if(page==4)18f else 16f).apply{maxLines=2})
            if(detail=="›") addView(Glyph(this@MainActivity,"Arrow",color(colors.ink)),dp(32),dp(36))
            else if(detail.isNotBlank()) addView(label(detail,14f,if(detail=="✓")accent else colors.muted).apply{maxWidth=dp(133);maxLines=2})
            minimumHeight=dp(if(page==4)46 else 53)
            tap(block)
        })
    }
    private fun choices(title:String,options:List<String>,selected:Int=-1,save:(Int)->Unit) {
        sheet(title){d->options.forEachIndexed {i,v->entry(v,if(i==selected)"✓" else ""){d.dismiss();save(i)}}}
    }
    private fun chooseTheme() = choices("Appearance",names.toList(),chosen){
        chosen=it;prefs.edit().putInt("theme",it).apply();render()
    }
    private var scroll:ScrollView?=null
    private var miniProgress:ProgressBar?=null
    private var measuredMiniWidth=0
    private var lastPage=-1
    private val scenes by lazy {
        val image=BitmapFactory.decodeResource(resources,R.drawable.scenes)
        val n=image.width/3
        List(9){Bitmap.createBitmap(image,it%3*n+2,it/3*n+2,n-4,n-4)}
    }
    private val cinema get()=scenes[0]
    private val placeholder get()=scenes[2]
    private fun savedImage(key:String):Bitmap? {
        val id=prefs.getString(key,null)?:return null
        return art.get(id)?:runCatching {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver,Uri.parse(id))){decoder,info,_->
                val side=maxOf(info.size.width,info.size.height)
                decoder.setTargetSampleSize((side/860).coerceAtLeast(1))
            }.also{ art.put(id,it) }
        }.getOrNull()
    }
    private fun avatar()=picture(savedImage("photo")?:scenes[1],120).apply{tap{go(5)}}
    private fun heading(text:String)=label(text,27f,colors.ink,true).apply{setPadding(0,dp(12),0,dp(12))}
    private fun LinearLayout.group(text:String){spacer(this,14);addView(label(text,18f,accent,true));spacer(this,4)}
    private fun flag(key:String)=prefs.getBoolean(key,true)
    private fun LinearLayout.switchRow(title:String,key:String,after:()->Unit={}){
        addView(row().apply{
            if(key=="scan")addView(Glyph(this@MainActivity,"Scan",color(colors.ink)),dp(42),dp(42))
            flex(label(title,if(page==4)17f else 16f))
            val control=Switch(this@MainActivity).apply{
                contentDescription=title;isChecked=flag(key)
                showText=false;switchMinWidth=dp(48)
                thumbDrawable=GradientDrawable().apply{shape=GradientDrawable.OVAL;setSize(dp(23),dp(23));setColor(Color.WHITE)}
                trackDrawable=GradientDrawable().apply{
                    setSize(dp(48),dp(27));cornerRadius=dp(22).toFloat()
                    setColor(android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked),intArrayOf()),intArrayOf(color(accent),color("#6D6A74"))))
                }
                thumbTintList=null;trackTintList=null
                setOnCheckedChangeListener{_,v->prefs.edit().putBoolean(key,v).apply();after()}
            }
            addView(control)
            tap{control.toggle()}
            minimumHeight=dp(50)
        })
    }
    private var page = 0
    private var limit=60
    private var filter = 0
    private var signature = ""
    private val prefs by lazy { getPreferences(MODE_PRIVATE) }
    
    private val tiles get()=scenes.subList(2,9)
    private val art = android.util.LruCache<String, Bitmap>(20)
    private val images = java.util.concurrent.Executors.newFixedThreadPool(2)
    private var table: Turntable? = null
    private var seek: SeekBar? = null
    private var times: TextView? = null
    private val accent get() = if(chosen==5) "#D9FA2E" else if(lightTheme)"#526710" else colors.accent
    
    private fun row() = LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
    private fun LinearLayout.flex(v:View) = addView(v,LinearLayout.LayoutParams(0,-2,1f))
    private fun LinearLayout.space() = addView(View(this@MainActivity),LinearLayout.LayoutParams(0,1,1f))
    private fun View.tap(block:()->Unit) { setOnClickListener { block() } }
    private fun LinearLayout.icon(name:String,tint:String=colors.ink,size:Int=46,bg:String?=null,block:()->Unit) {
        addView(Glyph(this@MainActivity,name,color(tint)).apply {
            contentDescription=name
            if(bg!=null) background=surface(bg,bg,60)
            tap(block)
        },dp(size),dp(size))
    }
    private fun picture(bitmap:Bitmap,r:Int=12) = ImageView(this).apply {
        scaleType=ImageView.ScaleType.CENTER_CROP
        background=surface(colors.panel,colors.panel,r)
        clipToOutline=true
        setImageBitmap(bitmap)
    }
    private val bannerFade=CoverDissolve()
    private val miniFade=CoverDissolve()
    private fun banner(item:MediaItem?,vararg layers:ImageView){
        if(item!=null)bannerFade.bind(item.mediaId,*layers){load->cover(item,load)}
    }
    private val foregroundArt=java.util.concurrent.Executors.newFixedThreadPool(2)
    private val waitingCovers=mutableMapOf<String,MutableList<(Bitmap)->Unit>>()
    private fun cover(item:MediaItem?,update:(Bitmap)->Unit) {
        val id=item?.mediaId ?: return
        if(id.startsWith("https:")&&!youtube.enabled)return
        art.get(id)?.let { update(it); return }
        val urgent=player?.currentMediaItem?.mediaId==id
        val key=if(urgent)"now:$id" else id
        waitingCovers[key]?.let{it.add(update);return}
        val callbacks=mutableListOf(update)
        waitingCovers[key]=callbacks
        fun fallback()=tiles[Math.floorMod(Uri.parse(id).lastPathSegment?.toIntOrNull()?:id.hashCode(),tiles.size)]
        if(urgent)handler.postDelayed({
            if(!isDestroyed&&waitingCovers[key]===callbacks){
                waitingCovers.remove(key)
                val image=fallback()
                art.put(id,image)
                callbacks.forEach{it(image)}
            }
        },1400)
        val video=if(id.startsWith("https://")) Uri.parse(id).getQueryParameter("v") else null
        val remote=if(item.mediaMetadata.artworkUri?.host=="i.ytimg.com")item.mediaMetadata.artworkUri else if(video!=null && video.matches(Regex("[A-Za-z0-9_-]{11}")))
            Uri.parse("https://i.ytimg.com/vi/$video/hqdefault.jpg") else item.mediaMetadata.artworkUri
        (if(urgent)foregroundArt else images).execute {
            val bitmap=runCatching {
                val data=if(youtube.enabled&&remote?.scheme=="https"&&remote.host=="i.ytimg.com") {
                    java.net.URL(remote.toString()).openConnection().apply { connectTimeout=if(urgent)700 else 3500;readTimeout=if(urgent)650 else 3500 }
                        .getInputStream().use { it.readBytes() }
                } else if(id.startsWith("content:")) android.media.MediaMetadataRetriever().use {
                    it.setDataSource(this,Uri.parse(id)); it.embeddedPicture
                } else null
                data?.let {
                    val opt=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(it,0,it.size,opt)
                    opt.inJustDecodeBounds=false
                    opt.inSampleSize=1
                    while(maxOf(opt.outWidth,opt.outHeight)/opt.inSampleSize>768) opt.inSampleSize*=2
                    BitmapFactory.decodeByteArray(it,0,it.size,opt)
                }
            }.onFailure { android.util.Log.w("MeloArt",it.javaClass.simpleName) }.getOrNull()
            runOnUiThread {
                if(!isDestroyed){
                    val result=bitmap?:art.get(id)?:fallback()
                    art.put(id,result)
                    if(waitingCovers[key]===callbacks){
                        waitingCovers.remove(key)
                        callbacks.forEach{it(result)}
                    }
                }
            }
        }
    }
    private var playerOrigin=0
    private var originScroll=0
    private fun go(n:Int) {
        // The player sits above the current tab. Opening its queue must preserve that tab.
        if(n==2||n==10||n==12){
            if(page==0||page==1||page==3||page==11){
                playerOrigin=page
                originScroll=scroll?.scrollY?:0
            }
        }
        if(n==12&&page!=12)previousPage=page
        page=n
        render()
        if(n==3&&flag("scan"))scan(!prefs.contains("asked"))
    }
    private fun closePlayer(){
        go(playerOrigin)
        scroll?.let{v->v.post{v.scrollTo(0,originScroll)}}
    }
    @Deprecated("Activity navigation")
    override fun onBackPressed(){back()}
    private var previousPage=0
    private fun back(){
        when(page){
            0->leaveMelo()
            2->closePlayer()
            10->go(2)
            in 7..9,14->go(4)
            11->go(folderParent)
            12->go(previousPage)
            1->if(searchText.isNotBlank()||searchMode!=0){searchText="";initialSearch="";searchMode=0;render()}else go(0)
            else->go(0)
        }
    }
    private fun previousTrack() {
        val p=player?:return
        if(p.hasPreviousMediaItem())p.seekToPreviousMediaItem() else p.seekTo(0L)
    }
    private fun toggle() {
        val p=player ?: return
        if(p.mediaItemCount==0) { audioSearch();return }
        if(p.isPlaying) p.pause() else {
            if(p.playbackState==Player.STATE_ENDED) p.seekTo(0L)
            if(p.playbackState==Player.STATE_IDLE) p.prepare()
            p.play()
        }
    }

    private fun liked(id:String) = prefs.contains("like:"+id)
    private fun heart(item:MediaItem) {
        val id=item.mediaId
        val edit=prefs.edit()
        if(liked(id)) edit.remove("like:"+id)
        else edit.putString("like:"+id,org.json.JSONArray().put(item.mediaMetadata.title.toString())
            .put(item.mediaMetadata.artist?.toString().orEmpty()).put(item.mediaMetadata.artworkUri?.toString().orEmpty()).toString())
        edit.apply();render()
    }
    private fun items() = player?.let { p -> List(p.mediaItemCount){ p.getMediaItemAt(it) } }.orEmpty()
    private fun key():String = player?.let { "${it.currentMediaItemIndex}/${it.mediaItemCount}/${it.currentMediaItem?.mediaId}/${it.isPlaying}/${it.repeatMode}/${it.shuffleModeEnabled}/${it.playerError}" }.orEmpty()
    private fun navigation(root:LinearLayout){
        val dock=row().apply{setPadding(dp(6),0,dp(6),0)}
        val current=when(page){11->3;in 7..9->4;else->page}
        val tabs=listOf(0 to "Home",1 to "Explore",3 to "Library",4 to "Settings")
        for((i,name) in tabs){
            val active=i==current
            val tint=if(active)accent else colors.ink
            dock.flex(column().apply{
                gravity=Gravity.CENTER
                addView(Glyph(this@MainActivity,name,color(tint)),dp(43),dp(41))
                addView(label(name,13f,tint,active).apply{
                    setSingleLine();gravity=Gravity.CENTER
                    setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                },-1,dp(21))
                isSelected=active
                tap{if(i==3){filter=2;folder=null};if(i==1)audioSearch(videoMode) else go(i)}
            })
        }
        root.addView(dock,-1,dp(66))
    }
    private val shell by lazy { FrameLayout(this).also{setContentView(it)} }
    private val playerHost by lazy { PlayerHost(this).also{shell.addView(it,-1,-1)} }
    private fun render() {
        val from=lastPage
        val target=page
        signature=key()
        seek=null;times=null;table=null;dragging=false
        val white=lightTheme
        val offset=if(lastPage==page) scroll?.scrollY?:0 else 0
        lastPage=page
        miniProgress=null
        val frame=FrameLayout(this)
        frame.setBackgroundColor(color(colors.bg))
        val root=column()
        if(page==12){
            frame.setBackgroundColor(color(if(lightTheme)"#F9F4EE" else "#121112"))
        }else if(page==2){
            frame.setBackgroundColor(color(if(white)"#F4E9E7" else "#1E1E20"))
            frame.addView(View(this).apply{
                background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,if(white)
                    intArrayOf(0,0,0,0x52FFFFFF,0x20FFFFFF)
                else intArrayOf(0,0,0,0x32000000,0x6E000000))
            },-1,-1)
        }else if(!white&&chosen==5&&page!=0){
            val backdrop=ImageView(this).apply{
                scaleType=ImageView.ScaleType.CENTER_CROP
                setImageBitmap(scenes[if(page==4||page==7)2 else if(page==3)7 else 0])
                setRenderEffect(RenderEffect.createBlurEffect(dp(if(page in 5..6)15 else 34).toFloat(),dp(if(page in 5..6)15 else 34).toFloat(),Shader.TileMode.CLAMP))
            }
            val depth=if(page==4||page==7)238 else if(page in 5..6)530 else 374
            frame.addView(backdrop,-1,dp(depth))
            frame.addView(View(this).apply{
                background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(
                    0x70321B47,0x49320937,0xDA170F19.toInt(),color(colors.bg)))
            },-1,dp(depth))
        }else{
            frame.background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(color(if(white)"#FFFDFB" else colors.glow),color(colors.bg),color(colors.bg),color(colors.bg)))
        }
        frame.addView(root,-1,-1)
        root.setOnApplyWindowInsetsListener { v,w ->
            val inset=w.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
            v.setPadding(inset.left,if(target==0||target==10)0 else inset.top,inset.right,inset.bottom+dp(4)); w
        }
        val body=column()
        if(page!=0&&page!=2&&page!=12)body.setPadding(dp(19),0,dp(19),dp(8))
        val view=object:ScrollView(this){
            override fun getTopFadingEdgeStrength()=0f
        }.apply { isVerticalScrollBarEnabled=false;isFillViewport=true;addView(body) }
        scroll=view
        val item=player?.currentMediaItem
        val overlay=if((target==0||target==1)&&item!=null)FrameLayout(this) else null
        if(overlay!=null){
            // Keep the blur fixed to the viewport, independent of scroll position.
            val viewport=object:FrameLayout(this){
                override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
                    super.onSizeChanged(w,h,oldw,oldh)
                    val mask=LinearGradient(0f,h-dp(64).toFloat(),0f,h.toFloat(),
                        Color.TRANSPARENT,Color.BLACK,Shader.TileMode.CLAMP)
                    val soft=RenderEffect.createBlendModeEffect(
                        RenderEffect.createBlurEffect(if(target==1)5.5f else 2f,if(target==1)5.5f else 2f,Shader.TileMode.CLAMP),
                        RenderEffect.createShaderEffect(mask),BlendMode.DST_IN)
                    setRenderEffect(RenderEffect.createBlendModeEffect(
                        RenderEffect.createOffsetEffect(0f,0f),soft,BlendMode.SRC_OVER))
                }
            }
            viewport.setBackgroundColor(color(colors.bg))
            viewport.addView(view,-1,-1)
            overlay.addView(viewport,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=dp(76)})
            body.setPadding(body.paddingLeft,0,body.paddingRight,dp(64))
        }
        root.addView(overlay?:view,LinearLayout.LayoutParams(-1,0,1f))
        when(page){
            0->home(body)
            1->explore(body)
            2->full(body,item)
            3->library(body)
            4->settings(body)
            5,6->profile(body)
            7->youtubeSettings(body)
            8->playback(body)
            9->customize(body)
            10->full(body,item)
            11->devicePage(body)
            12->queueScreen(body,item)
            14->backupScreen(body)
        }
        val showMini=page==0||page==1&&!videoMode||page==3||page==11
        if(showMini||page==4||page==7||page==8){
            if(item!=null&&showMini){
                // Fade clipped rows without moving the footer or its touch targets.
                view.isVerticalFadingEdgeEnabled=true
                view.setFadingEdgeLength(dp(if(overlay!=null)20 else 36))
                track(root,item,true,overlay=overlay)
            }
            navigation(root)
        }
        view.post{view.scrollTo(0,offset)}
        playerHost.show(frame,from,target)
        window.insetsController?.setSystemBarsAppearance(if(white&&page!=0&&page!=10)8 else 0,8)
        root.requestApplyInsets()
        refresh()
    }
    private fun MediaItem.songTitle():String{
        val text=mediaMetadata.title?.toString()?.trim().orEmpty()
        val artist=mediaMetadata.artist?.toString()
        return text.removePrefix("$artist - ").substringBefore(" (Official Video)")
            .replace(Regex("(?i)\\.(mp3|wav|flac|ogg|opus|m4a|aac)$"),"").ifBlank{"Untitled"}
    }
    private fun MediaItem?.byline()=this?.mediaMetadata?.artist?.toString()?.takeUnless{it.isBlank()||it=="<unknown>"}?:"On device"
    private fun profileBadge()=FrameLayout(this).apply{
        addView(avatar(),dp(46),dp(46))
        addView(label(prefs.getString("emoji","🎧").orEmpty(),12f,"#101010").apply{
            gravity=Gravity.CENTER
            background=surface("#DEFF33","#C4F519",20)
        },FrameLayout.LayoutParams(dp(21),dp(21),Gravity.END or Gravity.BOTTOM))
        tap{go(5)}
    }
    private fun preferences(key:String)=prefs.getString(key,"").orEmpty().split(",")
        .map{it.trim()}.filter{it.isNotEmpty()}.distinctBy{it.lowercase()}
    private fun home(body:LinearLayout) = with(body) {
        val library=deviceTracks().distinctBy{it.mediaId}
        val favorites=preferences("taste")
        val styles=preferences("genres")+preferences("languages")
        val now=System.currentTimeMillis()
        val remember=flag("history")
        val affinity=mutableMapOf<String,Int>()
        val scores=library.associateWith{song->
            val id=song.mediaId
            val artist=song.byline().lowercase()
            val plays=if(remember)prefs.getInt("plays:"+id,0) else 0
            val last=if(remember)prefs.getLong("recent:"+id,0) else 0L
            val days=(now-last).coerceAtLeast(0)/86400000L
            val weight=plays.coerceIn(0,12)+(if(liked(id))9 else 0)+
                (if(days<1)6 else if(days<7)4 else if(days<30)2 else 0)
            if(artist!="on device"&&weight>0)affinity[artist]=(affinity[artist]?:0)+weight
            val text="${song.mediaMetadata.title} ${song.mediaMetadata.genre?.toString().orEmpty()}"
            weight+(if(favorites.any{artist.contains(it,true)||text.contains(it,true)})8 else 0)+
                (if(styles.any{text.contains(it,true)})4 else 0)
        }
        val rankedScores=library.associate{song->song.mediaId to
            (scores.getValue(song)+(affinity[song.byline().lowercase()]?:0).coerceAtMost(8))}
        val picks=library.sortedWith(compareByDescending<MediaItem>{rankedScores.getValue(it.mediaId)}
            .thenByDescending{if(remember)prefs.getLong("recent:"+it.mediaId,0) else 0L})
        val current=player?.currentMediaItem
        val featured=current?:picks.firstOrNull()?.takeIf{prefs.getInt("wall",1)!=0}
        val hero=FrameLayout(this@MainActivity)
        val wallpaper=if(prefs.getInt("wall",1)==2)savedImage("wallpaper") else null
        val bg=FadingCover(this@MainActivity,wallpaper?:featured?.let{art.get(it.mediaId)}?:cinema,color(colors.bg))
        if(wallpaper==null)banner(featured,bg.sharp,bg.soft)
        player?.nextMediaItemIndex?.takeIf{it>=0}?.let{index->cover(player?.getMediaItemAt(index)){}}
        hero.addView(bg,-1,-1)
        val top=column().apply{
            setPadding(dp(20),dp(36),dp(20),dp(15))
            setOnApplyWindowInsetsListener{v,w->
                val status=w.getInsets(android.view.WindowInsets.Type.statusBars() or android.view.WindowInsets.Type.displayCutout()).top
                v.setPadding(dp(20),dp(9)+status,dp(20),dp(55))
                w
            }
            addView(row().apply{
                addView(profileBadge(),dp(49),dp(49))
                flex(label("  Hey, "+prefs.getString("display","friend"),19f,"#FFFFFF",true).oneLine().apply{tap{go(5)}})
                addView(logo("#FFFFFF"))
            })
            addView(View(this@MainActivity),LinearLayout.LayoutParams(-1,0,1f))
            addView(label(if(current!=null)"NOW PLAYING" else if(featured!=null)"FOR YOU" else "DISCOVER",12f,"#FFFFFF",true).apply{letterSpacing=.19f})
            addView(row().apply{
                flex(column().apply{
                    addView(label(featured?.songTitle()?:"Find your sound",33f,"#FFFFFF",true).oneLine())
                    addView(label(if(featured==null)"Explore music" else featured.byline(),17f,"#F3EEF0").oneLine())
                })
                val live=featured!=null&&featured.mediaId==player?.currentMediaItem?.mediaId&&player?.isPlaying==true
                icon(if(live)"Pause" else "Play","#111014",49,"#D9FB2E"){
                    if(current!=null)toggle() else if(featured!=null)playItem(featured) else audioSearch()
                }
            })
        }
        hero.addView(top,-1,-1)
        addView(hero,-1,dp((displayHeight*.426f).toInt().coerceIn(306,420)+14))
        val feed=column().apply{setPadding(dp(20),0,dp(20),dp(16))}
        addView(feed)
        feed.section("Made for you",1)
        val ranked=picks.filter{rankedScores.getValue(it.mediaId)>0}
        val suggestions=ranked.filter{it.mediaId!=current?.mediaId}.ifEmpty{ranked}.take(4)
        val artists=ranked.map{it.byline()}.filter{it!="On device"}.distinctBy{it.lowercase()}
            .sortedByDescending{affinity[it.lowercase()]?:0}
        moods(feed,songs=suggestions,artists=(favorites+artists).distinctBy{it.lowercase()}.take(2))
        val recent=picks.filter{remember&&prefs.contains("recent:"+it.mediaId)}.sortedByDescending{prefs.getLong("recent:"+it.mediaId,0)}.take(12)
        val songs=recent.ifEmpty{picks.take(12)}
        feed.section(if(recent.isNotEmpty())"Recently played" else "Your music")
        if(songs.isEmpty())feed.entry("Browse device music","›","Folder"){filter=2;go(3)}
        songs.forEach{track(feed,it,false)}
        if(recent.isNotEmpty()&&recent.size<8){
            val more=picks.filterNot{it in recent}.take(8-recent.size)
            if(more.isNotEmpty())feed.section("From your library")
            more.forEach{track(feed,it,false)}
        }
    }
    private var videoMode=false
    private fun explore(body:LinearLayout)=with(body){
        pageTitle("Explore")
        addView(row().apply{
            background=surface(colors.panel)
            setPadding(dp(4),dp(4),dp(4),dp(4))
            listOf("Music","Video").forEachIndexed{i,title->
                addView(label(title,16f,colors.ink,true).apply{
                    gravity=Gravity.CENTER
                    styleChoice(this,videoMode==(i==1))
                    tap{
                        if(videoMode!=(i==1)){
                            videoMode=i==1;searchMode=0;searchText="";initialSearch=""
                            searchRows=emptyList();restoredVideos=null;render()
                        }
                    }
                },LinearLayout.LayoutParams(0,dp(42),1f))
            }
        })
        spacer(this,12)
        searchScreen(this)
    }
    private val clips by lazy{getSharedPreferences("localVideos",MODE_PRIVATE)}
    private fun pickVideos(){
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE);type="video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
            putExtra(Intent.EXTRA_LOCAL_ONLY,true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        },64)
    }
    private fun LinearLayout.videoLibrary(query:String){
        section("Your videos")
        entry("Add videos","＋","Folder"){pickVideos()}
        val rows=clips.all.entries.filter{it.value.toString().contains(query,true)}.sortedBy{it.value.toString().lowercase()}
        if(rows.isEmpty())addView(label(if(query.isBlank())"Choose videos on this device. Your files stay in their original folders." else "No matching videos.",15f,colors.muted))
        fun append(start:Int){
            rows.drop(start).take(20).forEach{clip->
                val uri=Uri.parse(clip.key)
                val name=clip.value.toString()
                addView(row().apply{
                    val art=picture(placeholder,12)
                    addView(art,dp(110),dp(68))
                    images.execute{
                        val bitmap=runCatching{contentResolver.loadThumbnail(uri,android.util.Size(360,208),null)}.getOrNull()
                        if(bitmap!=null)art.post{art.setImageBitmap(bitmap)}
                    }
                    flex(column().apply{
                        setPadding(dp(12),0,0,0)
                        addView(label(name,16f,colors.ink,true).oneLine())
                        addView(label("On device",14f,colors.muted))
                    })
                    icon("Dots",colors.ink,40){
                        sheet("Video library"){d->
                            entry("Remove from library","","Folder"){
                                clips.edit().remove(clip.key).apply()
                                runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                                d.dismiss();render()
                            }
                        }
                    }
                    tap{
                        player?.pause()
                        startActivity(Intent(this@MainActivity,LocalVideoActivity::class.java).setData(uri).putExtra("title",name))
                    }
                },-1,dp(86))
            }
            if(rows.size>start+20)entry("More videos"){removeViewAt(childCount-1);append(start+20)}
        }
        append(0)
        if(!youtube.enabled)entry("Enable YouTube","Off","YouTube"){go(7)}
    }
    private fun LinearLayout.browseExplore(){
        section("Explore moods",18)
        moods(this,true)
        section("Your library",18)
        entry("Browse audio files","›","Folder"){pickAudio()}
        entry("All songs","›","Music"){filter=2;go(3)}
        val songs=deviceTracks()
        visibleTracks=songs
        songs.take(12).forEach{track(this,it,false)}
    }
    private var exploreMoodOffset=0
    private var moodOffset=0
    private fun moods(body:LinearLayout,large:Boolean=false,songs:List<MediaItem> = emptyList(),artists:List<String> = emptyList())=with(body){
        val strip=row()
        val languages=preferences("languages")
        val genres=preferences("genres")
        val discovery=(artists+genres.take(2)+languages.take(2)).distinctBy{it.lowercase()}
            .mapIndexed{i,value->Triple(listOf(6,7,3,4,5,8)[i],value,"$value mix")}
        val cards=if(large)listOf(Triple(6,"Late night","late night"),Triple(4,"On stage","live concert"),
            Triple(7,"Chill","chill"),Triple(3,"Road trip","synthwave"),Triple(5,"Deep focus","ambient"),
            Triple(2,"Rainy days","acoustic"),Triple(8,"Slow down","lofi"),Triple(0,"Dance","dance"),Triple(1,"Soul","soul"))
        else songs.map{Triple(0,it.songTitle(),"")}+discovery+listOf(Triple(3,"Night drive","synthwave night drive"),Triple(4,"Energy","workout hits"),
            Triple(5,"Focus","ambient focus music"),Triple(7,"Golden hour","sunset chill music"),
            Triple(6,"After dark","late night R&B mix"),Triple(2,"Rainy days","rainy day acoustic"),
            Triple(8,"Unwind","lofi beats"),Triple(0,"On repeat","popular hits"))
        cards.forEachIndexed{i,(index,name,term)->
            if(i>0)strip.addView(View(this@MainActivity),dp(10),1)
            val h=if(large)(displayWidth*31/100).coerceIn(106,156) else displayWidth*21/100
            val card=column().apply{
                val tile=FrameLayout(this@MainActivity)
                val song=songs.getOrNull(i)
                val image=picture(scenes[index],12)
                tile.addView(image,-1,-1)
                if(song!=null){
                    cover(song){image.setImageBitmap(it)}
                    tile.addView(Glyph(this@MainActivity,"Play",Color.WHITE).apply{
                        background=surface("#A0000000", "#A0000000",20)
                    },FrameLayout.LayoutParams(dp(28),dp(28),Gravity.BOTTOM or Gravity.END).apply{
                        setMargins(0,0,dp(6),dp(6))
                    })
                }
                if(large)tile.addView(label(name,16f,"#FFFFFF",true).apply{
                    gravity=Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    setPadding(0,0,0,dp(12))
                    background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(0,0,0xBD000000.toInt())).apply{cornerRadius=dp(12).toFloat()}
                },-1,-1)
                addView(tile,-1,dp(h))
                if(!large){spacer(this,5);addView(label(name,15f).oneLine())}
                tap{
                    if(song!=null)playItem(song)
                    else{
                        val words=(name+" "+term).lowercase().split(" ").filter{it.length>2}
                        val library=deviceTracks()
                        if(library.isEmpty())pickAudio() else{
                            val mix=library.sortedByDescending{track->
                                val text=listOf(track.songTitle(),track.byline(),track.mediaMetadata.genre).joinToString(" ")
                                words.count{text.contains(it,true)}*1000+(track.mediaId+name).hashCode().mod(997)
                            }
                            player?.apply{setMediaItems(mix);prepare();play()}
                            go(2)
                        }
                    }
                }
            }
            strip.addView(card,dp(if(large)h else ((displayWidth-80)/3).coerceIn(96,164)),-2)
        }
        addView(HorizontalScrollView(this@MainActivity).apply{
            isHorizontalScrollBarEnabled=false
            addView(strip)
            setOnScrollChangeListener{_,x,_,_,_->if(large)exploreMoodOffset=x else moodOffset=x}
            post{scrollTo(if(large)exploreMoodOffset else moodOffset,0)}
        },-1,-2)
    }
    private fun deviceTracks():List<MediaItem>{
        val scanned=indexed.values.flatten().map{it.mediaId}.toSet()
        val imported=items().filter{item->
            val uri=Uri.parse(item.mediaId)
            if(uri.scheme!="content")return@filter false
            val canonical=when(uri.authority){
                "com.android.providers.media.documents"->uri.lastPathSegment?.substringAfter("audio:")?.toLongOrNull()?.let{"content://media/external/audio/media/$it"}
                "com.android.externalstorage.documents"->runCatching{android.provider.MediaStore.getMediaUri(this,uri)?.toString()}.getOrNull()
                else->item.mediaId
            }
            canonical !in scanned && !(item.mediaMetadata.artist==null && local.count{it.mediaMetadata.title.toString()==item.mediaMetadata.title.toString().substringBeforeLast(".")}==1)
        }
        return (local+imported).distinctBy{it.mediaId}
    }
    private fun library(body:LinearLayout) = with(body) {
        pageTitle("Your Library")
        spacer(this,14)
        fun number(n:Int,unit:String)=n.toString()+" "+unit+if(n==1)"" else "s"
        val saved=prefs.all.keys.count{it.startsWith("like:")}
        val playlists=prefs.all.keys.count{it.startsWith("list:")}
        fun card(iconName:String,title:String,subtitle:String,start:String,end:String,block:()->Unit)=column().apply{
            setPadding(dp(17),dp(17),dp(12),dp(15))
            background=border(start,end,21,"#58FFFFFF")
            addView(Glyph(this@MainActivity,iconName,Color.WHITE),dp(49),dp(49))
            spacer(this,8)
            addView(label(title,20f,"#FFFFFF",true))
            spacer(this,3)
            addView(label(subtitle,14f,"#E2DDE7"))
            tap(block)
        }
        addView(row().apply{
            flex(card("Liked","Liked",number(saved,"song"),"#895580","#291936"){filter=1;render()})
            addView(View(this@MainActivity),dp(14),1)
            flex(card("Music","Playlists",number(playlists,"playlist"),"#703948","#DA6F2B"){playlist(null)})
        })
        spacer(this,15)
        addView(row().apply{
            setPadding(dp(10),dp(11),dp(9),dp(11))
            background=border("#444B12","#171816",19,"#CACBF331")
            icon("Folder","#DBFF23",57){folders()}
            flex(column().apply{
                addView(label(folder?:"On device",20f,"#FFFFFF",true).oneLine())
                addView(label(number(deviceTracks().size,"song"),14f,"#ECEBE7"))
            })
            icon("Arrow","#FFFFFF",41){folders()}
            tap{filter=2;folder=null;render();folders()}
        })
        spacer(this,17)
        addView(row().apply{
            flex(label(when(filter){0->"Queue";1->"Liked songs";3->"Tracks";else->"Recent local music"},20f,colors.ink,true).oneLine())
            icon("Queue",colors.ink,43){filter=0;render()}
            icon("Add",colors.ink,43){pickAudio()}
        })
        spacer(this,7)
        val tracks=when(filter) {
            1->prefs.all.filterKeys{it.startsWith("like:")}.map { (k,v) ->
                val info=org.json.JSONArray(v.toString())
                MediaItem.Builder().setMediaId(k.removePrefix("like:")).setMediaMetadata(MediaMetadata.Builder()
                    .setTitle(info.getString(0)).setArtist(info.getString(1)).setArtworkUri(Uri.parse(info.getString(2))).build()).build()
            }
            2->folder?.let{indexed[it]}.takeIf{folder!=null&&flag("folder:"+folder)}?:deviceTracks()
            3->custom
            else->items()
        }
        if(tracks.isEmpty()) addView(label(if(filter==1)"Tap a heart to save a song here." else "Tap + to add local tracks.",16f,colors.muted))
        visibleTracks=tracks
        tracks.take(limit).forEach { track(this,it,false) }
        if(tracks.size>limit)entry("Show more"){limit+=60;render()}
    }
    private fun track(parent:LinearLayout,item:MediaItem,mini:Boolean,subtitle:String?=null,overlay:FrameLayout?=null) {
        val id=item.mediaId
        val selected=player?.currentMediaItem?.mediaId==id
        val artView=picture(placeholder,if(mini)12 else 9)
        if(mini)miniFade.bind(id,artView){load->cover(item,load)}
        else cover(item){artView.setImageBitmap(it)}
        val seat=mini&&visibleMuse("mini")
        val widthDp=if(mini)measuredMiniWidth.takeIf{it>0}?:displayWidth else 0
        val compact=mini&&widthDp<390
        val tight=mini&&widthDp<350
        // The companion perches on the top edge, outside the controls' layout.
        // Changing her size never resizes or shifts the transport buttons.
        val seatLimit=if(tight)54 else if(compact)66 else 78
        val seatWidth=if(seat)seatLimit*prefs.getInt("size",78).coerceIn(20,78)/78 else 0
        val perchHeight=if(seat)seatLimit*82/100 else 6
        val controlsEnd=12
        val thumb=if(tight)38 else if(compact)42 else if(mini)48 else if(page==0)47 else 55
        val inset=if(compact)8 else 10
        val gap=if(compact)8 else 12
        val night=!lightTheme
        val bar=row().apply {
            if(mini)background=if(night)border("#43313E","#161619",19,"#38FFFFFF").apply{
                colors=intArrayOf(color("#43313E"),color("#27242D"),color("#161619"))
            }else border("#FFFFFFFF","#FFF1E9E8",19,"#30000000")
            setPadding(dp(if(mini)inset else 0),0,dp(if(mini)controlsEnd else 0),dp(if(mini)5 else 0))
            addView(artView,dp(thumb),dp(thumb))
            flex(column().apply{
                setPadding(dp(if(mini)gap else 13),0,dp(2),0)
                addView(label(item.songTitle(),if(compact)14f else if(mini)16f else 17f,colors.ink,true).oneLine())
                spacer(this,2)
                val artist=subtitle?:when{
                    selected&&player?.playerError!=null->"Track unavailable"
                    page==3&&!mini&&id.startsWith("content:")->"Local  ·  "+item.byline()
                    else->item.byline()
                }
                addView(label(artist,if(mini)13f else 15f,if(night)"#D5D2DC" else colors.muted).oneLine())
            })
            if(mini){
                val size=if(tight)38 else if(compact)40 else 44
                fun control(name:String,width:Int,action:()->Unit){
                    addView(Glyph(this@MainActivity,name,color(colors.ink)).apply{
                        contentDescription=name
                        tap(action)
                    },dp(width),dp(52))
                }
                control("Previous",size){previousTrack()}
                control(if(player?.isPlaying==true)"Pause" else "Play",size+4){toggle()}
                control("Next",size){player?.seekToNextMediaItem()}
            }else if(page==0){
                icon(if(liked(id))"Liked" else "Like",if(liked(id))accent else colors.ink,42){heart(item)}
            }else icon("Dots",colors.ink,41){actions(item)}
            tap{if(mini)go(2) else playItem(item)}
        }
        if(!mini){
            bar.setOnLongClickListener{actions(item);true}
            parent.addView(bar,-1,dp(if(page==0)58 else 69))
            return
        }
        val frame=FrameLayout(this)
        bar.tag="mini-bar"
        frame.addView(bar,FrameLayout.LayoutParams(-1,dp(72),Gravity.BOTTOM))
        miniProgress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{
            max=1000;progressDrawable=rail(if(lightTheme)"#566F18" else "#D8FF36",4)
        }
        frame.addView(miniProgress,FrameLayout.LayoutParams(-1,dp(5),Gravity.BOTTOM).apply{setMargins(dp(inset+thumb+gap),0,dp(16),dp(8))})
        if(seat){
            frame.addView(muse("mini").apply{
                importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO
                isClickable=false
                isFocusable=false
            },0,FrameLayout.LayoutParams(dp(seatWidth),dp(seatWidth*128/100),Gravity.TOP or Gravity.END).apply{
                topMargin=dp(perchHeight)-height*667/1040
            })
        }
        if(overlay!=null)overlay.addView(frame,FrameLayout.LayoutParams(-1,dp(72+perchHeight),Gravity.BOTTOM).apply{setMargins(dp(inset),0,dp(inset),dp(4))})
        else parent.addView(frame,LinearLayout.LayoutParams(-1,dp(72+perchHeight)).apply{setMargins(dp(inset),0,dp(inset),dp(4))})
        gestures(bar,false,frame)
        // A split-screen resize can leave this Activity alive without a new configuration.
        // Reflow only when the usable width crosses a mini-player breakpoint.
        frame.addOnLayoutChangeListener { v,left,_,right,_,_,_,_,_->
            if(right>left){
                measuredMiniWidth=((right-left+2*dp(inset))/resources.displayMetrics.density+.5f).toInt()
                if((measuredMiniWidth<390)!=compact||(measuredMiniWidth<350)!=tight){
                    v.post{if(v.isAttachedToWindow)render()}
                }
            }
        }
    }
    private fun advancePlayer(){
        when(page){
            2->go(10)
            10->showQueue()
            0,1,3,11->go(2)
        }
    }
    private var swipeStart:android.graphics.PointF?=null
    private var swipePage=-1
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean{
        val x=event.rawX
        val y=event.rawY
        when(event.actionMasked){
            0->{
                val rect=Rect()
                fun hit(v:View?)=v?.getGlobalVisibleRect(rect)==true&&rect.contains(x.toInt(),y.toInt())
                swipePage=page
                val playerSurface=(page==2||page==10)&&!hit(seek)&&!hit(playerHost.findViewWithTag<View>("upcoming-rows"))
                val mini=page in listOf(0,1,3,11)&&hit(playerHost.findViewWithTag<View>("mini-bar"))
                swipeStart=if(playerSurface||mini)PointF(x,y) else null
            }
            3,5->swipeStart=null
            1->{
                val start=swipeStart
                swipeStart=null
                if(start!=null&&page==swipePage&&start.y-y>maxOf(dp(42).toFloat(),kotlin.math.abs(x-start.x))){
                    val cancel=android.view.MotionEvent.obtain(event)
                    cancel.action=android.view.MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                    advancePlayer()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }
    private fun gestures(v:View,expanded:Boolean,moving:View=v) {
        var x=0f;var y=0f
        v.setOnTouchListener { view,e->
            val dx=e.rawX-x;val dy=e.rawY-y
            when(e.actionMasked){
                0->{x=e.rawX;y=e.rawY;view.parent.requestDisallowInterceptTouchEvent(true)}
                2->moving.translationY=(dy*.23f).coerceIn(-dp(32).toFloat(),dp(22).toFloat())
                1,3->{
                    moving.animate().translationY(0f).setDuration(130).start()
                    if(e.actionMasked==1)when{
                        kotlin.math.abs(dx)>maxOf(dp(54).toFloat(),kotlin.math.abs(dy))->if(dx<0)player?.seekToNextMediaItem() else previousTrack()
                        dy< -dp(40)->advancePlayer()
                        dy>dp(36)&&(expanded||page==2)->back()
                        else->view.performClick()
                    }
                }
            }
            true
        }
    }
    private fun visibleMuse(mode:String)=flag("companion")&&flag(if(mode=="queue")"queuePose" else mode)
    private fun muse(mode:String)=Muse(this,mode,{player?.isPlaying==true},{(seek?.progress?:0)/1000f})
    private fun rail(tint:String,height:Int):android.graphics.drawable.LayerDrawable{
        fun line(c:String)=GradientDrawable().apply{
            cornerRadius=dp(12).toFloat()
            setColor(color(c));setSize(dp(32),dp(height))
        }
        val fill=android.graphics.drawable.ClipDrawable(line(tint),Gravity.START,android.graphics.drawable.ClipDrawable.HORIZONTAL)
        return android.graphics.drawable.LayerDrawable(arrayOf(line(if(height==4)"#75716E7A" else "#49484C"),fill)).apply{
            setId(0,android.R.id.background);setId(1,android.R.id.progress)
            for(i in 0..1){setLayerHeight(i,dp(height));setLayerGravity(i,Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL)}
        }
    }
    private fun full(body:LinearLayout,item:MediaItem?) = with(body) {
        val p=player ?: return@with
        val expanded=page==10
        val on="#DAFA26"
        val wide=displayWidth>=380
        val panelPadding=if(expanded)0 else 13
        if(!expanded){
            addView(FrameLayout(this@MainActivity).apply {
                addView(label("Now playing",18f,colors.ink,true).apply{gravity=Gravity.CENTER},-1,-1)
                addView(row().apply{
                    setPadding(dp(12),0,dp(16),0)
                    icon("Back",colors.ink,48){closePlayer()}
                    space();addView(logo())
                    gestures(this,false)
                },-1,-1)
            },-1,dp(55))
            val deck=Turntable(this@MainActivity,placeholder,lightTheme){player?.currentPosition?:0L}
            deck.tag="vinyl"
            table=deck
            deck.tap{advancePlayer()}
            gestures(deck,false)
            addView(deck,LinearLayout.LayoutParams(-1,dp(224),1f))
            cover(item){deck.cover=it;deck.invalidate()}
        }else{
            val header=FrameLayout(this@MainActivity)
            clipToPadding=false
            val scene=FadingCover(this@MainActivity,cinema,color(colors.bg),true)
            banner(item,scene.sharp,scene.soft)
            header.addView(scene,-1,-1)
            header.addView(column().apply{
                setPadding(dp(22),dp(39),dp(22),0)
                setOnApplyWindowInsetsListener{v,w->
                    val bars=w.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                    v.setPadding(dp(22),bars.top+dp(9),dp(22),0)
                    w
                }
                addView(row().apply{
                    addView(profileBadge(),dp(43),dp(43))
                    flex(label("  Hey, "+prefs.getString("display","friend"),17f,"#FFFFFF",true).oneLine())
                    addView(logo("#FFFFFF"));tap{back()}
                })
                gestures(this,true)
            },-1,-1)
            addView(header,LinearLayout.LayoutParams(-1,dp((displayHeight-585).coerceIn(176,248))).apply{
                setMargins(-dp(19),0,-dp(19),-dp(52))
            })
            addView(View(this@MainActivity).apply{background=surface(colors.muted)},LinearLayout.LayoutParams(dp(40),dp(5)).apply{gravity=Gravity.CENTER_HORIZONTAL})
            spacer(this,8)
        }
        val mode=if(expanded)"queue" else "full"
        val headHeight=if(!visibleMuse(mode))80 else (prefs.getInt("size",78)*displayWidth/290).coerceIn(52,135)
        val top=FrameLayout(this@MainActivity).apply{clipChildren=true}
        clipChildren=false
        top.addView(row().apply {
            setPadding(dp(panelPadding+2),0,dp(panelPadding),dp(if(!expanded)19 else 0))
            if(expanded){
                val artView=picture(placeholder)
                addView(artView,dp(73),dp(73));cover(item){artView.setImageBitmap(it)}
            }
            flex(column().apply{
                setPadding(dp(if(expanded)12 else 11),0,dp(2),0)
                addView(label(item?.playerTitle()?:"Choose music",if(expanded)18f else if(wide)23f else 20f,colors.ink,true).apply{
                    contentDescription=item?.songTitle()
                    setSingleLine();ellipsize=android.text.TextUtils.TruncateAt.END
                })
                spacer(this,3)
                addView(label(if(p.playerError!=null)"Unavailable" else item.byline(),if(expanded)16f else 18f,colors.muted).oneLine())
            })
            if(expanded)icon("Dots",colors.ink,44){if(item!=null)actions(item)}
            else if(visibleMuse(mode))addView(View(this@MainActivity),dp(headHeight*121/100),1)
            tap{if(item==null)audioSearch() else actions(item)}
            gestures(this,expanded)
        },-1,-1)
        if(!expanded&&visibleMuse(mode)){
            val height=if(expanded)minOf(headHeight,72) else headHeight
            top.addView(muse(mode),FrameLayout.LayoutParams(dp(height*130/100),dp(height),Gravity.END or Gravity.BOTTOM).apply{
                marginEnd=dp(if(expanded)0 else 18)
                bottomMargin=-dp(3)
            })
        }
        addView(top,-1,dp(if(expanded)82 else maxOf(headHeight,97)))
        val panel=column().apply{
            tag="transport"
            if(!expanded)background=border("#111112","#0A0A0B",26,"#37FFFFFF")
            else background=if(lightTheme)border("#DDFFFFFF","#66FFFFFF",26,"#19000000")
                else border("#21FFFFFF","#0AFFFFFF",26,"#28FFFFFF")
            setPadding(dp(if(expanded)13 else 18),dp(6),dp(if(expanded)13 else 18),dp(10))
        }
        addView(panel,LinearLayout.LayoutParams(-1,-2).apply{setMargins(dp(panelPadding),0,dp(panelPadding),0)})
        val buttons=if(expanded)colors.ink else "#FFFFFF"
        seek=SeekBar(this@MainActivity).apply {
            max=1000
            progressTintList=null
            thumbTintList=null
            progressDrawable=rail(if(expanded&&lightTheme)accent else on,6)
            thumb=GradientDrawable().apply{
                shape=GradientDrawable.OVAL;setSize(dp(17),dp(17));setColor(color(if(expanded&&lightTheme)accent else on))
            }
            splitTrack=false
            contentDescription="Playback position"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(bar:SeekBar){dragging=true}
                override fun onProgressChanged(bar:SeekBar,v:Int,user:Boolean){
                    if(user&&p.duration>0) times?.text=time(p.duration*v/1000)
                }
                override fun onStopTrackingTouch(bar:SeekBar){
                    if(p.duration>0) p.seekTo(p.duration*bar.progress/1000)
                    dragging=false
                }
            })
        }

        val walk=expanded&&visibleMuse(mode)
        val spriteHeight=(prefs.getInt("size",78)*displayWidth/590).coerceIn(34,52)
        val bar=seek!!
        if(walk){
            val stage=FrameLayout(this@MainActivity)
            val sprite=muse("pixel")
            stage.addView(sprite,FrameLayout.LayoutParams(dp(spriteHeight),dp(spriteHeight)))
            stage.addView(bar,FrameLayout.LayoutParams(-1,dp(44),Gravity.BOTTOM))
            panel.addView(stage,-1,dp(spriteHeight+31))
            // Keep the runner and seek rail above the transport surface.
            panel.background=android.graphics.drawable.InsetDrawable(panel.background,0,dp(spriteHeight+34),0,0)
            panel.setPadding(dp(13),dp(6),dp(13),dp(10))
            stage.viewTreeObserver.addOnPreDrawListener{
                val dot=bar.thumb.bounds
                val center=bar.paddingLeft-bar.thumbOffset+dot.exactCenterX()
                sprite.translationX=center-sprite.width/2f
                sprite.translationY=bar.top+bar.paddingTop+dot.top-sprite.height.toFloat()
                true
            }
            stage.clipChildren=false
            panel.addView(row().apply{
                times=label("0:00",13f,colors.muted);addView(times)
                space()
                endTime=label("0:00",13f,colors.muted);addView(endTime)
            },LinearLayout.LayoutParams(-1,dp(23)).apply{topMargin=dp(2)})
        }else panel.addView(row().apply{
            times=label("0:00",15f,buttons)
            addView(times);flex(bar)
            endTime=label("0:00",15f,buttons);addView(endTime)
        },-1,dp(43))
        panel.addView(row().apply{
            val small=if(displayWidth<350)40 else 48
            icon("Shuffle",if(p.shuffleModeEnabled)on else buttons,small){p.shuffleModeEnabled=!p.shuffleModeEnabled;render()}
            space();icon("Previous",buttons,small){previousTrack()}
            space()
            if(expanded)icon(if(p.isPlaying)"Pause" else "Play","#101010",54,on){toggle()}
            else icon(if(p.isPlaying)"Pause" else "Play",buttons,if(wide)66 else 56){toggle()}
            space();icon("Next",buttons,small){p.seekToNextMediaItem()}
            space();icon(if(p.repeatMode==1)"One" else "Repeat",if(p.repeatMode==0)buttons else on,small){p.repeatMode=(p.repeatMode+1)%3;render()}
        },-1,dp(if(expanded)62 else if(wide)66 else 56))
        val upcoming=if(expanded)upcomingIndices(p) else emptyList()
        addView(row().apply{
            setPadding(dp(panelPadding+2),0,dp(panelPadding+2),0)
            if(!expanded)addView(View(this@MainActivity),dp(50),1)
            if(!expanded)space()
            addView(label("Up next",if(expanded)21f else 17f,colors.ink,true))
            if(expanded&&upcoming.isNotEmpty()){
                addView(label(upcoming.size.toString(),14f,accent,true).apply{
                    gravity=Gravity.CENTER;background=surface(if(lightTheme)"#14000000" else "#16FFFFFF")
                    setPadding(dp(10),0,dp(10),0)
                },LinearLayout.LayoutParams(-2,dp(26)).apply{marginStart=dp(10)})
            }else addView(Glyph(this@MainActivity,"Up",color(colors.ink)),dp(35),dp(33))
            space()
            if(expanded)addView(label("Full queue",14f,colors.muted,true))
            icon("Queue",colors.ink,50){advancePlayer()}
            tap{advancePlayer()}
            gestures(this,expanded)
        },-1,dp(if(expanded)60 else 68))
        if(expanded){
            val list=column().apply{tag="upcoming-rows"}
            addView(list,-1,-2)
            val queueSnapshot=p.currentTimeline
            var shown=0
            fun append(){
                if(p.currentTimeline!=queueSnapshot)return
                val end=minOf(shown+30,upcoming.size)
                while(shown<end){
                    val index=upcoming[shown++]
                    val song=p.getMediaItemAt(index)
                    track(list,song,false)
                    val barRow=list.getChildAt(list.childCount-1)
                    barRow.tap{
                        if(p.currentTimeline==queueSnapshot){
                            p.seekToDefaultPosition(index);p.prepare();p.play()
                        }
                    }
                }
            }
            append()
            if(shown<upcoming.size)scroll?.setOnScrollChangeListener{view,_,y,_,_->
                if(shown<upcoming.size&&y+view.height+dp(450)>=body.height)append()
            }
            if(upcoming.isEmpty())list.entry("Add music","","Add"){audioSearch()}
        }
    }
    private var endTime:TextView?=null
    private fun volume() {
        val audio=getSystemService(android.media.AudioManager::class.java)
        val stream=android.media.AudioManager.STREAM_MUSIC
        val level=label("",18f)
        val bar=SeekBar(this).apply {
            max=audio.getStreamMaxVolume(stream)
            progress=audio.getStreamVolume(stream)
            progressTintList=null;thumbTintList=null
            val ink=if(lightTheme)"#AE50DF" else accent
            progressDrawable=rail(ink,6)
            thumb=GradientDrawable().apply{shape=GradientDrawable.OVAL;setSize(dp(22),dp(22));setColor(color(ink))}
            splitTrack=false;level.text=(progress*100/max.coerceAtLeast(1)).toString()+"%"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
                override fun onStartTrackingTouch(v:SeekBar){}
                override fun onStopTrackingTouch(v:SeekBar){}
                override fun onProgressChanged(v:SeekBar,n:Int,user:Boolean){ if(user){ audio.setStreamVolume(stream,n,0);level.text=(n*100/v.max.coerceAtLeast(1)).toString()+"%" } }
            })
        }
        sheet("",true){
            addView(row().apply{
                addView(Glyph(this@MainActivity,"Volume",color(colors.ink)),dp(45),dp(45))
                flex(label(" Volume",21f,colors.ink,true))
                addView(level)
            })
            addView(bar,-1,dp(52))
        }
    }
    private var savedSequence=""
    private fun persistLocalQueue(p:MediaController) {
        val seq=p.mediaItemCount.toString()+"/"+p.currentMediaItem?.mediaId
        if(seq==savedSequence||p.mediaItemCount==0)return
        savedSequence=seq
        val queue=items().filter{it.mediaId.startsWith("content:")}
        if(queue.isEmpty()||queue.size>1000)return
        prefs.edit().putString("activeQueue",org.json.JSONArray(queue.map{it.mediaId}).toString())
            .remove("onlineQueue").putString("queueCurrent",p.currentMediaItem?.mediaId).apply()
    }
    private fun refresh() {
        val p=player ?: return
        persistLocalQueue(p)
        if(signature!=key()&&!dragging&&page !in 5..6&&page!=9&&page!=14){render();return}
        table?.running=p.isPlaying
        if(!dragging) {
            val d=p.duration.coerceAtLeast(0L)
            val pos=p.currentPosition.coerceAtLeast(0L)
            seek?.progress=if(d>0)(pos*1000/d).toInt() else 0
            times?.text=time(pos);endTime?.text=time(d)
            miniProgress?.progress=if(d>0)(pos*1000/d).toInt() else 0
        }
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var searchMode=0
    private var searchText=""
    private var searchRows=emptyList<Video>()
    private var restoredVideos:List<Video>?=null
    private fun audioSearch(video:Boolean=false){
        videoMode=video
        searchMode=0
        searchText=""
        go(1)
    }
    private fun searchScreen(body:LinearLayout)=with(body){
        val tabs=row()
        val query=EditText(this@MainActivity).apply{
            setHintTextColor(color(colors.ink));hint=if(videoMode)"Search videos" else "Search music"
            setTextColor(color(colors.ink));setSingleLine();background=null
            setPadding(0,0,0,0)
            typeface=font(500);textSize=16f;imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        val bar=row().apply{
            background=if(lightTheme)border("#55FFFFFF","#22FFFFFF",26,"#50413B43")
                else border("#32FFFFFF","#09FFFFFF",26,"#70FFFFFF")
            addView(Glyph(this@MainActivity,"Search",color(colors.ink)),dp(45),dp(45))
            flex(query)
            icon("Clear",colors.ink,42){query.text.clear()}
            icon("Filter",colors.ink,45){
                if(!youtube.enabled){if(videoMode)pickVideos() else folders();return@icon};tabs.visibility=if(tabs.visibility==View.VISIBLE)View.GONE else View.VISIBLE
            }
            tap{query.requestFocus();getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(query,0)}
        }
        addView(bar,-1,dp(46))
        tabs.setPadding(0,dp(12),0,0)
        addView(tabs)
        val results=column()
        addView(results)
        val devices=deviceTracks()
        if(!youtube.enabled||searchMode!=1)searchMode=0
        val preset=initialSearch.ifBlank{searchText}
        initialSearch=""
        query.setText(preset)
        query.setSelection(preset.length)
        var revision=0
        var pending:java.util.concurrent.Future<*>?=null
        fun update(submit:Boolean=false,restored:List<Video>?=null){
            val token=++revision
            pending?.cancel(true)
            results.removeAllViews()
            val q=query.text.toString().trim()
            bar.getChildAt(2).visibility=if(q.isBlank())View.GONE else View.VISIBLE
            tabs.visibility=if(!youtube.enabled||!videoMode&&q.isBlank()&&searchMode==0)View.GONE else View.VISIBLE
            searchText=q
            searchRows=emptyList()
            repeat(2){i->styleChoice(tabs.getChildAt(i*2) as TextView,i==searchMode)}
            if(searchMode==0){
                if(videoMode){results.videoLibrary(q);return}
                if(q.isBlank()){results.browseExplore();return}
                results.section("On device",24)
                visibleTracks=devices.filter{listOf(it.songTitle(),it.byline(),it.mediaMetadata.albumTitle,it.mediaMetadata.genre).joinToString(" ").contains(q,true)}
                if(visibleTracks.isEmpty())results.entry(if(devices.isEmpty())"Browse device music" else "No local matches","›","Folder"){folders()}
                fun localRows(start:Int){
                    visibleTracks.drop(start).take(20).forEach{song->
                        val id=song.mediaId
                        val meta=listOfNotNull("Local",formats[id],lengths[id]?.takeIf{it>0}?.let{time(it)}).joinToString("  ·  ")
                        track(results,song,false,meta)
                    }
                    if(visibleTracks.size>start+20){
                        val next=action("More results"){}
                        next.tap{val index=results.indexOfChild(next);results.removeViews(index,results.childCount-index);localRows(start+20)}
                        results.addView(next)
                    }
                }
                localRows(0)
            }
            if(searchMode!=1||!youtube.enabled)return
            val video=parseStream(q)
            if(video?.source=="YouTube"){
                results.entry("Play YouTube in Melo","","Play"){showRecording(video.page)}
                val id=Uri.parse(video.page).getQueryParameter("v")
                if(id!=null){
                    results.entry("Open in YouTube Music","","Music"){openYouTube(id)}
                    results.entry("Open in YouTube","","YouTube"){openYouTube(id,true)}
                    return
                }
            }
            if(q.isEmpty()){
                results.addView(label(if(videoMode)"Enter a video title or paste a YouTube link." else "Enter a song or artist, then press Search.",15f,colors.muted))
                return
            }
            if(!restored.isNullOrEmpty()){
                searchRows=restored
                results.addView(label("YouTube  ·  Play in Melo",14f,colors.muted))
                restored.forEach{results.videoRow(it)}
                return
            }
            if(!submit){
                results.entry("Search YouTube","›","Search"){update(true)}
                return
            }
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(query.windowToken,0)
            val remote=column()
            results.addView(remote)
            remote.addView(label("Searching YouTube…",16f,colors.muted))
            pending=worker.submit{
                val found=runCatching{youtube.search(q,musicOnly=!videoMode)}
                runOnUiThread{
                    if(token!=revision||!query.isAttachedToWindow||isDestroyed)return@runOnUiThread
                    remote.removeAllViews()
                    found.onSuccess{hits->
                        searchRows=hits
                        remote.addView(label(if(hits.isEmpty())"No videos found." else "YouTube  ·  Play in Melo",14f,colors.muted))
                        hits.forEach{remote.videoRow(it)}
                    }.onFailure{
                        remote.addView(label((it as? YouTubeSearch.Problem)?.message?:"Check your connection and try again.",15f,colors.muted))
                        remote.entry("Retry","","Search"){update(true)}
                        remote.entry("YouTube settings","","Settings"){go(7)}
                    }
                }
            }
        }
        listOf("On device","YouTube").forEachIndexed{i,t->
            if(i>0)tabs.addView(View(this@MainActivity),dp(6),1)
            tabs.addView(label(t,14f,colors.ink,true).apply{
                minHeight=dp(42);gravity=Gravity.CENTER;setSingleLine()
                setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                tap{searchMode=i;update(query.text.isNotBlank())}
            },LinearLayout.LayoutParams(0,dp(42),1f))
        }
        query.addTextChangedListener(object:android.text.TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            override fun afterTextChanged(e:android.text.Editable?){update()}
        })
        query.setOnEditorActionListener{_,_,_->update(true);getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(query.windowToken,0);true}
        query.addOnAttachStateChangeListener(object:View.OnAttachStateChangeListener{
            override fun onViewAttachedToWindow(v:View){}
            override fun onViewDetachedFromWindow(v:View){pending?.cancel(true)}
        })
        update(preset.isNotEmpty()&&restoredVideos==null,restoredVideos)
        restoredVideos=null
    }
    private val youtube by lazy{YouTubeSearch(this)}
    private var initialSearch=""
    private fun showRecording(url:String,title:String="",channel:String=""){
        if(!youtube.enabled||parseStream(url)?.source!="YouTube")return
        player?.pause()
        startActivity(Intent(this,StreamActivity::class.java).setAction(Intent.ACTION_SEND)
            .putExtra(Intent.EXTRA_TEXT,url).putExtra("trackTitle",title).putExtra("channel",channel))
    }
    private fun openYouTube(id:String,regular:Boolean=false){
        if(!YouTubeSearch.open(this,id,regular))toast("No app can open this recording.")
    }
    private fun LinearLayout.videoRow(video:Video){
        addView(row().apply{
            val artView=picture(placeholder,10)
            addView(artView,dp(86),dp(60))
            val song=MediaItem.Builder().setMediaId(video.url).setMediaMetadata(
                MediaMetadata.Builder().setArtworkUri(Uri.parse(video.thumbnail)).build()).build()
            cover(song){artView.setImageBitmap(it)}
            flex(column().apply{
                setPadding(dp(12),0,dp(3),0)
                addView(label(video.title,16f,colors.ink,true).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END})
                spacer(this,3)
                addView(label(video.channel,13f,colors.muted).oneLine())
            })
            icon("Dots",colors.ink,44){
                sheet("Open recording"){d->
                    entry("YouTube Music","","Music"){d.dismiss();openYouTube(video.id)}
                    entry("Open in YouTube","","YouTube"){d.dismiss();openYouTube(video.id,true)}
                }
            }
            tap{showRecording(video.url,video.title,video.channel)}
        },-1,dp(88))
    }
    private fun MediaItem.playerTitle():String{
        val title=songTitle()
        if(title.length<=26)return title
        val short=title.substringBefore('|').substringBefore(" - ").trim()
        return short.ifBlank{title}
    }
    private fun showQueue(){ go(12) }
    private fun LinearLayout.detailTitle(title:String){
        addView(row().apply{
            icon("Left",colors.ink,43){back()}
            flex(label(title,28f,colors.ink,true).oneLine())
        },-1,dp(66))
    }
    private fun upcomingIndices(p:MediaController):List<Int>{
        val timeline=p.currentTimeline
        val upcoming=mutableListOf<Int>()
        var index=p.currentMediaItemIndex
        while(index in 0 until timeline.windowCount&&upcoming.size<timeline.windowCount){
            index=timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,p.shuffleModeEnabled)
            if(index>=0)upcoming.add(index)
        }
        return upcoming
    }
    private fun queueScreen(body:LinearLayout,item:MediaItem?)=with(body){
        val p=player?:return@with
        val cinemaMode=chosen>=6
        val tint=colors.ink
        val panel=column().apply{
            tag="queue-list"
            setPadding(dp(18),dp(8),dp(16),dp(28))
        }
        addView(panel,-1,-2)
        val upcoming=upcomingIndices(p)
        val timeline=p.currentTimeline
        val n=upcoming.size
        panel.addView(row().apply{
            icon("Left",tint,44){back()}
            flex(label("Up next",28f,tint,true))
            if(n>0)addView(label("$n queued",15f,colors.muted))
        },-1,dp(62))
        panel.addView(row().apply{
            background=surface(colors.panel,colors.panel,18)
            setPadding(dp(15),0,dp(10),0)
            flex(column().apply{
                addView(label("NOW PLAYING",11f,accent,true).apply{letterSpacing=.14f})
                spacer(this,3)
                addView(label(item?.songTitle()?:"Choose music",18f,tint,true).oneLine())
                addView(label(item.byline(),13f,colors.muted).oneLine())
            })
            icon(if(p.isPlaying)"Pause" else "Play","#101010",46,"#DBFA24"){toggle()}
            tap{back()}
        },-1,dp(86))
        spacer(panel,12)
        if(n==0)panel.entry("Add music","","Add"){audioSearch()}
        fun showRows(first:Int){
            val last=minOf(first+50,n)
            for(pos in first until last){
                val i=upcoming[pos]
                val song=p.getMediaItemAt(i)
                val length=lengths[song.mediaId]?:timeline.getWindow(i,androidx.media3.common.Timeline.Window()).durationMs
                if(!cinemaMode)panel.addView(View(this@MainActivity).apply{setBackgroundColor(if(lightTheme)0x23000000 else 0x27ffffff)},-1,1)
                val line=row().apply{
                    val thumb=picture(placeholder,10)
                    val side=if(cinemaMode)68 else 59
                    addView(thumb,dp(side),dp(side));cover(song){thumb.setImageBitmap(it)}
                    flex(column().apply{
                        setPadding(dp(13),0,dp(5),0)
                        addView(label(song.songTitle(),if(cinemaMode)18f else 16f,tint,true).oneLine().apply{setAutoSizeTextTypeUniformWithConfiguration(13,18,1,android.util.TypedValue.COMPLEX_UNIT_SP)})
                        spacer(this,3);addView(label(song.byline(),15f,colors.muted).oneLine())
                    })
                    if(length>0)addView(label(time(length),14f,colors.muted))
                    val handle=Glyph(this@MainActivity,"Grip",color(colors.muted)).apply{
                        contentDescription="Reorder "+song.songTitle()
                        tap{actions(song)}
                    }
                    addView(handle,dp(41),dp(49))
                    tap{p.seekTo(i,0L);p.prepare();p.play()}
                    if(!p.shuffleModeEnabled)handle.setOnLongClickListener{v->
                        v.startDragAndDrop(android.content.ClipData.newPlainText("queue","move"),View.DragShadowBuilder(this),i,0)
                    }
                    setOnDragListener{v,event->
                        if(event.localState !is Int)return@setOnDragListener false
                        when(event.action){
                            android.view.DragEvent.ACTION_DRAG_ENTERED->v.alpha=.48f
                            android.view.DragEvent.ACTION_DRAG_EXITED,android.view.DragEvent.ACTION_DRAG_ENDED->v.alpha=1f
                            android.view.DragEvent.ACTION_DROP->{
                                val from=event.localState as Int
                                if(from in 0 until p.mediaItemCount && i<p.mediaItemCount){
                                    p.moveMediaItem(from,i)
                                    persistOrder(p)
                                    render()
                                }
                            }
                        }
                        true
                    }
                }
                panel.addView(line,-1,dp(if(cinemaMode)87 else 70))
            }
            if(last<n)panel.addView(action("Show more"){panel.removeViewAt(panel.childCount-1);showRows(last)})
        }
        showRows(0)
    }
    private fun persistOrder(p:MediaController){
        savedSequence=""
        persistLocalQueue(p)
    }
    private fun settings(body:LinearLayout)=with(body){
        pageTitle("Settings")
        addView(row().apply{
            addView(avatar(),dp(72),dp(72))
            flex(column().apply{
                setPadding(dp(14),0,0,0)
                addView(label(prefs.getString("display","Friend").orEmpty(),22f,colors.ink,true))
                addView(label("Edit profile  ›",14f,colors.muted))
            })
            tap{go(5)}
        })
        group("Personalize")
        entry("Appearance","›","Moon"){chooseTheme()}
        val walls=listOf("Current song","Current song or recommendations","Gallery")
        entry("Home background","›","Photo"){
            choices("Home background",walls,prefs.getInt("wall",1)){
                if(it==2) imagePicker(43) else {prefs.edit().putInt("wall",it).apply();render()}
            }
        }
        entry("Companion","›","Artist"){go(9)}
        group("Listening")
        entry("Playback","›","Player"){go(8)}
        entry("Sleep timer",if(prefs.getLong("sleep",0)>System.currentTimeMillis())"On" else "›","Timer"){
            val minutes=listOf(0,15,30,45,60,90)
            choices("Sleep timer",minutes.map{if(it==0)"Off" else "$it minutes"}){i->
                prefs.edit().putLong("sleep",if(i==0)0L else System.currentTimeMillis()+60000L*minutes[i]).apply();render()
            }
        }
        entry("YouTube",if(youtube.enabled)"On" else "Off","YouTube"){go(7)}
        group("Library")
        switchRow("Auto-scan device songs","scan"){if(flag("scan"))scan(true)else {local=emptyList();indexed=emptyMap();folder=null}}
        entry("Music folders","›","Folder"){folders()}
        entry("Rescan now","›","Scan"){scan(true)}
        entry("Backup & restore","›","Cloud"){backup()}
        entry("Privacy","›","Privacy"){
            sheet("Listening history"){d->
                switchRow("Remember plays","history")
                entry("Clear listening history"){val e=prefs.edit();prefs.all.keys.filter{it.startsWith("recent:")||it.startsWith("plays:")||it.startsWith("genrePlays:")}.forEach{e.remove(it)};e.apply();d.dismiss()}
            }
        }
    }
    private fun playback(body:LinearLayout)=with(body){
        pageTitle("Playback",true)
        group("Crossfade")
        val value=label("",28f,colors.ink,true)
        fun showTime(n:Int){value.text=if(n==0)"Off" else "$n seconds"}
        showTime(prefs.getInt("fade",4))
        addView(value)
        addView(SeekBar(this@MainActivity).apply{
            contentDescription="Crossfade seconds";max=12;progress=prefs.getInt("fade",4)
            progressTintList=android.content.res.ColorStateList.valueOf(color(accent));thumbTintList=progressTintList
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(v:SeekBar){}
                override fun onStopTrackingTouch(v:SeekBar){}
                override fun onProgressChanged(v:SeekBar,n:Int,user:Boolean){if(user){showTime(n);prefs.edit().putInt("fade",n).apply()}}
            })
        },-1,dp(60))
        addView(label("Blend the end of a song into the next one. Set to zero for normal transitions.",15f,colors.muted))
        entry("Back to Settings","","Back"){go(4)}
    }
    private fun youtubeSettings(body:LinearLayout)=with(body){
        pageTitle("YouTube",true)
        spacer(this,18)
        addView(Glyph(this@MainActivity,"YouTube",Color.WHITE),dp(82),dp(70))
        group(if(youtube.enabled)"YouTube search is on" else "Offline by default")
        addView(label("Your library, playlists and queue stay on this device. Turn on YouTube to search videos separately in Explore.",16f,colors.muted))
        if(youtube.enabled){
            entry("Turn off and remove key","","Settings"){
                youtube.disable()
                searchMode=0;searchRows=emptyList();restoredVideos=null
                render()
            }
        }
        group(if(youtube.enabled)"Replace API key" else "Optional YouTube Data API key")
        val key=field("","Paste your API key").apply{
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSaveEnabled=false
            importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        addView(key)
        spacer(this,10)
        addView(label("Use a key restricted to YouTube Data API v3. Melo encrypts it on this device and excludes it from backups. Testing uses one search request.",14f,colors.muted))
        primary("Test and enable"){
            val value=key.text.toString().trim()
            if(!value.matches(Regex("[A-Za-z0-9_-]{25,128}"))){key.error="Check the API key";return@primary}
            key.text.clear()
            toast("Checking YouTube access…")
            worker.execute{
                val test=runCatching{youtube.search("music",value)}
                runOnUiThread{
                    if(isDestroyed||page!=7)return@runOnUiThread
                    if(test.isFailure)toast((test.exceptionOrNull() as? YouTubeSearch.Problem)?.message?:"Could not verify the key. Check your connection.")
                    else if(runCatching{youtube.save(value)}.isSuccess){toast("YouTube enabled");render()}
                    else toast("Could not save the key")
                }
            }
        }
        spacer(this,14)
        addView(label("Videos use the visible YouTube player. They are separate from offline playback.",14f,colors.muted))
    }
    private val wardrobe by lazy {
        val atlas=BitmapFactory.decodeResource(resources,R.drawable.wardrobe)
        val n=atlas.width/3
        List(9){Bitmap.createBitmap(atlas,it%3*n+2,it/3*n+2,n-4,n-4)}
    }
    private fun customize(body:LinearLayout)=with(body){
        detailTitle("Companion")
        val keys=listOf("hoodie","hair","phones")
        val options=listOf(listOf("#84E2CA","#FFBB28","#B587ED"),listOf("#211D32","#99594A","#AA7FDC"),listOf("#FF843D","#80C9A2","#B486F2"))
        val selected=keys.mapIndexed{i,k->k to prefs.getString(k,options[i][0])!!}.toMap().toMutableMap()
        var section=0
        var size=prefs.getInt("size",78)
        var motion=prefs.getInt("intensity",when(prefs.getInt("motion",1)){0->0;2->100;else->70})
        val height=minOf(displayWidth*80/100,(displayHeight-515).coerceAtLeast(237))
        val preview=FrameLayout(this@MainActivity)
        addView(preview,-1,dp(height))
        val stage=View(this@MainActivity).apply{
            background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(
                color("#EBF6BA"),color("#776A7C"),color("#393343"),color("#463F52"),color("#68616F"))
            ).apply{cornerRadius=dp(38).toFloat();setStroke(dp(1),0x4DFFFFFF)}
        }
        // Rest the supporting hand and the walking sprite on the same edge.
        val stageTop=dp(height)*667/1040
        val footLine=dp(height/3)*64/67
        preview.addView(stage,FrameLayout.LayoutParams(-1,dp(height*15/100)).apply{topMargin=stageTop})
        val figures=FrameLayout(this@MainActivity)
        preview.addView(figures,-1,-1)
        fun adjust(){
            for(i in 0 until figures.childCount){
                val figure=figures.getChildAt(i) as Muse
                figure.intensity=motion
                figure.pivotY=if(i==0)stageTop.toFloat() else footLine.toFloat()
                figure.scaleX=size/78f;figure.scaleY=size/78f
            }
        }
        fun pose(){
            figures.removeAllViews()
            figures.addView(Muse(this@MainActivity,"mini",{true},{0f},selected),FrameLayout.LayoutParams(dp(height*74/100),-1).apply{marginStart=dp(2)})
            figures.addView(Muse(this@MainActivity,"pixel",{true},{.5f},selected),FrameLayout.LayoutParams(dp(height*29/100),dp(height/3),Gravity.END).apply{topMargin=stageTop-footLine;marginEnd=dp(10)})
            adjust()
        }
        val tabs=row()
        val choices=row()
        addView(tabs,-1,dp(55));spacer(this,13)
        addView(choices,-1,dp((displayWidth-62)/3))
        fun drawOptions(){
            for(i in 0..2)styleChoice(tabs.getChildAt(i*2) as TextView,i==section)
            choices.removeAllViews()
            val key=keys[section]
            options[section].forEachIndexed{i,v->
                if(i>0)choices.addView(View(this@MainActivity),dp(10),1)
                val active=selected[key]==v
                val box=FrameLayout(this@MainActivity).apply{
                    contentDescription=listOf("Outfit","Hair","Headphones")[section]+" "+(i+1)
                    isSelected=active
                    background=border(if(active)"#494F31" else "#3E867B89","#132F2D37",19,if(active)accent else "#55ACA4B0")
                    if(active)(background as GradientDrawable).setStroke(dp(2),color(accent))
                    addView(ImageView(this@MainActivity).apply{setImageBitmap(wardrobe[section*3+i])},-1,-1)
                    if(active)addView(label("✓",16f,"#111111",true).apply{gravity=Gravity.CENTER;background=surface("#DFFF27")},FrameLayout.LayoutParams(dp(24),dp(24),Gravity.END).apply{topMargin=dp(7);marginEnd=dp(7)})
                    tap{selected[key]=v;pose();drawOptions()}
                }
                choices.addView(box,LinearLayout.LayoutParams(0,-1,1f))
            }
        }
        listOf("Outfit","Hair","Headphones").forEachIndexed{i,t->
            if(i>0)tabs.addView(View(this@MainActivity),dp(9),1)
            tabs.flex(label(t,if(displayWidth<360)12f else 14f,colors.ink,true).apply{
                minHeight=dp(41);gravity=Gravity.CENTER;tap{section=i;drawOptions()}
            })
        }
        pose();drawOptions();spacer(this,13)
        fun slider(name:String,start:Int,minValue:Int,update:(Int)->Unit){
            addView(row().apply{
                addView(label(name,18f,colors.ink,true),dp(70),-2)
                val number=label("$start%",16f).apply{gravity=Gravity.END}
                flex(SeekBar(this@MainActivity).apply{
                    contentDescription=name;max=100;min=minValue;progress=start
                    progressTintList=null;thumbTintList=null;minimumHeight=dp(43)
                    progressDrawable=rail(accent,6);splitTrack=false
                    thumb=GradientDrawable().apply{shape=GradientDrawable.OVAL;setSize(dp(20),dp(20));setColor(color(accent))}
                    setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                        override fun onStartTrackingTouch(v:SeekBar){}
                        override fun onStopTrackingTouch(v:SeekBar){}
                        override fun onProgressChanged(v:SeekBar,n:Int,user:Boolean){if(user){number.text="$n%";update(n);adjust()}}
                    })
                })
                addView(number,dp(52),-2)
            },-1,dp(53))
        }
        slider("Size",minOf(100,size*100/78),55){size=(it*78+50)/100}
        slider("Motion",motion,0){motion=it}
        primary("Save"){
            val edit=prefs.edit().putInt("size",size).putInt("intensity",motion)
            selected.forEach{(k,v)->edit.putString(k,v)}
            edit.apply();go(4)
        }
        entry("Visibility & expressions","›","Settings"){
            sheet("Companion"){
                switchRow("Show companion","companion")
                for((k,t) in listOf("full" to "Player","mini" to "Mini-player","queuePose" to "Queue","happy" to "Smiling eyes"))switchRow(t,k)
            }
        }
    }
    private fun imagePicker(code:Int){
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply{type="image/*";addCategory(Intent.CATEGORY_OPENABLE)},code)
    }
    private fun field(text:String,h:String)=EditText(this).apply{
        setText(text);hint=h;setTextColor(color(colors.ink));setHintTextColor(color(colors.muted));setSingleLine()
        background=surface(colors.panel);setPadding(dp(16),dp(14),dp(16),dp(14))
    }
    private fun LinearLayout.primary(title:String,block:()->Unit){
        spacer(this,18);addView(action(title,block).apply{background=surface("#E5FF54","#C9F924",32);setTextColor(Color.BLACK);textSize=19f},-1,dp(54))
    }
    private val artistImages by lazy {
        val sheet=BitmapFactory.decodeResource(resources,R.drawable.artist_portraits,BitmapFactory.Options().apply{inSampleSize=2})
        val side=sheet.height
        List(3){Bitmap.createBitmap(sheet,it*side+2,2,side-4,side-4)}
    }
    private fun styleChoice(view:TextView,selected:Boolean){
        view.isSelected=selected
        view.background=if(selected)surface("#E4FF52","#CFFA24",30)
            else border("#11FFFFFF","#08FFFFFF",30,if(lightTheme)"#77403742" else "#BFFFFFFF")
        view.setTextColor(color(if(selected)"#090909" else colors.ink))
    }
    private fun profile(body:LinearLayout)=with(body){
        val first=page==5
        addView(row().apply{
            addView(logo());space()
            addView(label("Skip",16f,colors.ink,true).apply{
                gravity=Gravity.CENTER;minHeight=dp(44)
                tap{
                    if(!prefs.contains("display"))prefs.edit().putString("display","friend").apply()
                    go(0)
                }
            })
        },-1,dp(54))
        addView(row().apply{
            repeat(3){i->
                if(i>0)addView(View(this@MainActivity),dp(8),1)
                addView(View(this@MainActivity).apply{background=surface(if(i==0||!first&&i==1)"#DAFA25" else "#748A818B")},LinearLayout.LayoutParams(0,dp(6),1f))
            }
        },LinearLayout.LayoutParams(dp(218),dp(12)).apply{gravity=Gravity.CENTER_HORIZONTAL})
        spacer(this,14)
        addView(label(if(first)"Make it yours" else "Music taste",if(displayWidth>=375)39f else 33f,colors.ink,true).apply{gravity=Gravity.CENTER},-1,-2)
        addView(label(if(first)"Start with your profile" else "Tell us what you love",18f).apply{gravity=Gravity.CENTER},-1,-2)
        if(first){
            val diameter=minOf(displayWidth*60/100,(displayHeight*.30).toInt(),262)
            spacer(this,22)
            val portrait=FrameLayout(this@MainActivity).apply{
                background=surface("#BFFFFFFF","#60FFFFFF",185)
                addView(picture(savedImage("photo")?:scenes[1],170),FrameLayout.LayoutParams(-1,-1).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
                addView(Glyph(this@MainActivity,"Camera",Color.WHITE).apply{
                    background=border("#DB3C343F","#F01B1820",40,"#BCFFFFFF")
                },FrameLayout.LayoutParams(dp(53),dp(53),Gravity.END or Gravity.BOTTOM).apply{bottomMargin=dp(7);marginEnd=dp(7)})
                contentDescription="Choose profile picture"
                tap{imagePicker(42)}
            }
            addView(portrait,LinearLayout.LayoutParams(dp(diameter),dp(diameter)).apply{gravity=Gravity.CENTER_HORIZONTAL})
            section("Display name",20)
            val name=field(prefs.getString("draft",prefs.getString("display","")).orEmpty(),"Your name").apply{
                typeface=font(500)
                background=border(if(lightTheme)"#FFFFFFFF" else "#39FFFFFF","#17FFFFFF",18,"#70FFFFFF")
                filters=arrayOf(android.text.InputFilter.LengthFilter(32))
            }
            name.addTextChangedListener(object:android.text.TextWatcher{
                override fun afterTextChanged(e:android.text.Editable?){prefs.edit().putString("draft",e.toString()).apply()}
                override fun beforeTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
                override fun onTextChanged(s:CharSequence?,a:Int,b:Int,c:Int){}
            })
            addView(name,-1,dp(58))
            section("Pick a badge",22)
            val badges=row()
            val emojis=listOf("🎧","🔥","🌙","⚡","❤️")
            fun updateBadge(selected:String){
                emojis.forEachIndexed{i,emoji->
                    badges.getChildAt(i*2).apply{
                        isSelected=emoji==selected
                        background=if(isSelected)surface("#D7F926","#C2F318",64).apply{setStroke(dp(2),color("#D9FA2E"));setColor(color("#352A24"))}
                            else border("#4FA29EA9","#3025222D",64,"#4FFFFFFF")
                    }
                }
            }
            val size=minOf(62,(displayWidth-92)/5)
            emojis.forEachIndexed{i,emoji->
                if(i>0)badges.space()
                badges.addView(label(emoji,26f).apply{
                    gravity=Gravity.CENTER
                    tap{prefs.edit().putString("emoji",emoji).apply();updateBadge(emoji)}
                },dp(size),dp(size))
            }
            updateBadge(prefs.getString("emoji","🎧")!!)
            addView(badges)
            spacer(this,10)
            primary("Continue   →"){prefs.edit().putString("display",name.text.toString().trim().take(32).ifBlank{"friend"}).remove("draft").apply();go(6)}
        }else{
            val fields=listOf("languages","genres","taste").associateWith{key->
                prefs.getString(key,"").orEmpty().split(",").map{it.trim()}.filter{it.isNotBlank()}.toMutableSet()
            }
            fun chips(key:String,title:String,options:List<String>){
                section(title,22)
                val selected=fields.getValue(key)
                options.chunked(3).forEach{line->
                    addView(row().apply{
                        line.forEachIndexed{i,value->
                            if(i!=0)addView(View(this@MainActivity),dp(10),1)
                            flex(label(value,16f,colors.ink,true).apply{
                                gravity=Gravity.CENTER;minHeight=dp(45)
                                styleChoice(this,value in selected)
                                tap{
                                    if(!selected.add(value))selected.remove(value)
                                    styleChoice(this,value in selected)
                                }
                            })
                        }
                    })
                    spacer(this,9)
                }
            }
            val languages=listOf("Hindi","English","Punjabi")
            val genres=listOf("Pop","Indie","R&B","Rock","Hip-hop","Jazz")
            val artists=listOf("The Weeknd","Billie Eilish","Arijit Singh")
            chips("languages","Languages",languages)
            chips("genres","Genres",genres)
            section("Favorite artists",15)
            val selected=fields.getValue("taste")
            addView(row().apply{
                artists.forEachIndexed{i,artist->
                    val size=minOf(105,(displayWidth-76)/3)
                    flex(column().apply{
                        gravity=Gravity.CENTER_HORIZONTAL
                        val ring=FrameLayout(this@MainActivity)
                        val pic=picture(artistImages[i],95)
                        ring.addView(pic,FrameLayout.LayoutParams(-1,-1).apply{setMargins(dp(3),dp(3),dp(3),dp(3))})
                        fun showChoice(){
                            ring.isSelected=artist in selected
                            ring.background=if(ring.isSelected)surface("#D8FF32") else null
                        }
                        showChoice()
                        addView(ring,dp(size),dp(size));spacer(this,6)
                        addView(label(artist,14f).oneLine())
                        tap{if(!selected.add(artist))selected.remove(artist);showChoice()}
                    })
                }
            })
            val defaults=listOf(languages,genres,artists)
            entry("More preferences","","Add"){
                sheet("More preferences"){d->
                    val boxes=fields.entries.mapIndexed{i,entry->
                        group(listOf("Languages","Genres","Artists")[i])
                        field((entry.value-defaults[i].toSet()).joinToString(", "),"Separate with commas").also{addView(it)}
                    }
                    primary("Apply"){
                        fields.values.forEachIndexed{i,values->
                            values.retainAll(defaults[i].toSet())
                            values.addAll(boxes[i].text.split(",").map{it.trim()}.filter{it.isNotEmpty()&&it !in defaults[i]})
                        }
                        d.dismiss()
                    }
                }
            }
            primary("Done"){
                val edit=prefs.edit()
                fields.forEach{(k,v)->edit.putString(k,v.joinToString(", "))}
                edit.apply();go(0)
            }
        }
        spacer(this,24)
    }
    private var lengths=mapOf<String,Long>()
    private var formats=mapOf<String,String>()
    private var local=listOf<MediaItem>()
    private var indexed=mapOf<String,List<MediaItem>>()
    private var folder:String?=null
    private val permission get()=if(android.os.Build.VERSION.SDK_INT>=33)"android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
    private fun scan(ask:Boolean){
        if(checkSelfPermission(permission)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            if(ask){prefs.edit().putBoolean("asked",true).apply();requestPermissions(arrayOf(permission),54)}
            return
        }
        images.execute{
            val songs=mutableMapOf<String,MutableList<MediaItem>>()
            val duration=mutableMapOf<String,Long>()
            val type=mutableMapOf<String,String>()
            val base=android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            runCatching{
                contentResolver.query(base,arrayOf("_id","title","artist","relative_path","duration","_display_name","genre"),"is_music != 0",null,"title COLLATE NOCASE")?.use{c->
                    while(c.moveToNext()){
                        val uri=android.content.ContentUris.withAppendedId(base,c.getLong(0))
                        val item=MediaItem.Builder().setUri(uri).setMediaId(uri.toString()).setMediaMetadata(MediaMetadata.Builder()
                            .setTitle(c.getString(1)).setGenre(c.getString(6)).setArtist(c.getString(2)?.takeUnless{it=="<unknown>"}?:"On device").build()).build()
                        duration[uri.toString()]=c.getLong(4)
                        type[uri.toString()]=c.getString(5).orEmpty().substringAfterLast(".","").uppercase()
                        songs.getOrPut(c.getString(3)?:"Music"){mutableListOf()}.add(item)
                    }
                }
            }.onSuccess{
                runOnUiThread{
                    if(!isDestroyed){
                        indexed=songs;lengths=duration;formats=type
                        local=songs.filterKeys{flag("folder:"+it)}.values.flatten()
                        if(page in listOf(0,3,4,11))render()
                    }
                }
            }.onFailure{runOnUiThread{toast("Music access unavailable. Use the file picker.")}}
        }
    }
    override fun onRequestPermissionsResult(code:Int,permissions:Array<out String>,results:IntArray){
        super.onRequestPermissionsResult(code,permissions,results)
        if(code==54&&results.firstOrNull()==0)scan(false)
    }
    private var folderMode=true
    private var folderParent=3
    private fun folders(){
        folderMode=true;folder=null
        folderParent=if(page==4)4 else 3
        go(11)
        if(flag("scan"))scan(!prefs.contains("asked"))
    }
    private fun devicePage(body:LinearLayout)=with(body){
        addView(row().apply{
            icon("Left"){go(folderParent)};space();addView(logo());space()
            icon("Search"){audioSearch()}
        },-1,dp(50))
        addView(heading(folder?:"On device").oneLine())
        addView(row().apply{
            listOf("Folders","Songs").forEachIndexed{i,t->
                if(i>0)addView(View(this@MainActivity),dp(10),1)
                flex(label(t,18f,colors.ink,true).apply{
                    gravity=Gravity.CENTER;minHeight=dp(46)
                    styleChoice(this,folderMode==(i==0))
                    tap{folderMode=i==0;folder=null;limit=60;render()}
                })
            }
        })
        spacer(this,15)
        addView(row().apply{
            background=border("#24FFFFFF","#0EFFFFFF",19,"#38FFFFFF")
            icon("Add"){pickAudio()}
            flex(label("Add music",17f,colors.ink,true))
            icon("Scan"){scan(true)}
            tap{pickAudio()}
        },-1,dp(54))
        if(folderMode){
            indexed.forEach{(name,tracks)->
                spacer(this,10)
                addView(row().apply{
                    background=border("#15141417","#12121210",18,if(flag("folder:"+name))accent else colors.muted)
                    setPadding(dp(8),dp(5),dp(5),dp(5))
                    addView(Glyph(this@MainActivity,"Folder",color(accent)),dp(59),dp(55))
                    flex(column().apply{
                        addView(label(name.trimEnd('/').substringAfterLast('/'),19f,colors.ink,true).oneLine())
                        addView(label(tracks.size.toString()+if(tracks.size==1)" track" else " tracks",14f,colors.muted))
                    })
                    icon("Dots",colors.ink,40){sheet(name){
                        switchRow("Include in library","folder:"+name){
                            local=indexed.filterKeys{flag("folder:"+it)}.values.flatten()
                            render()
                        }
                    }}
                    addView(Glyph(this@MainActivity,"Arrow",color(colors.ink)),dp(30),dp(36))
                    tap{folderMode=false;folder=name;render()}
                },-1,dp(72))
            }
            if(indexed.isEmpty())entry("Scan device for music","","Scan"){scan(true)}
        }
        section(if(folderMode)"Local music" else "Songs")
        visibleTracks=folder?.let{indexed[it]}?:deviceTracks()
        if(visibleTracks.isEmpty())addView(label("Select files or scan your device to get started.",15f,colors.muted))
        visibleTracks.take(if(folderMode)4 else limit).forEach{track(this,it,false)}
        if(!folderMode&&visibleTracks.size>limit)entry("Show more"){limit+=60;render()}
    }
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun playItem(item:MediaItem){
        val p=player?:return
        val id=item.mediaId
        if(!id.startsWith("content:")){toast("Choose a song on this device");return}
        val index=items().indexOfFirst{it.mediaId==id}
        if(index>=0)p.seekToDefaultPosition(index)
        else{
            val tracks=(if(page==3||page==11||page==1)visibleTracks else deviceTracks()).filter{it.mediaId.startsWith("content:")}.ifEmpty{local}
            val n=tracks.indexOfFirst{it.mediaId==id}
            if(n>=0)p.setMediaItems(tracks,n,0L)
            else{p.addMediaItem(item.buildUpon().setUri(Uri.parse(id)).build());p.seekToDefaultPosition(p.mediaItemCount-1)}
        }
        p.prepare();p.play();go(2)
    }
    private var visibleTracks=listOf<MediaItem>()
    private fun actions(item:MediaItem){
        sheet(""){d->
            addView(row().apply{
                val coverView=picture(placeholder,15)
                addView(coverView,dp(78),dp(78))
                cover(item){coverView.setImageBitmap(it)}
                flex(column().apply{
                    setPadding(dp(16),0,0,0)
                    addView(label(item.songTitle(),23f,colors.ink,true).oneLine())
                    spacer(this,5)
                    addView(label(item.byline(),16f,colors.muted).oneLine())
                })
            })
            spacer(this,13)
            addView(View(this@MainActivity).apply{setBackgroundColor(if(lightTheme)0x16000000 else 0x2AFFFFFF)},-1,dp(1))
            val p=player?:return@sheet
            val playable=items().find{it.mediaId==item.mediaId}?:item
            if(playable.mediaId.startsWith("content:")){
                val queued=if(playable.mediaId.startsWith("content:"))playable.buildUpon().setUri(Uri.parse(playable.mediaId)).build() else playable
                entry("Play next","","Next"){p.addMediaItem((p.currentMediaItemIndex+1).coerceAtMost(p.mediaItemCount),queued);d.dismiss()}
                entry("Add to queue","","Queue"){p.addMediaItem(queued);d.dismiss()}
            }
            entry("Add to playlist","","Music"){d.dismiss();playlist(item)}
            entry(if(liked(item.mediaId))"Unlike" else "Like song","","Like"){heart(item);d.dismiss()}
            entry("File details","","Info"){d.dismiss();sheet("Details"){addView(label(item.mediaMetadata.artist.toString()+"\n"+item.mediaId,15f))}}
        }
    }
    private fun playlist(item:MediaItem?){
        sheet("Playlists"){d->
            fun add(key:String){
                val json=org.json.JSONObject(prefs.getString(key,"{}")!!)
                if(item!=null){
                    json.put(item.mediaId,item.mediaMetadata.title.toString())
                    prefs.edit().putString(key,json.toString()).apply();toast("Saved")
                }else{
                    custom=json.keys().asSequence().mapNotNull{id->deviceTracks().find{it.mediaId==id}}.toList()
                    filter=3;render()
                }
                d.dismiss()
            }
            prefs.all.keys.filter{it.startsWith("list:")}.forEach{k->entry(k.drop(5)){add(k)}}
            if(item!=null){
                val input=field("","New playlist");addView(input)
                primary("Create and add"){if(input.text.isNotBlank())add("list:"+input.text.toString().trim())}
            }else addView(label("Hold a track to add it to a playlist.",14f,colors.muted))
        }
    }
    private var custom=listOf<MediaItem>()
    private fun backup(){go(14)}
    private fun backupScreen(body:LinearLayout)=with(body){
        detailTitle("Backup & restore")
        spacer(this,15)
        listOf("Create backup","Restore backup").forEachIndexed{i,t->
            addView(row().apply{
                background=border("#28AC95A8","#14998491",19,"#37C3ABBA")
                setPadding(dp(9),0,dp(9),0)
                addView(Glyph(this@MainActivity,if(i==0)"Cloud" else "Download",color(colors.ink)),dp(54),dp(54))
                flex(column().apply{
                    addView(label(t,20f,colors.ink,true))
                    spacer(this,4)
                    addView(label(if(i==0)"Back up your library and settings" else "Restore from a previous backup",14f,colors.muted))
                })
                addView(Glyph(this@MainActivity,"Arrow",color(colors.ink)),dp(37),dp(37))
                tap{
                    val intent=Intent(if(i==0)Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply{
                        type="application/json";addCategory(Intent.CATEGORY_OPENABLE)
                        if(i==0)putExtra(Intent.EXTRA_TITLE,"Melo-backup.json")
                    }
                    startActivityForResult(intent,44+i)
                }
            },-1,dp(84))
            spacer(this,15)
        }
        val missing=org.json.JSONObject(prefs.getString("unresolved","{}")!!)
        if(missing.length()>0)entry("Reconnect files",missing.length().toString(),"Folder"){reconnect(missing)}
    }
    private fun reconnect(missing:org.json.JSONObject){
        if(missing.length()==0)return
        sheet(""){d->
            addView(Glyph(this@MainActivity,"Folder",color(accent)),LinearLayout.LayoutParams(dp(78),dp(78)).apply{gravity=Gravity.CENTER_HORIZONTAL})
            addView(label("Reconnect files",30f,colors.ink,true).apply{gravity=Gravity.CENTER},-1,-2)
            spacer(this,6)
            val n=missing.length()
            addView(label(if(n==1)"1 song needs your help" else "$n songs need your help",17f,colors.muted).apply{gravity=Gravity.CENTER},-1,-2)
            spacer(this,23)
            missing.keys().asSequence().take(4).forEachIndexed{i,key->
                addView(row().apply{
                    background=surface("#20B19DAC","#13928493",18)
                    setPadding(dp(9),0,dp(6),0)
                    addView(picture(scenes[8-i],9),dp(55),dp(55))
                    flex(column().apply{
                        setPadding(dp(11),0,0,0)
                        addView(label(missing.getString(key),18f,colors.ink,true).oneLine())
                        addView(label("Local file not found",14f,colors.muted))
                    })
                    addView(Glyph(this@MainActivity,"Info",color(colors.ink)),dp(41),dp(41))
                },-1,dp(72))
                spacer(this,4)
            }
            if(n>4)addView(label("And "+(n-4)+" more",15f,colors.muted))
            primary("Choose folder"){
                d.dismiss()
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),46)
            }
            spacer(this,14)
            addView(label("Later",18f,colors.ink,true).apply{
                gravity=Gravity.CENTER;background=border("#00FFFFFF","#00FFFFFF",32,colors.muted)
                tap{d.dismiss()}
            },-1,dp(53))
        }
    }
    private fun reconnectFolder(tree:Uri){
        val docs=android.provider.DocumentsContract.getTreeDocumentId(tree)
        val missing=org.json.JSONObject(prefs.getString("unresolved","{}")!!)
        images.execute{
            runCatching{
                contentResolver.takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val candidates=mutableMapOf<String,MutableList<Uri>>()
                val directories=ArrayDeque<String>().apply{addLast(docs)}
                val seen=mutableSetOf<String>()
                while(directories.isNotEmpty()&&seen.size<2000&&!isDestroyed){
                    val path=directories.removeFirst()
                    if(!seen.add(path))continue
                    val children=android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree,path)
                    contentResolver.query(children,arrayOf("document_id","_display_name","mime_type"),null,null,null)?.use{rows->
                        while(rows.moveToNext()){
                            val id=rows.getString(0)
                            val mime=rows.getString(2).orEmpty()
                            if(mime=="vnd.android.document/directory")directories.addLast(id)
                            else if(mime.startsWith("audio/")){
                                val file=android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,id)
                                candidates.getOrPut(rows.getString(1).substringBeforeLast(".").lowercase()){mutableListOf()}.add(file)
                            }
                        }
                    }
                }
                val matches=mutableMapOf<String,String>()
                missing.keys().asSequence().toList().forEach{id->
                    val name=missing.getString(id).replace(Regex("(?i)\\.(mp3|wav|flac|ogg|opus|m4a|aac)$"),"").lowercase()
                    val match=candidates[name]?.singleOrNull()?:return@forEach
                    matches[id]=match.toString();missing.remove(id)
                }
                val edit=prefs.edit()
                prefs.all.forEach{(key,value)->
                    if(key.startsWith("list:")){
                        val list=org.json.JSONObject(value.toString())
                        matches.forEach{(old,new)->if(list.has(old))list.put(new,list.remove(old))}
                        edit.putString(key,list.toString())
                    }else if(key in listOf("queue","activeQueue")){
                        val queue=org.json.JSONArray(value.toString())
                        for(i in 0 until queue.length())matches[queue.getString(i)]?.let{queue.put(i,it)}
                        edit.putString(key,queue.toString())
                    }else if(key.substringBefore(":") in listOf("like","recent","plays")){
                        matches[key.substringAfter(":")]?.let{replacement->
                            val updated=key.substringBefore(":")+":"+replacement
                            edit.remove(key)
                            when(value){is String->edit.putString(updated,value);is Long->edit.putLong(updated,value);is Int->edit.putInt(updated,value)}
                        }
                    }
                }
                edit.putString("unresolved",missing.toString()).apply()
                matches.values.map{mediaItem(Uri.parse(it))}
            }.onSuccess{tracks->runOnUiThread{
                if(!isDestroyed){
                    player?.let{p->tracks.forEach{if(items().none{m->m.mediaId==it.mediaId})p.addMediaItem(it)}}
                    render();toast("Reconnected "+tracks.size+" files")
                    if(missing.length()>0)reconnect(missing)
                }
            }}.onFailure{runOnUiThread{toast("Could not read this folder")}}
        }
    }
    private fun transfer(uri:Uri,save:Boolean){
        val snapshot=local+items()
        val types=setOf("display","emoji","taste","languages","genres","photo","wallpaper","source","hair","hoodie","phones","queue","queueCurrent")
        val limits=mapOf("fade" to 0..12,"quality" to 0..128,"motion" to 0..2,"theme" to palettes.indices,"wall" to 0..2,"size" to 43..96,"intensity" to 0..100)
        val flags=setOf("companion","full","mini","queuePose","scan","history","happy")
        images.execute{
            runCatching{
                if(save){
                    val data=org.json.JSONObject(prefs.all.filterKeys{it!="sleep"&&it!="draft"&&it!="asked"})
                    val index=org.json.JSONObject(prefs.getString("unresolved","{}")!!)
                    snapshot.forEach{if(it.mediaId.startsWith("content:"))index.put(it.mediaId,it.mediaMetadata.title.toString())}
                    data.put("files",index).put("meloVersion",1)
                    contentResolver.openOutputStream(uri,"wt")!!.bufferedWriter().use{it.write(data.toString())}
                }else{
                    val data=org.json.JSONObject(contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()})
                    require(data.optInt("meloVersion")==1)
                    val mapping=mutableMapOf<String,String>()
                    val files=data.optJSONObject("files")?:org.json.JSONObject()
                    val missing=org.json.JSONObject()
                    val library=snapshot.filter{it.mediaId.startsWith("content:")}.distinctBy{it.mediaId}
                    val byName=library.groupBy{it.songTitle().lowercase()}
                    files.keys().forEach{id->
                        val name=files.optString(id).replace(Regex("(?i)\\.(mp3|wav|flac|ogg|opus|m4a|aac)$"),"").lowercase()
                        val hits=byName[name].orEmpty()
                        val match=hits.find{it.mediaId==id}?:hits.singleOrNull()
                        if(match!=null)mapping[id]=match.mediaId else missing.put(id,files.optString(id))
                    }
                    val edit=prefs.edit().putString("unresolved",missing.toString())
                    data.keys().forEach{k->
                        val v=data.get(k)
                        val key=mapping[k.substringAfter(":")]?.let{k.substringBefore(":")+":"+it}?:k
                        when{
                            k in limits->edit.putInt(k,data.getInt(k).coerceIn(limits.getValue(k)))
                            k in flags||k.startsWith("folder:")->edit.putBoolean(k,data.getBoolean(k))
                            k.startsWith("plays:")||k.startsWith("genrePlays:")->edit.putInt(key,data.getInt(k))
                            k.startsWith("recent:")->edit.putLong(key,data.getLong(k))
                            k.startsWith("like:")->{val j=org.json.JSONArray(v.toString());require(j.length()==3);edit.putString(key,j.toString())}
                            k.startsWith("list:")->{
                                val j=org.json.JSONObject(v.toString());val out=org.json.JSONObject()
                                j.keys().forEach{id->out.put(mapping[id]?:id,j.getString(id))}
                                edit.putString(k,out.toString())
                            }
                            k=="queue"||k=="activeQueue"->{
                                val j=org.json.JSONArray(v.toString())
                                edit.putString(k,org.json.JSONArray((0 until j.length()).map{j.getString(it)}.filter{it.startsWith("content:")}.map{mapping[it]?:it}).toString())
                            }
                            k in types->{if(k in listOf("hair","hoodie","phones"))Color.parseColor(v.toString());edit.putString(k,v.toString())}
                        }
                    }
                    edit.apply()
                }
            }.onSuccess{runOnUiThread{toast(if(save)"Backup created" else "Settings and library restored");if(!save&&!isDestroyed){chosen=prefs.getInt("theme",5);go(14);reconnect(org.json.JSONObject(prefs.getString("unresolved","{}")!!))}}}
             .onFailure{runOnUiThread{toast("Could not read or write backup")}}
        }
    }

    private fun time(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000
        return String.format("%d:%02d", seconds / 60, seconds % 60)
    }
    private fun pickAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"; addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 41)
    }


    private fun mediaItem(uri: Uri): MediaItem {
        val title = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "Audio"
        return MediaItem.Builder().setUri(uri).setMediaId(uri.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).build()).build()
    }
    private fun savedUris(): MutableList<String> {
        val json = runCatching { org.json.JSONArray(getPreferences(MODE_PRIVATE).getString("queue", "[]")) }
            .getOrElse { org.json.JSONArray() }
        return (0 until json.length()).map { json.optString(it) }.filter { it.isNotBlank() }.toMutableList()
    }
    private fun restoreQueue(p: MediaController) {
        val list=org.json.JSONArray(prefs.getString("activeQueue","[]"))
        val uris=(0 until list.length()).map{list.getString(it)}.filter{it.startsWith("content:")}.ifEmpty{savedUris().filter{it.startsWith("content:")}}
        images.execute{
            val tracks=uris.mapNotNull{ id->
                runCatching{
                    val uri=Uri.parse(id)
                    contentResolver.openAssetFileDescriptor(uri,"r")?.use{}?:return@runCatching null
                    mediaItem(uri)
                }.getOrNull()
            }
            runOnUiThread{
                if(!isDestroyed&&p.mediaItemCount==0&&tracks.isNotEmpty()){
                    val start=tracks.indexOfFirst{it.mediaId==prefs.getString("queueCurrent",null)}.coerceAtLeast(0)
                    p.setMediaItems(tracks,start,0L)
                    if(tracks[start].mediaId.startsWith("content:"))p.prepare()
                    refresh()
                }
            }
        }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if(requestCode==64){
            if(resultCode!=RESULT_OK||data==null)return
            val batch=data.clipData
            val uris=if(batch==null)listOfNotNull(data.data) else List(batch.itemCount){batch.getItemAt(it).uri}
            worker.execute{
                val edit=clips.edit()
                var failed=0
                uris.distinct().forEach{uri->runCatching{
                    require(uri.scheme=="content")
                    contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}
                    edit.putString(uri.toString(),name?:"Video")
                }.onFailure{failed++}}
                edit.apply()
                runOnUiThread{if(!isDestroyed){if(failed>0)toast("Could not add $failed videos");render()}}
            }
            return
        }
        if(resultCode==RESULT_OK&&data?.data!=null&&requestCode==46){reconnectFolder(data.data!!);return}
        if(resultCode==RESULT_OK&&data?.data!=null&&requestCode in 42..45){
            val uri=data.data!!
            if(requestCode>=44)transfer(uri,requestCode==44)
            else{
                runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                val e=prefs.edit().putString(if(requestCode==42)"photo" else "wallpaper",uri.toString())
                if(requestCode==43)e.putInt("wall",2)
                e.apply();render()
            }
            return
        }
        if (requestCode != 41 || resultCode != RESULT_OK || data == null) return
        val p = player ?: run { Toast.makeText(this, "Player is connecting", Toast.LENGTH_SHORT).show(); return }
        val uris = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        else data.data?.let { uris.add(it) }
        val saved = savedUris()
        val items = mutableListOf<MediaItem>()
        for (uri in uris.distinct()) {
            if (items().any{it.mediaId==uri.toString()}) continue
            val persisted = runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
            if (persisted && uri.toString() !in saved) saved.add(uri.toString())
            items.add(mediaItem(uri))
        }
        getPreferences(MODE_PRIVATE).edit().putString("queue", org.json.JSONArray(saved).toString()).apply()
        if (items.isNotEmpty()) {
            val empty = p.mediaItemCount == 0
            p.addMediaItems(items)
            if (empty) { p.prepare(); p.play() }
        } else Toast.makeText(this, "No new tracks selected", Toast.LENGTH_SHORT).show()
        refresh()
    }
}
