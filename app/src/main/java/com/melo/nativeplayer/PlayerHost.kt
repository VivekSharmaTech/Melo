package com.melo.nativeplayer

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.core.view.doOnPreDraw

/** Retain only the two live views that participate in a player transition. */
internal class PlayerHost(context:Context): FrameLayout(context) {
    private var running:ValueAnimator?=null
    private var pending:View?=null
    private var generation=0
    private val ease=PathInterpolator(.22f,.75f,.22f,1f)
    private fun depth(page:Int)=when(page){2->1;10->2;12->3;else->0}

    fun show(next:View,from:Int,to:Int){
        // A library rescan can finish halfway through navigation. Apply its
        // updated view after the slide instead of cutting the animation short.
        if(from==to&&running!=null){
            pending=next
            return
        }
        pending=null
        val version=++generation
        running?.end()
        val old=getChildAt(childCount-1)
        val start=depth(from)
        val end=depth(to)
        val unrelated=if(start==0)from else to
        if(old==null||!old.isLaidOut||from==to||!ValueAnimator.areAnimatorsEnabled()){
            removeAllViews()
            addView(next)
            return
        }
        while(childCount>1)removeViewAt(0)
        if(start==end||(minOf(start,end)==0&&unrelated !in listOf(0,1,3,11,13))){
            val tabs=setOf(0,1,3,4)
            val tabChange=from in tabs&&to in tabs
            val forward=if(tabChange)to>from else to !in tabs&&!(from==6&&to==5)
            val direction=if(forward)1f else -1f
            val distance=width*(if(tabChange).12f else .25f)*direction
            addView(next)
            next.translationX=distance
            next.alpha=0f
            next.doOnPreDraw{
                if(generation!=version)return@doOnPreDraw
                running=ValueAnimator.ofFloat(0f,1f).apply{
                    duration=if(tabChange)240L else 300L
                    interpolator=ease
                    addUpdateListener{
                        val t=it.animatedValue as Float
                        next.translationX=distance*(1f-t)
                        next.alpha=t
                        old.translationX=-distance*.55f*t
                        old.alpha=1f-.55f*t
                    }
                    addListener(object:AnimatorListenerAdapter(){
                        override fun onAnimationEnd(animation:Animator){complete(old,next)}
                    })
                    start()
                }
            }
            return
        }
        val opening=end>start
        val upper=if(opening)next else old
        val lower=if(opening)old else next
        val mini=minOf(start,end)==0
        val queue=maxOf(start,end)==3
        addView(next,if(opening)1 else 0)
        next.doOnPreDraw {
            if(version!=generation)return@doOnPreDraw
            val bounds=Rect()
            val bar=lower.findViewWithTag<View>("mini-bar")
            val anchored=mini&&bar!=null&&bar.isLaidOut
            if(anchored){
                bar.getDrawingRect(bounds)
                offsetDescendantRectToMyCoords(bar,bounds)
            }
            val density=resources.displayMetrics.density
            val clip=Rect()
            var radius=0f
            upper.outlineProvider=object:ViewOutlineProvider(){
                override fun getOutline(view:View,outline:Outline){outline.setRoundRect(clip,radius)}
            }
            upper.clipToOutline=true
            val panel=upper.findViewWithTag<View>("queue-list")
            val controls=upper.findViewWithTag<View>("transport")
            val deck=upper.findViewWithTag<View>("vinyl")
            fun drawStep(t:Float){
                val rest=1-t
                val lift=if(anchored)bounds.top.toFloat() else height*(if(queue).27f else .19f)
                upper.translationY=lift*rest
                val x=if(anchored)(bounds.left*rest).toInt() else 0
                val bottom=if(anchored)(height*t+bounds.height()*rest).toInt() else height
                clip.set(x,0,width-x,bottom)
                radius=rest*density*(if(anchored)19 else 28)
                upper.invalidateOutline()
                upper.alpha=if(anchored)(t*3f).coerceAtMost(1f) else t
                lower.alpha=1f-t*.32f
                lower.translationY=-density*22*t
                panel?.translationY=density*88*rest
                controls?.translationY=density*48*rest
                deck?.scaleX=1f-rest*.18f
                deck?.scaleY=1f-rest*.18f
            }
            drawStep(if(opening)0f else 1f)
            running=ValueAnimator.ofFloat(0f,1f).apply{
                duration=when{!opening->270L;mini->410L;queue->370L;else->345L}
                interpolator=ease
                addUpdateListener{
                    val progress=it.animatedValue as Float
                    drawStep(if(opening)progress else 1f-progress)
                }
                addListener(object:AnimatorListenerAdapter(){
                    override fun onAnimationEnd(animation:Animator){
                        complete(old,next)
                    }
                })
                start()
            }
        }
    }

    private fun complete(old:View,next:View){
        removeView(old)
        next.alpha=1f
        next.translationX=0f
        next.translationY=0f
        next.clipToOutline=false
        next.outlineProvider=ViewOutlineProvider.BACKGROUND
        running=null
        pending?.let{
            pending=null
            removeView(next)
            addView(it)
            it.requestApplyInsets()
        }
    }
}
