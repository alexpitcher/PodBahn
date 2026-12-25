package org.podbahn.app.ui

import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import kotlin.math.*

private val songs = listOf("Static","Botanica","Midnight Junction","Northbound","Late Summer","Pacific","Return Path")

@Composable
fun AluminiumLab(exit:()->Unit) {
    val covers=remember { albums.indices.map { sleeve(it) } }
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
            Row(Modifier.fillMaxWidth().background(BarMetal)
                .padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
                AluTab("‹  Albums","lab-0") {
                    scope.launch { pager.scrollToPage(selected) }
                    mode=0
                }
                Spacer(Modifier.weight(1f))
                Text(if(mode==1) "Now Playing" else "Album Index",fontSize=20.sp,fontWeight=FontWeight.Bold,color=Color.White)
                Spacer(Modifier.weight(1f))
                AluTab(if(mode==1) "Track list" else "Player","lab-switch") { mode=if(mode==1) 2 else 1 }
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
                    AluTab("‹  Demo","lab-exit",action=exit)
                    Spacer(Modifier.weight(1f))
                    AluTab("Player  ›","lab-player") { mode=1 }
                }
                Column(Modifier.align(Alignment.BottomCenter).padding(bottom=16.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(albums[pager.currentPage],color=Color.White,fontSize=26.sp,letterSpacing=(-0.45).sp,fontWeight=FontWeight.Bold,modifier=Modifier.testTag("shelf-title"))
                    Text(artists[pager.currentPage],color=Color(0xffbbbbbd),fontSize=18.sp)
                }
            } else if(mode==1) {
                Row(Modifier.fillMaxSize().padding(24.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(30.dp)) {
                    Image(covers[selected],albums[selected],Modifier.size(minOf(w*0.40f,h-52.dp)).sleeveShadow().clickable { mode=2 })
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(4.dp)) {
                            Text(artists[selected],fontSize=20.sp,color=Color(0xffb9babc),fontWeight=FontWeight.Medium)
                            Text(if(track==0) songs[selected] else "After Hours",fontSize=34.sp,
                                letterSpacing=(-0.8).sp,color=Color.White,fontWeight=FontWeight.Bold,
                                style=titleShadow())
                            Text(albums[selected],fontSize=19.sp,color=Color(0xffb9babc))
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            Text("%d:%02d".format(seconds/60,seconds%60),color=Color.LightGray)
                            Groove(seconds/216f,Modifier.weight(1f))
                            Text("−%d:%02d".format((216-seconds)/60,(216-seconds)%60),color=Color.LightGray)
                        }
                        TransportPanel(playing,"lab-prev","lab-play","lab-next",{ play(1-track) },
                            { if(seconds>=216) seconds=0;playing=!playing },{ play(1-track) })
                    }
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1.1f).fillMaxHeight().background(IndexPaper).verticalScroll(rememberScrollState())) {
                        albums.forEachIndexed { i,name ->
                            Row(Modifier.fillMaxWidth().height(78.dp).background(if(i==selected) SelectedBlue else IndexRow)
                                .testTag("index-"+i).clickable { select(i) }.padding(8.dp),verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                                Image(covers[i],null,Modifier.size(60.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name,color=if(i==selected) Color.White else IndexInk,fontSize=20.sp,fontWeight=FontWeight.Medium)
                                    Text(artists[i],color=if(i==selected) Color.White else Color.DarkGray,fontSize=15.sp)
                                }
                                Text("›",fontSize=30.sp,color=if(i==selected) Color.White else IndexInk)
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
