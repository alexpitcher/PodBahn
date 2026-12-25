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
/** The one look for "you are here" on metal. */
internal val RaisedFace = Brush.verticalGradient(listOf(Color(0xff4c4e54),Color(0xff33343a)))
internal val SelectedBlue = Brush.verticalGradient(listOf(Color(0xff2874d4),Color(0xff17539f)))
internal val IndexRow = Brush.verticalGradient(listOf(Color(0xff1c1d20),Color(0xff191a1d)))
internal val IndexPaper = Color(0xff121315)
internal val IndexInk = Color(0xfff1f2f4)
internal val Caption = Color(0xffb9babc)
internal val IndexDetail = Color(0xffa4a8af)
internal val IndexRule = Color(0xff2b2d31)
internal val ProgressBlue = Color(0xff4f9bf0)

/** A one-pixel seam where two metal surfaces meet. */
internal fun Modifier.seam(top:Boolean=false, color:Color=Color.Black) = drawWithContent {
    drawContent()
    drawRect(color,androidx.compose.ui.geometry.Offset(0f,if(top) 0f else size.height-1f),
        androidx.compose.ui.geometry.Size(size.width,1f))
}

internal enum class Way { LEFT, RIGHT }

@Composable
internal fun Chevron(way:Way,color:Color,modifier:Modifier=Modifier) {
    Canvas(modifier.size(10.dp,18.dp)) {
        val tip=if(way==Way.RIGHT) size.width else 0f
        val tail=size.width-tip
        val stroke=2.5.dp.toPx()
        val middle=androidx.compose.ui.geometry.Offset(tip,size.height/2)
        drawLine(color,androidx.compose.ui.geometry.Offset(tail,0f),middle,stroke,StrokeCap.Round)
        drawLine(color,middle,androidx.compose.ui.geometry.Offset(tail,size.height),stroke,StrokeCap.Round)
    }
}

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
    val shape=RoundedCornerShape(6.dp)
    if(i>=0) Image(sleeve(i),description,modifier.clip(shape).border(1.dp,Color(0x1fffffff),shape))
    else Box(modifier.clip(shape).background(BarMetal),contentAlignment=Alignment.Center) {
        Image(painterResource(R.drawable.ic_podbahn),description,Modifier.fillMaxSize(0.5f))
    }
}

@Composable
internal fun AluTab(label:String,tag:String,active:Boolean=false,modifier:Modifier=Modifier,height:Dp=58.dp,textSize:TextUnit=17.sp,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(modifier.height(height).widthIn(min=76.dp).testTag(tag)
        .semantics { selected=active }.clickable(interactionSource=source,indication=null,role=Role.Tab,onClick=action)
        .padding(horizontal=2.dp,vertical=10.dp)
        .background(if(active || pressed) RaisedFace
            else Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent)),RoundedCornerShape(7.dp))
        .padding(horizontal=17.dp),contentAlignment=Alignment.Center) {
        Text(label,color=if(active || pressed) Color.White else Color(0xffbcbdbf),fontSize=textSize,maxLines=1,
            style=titleShadow(1f),fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
    }
}

/** One segment of a recessed switch. The touch area is taller than the drawn track. */
@Composable
internal fun Segment(label:String,tag:String,active:Boolean,first:Boolean,last:Boolean,modifier:Modifier=Modifier,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val start=if(first) 12.dp else 0.dp
    val end=if(last) 12.dp else 0.dp
    Box(modifier.height(76.dp).widthIn(min=136.dp).testTag(tag)
        .semantics { selected=active }.clickable(interactionSource=source,indication=null,role=Role.Tab,onClick=action)
        .padding(vertical=12.dp)
        .background(Color(0xff08080a),RoundedCornerShape(start,end,end,start))
        .padding(start=if(first) 4.dp else 0.dp,end=if(last) 4.dp else 0.dp,top=4.dp,bottom=4.dp),
        contentAlignment=Alignment.Center) {
        if(active || pressed) Box(Modifier.matchParentSize()
            .background(RaisedFace,RoundedCornerShape(9.dp)))
        Text(label,Modifier.padding(horizontal=14.dp),color=if(active || pressed) Color.White else Color(0xffa9abb0),
            fontSize=17.sp,maxLines=1,fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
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
    .background(Brush.verticalGradient(listOf(Color(0xff2e2f33),Color(0xff1a1b1e))))
    .drawBehind {
        drawLine(Color(0x33ffffff),androidx.compose.ui.geometry.Offset(0f,1.dp.toPx()),
            androidx.compose.ui.geometry.Offset(size.width,1.dp.toPx()),1f)
    }

@Composable
internal fun TransportKey(label:String,tag:String,modifier:Modifier,primary:Boolean=false,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(modifier.testTag(tag)
        .semantics { contentDescription=label }
        .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=action)
        .background(if(down) Color(0x88000000) else Color.Transparent),contentAlignment=Alignment.Center) {
        Canvas(Modifier.size(if(primary) 44.dp else 36.dp).offset(y=if(down) 1.dp else 0.dp)) {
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
            translate(top=1.dp.toPx()) { drawPath(shape,Color(0x99000000)) }
            drawPath(shape,Brush.verticalGradient(if(down) listOf(Color(0xff9a9ca0),Color(0xffc4c6c9))
                else listOf(Color.White,Color(0xffcfd1d5))))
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

/** Status only. Seeking is not wired to any command, so there is no handle. */
@Composable
internal fun Groove(fraction:Float,modifier:Modifier) {
    Canvas(modifier.height(24.dp)) {
        val thick=6.dp.toPx()
        val round=androidx.compose.ui.geometry.CornerRadius(thick/2)
        val top=androidx.compose.ui.geometry.Offset(0f,(size.height-thick)/2)
        drawRoundRect(Color(0x26ffffff),top.copy(y=top.y+1f),androidx.compose.ui.geometry.Size(size.width,thick),round)
        drawRoundRect(Color(0xff050506),top,androidx.compose.ui.geometry.Size(size.width,thick),round)
        if(fraction>0f) drawRoundRect(ProgressBlue,top,
            androidx.compose.ui.geometry.Size((size.width*fraction).coerceAtLeast(thick),thick),round)
    }
}
