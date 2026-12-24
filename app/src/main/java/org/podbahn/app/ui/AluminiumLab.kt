package org.podbahn.app.ui

import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import org.podbahn.app.R
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.ui.text.TextStyle
import kotlinx.coroutines.launch
import kotlin.math.*

private val albums = listOf("Relay", "Glasshouse", "Night Service", "Road Sessions", "Low Sun", "Meridian", "Telemetry")
private val artists = listOf("Radio Coast","Arden","Night Transit","Signal Archive","Mae Field","August Blue","Line Eight")
private val songs = listOf("Static","Botanica","Midnight Junction","Northbound","Late Summer","Pacific","Return Path")
private val blue = Brush.verticalGradient(listOf(Color(0xff79b9ff),Color(0xff206fd1),Color(0xff114996)))
private val dark = Color(0xff101114)

// Original miniature sleeve prints. All drawing happens once per album.
private fun sleeve(i:Int): ImageBitmap {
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

@Composable
private fun Tab(label:String,tag:String,active:Boolean=false,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Box(Modifier.height(58.dp).widthIn(min=76.dp).testTag(tag)
        .semantics { selected=active }.clickable(interactionSource=source,indication=null,role=Role.Tab,onClick=action)
        .padding(horizontal=2.dp,vertical=10.dp)
        .background(if(active || pressed) Brush.verticalGradient(listOf(Color.Black,Color(0xff303133)))
            else Brush.verticalGradient(listOf(Color.Transparent,Color.Transparent)),RoundedCornerShape(7.dp))
        .padding(horizontal=17.dp),contentAlignment=Alignment.Center) {
        Text(label,color=if(active || pressed) Color.White else Color(0xffbcbdbf),fontSize=17.sp,
            style=androidx.compose.material3.LocalTextStyle.current.copy(shadow=Shadow(Color.Black,androidx.compose.ui.geometry.Offset(0f,1f),1f)),
            fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun RowScope.Transport(label:String,tag:String,primary:Boolean=false,action:()->Unit) {
    val source=remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(Modifier.weight(1f).height(92.dp).testTag(tag)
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
fun AluminiumLab(exit:()->Unit) {
    ProvideTextStyle(TextStyle(fontFamily=FontFamily(Font(R.font.arimo)),letterSpacing=(-0.25).sp)) {
        AluminiumContent(exit)
    }
}

@Composable
private fun AluminiumContent(exit:()->Unit) {
    val covers=remember { albums.indices.map(::sleeve) }
    val pager=rememberPagerState(initialPage=3,pageCount={albums.size})
    val scope=rememberCoroutineScope()
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableIntStateOf(3) }
    var track by rememberSaveable { mutableIntStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(false) }
    var seconds by rememberSaveable { mutableIntStateOf(42) }
    LaunchedEffect(playing) {
        while(playing) { kotlinx.coroutines.delay(1000); seconds++; if(seconds>=216) playing=false }
    }
    fun select(i:Int) { if(selected!=i) { selected=i;track=0;seconds=0;playing=false } }
    fun play(i:Int) { track=i;seconds=0;playing=true;mode=1 }
    BackHandler { if(mode==0) exit() else mode=0 }
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        if(mode!=0) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xff303033),Color(0xff121214))))
                .padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                Tab("‹  Albums","lab-0") {
                    scope.launch { pager.scrollToPage(selected) }
                    mode=0
                }
                Spacer(Modifier.weight(1f))
                Text(if(mode==1) "Now Playing" else "Album Index",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White)
                Spacer(Modifier.weight(1f))
                Tab(if(mode==1) "Track list" else "Player","lab-switch") { mode=if(mode==1) 2 else 1 }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(Brush.verticalGradient(listOf(if(mode==0) Color.Black else Color(0xff212224),Color.Black)))) {
            val w=maxWidth
            val h=maxHeight
            if(mode==0) {
                val side=minOf(h*0.70f,w*0.405f)
                HorizontalPager(state=pager,pageSize=PageSize.Fixed(side),contentPadding=PaddingValues(horizontal=(w-side)/2),
                    modifier=Modifier.fillMaxSize().testTag("shelf")) { i ->
                    Box(Modifier.fillMaxSize().testTag("sleeve-"+i).clickable(onClickLabel=albums[i]) {
                        if(i==pager.currentPage) { select(i);mode=2 }
                        else scope.launch { pager.animateScrollToPage(i) }
                    })
                }
                Canvas(Modifier.fillMaxSize()) {
                    val pos=pager.currentPage+pager.currentPageOffsetFraction
                    val edge=side.toPx()
                    val mid=size.width/2
                    val y=size.height*0.403f
                    val canvas=drawContext.canvas.nativeCanvas
                    val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val source=floatArrayOf(0f,0f,512f,0f,512f,512f,0f,512f)
                    // Project the far sleeves first. Outer edges are closer to the viewer.
                    for(i in covers.indices.sortedByDescending { abs(it-pos) }) {
                        val offset=i-pos
                        val t=abs(offset).coerceAtMost(1f)
                        val x=mid+sign(offset)*edge*(0.65f*t+0.215f*max(0f,abs(offset)-1f))
                        val half=edge*(0.5f-0.29f*t)
                        val left=edge*(0.5f-0.12f*t-0.09f*sign(offset)*t)
                        val right=edge*(0.5f-0.12f*t+0.09f*sign(offset)*t)
                        fun project(mirror:Boolean) {
                            val yl=y+left
                            val yr=y+right
                            val dest=if(mirror) floatArrayOf(x-half,yl+2*left,x+half,yr+2*right,x+half,yr,x-half,yl)
                                else floatArrayOf(x-half,y-left,x+half,y-right,x+half,yr,x-half,yl)
                            val matrix=android.graphics.Matrix()
                            matrix.setPolyToPoly(source,0,dest,0,4)
                            // Occlude the rear reflections before blending with the floor.
                            if(mirror) {
                                paint.color=android.graphics.Color.BLACK
                                canvas.drawPath(android.graphics.Path().apply {
                                    moveTo(dest[0],dest[1])
                                    for(k in 2..6 step 2) lineTo(dest[k],dest[k+1])
                                    close()
                                },paint)
                                paint.alpha=142
                            } else paint.alpha=255
                            canvas.drawBitmap(covers[i].asAndroidBitmap(),matrix,paint)
                        }
                        project(true)
                        project(false)
                    }
                    // Let the mirror continue through the caption to the bottom edge.
                    val floor=y+edge*0.5f
                    drawRect(Brush.verticalGradient(0f to Color.Transparent,0.6f to Color.Black.copy(alpha=0.49f),
                        1f to Color.Black,startY=floor,endY=size.height))
                }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal=14.dp,vertical=8.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Tab("‹  Demo","lab-exit",action=exit)
                    Spacer(Modifier.weight(1f))
                    Tab("Player  ›","lab-player") { mode=1 }
                }
                Column(Modifier.align(Alignment.BottomCenter).padding(bottom=16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(albums[pager.currentPage],color=Color.White,fontSize=26.sp,letterSpacing=(-0.45).sp,fontWeight=FontWeight.Bold,modifier=Modifier.testTag("shelf-title"))
                    Text(artists[pager.currentPage],color=Color(0xffbbbbbd),fontSize=18.sp)
                }
            } else if(mode==1) {
                Row(Modifier.fillMaxSize().padding(24.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(30.dp)) {
                    Image(covers[selected],albums[selected],Modifier.size(minOf(w*0.40f,h-52.dp)).drawBehind {
                        for (i in 7 downTo 1) {
                            val spread=i.dp.toPx()
                            drawRect(Color(0x0e000000),androidx.compose.ui.geometry.Offset(-spread,4.dp.toPx()-spread),
                                androidx.compose.ui.geometry.Size(size.width+2*spread,size.height+2*spread))
                        }
                    }.clickable { mode=2 })
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(artists[selected],fontSize=20.sp,color=Color(0xffb9babc),fontWeight=FontWeight.Medium)
                            Text(if(track==0) songs[selected] else "After Hours",fontSize=34.sp,
                                letterSpacing=(-0.8).sp,color=Color.White,fontWeight=FontWeight.Bold,
                                style=androidx.compose.material3.LocalTextStyle.current.copy(shadow=Shadow(Color.Black,androidx.compose.ui.geometry.Offset(0f,2f),2f)))
                            Text(albums[selected],fontSize=19.sp,color=Color(0xffb9babc))
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text("%d:%02d".format(seconds/60,seconds%60),color=Color.LightGray)
                            Canvas(Modifier.weight(1f).height(24.dp)) {
                                val m=size.height/2
                                val r=8.dp.toPx()
                                val x=r+(size.width-2*r)*seconds/216f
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
                            Text("−%d:%02d".format((216-seconds)/60,(216-seconds)%60),color=Color.LightGray)
                        }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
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
                            .border(1.dp,Color.Black,RoundedCornerShape(9.dp)),verticalAlignment=Alignment.CenterVertically) {
                            Transport("Previous","lab-prev") { play(1-track) }
                            Seam()
                            Transport(if(playing) "Pause" else "Play","lab-play",true) { if(seconds>=216) seconds=0;playing=!playing }
                            Seam()
                            Transport("Next","lab-next") { play(1-track) }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1.1f).fillMaxHeight().background(Color(0xffedf0f3)).verticalScroll(rememberScrollState())) {
                        albums.forEachIndexed { i,name ->
                            Row(Modifier.fillMaxWidth().height(78.dp).background(if(i==selected) blue else Brush.verticalGradient(listOf(Color.White,Color(0xffe2e6eb))))
                                .testTag("index-"+i).clickable { select(i) }.padding(8.dp),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                                Image(covers[i],null,Modifier.size(60.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name,color=if(i==selected) Color.White else dark,fontSize=20.sp,fontWeight=FontWeight.Medium)
                                    Text(artists[i],color=if(i==selected) Color.White else Color.DarkGray,fontSize=15.sp)
                                }
                                Text("›",fontSize=30.sp,color=if(i==selected) Color.White else dark)
                            }
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        Image(covers[selected],albums[selected],Modifier.size(minOf(236.dp,h*0.48f)))
                        Text(albums[selected],fontSize=22.sp,color=Color.White,fontWeight=FontWeight.Medium)
                        listOf(songs[selected],"After Hours").forEachIndexed { i,title ->
                            Row(Modifier.fillMaxWidth().height(64.dp).testTag("song-"+i).clickable { play(i) }
                                .padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                                Text("0"+(i+1),color=Color.Gray,fontSize=15.sp,modifier=Modifier.width(44.dp))
                                Text(title,color=Color.White,fontSize=19.sp,modifier=Modifier.weight(1f))
                                MediaGlyph("play",Color.LightGray,Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
