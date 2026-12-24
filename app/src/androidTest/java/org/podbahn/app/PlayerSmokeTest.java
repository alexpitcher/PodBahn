package org.podbahn.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.ParcelFileDescriptor;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Run against a real Android window. Never wait for accessibility event silence:
 * the demo intentionally updates its progress display every second. */
@RunWith(AndroidJUnit4.class)
public final class PlayerSmokeTest {
    private final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    private final String mode=InstrumentationRegistry.getArguments().getString("orientation","landscape");

    private View find(View view,String label,boolean clickable) {
        if(view instanceof TextView && label.contentEquals(((TextView)view).getText()) &&
                (!clickable || view.isClickable()) && view.isShown()) return view;
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View child=find(group.getChildAt(i),label,clickable);
                if(child!=null)return child;
            }
        }
        return null;
    }
    private Rect bounds(Activity activity,String label,boolean clickable) {
        AtomicReference<Rect> result=new AtomicReference<>();
        inst.runOnMainSync(()->{
            View view=find(activity.getWindow().getDecorView(),label,clickable);
            if(view!=null){
                Rect rect=new Rect();
                if(view.getLocalVisibleRect(rect) && !rect.isEmpty()){
                    int[] location=new int[2];view.getLocationOnScreen(location);
                    rect.offset(location[0],location[1]);result.set(rect);
                }
            }
        });
        return result.get();
    }
    private Rect await(Activity activity,String label,boolean clickable) {
        long deadline=SystemClock.uptimeMillis()+5000;
        do {
            Rect rect=bounds(activity,label,clickable);
            if(rect!=null)return rect;
            SystemClock.sleep(100);
        }while(SystemClock.uptimeMillis()<deadline);
        throw new AssertionError("Missing visible "+(clickable?"control":"text")+": "+label);
    }
    private void tap(Activity activity,String label){
        Rect rect=await(activity,label,true);
        long down=SystemClock.uptimeMillis();
        MotionEvent press=MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,rect.centerX(),rect.centerY(),0);
        press.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        inst.sendPointerSync(press);press.recycle();
        MotionEvent release=MotionEvent.obtain(down,SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,rect.centerX(),rect.centerY(),0);
        release.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        inst.sendPointerSync(release);release.recycle();
    }
    private void screenshot(String name)throws Exception{
        inst.waitForIdleSync();SystemClock.sleep(250);
        // Android 8's headless emulator can return null from UiAutomation.takeScreenshot.
        // Capture via the same compositor screencap command used by adb, and verify PNG.
        File file=new File(inst.getTargetContext().getFilesDir(),"ui-"+mode+"-"+name+".png");
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(
                inst.getUiAutomation().executeShellCommand("screencap -p"));
                FileOutputStream out=new FileOutputStream(file)){
            byte[] buffer=new byte[8192];int n;
            while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
        }
        Bitmap bitmap=BitmapFactory.decodeFile(file.getAbsolutePath());
        assertNotNull("Invalid screenshot: "+name,bitmap);
        bitmap.recycle();
    }
    @Test public void playerNavigationAndPlayback()throws Exception{
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            AtomicReference<MainActivity> activity=new AtomicReference<>();
            scenario.onActivity(a->activity.set(a));
            MainActivity main=activity.get();
            int expected="portrait".equals(mode)?Configuration.ORIENTATION_PORTRAIT:Configuration.ORIENTATION_LANDSCAPE;
            assertEquals("Wrong emulator orientation",expected,main.getResources().getConfiguration().orientation);
            await(main,"Waiting for an iPod",false); screenshot("diagnostics");
            Instrumentation.ActivityMonitor monitor=inst.addMonitor(DemoActivity.class.getName(),null,false);
            Activity demo;
            try {
                tap(main,"Player preview");
                demo=inst.waitForMonitorWithTimeout(monitor,10000);
            }finally{inst.removeMonitor(monitor);}
            assertNotNull("Player preview did not open",demo);
            await(demo,"DEMO · NO AUDIO",false);await(demo,"NOW PLAYING · 1 / 5",false);
            await(demo,"Northbound",false);await(demo,"PAUSED",false);screenshot("player-paused");
            tap(demo,"Play");await(demo,"PLAYING (SIMULATED)",false);await(demo,"Pause",true);screenshot("player-playing");
            tap(demo,"Next");await(demo,"NOW PLAYING · 2 / 5",false);await(demo,"After the Rain",false);screenshot("next-track");
            tap(demo,"Previous");await(demo,"NOW PLAYING · 1 / 5",false);
            tap(demo,"Last Exit");await(demo,"NOW PLAYING · 5 / 5",false);screenshot("selected-track");
            tap(demo,"Pause");await(demo,"PAUSED",false);
            tap(demo,"USB diagnostics");await(main,"Waiting for an iPod",false);screenshot("returned");
        }
    }
}
