package org.podbahn.app;

import android.content.Context;
import java.io.IOException;
import android.hardware.usb.*;
import android.media.*;
import android.os.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assume.assumeTrue;

/** Explicitly invoked only. Normal CI cannot authorise a hardware session. */
public class CarHardwareTest {
    /** Passes only for a session that is still open, fresh and, when audio was asked for, still delivering. */
    static void verify(CarSource source,int rate,long earlierFrames) throws Exception {
        if (source.failure()!=null) throw source.failure();
        if (!source.open() || !source.health.healthy())
            throw new IOException("session interrupted: "+source.health.terminal());
        if (rate!=0) {
            if (source.audioFailure()!=null) throw source.audioFailure();
            if (source.frames()<=earlierFrames) throw new IOException("no new USB PCM received");
        }
    }
    @Test public void activeInterface() throws Exception {
        Bundle args=InstrumentationRegistry.getArguments();
        assumeTrue("active-hid".equals(args.getString("podbahn")));
        int product=Integer.parseInt(args.getString("product",""),16);
        int config=Integer.parseInt(args.getString("config",""));
        int iface=Integer.parseInt(args.getString("iface",""));
        int rate=Integer.parseInt(args.getString("rate","0"));
        if ("basic".equals(args.getString("profile")) && rate!=0)
            throw new IllegalArgumentException("basic profile is control only");
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        UsbManager usb=context.getSystemService(UsbManager.class);
        UsbDevice selected=null;
        for (UsbDevice d:usb.getDeviceList().values()) {
            if (!UsbReport.isApple(d.getVendorId()) || d.getProductId()!=product) continue;
            if (selected!=null) throw new IllegalStateException("multiple matches");
            selected=d;
        }
        if (selected==null || !usb.hasPermission(selected)) throw new IllegalStateException("grant USB access first");
        final UsbDevice device=selected;
        try (ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)) {
            HandlerThread thread=new HandlerThread("podbahn-test");
            thread.start();
            Handler worker=new Handler(thread.getLooper());
            FutureTask<CarSource> task=new FutureTask<>(()->{
                boolean ejected="ejected".equals(args.getString("storage"));
                CarLink link=new BootSequence().connect(new ClassicPort(context,device,config,iface),
                    ejected,ejected,rate!=0);
                link.configure(null,"yes".equals(args.getString("dualRate")));
                if ("basic".equals(args.getString("profile"))) {
                    try (CarLink basic=link) {
                        basic.identifyBasic();
                        android.util.Log.i("PodBahnTest","Simple Remote version confirmed");
                        if ("yes".equals(args.getString("power"))) basic.powerStatus();
                        if ("yes".equals(args.getString("next"))) basic.press(CarLink.Key.NEXT);
                    }
                    return null;
                }
                CarSource source=null;
                try {
                    source=new CarSource(context,worker,link);
                    source.select(rate);
                    android.util.Log.i("PodBahnTest","Remote metadata read successfully");
                    if ("yes".equals(args.getString("browse"))) {
                        source.library.page(CarLibrary.Category.ALBUM,0,3);
                        android.util.Log.i("PodBahnTest","Album query completed");
                    }
                    if (rate!=0) {
                        AudioManager am=context.getSystemService(AudioManager.class);
                        AudioDeviceInfo input=null,output=null;
                        for (AudioDeviceInfo route:am.getDevices(AudioManager.GET_DEVICES_ALL)) {
                            if (route.getType()==AudioDeviceInfo.TYPE_USB_DEVICE && route.isSource()) {
                                if (input!=null) throw new IllegalStateException("ambiguous USB audio input");
                                input=route;
                            }
                            if (route.isSink() && route.getType()==AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) output=route;
                        }
                        if (input==null || output==null || input.getId()!=Integer.parseInt(args.getString("inputId","-1")))
                            throw new IllegalStateException("cannot verify matching USB audio route");
                        final AudioDeviceInfo in=input, out=output;
                        source.route(r -> UsbPcm.open(context,in,out,r),0f);
                    }
                    return source;
                } catch (Exception e) {
                    if (source!=null) source.close(); else link.close();
                    throw e;
                }
            });
            try {
                worker.post(task);
                CarSource source=task.get(90,TimeUnit.SECONDS);
                if (source==null) return;
                Thread.sleep(5000);
                long early=source.frames();
                Thread.sleep(5000);
                // Judge on the worker, before cleanup, so a session that ended early cannot pass.
                FutureTask<Void> verdict=new FutureTask<>(()->{
                    verify(source,rate,early);
                    return null;
                });
                worker.post(verdict);
                verdict.get(30,TimeUnit.SECONDS);
            } finally {
                worker.post(()->{
                    try { CarSource source=task.get(); if (source!=null) source.close(); }
                    catch (Exception ignored) { /* setup error propagated to instrumentation */ }
                    finally { thread.quitSafely(); }
                });
                thread.join(12000);
            }
        }
    }
}
