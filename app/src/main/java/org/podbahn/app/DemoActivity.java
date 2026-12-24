package org.podbahn.app;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;

/** Offline UI preview with synthetic iAP replies, deliberately no real USB/audio. */
public final class DemoActivity extends Activity {
    private static final int BG=0xff141516,PANEL=0xff242628,AMBER=0xffe7a05a,WHITE=0xfff1f1f1,MUTED=0xffb8bdc0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PlayerSession session;
    private TextView title,artist,album,time,playing,position;
    private Button toggle;
    private ProgressBar progress;
    private LinearLayout tracks;
    private final Runnable tick=new Runnable(){@Override public void run(){refresh();handler.postDelayed(this,1000);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        DemoTransport device=new DemoTransport(SystemClock::elapsedRealtime);
        // Synthetic report sizes for preview only, not assumptions about hardware.
        HidFraming hid=new HidFraming(new HidFraming.Definition(1,6),new HidFraming.Definition(2,10));
        session=new PlayerSession(frame->hid.decode(hid.encode(device.exchange(hid.decode(hid.encode(frame))))));
        build(); refresh();
    }
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(tick);handler.post(tick);}
    @Override protected void onPause(){handler.removeCallbacks(tick);super.onPause();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int c,int radius){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextColor(color);t.setTextSize(size);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private Button button(String s,View.OnClickListener action){
        Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(WHITE);b.setTextSize(15);
        b.setMinHeight(dp(48));b.setBackground(shape(PANEL,8));b.setOnClickListener(action);return b;
    }
    private void gap(LinearLayout l,int h){l.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private void action(int command){try{session.control(command);refresh();}catch(Exception e){playing.setText("Simulator error");}}
    private void build(){
        boolean wide=getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root=col();root.setBackgroundColor(BG);root.setPadding(dp(20),dp(12),dp(20),dp(12));
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(dp(20)+i.getSystemWindowInsetLeft(),dp(12)+i.getSystemWindowInsetTop(),dp(20)+i.getSystemWindowInsetRight(),dp(12)+i.getSystemWindowInsetBottom());return i;});
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand=col();brand.addView(text("PodBahn",26,AMBER,true));brand.addView(text("DEMO · NO AUDIO",11,MUTED,true));
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(button("USB diagnostics",v->finish()),new LinearLayout.LayoutParams(-2,dp(48)));
        root.addView(header);gap(root,12);
        LinearLayout content=new LinearLayout(this);content.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        LinearLayout player=col();player.setPadding(dp(16),dp(14),dp(16),dp(14));player.setBackground(shape(0xff1d1f20,10));
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView art=new android.widget.ImageView(this);art.setImageResource(R.drawable.ic_podbahn);art.setContentDescription(null);
        art.setBackground(shape(0xff35312a,10));art.setPadding(dp(12),dp(12),dp(12),dp(12));
        top.addView(art,new LinearLayout.LayoutParams(dp(wide?104:78),dp(wide?104:78)));
        LinearLayout info=col();info.setPadding(dp(14),0,0,0);
        position=text("NOW PLAYING",12,AMBER,true);info.addView(position);
        title=text("",wide?29:24,WHITE,true);title.setMaxLines(2);info.addView(title);
        artist=text("",17,MUTED,false);info.addView(artist);album=text("",14,MUTED,false);info.addView(album);
        top.addView(info,new LinearLayout.LayoutParams(0,-2,1));player.addView(top);
        gap(player,12);playing=text("",13,AMBER,true);player.addView(playing);
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);progress.setProgressTintList(android.content.res.ColorStateList.valueOf(AMBER));
        player.addView(progress,new LinearLayout.LayoutParams(-1,dp(12)));
        time=text("",13,MUTED,false);player.addView(time);gap(player,8);
        LinearLayout controls=new LinearLayout(this);
        Button prev=button("Previous",v->action(Iap.PREVIOUS));toggle=button("Play",v->action(Iap.TOGGLE));Button next=button("Next",v->action(Iap.NEXT));
        toggle.setBackground(shape(AMBER,8));toggle.setTextColor(BG);
        for(Button b:new Button[]{prev,toggle,next}){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(52),1);p.setMargins(dp(3),0,dp(3),0);controls.addView(b,p);}
        player.addView(controls);
        ScrollView playerScroll=new ScrollView(this);playerScroll.setFillViewport(true);playerScroll.addView(player);
        LinearLayout.LayoutParams a=wide?new LinearLayout.LayoutParams(0,-1,3):new LinearLayout.LayoutParams(-1,0,3);if(wide)a.rightMargin=dp(12);else a.bottomMargin=dp(12);
        content.addView(playerScroll,a);
        LinearLayout queue=col();queue.setPadding(dp(12),dp(8),dp(12),dp(8));queue.setBackground(shape(0xff1d1f20,10));queue.addView(text("Demo library",19,WHITE,true));gap(queue,6);
        ScrollView scroll=new ScrollView(this);tracks=col();scroll.addView(tracks);queue.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        for(int n=0;n<DemoTransport.TITLES.length;n++){final int i=n;Button b=button(DemoTransport.TITLES[n],v->{try{session.jump(i);refresh();}catch(Exception e){playing.setText("Simulator error");}});b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);b.setPadding(dp(12),0,dp(8),0);tracks.addView(b,new LinearLayout.LayoutParams(-1,dp(48)));gap(tracks,4);}
        content.addView(queue,wide?new LinearLayout.LayoutParams(0,-1,2):new LinearLayout.LayoutParams(-1,0,2));
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
    }
    private String time(long ms){return String.format(Locale.ROOT,"%d:%02d",ms/60000,(ms/1000)%60);}
    private void refresh(){
        try{
            PlayerSession.Snapshot s=session.refresh();title.setText(s.title);artist.setText(s.artist);album.setText(s.album);
            position.setText("NOW PLAYING · "+(s.index+1)+" / "+DemoTransport.TITLES.length);
            playing.setText(s.playing?"PLAYING (SIMULATED)":"PAUSED");toggle.setText(s.playing?"Pause":"Play");
            progress.setProgress(s.durationMs==0?0:(int)(1000*s.elapsedMs/s.durationMs));time.setText(time(s.elapsedMs)+"  /  "+time(s.durationMs));
            for(int i=0;i<DemoTransport.TITLES.length;i++){
                Button b=(Button)tracks.getChildAt(i*2);b.setTextColor(s.index==i?AMBER:WHITE);
            }
        }catch(Exception e){playing.setText("Simulator error");}
    }
}
