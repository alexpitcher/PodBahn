package org.podbahn.app.ui

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.podbahn.app.R
import kotlin.math.*

// Shared aluminium parts. Every screen, including the design lab, draws with these.

internal val BarMetal = Brush.verticalGradient(listOf(Color(0xff303033),Color(0xff121214)))
internal val BodyMetal = Brush.verticalGradient(listOf(Color(0xff212224),Color.Black))
internal val SelectedBlue = Brush.verticalGradient(listOf(Color(0xff79b9ff),Color(0xff206fd1),Color(0xff114996)))
internal val IndexRow = Brush.verticalGradient(listOf(Color.White,Color(0xffe2e6eb)))
internal val IndexPaper = Color(0xffedf0f3)
internal val IndexInk = Color(0xff101114)
internal val Caption = Color(0xffb9babc)

internal val albums = listOf("Relay", "Glasshouse", "Night Service", "Road Sessions", "Low Sun", "Meridian", "Telemetry")
internal val artists = listOf("Radio Coast","Arden","Night Transit","Signal Archive","Mae Field","August Blue","Line Eight")

// Original miniature sleeve prints. All drawing happens once per album.
private fun drawSleeve(i:Int): ImageBitmap {
    val bitmap=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888)
    val c=android.graphics.Canvas(bitmap)
    val p=Paint(Paint.ANTI_ALIAS_FLAG)
    val sky=listOf(0xffc04536,0xff195d52,0xff190e43,0xff11344d,0xfff4a452,0xffbdd6d7,0xff332540)[i].toInt()
    val horizon=listOf(0xfff3c699,0xffd8eab4,0xffec3971,0xffeca175,0xffca4231,0xff2a6796,0xffd897a7)[i].toInt()
    p.shader=LinearGradient(0f,0f,0f,395f,sky,horizon,Shader.TileMode.CLAMP)
    c.drawPaint(p)
    p.shader=null
    p.color=0xffffe6ad.toInt()
    c.drawCircle(320f,243f,if(i==4) 150f else 65f,p)
    val rng=kotlin.random.Random(i+79)
    for(layer in 0..4) {
        p.color=android.graphics.Color.rgb(20+8*(4-layer),30+10*(4-layer),42+12*(4-layer))
        val path=android.graphics.Path()
        path.moveTo(0f,512f)
        for(x in 0..530 step 11) {
            val y=276+layer*33+sin(x/68.0+layer+i)*32+rng.nextInt(15)
            if(i==2 || i==6) {
                val top=y.toFloat()-rng.nextInt(115)
                path.lineTo(x.toFloat(),top); path.lineTo(x+11f,top)
            } else path.lineTo(x.toFloat(),y.toFloat())
        }
        path.lineTo(530f,512f); path.close(); c.drawPath(path,p)
    }
    if(i==3) {
        val road=android.graphics.Path()
        road.moveTo(253f,331f);road.lineTo(259f,331f);road.lineTo(446f,512f);road.lineTo(66f,512f);road.close()
        p.color=0xff0b131c.toInt();c.drawPath(road,p)
        p.color=0xffffcc89.toInt()
        for(y in listOf(350,365,390,435,505)) c.drawRect(254f,y.toFloat(),258f,y+(y-330)*0.22f,p)
    }
    if(i==1 || i==5 || i==0) {
        p.color=0x99fff1cd.toInt();p.style=Paint.Style.STROKE;p.strokeWidth=3f
        for(j in 1..10) c.drawCircle(187f,289f,j*20f,p)
        p.style=Paint.Style.FILL
    }
    p.color=0xfffcf5e4.toInt()
    p.typeface=Typeface.create("sans-serif-condensed",Typeface.BOLD)
    p.textSize=if(albums[i].length>10) 54f else 66f
    c.drawText(albums[i].uppercase(java.util.Locale.ROOT),22f,80f,p)
    p.textSize=19f;p.letterSpacing=0.23f
    c.drawText(artists[i].uppercase(java.util.Locale.ROOT),26f,116f,p)
    return bitmap.asImageBitmap()
}

private val sleeves = arrayOfNulls<ImageBitmap>(albums.size)
/** Drawn once per process. Call from composition only. */
internal fun sleeve(i:Int): ImageBitmap = sleeves[i] ?: drawSleeve(i).also { sleeves[i]=it }

@Composable
internal fun titleShadow(y:Float=2f): TextStyle =
    LocalTextStyle.current.copy(shadow=Shadow(Color.Black,androidx.compose.ui.geometry.Offset(0f,y),y))

internal fun Modifier.sleeveShadow() = this.drawBehind {
                    for (i in 7 downTo 1) {
                        val spread=i.dp.toPx()
                        drawRect(Color(0x0e000000),androidx.compose.ui.geometry.Offset(-spread,4.dp.toPx()-spread),
                            androidx.compose.ui.geometry.Size(size.width+2*spread,size.height+2*spread))
                    }
                }

/** Synthetic sleeves for the demo library. Artwork from a real iPod must replace this lookup. */
@Composable
internal fun AlbumArt(album:String,modifier:Modifier,description:String?=null) {
    val i=albums.indexOf(album)
    if(i>=0) Image(sleeve(i),description,modifier)
    else Box(modifier.background(BarMetal),contentAlignment=Alignment.Center) {
        Image(painterResource(R.drawable.ic_podbahn),description,Modifier.fillMaxSize(0.5f))
    }
}

@Composable
internal fun AluTab(label:String,tag:String,active:Boolean=false,modifier:Modifier=Modifier,height:Dp=58.dp,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(modifier.height(height).widthIn(min=76.dp).testTag(tag)
        .semantics { selected=active }.clickable(interactionSource=source,indication=null,role=Role.Tab,onClick=action)
        .padding(horizontal=2.dp,vertical=10.dp)
        .background(if(active || pressed) Brush.verticalGradient(listOf(Color.Black,Color(0xff303133)))
            else Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent)),RoundedCornerShape(7.dp))
        .padding(horizontal=17.dp),contentAlignment=Alignment.Center) {
        Text(label,color=if(active || pressed) Color.White else Color(0xffbcbdbf),fontSize=17.sp,maxLines=1,
            style=titleShadow(1f),fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
internal fun AluButton(label:String,modifier:Modifier=Modifier,primary:Boolean=false,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val shape=RoundedCornerShape(9.dp)
    Box(modifier.heightIn(min=60.dp).clip(shape)
        .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=action)
        .then(if(primary) Modifier.background(SelectedBlue) else Modifier.machined())
        .background(if(down) Color(0x55000000) else Color.Transparent)
        .border(1.dp,Color.Black,shape).padding(horizontal=16.dp,vertical=8.dp),contentAlignment=Alignment.Center) {
        Text(label,color=Color.White,fontSize=17.sp,fontWeight=FontWeight.Bold,style=titleShadow(1f))
    }
}

/** Brushed graphite face with a lit top edge. */
internal fun Modifier.machined() = this
    .background(Brush.verticalGradient(0f to Color(0xff535456),0.025f to Color(0xff343537),
        0.5f to Color(0xff202123),1f to Color(0xff111214)))
    .drawWithCache {
        val random=kotlin.random.Random(37)
        val grain=List((size.height*2).toInt()) {
            androidx.compose.ui.geometry.Offset(random.nextFloat()*size.width,random.nextFloat()*size.height)
        }
        onDrawBehind {
            grain.forEachIndexed { i,pt ->
                drawLine(if(i%2==0) Color(0x08ffffff) else Color(0x16000000),pt,
                    pt.copy(x=pt.x+size.width*0.21f),1f)
            }
            drawLine(Color(0x55ffffff),androidx.compose.ui.geometry.Offset(0f,1.dp.toPx()),
                androidx.compose.ui.geometry.Offset(size.width,1.dp.toPx()),1f)
        }
    }

@Composable
internal fun TransportKey(label:String,tag:String,modifier:Modifier,primary:Boolean=false,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(modifier.testTag(tag)
        .semantics { contentDescription=label }
        .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=action)
        .background(if(down) Color(0x88000000) else Color.Transparent),contentAlignment=Alignment.Center) {
        Canvas(Modifier.size(if(primary) 46.dp else 40.dp).offset(y=if(down) 2.dp else 0.dp)) {
            val u=size.minDimension
            val shape=Path()
            fun triangle(x:Float,width:Float) {
                shape.moveTo(x*u,0.19f*u)
                shape.lineTo((x+width)*u,0.5f*u)
                shape.lineTo(x*u,0.81f*u)
                shape.close()
            }
            when(label) {
                "Pause" -> for(x in listOf(0.23f,0.58f))
                    shape.addRect(androidx.compose.ui.geometry.Rect(x*u,0.16f*u,(x+0.19f)*u,0.84f*u))
                "Play" -> triangle(0.25f,0.59f)
                "Previous" -> { triangle(0.96f,-0.46f);triangle(0.5f,-0.46f) }
                else -> { triangle(0.04f,0.46f);triangle(0.5f,0.46f) }
            }
            translate(top=if(down) -1.dp.toPx() else 2.dp.toPx()) { drawPath(shape,Color.Black) }
            drawPath(shape,Brush.verticalGradient(if(down) listOf(Color.Gray,Color.LightGray)
                else listOf(Color.White,Color(0xffe5e6e8),Color(0xffa2a4a8),Color(0xffd1d2d4))))
        }
    }
}

@Composable
private fun Seam() {
    Box(Modifier.width(1.dp).height(92.dp).background(Color.Black))
    Box(Modifier.width(1.dp).height(92.dp).background(Color(0x22ffffff)))
}

@Composable
internal fun TransportPanel(playing:Boolean,previousTag:String,toggleTag:String,nextTag:String,
                            onPrevious:()->Unit,onToggle:()->Unit,onNext:()->Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).machined()
        .border(1.dp,Color.Black,RoundedCornerShape(9.dp)),verticalAlignment=Alignment.CenterVertically) {
        val key=Modifier.weight(1f).height(92.dp)
        TransportKey("Previous",previousTag,key,action=onPrevious)
        Seam()
        TransportKey(if(playing) "Pause" else "Play",toggleTag,key,true,onToggle)
        Seam()
        TransportKey("Next",nextTag,key,action=onNext)
    }
}

/** Status only. Seeking is not wired to any command. */
@Composable
internal fun Groove(fraction:Float,modifier:Modifier) {
    Canvas(modifier.height(24.dp)) {
        val m=size.height/2
        val r=8.dp.toPx()
        val x=r+(size.width-2*r)*fraction
        val start=androidx.compose.ui.geometry.Offset(0f,m)
        val end=androidx.compose.ui.geometry.Offset(size.width,m)
        drawLine(Color(0xff494a4d),start.copy(y=m+1.dp.toPx()),end.copy(y=m+1.dp.toPx()),8.dp.toPx(),StrokeCap.Round)
        drawLine(Color.Black,start,end,8.dp.toPx(),StrokeCap.Round)
        drawLine(Color(0xff919497),start,end.copy(x=x),5.dp.toPx(),StrokeCap.Round)
        drawCircle(Color.Black,r+1.dp.toPx(),androidx.compose.ui.geometry.Offset(x,m+1.dp.toPx()))
        val hub=androidx.compose.ui.geometry.Offset(x,m)
        drawCircle(Brush.sweepGradient(listOf(Color.White,Color.Gray,Color.White,Color.LightGray,
            Color.White,Color.Gray,Color.White),center=hub),r,hub)
        drawCircle(Color.White.copy(alpha=0.52f),r,hub,style=androidx.compose.ui.graphics.drawscope.Stroke(1f))
    }
}
