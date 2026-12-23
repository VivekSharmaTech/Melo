package com.melo.nativeplayer

import android.content.Context
import android.graphics.*
import android.widget.FrameLayout
import android.widget.ImageView

/** A sharp cover and a progressively blurred copy blend into the page colour. */
internal class FadingCover(context:Context, initial:Bitmap, private val base:Int,
                          private val compact:Boolean=false):FrameLayout(context){
    val sharp=ImageView(context)
    val soft=ImageView(context)
    private val shade=Paint()
    init{
        for(layer in listOf(sharp,soft)){
            layer.scaleType=ImageView.ScaleType.CENTER_CROP
            addView(layer,-1,-1)
        }
        setCover(initial)
    }
    fun setCover(art:Bitmap){
        sharp.setImageBitmap(art)
        soft.setImageBitmap(art)
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        super.onSizeChanged(w,h,oldw,oldh)
        if(w==0||h==0)return
        val strength=resources.displayMetrics.density*(if(compact)14f else 10f)
        val blur=RenderEffect.createBlurEffect(strength,strength,Shader.TileMode.CLAMP)
        val mask=LinearGradient(0f,0f,0f,h.toFloat(),intArrayOf(
            if(compact)0x77000000 else 0x36000000,0x00000000,0x00000000,Color.BLACK),
            floatArrayOf(0f,.26f,if(compact).37f else .64f,.94f),Shader.TileMode.CLAMP)
        soft.setRenderEffect(RenderEffect.createBlendModeEffect(blur,
            RenderEffect.createShaderEffect(mask),BlendMode.DST_IN))
        shade.shader=LinearGradient(0f,0f,0f,h.toFloat(),
            intArrayOf(0x87090A13.toInt(),0x40090912,0x0C080910,0x43090910,
                if(compact)0x77090912 else 0xA0090912.toInt(),
                (base and 0x00ffffff) or 0xEA000000.toInt(),base),
            if(compact)floatArrayOf(0f,.22f,.45f,.53f,.63f,.90f,1f)
            else floatArrayOf(0f,.21f,.46f,.60f,.81f,.965f,1f),Shader.TileMode.CLAMP)
    }
    override fun dispatchDraw(canvas:Canvas){
        super.dispatchDraw(canvas)
        canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),shade)
    }
}

/** The activity rebuilds its views on player updates. Keep the dissolve clock
 * outside those views, including when playback starts just after a seek. */
internal class CoverDissolve {
    private var current:Bitmap?=null
    private var previous:Bitmap?=null
    private var progress=1f
    private var animation:android.animation.ValueAnimator?=null
    private var targets=emptyList<java.lang.ref.WeakReference<ImageView>>()
    private var song=""
    private var revision=0

    fun bind(id:String, vararg layers:ImageView, load:((Bitmap)->Unit)->Unit) {
        val token=++revision
        targets=layers.map{java.lang.ref.WeakReference(it)}
        fun display(){
            val next=current?:return
            val old=previous
            for(layer in layers){
                if(old==null || progress>=1f) {
                    layer.setImageBitmap(next)
                    continue
                }
                layer.setImageDrawable(object:android.graphics.drawable.Drawable(){
                    private val paint=Paint(Paint.FILTER_BITMAP_FLAG)
                    private val rect=RectF()
                    private fun drawImage(canvas:Canvas,image:Bitmap,alpha:Int) {
                        val scale=maxOf(bounds.width()/image.width.toFloat(),bounds.height()/image.height.toFloat())
                        val dx=image.width*scale/2
                        val dy=image.height*scale/2
                        val x=bounds.exactCenterX()
                        val y=bounds.exactCenterY()
                        rect.set(x-dx,y-dy,x+dx,y+dy)
                        paint.alpha=alpha
                        canvas.drawBitmap(image,null,rect,paint)
                    }
                    override fun draw(canvas:Canvas){
                        val t=if(this@CoverDissolve.current===next)progress else 1f
                        if(t<1f)drawImage(canvas,old,255)
                        drawImage(canvas,next,(255*t).toInt().coerceIn(0,255))
                        if(t<1f&&animation==null)start()
                    }
                    override fun setAlpha(alpha:Int){}
                    override fun setColorFilter(filter:ColorFilter?){paint.colorFilter=filter}
                    @Deprecated("Deprecated in Android")
                    override fun getOpacity()=PixelFormat.TRANSLUCENT
                })
            }
        }
        display()
        load { bitmap->
            if(token==revision){
                if(song!=id || current==null){
                    animation?.cancel()
                    animation=null
                    previous=if(android.animation.ValueAnimator.areAnimatorsEnabled()&&bitmap!==current)current else null
                    current=bitmap
                    song=id
                    progress=if(previous==null)1f else 0f
                }
                display()
            }
        }
    }
    private fun start(){
        val animator=android.animation.ValueAnimator.ofFloat(0f,1f)
        animation=animator
        animator.duration=360
        animator.addUpdateListener{
            progress=it.animatedValue as Float
            targets.forEach{layer->layer.get()?.invalidate()}
            if(progress>=1f){
                previous=null
                targets.forEach{layer->layer.get()?.setImageBitmap(current)}
                targets=emptyList()
            }
        }
        animator.start()
    }
}
