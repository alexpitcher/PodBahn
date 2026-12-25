package org.podbahn.app;

import android.content.Context;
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
    @Test public void activeInterface() throws Exception {
        Bundle args=InstrumentationRegistry.getArguments();
        assumeTrue("active-hid".equals(args.getString("podbahn")));
        int product=Integer.parseInt(args.getString("product",""),16);
        int config=Integer.parseInt(args.getString("config",""));
        int iface=Integer.parseInt(args.getString("iface",""));
        int rate=Integer.parseInt(args.getString("rate","0"));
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
                CarLink link=AndroidReports.open(usb,device,config,iface);
                CarSource source=null;
                try {
                    source=new CarSource(context,worker,device,link);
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
                        source.route(input,output,0f);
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
                Thread.sleep(10000);
                if (source.failure()!=null) throw source.failure();
            } finally {
                worker.post(()->{
                    try { task.get().close(); }
                    catch (Exception ignored) { /* setup error propagated to instrumentation */ }
                    finally { thread.quitSafely(); }
                });
                thread.join(12000);
            }
        }
    }
}
