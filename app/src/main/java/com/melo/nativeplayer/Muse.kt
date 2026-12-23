package com.melo.nativeplayer

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

class Muse(context: Context, private val mode: String, private val playing: () -> Boolean,
           private val progress: () -> Float, preview:Map<String,String> = emptyMap()) : View(context) {
    private val prefs = context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)
    private val hair = preview["hair"] ?: prefs.getString("hair","#211D32")!!
    private val hoodie = preview["hoodie"] ?: prefs.getString("hoodie","#84E2CA")!!
    private val phones = preview["phones"] ?: prefs.getString("phones","#FF843D")!!
    var intensity = prefs.getInt("intensity", when(prefs.getInt("motion",1)){0->0;2->100;else->70})
        set(value){field=value;invalidate()}
    private val atlas = art(context, hair, hoodie, phones)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val rays = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color=Color.rgb(211,247,37); strokeWidth=17f; strokeCap=Paint.Cap.ROUND
    }
    private val smile = Rect(128,0,720,500)
    private val open = Rect(128,510,720,1010)
    private val faceBox=RectF(0f,0f,592f,500f)
    private val seat = Rect(814,0,1474,1024)
    private val sittingBox=RectF(0f,0f,660f,1024f)
    // The source sheet includes a second sleeve under the raised elbow. Follow
    // the outline of the hoodie so the same mask works for all outfit colours.
    private val spareSleeve=Path().apply{
        moveTo(814f,515f)
        lineTo(972f,515f)
        cubicTo(978f,523f,986f,535f,1003f,536f)
        cubicTo(989f,553f,989f,569f,998f,588f)
        cubicTo(985f,610f,995f,630f,1011f,636f)
        quadTo(1014f,656f,1026f,674f)
        lineTo(1026f,685f)
        lineTo(814f,685f)
        close()
        offset(-seat.left.toFloat(),0f)
    }
    // Keep the headphone hand attached to the head as it nods. The wrist
    // meets the stationary cuff at the pivot, with no second face underneath.
    private val head=Path().apply{
        moveTo(0f,0f);lineTo(660f,0f);lineTo(660f,435f);lineTo(438f,435f)
        lineTo(411f,374f);lineTo(389f,375f);lineTo(357f,373f)
        lineTo(274f,368f);lineTo(236f,380f)
        quadTo(216f,371f,190f,382f)
        lineTo(171f,402f);lineTo(143f,420f);lineTo(0f,420f);close()
    }
    private val rightCalf=Path().apply{
        moveTo(393f,695f);lineTo(660f,695f);lineTo(660f,933f);lineTo(424f,933f);close()
    }
    private val leftCalf=Path().apply{
        moveTo(274f,698f);lineTo(390f,698f);lineTo(396f,1024f);lineTo(220f,1024f);close()
    }
    private fun seated(c:Canvas) {
        val k=min(height/1040f,width/760f)
        c.save()
        c.translate(width*.5f-k*330,0f);c.scale(k,k)
        val a=sin(phase*0.83f)
        c.clipOutPath(spareSleeve)
        fun leg(shape:Path,x:Float,y:Float,angle:Float) {
            c.save()
            c.rotate(angle,x,y)
            c.clipPath(shape)
            c.drawBitmap(atlas,seat,sittingBox,paint)
            c.restore()
        }
        leg(leftCalf,340f,707f,a*9)
        leg(rightCalf,471f,695f,-a*7)
        c.save()
        c.clipRect(0,0,660,708)
        c.translate(0f,-5f)
        c.clipOutPath(head)
        c.translate(0f,5f)
        c.drawBitmap(atlas,seat,sittingBox,paint)
        c.restore()
        c.save()
        c.rotate(a*1.35f,207f,378f)
        c.clipPath(head)
        c.drawBitmap(atlas,seat,sittingBox,paint)
        c.restore()
        c.drawLine(575f,180f,625f,125f,rays)
        c.drawLine(596f,209f,670f,185f,rays)
        c.restore()
    }
    private fun peek(c:Canvas) {
        val k=min(height/530f,width/683f)
        val bounce=sin(phase*.85f)
        val hide=510f*((cos(phase*.21f+3)-.86f)/.14f).coerceIn(0f,1f)
        val frame=if(prefs.getBoolean("happy",true)||phase%12f>9.5f)smile else open
        c.save()
        c.translate(width-k*665,height-k*(493-hide))
        c.scale(k,k)
        // Shoulders anchor the pose. The face, hands and accents follow separate beats.
        c.save()
        c.clipRect(0,408,592,500)
        c.drawBitmap(atlas,frame,faceBox,paint)
        c.restore()
        c.save()
        c.rotate(3.5f*bounce,309f,414f)
        c.translate(0f,-6f*abs(bounce))
        c.clipRect(0,0,592,429)
        c.drawBitmap(atlas,frame,faceBox,paint)
        c.restore()
        for(x in intArrayOf(190,386)){
            c.save()
            c.translate(0f,-max(0f,if(x==190)bounce else -bounce)*9)
            c.clipRect(x,428,x+104,499)
            c.drawBitmap(atlas,frame,faceBox,paint)
            c.restore()
        }
        c.translate(5*bounce,-9*abs(bounce))
        c.drawLine(470f,66f,491f,5f,rays)
        c.drawLine(517f,82f,570f,28f,rays)
        c.drawLine(548f,118f,607f,93f,rays)
        c.restore()
    }
    companion object {
        private var lastPalette=""
        private var sheet:Bitmap?=null
        fun warm(context:Context){
            val p=context.getSharedPreferences("MainActivity",Context.MODE_PRIVATE)
            art(context,p.getString("hair","#211D32")!!,p.getString("hoodie","#84E2CA")!!,p.getString("phones","#FF843D")!!)
        }
        @Synchronized private fun art(context:Context,hair:String,hoodie:String,phones:String):Bitmap {
            val palette=hair+hoodie+phones
            if(palette==lastPalette)sheet?.let{return it}
            val src=BitmapFactory.decodeResource(context.resources,R.drawable.muse_atlas)
            lastPalette=palette
            if(palette=="#211D32#84E2CA#FF843D"){sheet=src;return src}
            val colors=listOf(hair,hoodie,phones).map{Color.parseColor(it)}
            val pixels=IntArray(src.width*src.height)
            src.getPixels(pixels,0,src.width,0,0,src.width,src.height)
            for(i in pixels.indices){
                val argb=pixels[i]
                if(Color.alpha(argb)==0)continue
                val r=Color.red(argb);val g=Color.green(argb);val b=Color.blue(argb)
                val value=when{
                    hair!="#211D32" && b>r && r>g && b<136 && i/src.width%510<419 -> colors[0] to (b/106f)
                    hoodie!="#84E2CA" && g>r+8 && g>b && g>50 -> colors[1] to (g/195f)
                    phones!="#FF843D" && r>166 && g<r*.75 && b<g-14 -> colors[2] to (r/246f)
                    else->continue
                }
                fun tone(v:Int)=(v*value.second).toInt().coerceIn(0,255)
                pixels[i]=Color.argb(Color.alpha(argb),tone(Color.red(value.first)),tone(Color.green(value.first)),tone(Color.blue(value.first)))
            }
            return Bitmap.createBitmap(pixels,src.width,src.height,Bitmap.Config.ARGB_8888).also{sheet=it}
        }
    }
    private val walker by lazy { PixelMuse(hair,hoodie,phones) }
    private var phase=0f
    private var last=0L
    override fun onDraw(canvas:Canvas) {
        val now=android.os.SystemClock.uptimeMillis()
        if (playing() && android.animation.ValueAnimator.areAnimatorsEnabled() && intensity>0){
            phase+=min(50L,now-last)*.006f*intensity/70f
            postInvalidateOnAnimation()
        }
        last=now
        when{
            mode=="mini"->seated(canvas)
            mode=="pixel"->walker.draw(canvas,width,height,phase)
            else->peek(canvas)
        }
    }
}
