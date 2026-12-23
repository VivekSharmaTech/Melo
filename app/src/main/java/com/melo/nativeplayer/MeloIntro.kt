package com.melo.nativeplayer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.PathParser
import androidx.core.view.doOnPreDraw
import kotlin.math.min
import kotlin.math.sin

/** Trace the same contours as the launcher, then lift the curtain off Home. */
internal class MeloIntro(context: Context) : View(context) {
    private val ink = PathParser.createPathFromPathData(resources.getString(R.string.melo_ink))!!.apply {
        fillType = Path.FillType.EVEN_ODD
    }
    private val glint = PathParser.createPathFromPathData(resources.getString(R.string.melo_glint))!!
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffdbfa28.toInt() }
    private val nib = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 270f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val stroke = PathMeasure(Path().apply {
        moveTo(106f,1080f)
        lineTo(248f,701f)
        cubicTo(361f,401f,540f,504f,430f,777f)
        cubicTo(382f,930f,471f,957f,559f,744f)
        cubicTo(710f,369f,894f,531f,810f,724f)
        cubicTo(746f,936f,1046f,937f,1062f,804f)
        cubicTo(1080f,660f,905f,712f,931f,833f)
    },false)
    private val segment=Path()
    private val mask=Path()
    private var written=0f
    private var spark=0f
    private var timeline:ValueAnimator?=null
    private fun smooth(value:Float):Float {
        val x=value.coerceIn(0f,1f)
        return x*x*(3-2*x)
    }
    fun play(host:FrameLayout, content:View, prepare:()->Unit) {
        setBackgroundColor(0xff121019.toInt())
        isClickable=true
        host.addView(this,-1,-1)
        doOnPreDraw {
            if(!isAttachedToWindow)return@doOnPreDraw
            timeline=ValueAnimator.ofFloat(0f,1f).apply{
                duration=910
                interpolator=LinearInterpolator()
                addUpdateListener { animation->
                    val t=animation.animatedFraction*.69f
                    val phase=(t/.62f).coerceAtMost(1f)
                    written=phase*(1.4f-.4f*phase)
                    spark=smooth((t-.49f)/.17f)
                    invalidate()
                }
                addListener(object:AnimatorListenerAdapter(){
                    override fun onAnimationEnd(animation:Animator){
                        timeline=null
                        if(!isAttachedToWindow)return
                        // Present the completed mark before initializing the heavier screens.
                        postOnAnimation {
                            if(!isAttachedToWindow)return@postOnAnimation
                            prepare()
                            content.translationY=height*.11f
                            content.doOnPreDraw{
                                content.animate().translationY(0f).setDuration(410).start()
                                animate().translationY(-height*.18f).alpha(0f).setDuration(410)
                                    .withEndAction{host.removeView(this@MeloIntro)}.start()
                            }
                        }
                    }
                })
                start()
            }
        }
    }
    override fun onDetachedFromWindow(){
        timeline?.removeAllListeners()
        timeline?.cancel()
        super.onDetachedFromWindow()
    }
    override fun onDraw(canvas:Canvas){
        val scale=min(min(width,height)*.43f,resources.displayMetrics.density*192f)/1175f
        canvas.translate(width*.5f,height*.48f)
        canvas.scale(scale,scale)
        canvas.translate(-615f,-632f)
        canvas.save()
        if(written<1f){
            segment.rewind()
            mask.rewind()
            stroke.getSegment(0f,stroke.length*written,segment,true)
            nib.getFillPath(segment,mask)
            canvas.clipPath(mask)
        }
        canvas.drawPath(ink,fill)
        canvas.restore()
        if(spark>0f){
            val size=spark+.24f*sin(Math.PI*spark).toFloat()
            canvas.rotate((spark-1)*38f,271f,385f)
            canvas.scale(size,size,271f,385f)
            canvas.drawPath(glint,fill)
        }
    }
}
