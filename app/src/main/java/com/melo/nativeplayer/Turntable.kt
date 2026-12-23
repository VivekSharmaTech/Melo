package com.melo.nativeplayer

import android.content.Context
import android.graphics.*
import android.view.View
import android.os.SystemClock
import kotlin.math.*

/** The mechanical deck stays stationary while the song's own label turns. */
class Turntable(context: Context, var cover: Bitmap, light: Boolean, private val clock: ()->Long): View(context) {
    companion object {
        private var sheet:Bitmap?=null
    }
    private val plate=sheet ?: BitmapFactory.decodeResource(resources,R.drawable.platter).also{sheet=it}
    private val origin=if(light)0 else plate.width/2
    private val area=Rect(origin+2,2,origin+885,885)
    private val bounds=RectF(2f,2f,885f,885f)
    private val source=Rect()
    private val label=RectF(281f,287f,595f,601f)
    private val cutout=Path().apply{addOval(label,Path.Direction.CW)}
    private val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val edge=if(light)0xfff4e9e7.toInt() else 0xff1e1e20.toInt()
    private val top=LinearGradient(0f,0f,0f,68f,edge,edge and 0xffffff,Shader.TileMode.CLAMP)
    private val bottom=LinearGradient(0f,825f,0f,885f,edge and 0xffffff,edge,Shader.TileMode.CLAMP)
    var running=false
        set(value){field=value; invalidate()}
    override fun onDraw(c: Canvas){
        val k=min(width/864f,height/810f)
        c.translate(width/2f-k*438f,height/2f-k*444f)
        c.scale(k,k)
        c.drawBitmap(plate,area,bounds,p)
        p.shader=top
        c.drawRect(2f,2f,885f,69f,p)
        p.shader=bottom
        c.drawRect(2f,824f,885f,885f,p)
        p.shader=null
        val side=min(cover.width,cover.height)
        source.set((cover.width-side)/2,(cover.height-side)/2,(cover.width+side)/2,(cover.height+side)/2)
        c.save()
        c.clipPath(cutout)
        if(android.animation.ValueAnimator.areAnimatorsEnabled()) {
            c.rotate((clock()%20000)*.018f,438f,444f)
            if(running)postInvalidateOnAnimation()
        }
        c.drawBitmap(cover,source,label,p)
        c.restore()
        p.color=0xfff9eae2.toInt();c.drawCircle(438f,444f,6f,p)
        p.color=0xff241920.toInt();c.drawCircle(438f,444f,2.7f,p)
        p.color=Color.WHITE
    }
}

class Glyph(context:Context, var name:String, var tint:Int): View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND; strokeWidth=1.76f
    }
    override fun onDraw(canvas:Canvas) {
        if(name=="Spotify"||name=="YouTube"){
            drawProvider(canvas);return
        }
        val k=min(width,height)*(if(name=="Player").465f else .55f)/24f
        canvas.translate(width/2-12*k,height/2-12*k);canvas.scale(k,k)
        paint.color=tint
        paint.style=if(name in listOf("Play","Pause","Previous","Next","Liked")) Paint.Style.FILL else Paint.Style.STROKE
        val d=when(name){
            "Play" -> "M6 3L21 12L6 21Z"
            "Pause" -> "M5 4Q5 2 7 2H9Q11 2 11 4V20Q11 22 9 22H7Q5 22 5 20Z M14 4Q14 2 16 2H18Q20 2 20 4V20Q20 22 18 22H16Q14 22 14 20Z"
            "Previous" -> "M4 4H7V20H4Z M20 4L7 12L20 20Z"
            "Next" -> "M20 4H17V20H20Z M4 4L17 12L4 20Z"
            "Like","Liked" -> "M12 21L4 13C-3 5 7 0 12 7C17 0 27 5 20 13Z"
            "Shuffle" -> "M3 6H6C11 6 13 18 18 18H22M19 15L22 18L19 21M3 18H5Q8 18 10 14M14 9Q16 6 18 6H22M19 3L22 6L19 9"
            "Repeat","One" -> "M3 11V9Q3 5 7 5H20L17 2M20 5L17 8M21 13V15Q21 19 17 19H4L7 22M4 19L7 16"+if(name=="One") "M10 11L12 9V15" else ""
            "Volume" -> "M2 9H6L12 4V20L6 15H2Z M16 9Q19 12 16 15M19 5Q25 12 19 19"
            "Home" -> "M3 10L12 3L21 10V21H15V14H9V21H3Z"
            "Library" -> "M3 4V20M8 4V20M13 5L19 4L22 19L16 20Z"
            "Player" -> "M4 9V15M9 3V21M15 6V18M20 9V15"
            "Settings" -> "M9 2H15L16 5L19 5L22 10L20 12L22 15L19 20L16 19L15 22H9L8 19L5 20L2 15L4 12L2 10L5 5L8 5Z M16 12A4 4 0 1 1 8 12A4 4 0 1 1 16 12"
            "Search" -> "M17 17L22 22M18 10A8 8 0 1 1 2 10A8 8 0 1 1 18 10"
            "Explore" -> "M21.5 12A9.5 9.5 0 1 1 2.5 12A9.5 9.5 0 1 1 21.5 12M16 8L13.6 13.6L8 16L10.4 10.4Z"
            "Back" -> "M4 8L12 16L20 8"
            "Queue" -> "M2 5H22M2 11H21M2 17H11 M16 15L21 18L16 21Z"
            "Arrow" -> "M9 4L17 12L9 20"
            "Up" -> "M5 16L12 9L19 16"
            "Left" -> "M16 4L8 12L16 20"
            "Camera" -> "M2 7H7L9 4H15L17 7H22V20H2Z M16 13A4 4 0 1 1 8 13A4 4 0 1 1 16 13"
            "Filter" -> "M2 6H12M17 6H22M17 6A2.5 2.5 0 1 1 12 6A2.5 2.5 0 1 1 17 6M2 17H6M11 17H22M11 17A2.5 2.5 0 1 1 6 17A2.5 2.5 0 1 1 11 17"
            "Artist" -> "M2 15V11A10 10 0 0 1 22 11V15M2 13H6V20H4Q2 20 2 18ZM22 13H18V20H20Q22 20 22 18Z"
            "Folder" -> "M2 6Q2 4 4 4H10L13 7H20Q22 7 22 9V18Q22 20 20 20H4Q2 20 2 18Z"
            "Photo" -> "M4 3H20Q22 3 22 5V19Q22 21 20 21H4Q2 21 2 19V5Q2 3 4 3M2 17L9 11L13 15L16 12L22 18M17 8A1.5 1.5 0 1 1 14 8A1.5 1.5 0 1 1 17 8"
            "Moon" -> "M21 14A9.5 9.5 0 0 1 10 2A10 10 0 1 0 21 14Z"
            "Timer" -> "M21 14A9 9 0 1 1 3 14A9 9 0 1 1 21 14M12 14L16 10M9 1H15"
            "Download" -> "M6 19A5 5 0 0 1 5 9A7 7 0 0 1 19 10A4.5 4.5 0 0 1 18 19M12 10V21M8 17L12 21L16 17"
            "Cloud" -> "M6 19A5 5 0 0 1 5 9A7 7 0 0 1 19 10A4.5 4.5 0 0 1 18 19M12 21V11M8 15L12 11L16 15"
            "Privacy" -> "M12 2L21 6V12Q20 19 12 22Q4 19 3 12V6ZM8 12L11 15L16 9"
            "Scan" -> "M3 11A9 9 0 0 1 19 6L21 8M21 3V8H16M21 13A9 9 0 0 1 5 18L3 16M3 21V16H8"
            "Plugins" -> "M3 4H9A3 3 0 1 1 15 4H20V10A3 3 0 1 1 20 16V21H14A3 3 0 1 0 8 21H3V16A3 3 0 1 0 3 10Z"
            "Dots" -> "M12 4V5M12 11V12M12 18V19"
            "Music" -> "M2 5H14M2 10H12M2 15H8M18 17V4L22 6M18 17A4 3 0 1 1 10 17A4 3 0 1 1 18 17"
            "Grip" -> "M3 8H21M3 14H21"
            "Clear" -> "M6 6L18 18M18 6L6 18"
            "Offline" -> "M2 2L22 22M2 8Q5 5 8 6M12 5Q18 4 22 8M5 12Q9 9 11 10M9 16Q12 14 15 16M12 20V20.5"
            "Info" -> "M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12M12 11V17M12 7V7.5"
            "Add" -> "M12 4V20M4 12H20"
            else -> "M4 12H5M12 12H13M20 12H21"
        }
        canvas.drawPath(androidx.core.graphics.PathParser.createPathFromPathData(d)!!,paint)
    }
    private fun drawProvider(c:Canvas){
        val k=min(width,height)/52f
        c.scale(k,k)
        paint.style=Paint.Style.FILL
        if(name=="YouTube"){
            paint.color=0xffff1212.toInt()
            c.drawRoundRect(2f,10f,50f,42f,8f,8f,paint)
            paint.color=Color.WHITE
            c.drawPath(androidx.core.graphics.PathParser.createPathFromPathData("M21 18L35 26L21 34Z")!!,paint)
        }else{
            paint.color=0xff1ed760.toInt()
            c.drawCircle(26f,26f,23f,paint)
            paint.color=Color.BLACK
            paint.style=Paint.Style.STROKE
            repeat(3){i->
                paint.strokeWidth=4f-i*.55f
                val y=19f+i*7
                c.drawPath(Path().apply{moveTo(11f+i*1.6f,y);quadTo(27f,y-5+i,41f-i*2f,y+3)},paint)
            }
        }
    }
}
