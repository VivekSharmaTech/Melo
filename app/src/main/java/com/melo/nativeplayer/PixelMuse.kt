package com.melo.nativeplayer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.*

/**
 * Hand-pixelled side profile. Each row is one pixel tall. The walk uses eight
 * separate contact, passing and lift poses, composited from back to front.
 */
internal class PixelMuse(hair: String, outfit: String, headphones: String) {
    private val ink = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val bounds = Rect()
    private val frames = arrayOfNulls<Bitmap>(16)
    private val inks = IntArray(128)
    private val width = 48
    private val height = 67

    init {
        fun register(key: Char, hex:String) { inks[key.code] = Color.parseColor(hex) }
        fun ramp(chars:String, chosen:String, original:String, colors:List<String>) {
            val base=Color.parseColor(chosen)
            chars.forEachIndexed { i,ch ->
                val factor = i.toFloat()/(chars.length-1)
                fun channel(v:Int)=(v*(.38f+.62f*min(1f,factor*1.5f))+
                    (255-v)*max(0f,factor-.66f)*1.1f).roundToInt()
                inks[ch.code]=if(chosen==original)Color.parseColor(colors[i])
                    else Color.rgb(channel(Color.red(base)),channel(Color.green(base)),channel(Color.blue(base)))
            }
        }
        register('#',"#0C0811");register('k',"#201724")
        ramp("dhHsS",hair,"#211D32",listOf("#302735","#403448","#504157","#655269","#897084"))
        ramp("tmau",outfit,"#84E2CA",listOf("#4A6363","#71938B","#A5CAB2","#D0E7C2"))
        ramp("nroy",headphones,"#FF843D",listOf("#813721","#BE5429","#F87939","#FFB572"))
        register('V',"#3A3042");register('P',"#514454");register('L',"#6D586F")
        register('R',"#967988");register('l',"#CEADB0");register('w',"#FFF6E7")
        register('i',"#FEE3D6");register('b',"#EFA591");register('f',"#FFD1B8")
        register('p',"#EF897F");register('e',"#9C7366");register('x',"#DEFC34")
        register('j',"#78CEBB");register('z',"#499F98")
        register('O',"#FF792C");register('Y',"#FFAE5D");register('N',"#B84822")
    }

    private val profile = arrayOf(
        "                    ########",
        "                  ##wwwwwwiw##",
        "                ##wiwwwii#######",
        "               #wwwwiil#dHHsHHHH#",
        "            ###wwwiiid#hHsssHHhHd#",
        "          ##dH#wwiiii#hHSSHHhHHHjH#",
        "         #hHsH#wwiil#HHsHHHHHhHHjjh#",
        "         #HssH#iiil#HHHHxxHxxHHHhjjh#",
        "         #HsHh#ooo#hHsSHHxxxhHHsHhjj#",
        "      #  #HHhh#yyor#HsHHHHxHHHHhHhjjz#",
        "      ####HHhh#oorn#HHHHHxxxhHhHHhhjj#",
        "     #SHHsHHh#wwii#hHHhhxxHxxHh#HHhjj#",
        "     #HsHhHsh#wwii#HHhhHHhhHHhdb#HHhjz#",
        "     #H#hhHsh#wlkl#HHHHhHsHhh#bf#hHhjj#",
        "      ##HHHsh#wlk#khdhHhhHHh#iff#hHhjj#",
        "       #HHHh#wwwwww#dhHhhHhd#fff#hhhjj#",
        "   #  #hHsh#wyoooyiw#dHhhhd###ff#hhdjz#",
        "   ###hHHhh#wooooooiw#hHhd#kw#bfb#hkz#",
        "  #sHHHHHh#woyoywoooi#hHhkfw#L#ff#kk#",
        "  #sHHhHHh#wowowowooi#hHh#ii#L#ff#",
        "  #shdhHHh#wowooorori#hHhkfi#e#fffi#",
        "  #dh#hHHd#wooooooorl#HHhdiffifffff#",
        "   ##hHhhhd#ioooooril#hHHhbfpbpffff#",
        "     #Hhdhhk#lffiii#dhHHh#bfffffff#",
        "     #hdk#ddd######ddHHHh#fffffff#",
        "      #dk#dddhhhdd##hHhhh#bffff##",
        "       ## #kkkkd## #dhhhdk#####",
        "           ####    #####"
    )
    private val torso=arrayOf(
        "         #######",
        "      ###aauuuua##",
        "   ###maaaaamuutaa#",
        " ##maaaammamtmaamt#",
        "#uaaaamaaaatmauuua#",
        "#aaaaaamaatmaaauua#",
        " #mmmaaamtmaaauaaa#",
        "  #tmmam#taaaaaaam#",
        "   #tmt#mmaaaamatm#",
        "    ###maaaaaaataam#",
        "     #maaaauaaamaam#",
        "    #maaaaaaaamtaa#",
        "    #aaaaaaamtmaat#",
        "   #uaaaaamtmaaaam#",
        "   #mmaaaaaaammmmt#",
        "    #ttmmaaaaaaaat#",
        "    #PVL##ttttmmt#",
        "    #PVLLLRLL####",
        "   #PLRLPPLLLVPL#",
        "   #VPLRRRLLPLRL#",
        "    ##VPLL##RPP#",
        "       ###  ###"
    )
    private val forward=arrayOf(
        "  ###",
        " #uuu###",
        "#auuaaaa### #",
        "#auaaaaauua#mf#",
        "#aaaaaaaama#uif#",
        "#maaaaaaama#uif#",
        " #maaaaamma#mf#",
        "  #tmaaaaam###",
        "    ###tt##",
        "       ##"
    )
    private val back=arrayOf(
        "         ####",
        "       ##mmmm#",
        "      #mmmmmm#",
        "     #mmmmmmmt#",
        "   ##mmmtmmmt#",
        "  #btmmmmmmm#",
        " #ffbtmmmmmt#",
        " #bfbbttmmt#",
        "  #bb#t###",
        "   ##"
    )
    private val toeUp=arrayOf(
        "    ###",
        "   #YYO#  ####",
        "  #ONiwO##iiww#",
        " #OONYwOiiwwww#",
        " #ONNOOOOwwww#",
        " #NOOOOwwwii#",
        "  #YOiwww###",
        "   #www##",
        "   #wi#",
        "    ##"
    )
    private val heelUp=arrayOf(
        "    ##",
        "   #OO##",
        "  #OOYYO##",
        " #wOYOOON#",
        "#iwOOww##",
        "#iwNOYi#",
        " #wwOOO#",
        "  #wwOww#",
        "   #wwwww#",
        "   #iwwwi#",
        "    #####"
    )
    private val planted=arrayOf(
        "  #####",
        " #OOiOO#",
        " #ONiwOO##",
        " #ONOOwwOO##",
        " #OOOOOOOOiw#",
        " #wwwwwwwwww#",
        "  ##########"
    )
    private val curled=arrayOf(
        "    ####",
        "   #wwOO#",
        "   #wOOYO#",
        "  #wONOOO#",
        "  #wOOww#",
        " #wNOYi#",
        " #wwOOO#",
        " #iwwww#",
        "  #####"
    )
    // Coordinates are measured at the knee and ankle, with both feet on
    // the same baseline on contact. Shoes tilt as the heel lifts.
    private data class Pose(val knee:Int,val shin:Int,val ankle:Int,val foot:Int,val shoe:Int)
    private val legs=arrayOf(
        Pose(30,51,34,57,0),Pose(28,52,29,58,1),
        Pose(24,52,23,58,1),Pose(20,50,17,57,1),
        Pose(17,50,12,55,2),Pose(19,52,12,51,3),
        Pose(26,49,20,53,3),Pose(31,49,29,55,0)
    )
    private val bob=intArrayOf(0,1,0,-1,0,1,0,-1)

    private fun frame(phase:Int,blink:Boolean):Bitmap {
        val key=phase+(if(blink)8 else 0)
        frames[key]?.let{return it}
        val px=IntArray(width*height)
        fun put(x:Int,y:Int,id:Char){
            if(x in 0 until width&&y in 0 until height)px[y*width+x]=inks[id.code]
        }
        fun stamp(shape:Array<String>,x:Int,y:Int){
            shape.forEachIndexed{j,row->row.forEachIndexed{i,id->
                if(id!=' ')put(x+i,y+j,id)
            }}
        }
        val lift=bob[phase]
        fun leg(step:Int,far:Boolean){
            val pose=legs[step]
            val hip=if(far)22 else 24
            val top=44+lift
            for(y in top..pose.foot){
                val centre=if(y<pose.shin)
                    hip+(pose.knee-hip)*(y-top).toFloat()/(pose.shin-top)
                    else pose.knee+(pose.ankle-pose.knee)*(y-pose.shin).toFloat()/(pose.foot-pose.shin)
                val x=centre.roundToInt()
                val size=if(y<=pose.shin)4 else 3
                for(i in -size..size)put(x+i,y,when{
                    abs(i)==size->'#'
                    i< -1->'V'
                    i>=2&&!far->'L'
                    else->'P'
                })
            }
            when(pose.shoe){
                0->stamp(toeUp,pose.ankle-5,pose.foot-2)
                1->stamp(planted,pose.ankle-4,pose.foot-1)
                2->stamp(heelUp,pose.ankle-6,pose.foot-2)
                else->stamp(curled,pose.ankle-5,pose.foot-2)
            }
        }
        leg((phase+4)%8,true)
        leg(phase,false)
        // Behind the hood the far sleeve is in counterphase with the near knee.
        val swing=abs(phase%4-2)
        stamp(back,6+4*(2-swing),33+lift+2*(2-swing))
        stamp(torso,12,26+lift)
        if(swing==2)stamp(forward,24,32+lift)
        else {
            val extension=if(swing==0)0 else 4
            for(y in 0..11){
                val x=25+y*extension/10
                for(dx in -4..4)put(x+dx,y+31+lift,when{
                    abs(dx)==4||y==11->'#'
                    y==10->'f'
                    y==9||dx< -2->'t'
                    dx<0->'m'
                    dx==3->'u'
                    else->'a'
                })
            }
        }
        stamp(profile,1,1+lift)
        if(blink){
            for(y in 18..21)for(x in 29..32)put(1+x,1+lift+y,if(y==20)'#' else 'f')
        }
        return Bitmap.createBitmap(px,width,height,Bitmap.Config.ARGB_8888).also{frames[key]=it}
    }

    fun draw(canvas:Canvas,widthPx:Int,heightPx:Int,phase:Float){
        val stride=(phase*1.47f).toInt()%8
        val bitmap=frame(stride,phase%26f>25.22f)
        val h=heightPx
        val w=h*width/height
        val travel=(widthPx-w).coerceAtLeast(0)
        val x=travel/2
        bounds.set(x,heightPx-h,x+w,heightPx)
        canvas.drawBitmap(bitmap,null,bounds,ink)
    }
}
