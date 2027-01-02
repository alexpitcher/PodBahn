package org.podbahn.app;

import android.Manifest;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.usb.*;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import androidx.core.content.ContextCompat;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Android's USB, storage and audio services. Nothing here writes to storage. */
final class AndroidHardware implements Hardware {
    private static final String PERMISSION="org.podbahn.app.LIVE_USB_PERMISSION";
    private final Context context;
    private final UsbManager usb;
    AndroidHardware(Context context) {
        this.context=context.getApplicationContext();
        usb=this.context.getSystemService(UsbManager.class);
    }
    @Override public void watch(Listener listener) {
        IntentFilter filter=new IntentFilter(PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        ContextCompat.registerReceiver(context,new BroadcastReceiver() {
            @Override public void onReceive(Context c,Intent intent) {
                if (PERMISSION.equals(intent.getAction())) listener.permissionAnswered();
                else listener.usbChanged();
            }
        },filter,ContextCompat.RECEIVER_NOT_EXPORTED);
    }
    @Override public List<Device> devices() {
        List<Device> found=new ArrayList<>();
        if (usb==null) return found;
        for (UsbDevice d:usb.getDeviceList().values())
            if (UsbReport.isApple(d.getVendorId()) && d.getProductId()>=0x1200 && d.getProductId()<0x1400)
                found.add(new Device(d.getDeviceName(),d.getProductId()));
        found.sort((a,b) -> a.key.compareTo(b.key));
        return found;
    }
    private UsbDevice find(Device device) throws IOException {
        UsbDevice d=usb.getDeviceList().get(device.key);
        if (d==null || !UsbReport.isApple(d.getVendorId()) || d.getProductId()!=device.product)
            throw new IOException("USB changed; rediscover");
        return d;
    }
    @Override public boolean permitted(Device device) {
        try { return usb.hasPermission(find(device)); }
        catch (IOException e) { return false; }
    }
    @Override public void requestPermission(Device device) {
        try {
            int flags=PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT>=31) flags|=PendingIntent.FLAG_MUTABLE;
            PendingIntent pending=PendingIntent.getBroadcast(context,device.product,
                new Intent(PERMISSION).setPackage(context.getPackageName()),flags);
            usb.requestPermission(find(device),pending);
        } catch (IOException | RuntimeException ignored) { /* a detach follows */ }
    }
    @Override public ConnectPlan.Inspection inspect(Device device) throws IOException {
        UsbDevice d=find(device);
        if (!usb.hasPermission(d)) throw new IOException("USB permission missing");
        UsbDeviceConnection c=usb.openDevice(d);
        if (c==null) throw new IOException("USB open failed");
        int active;
        try {
            active=new UsbHidProbe((t,r,v,i,b,ms)->c.controlTransfer(t,r,v,i,b,b.length,ms)).activeConfiguration();
        } finally { c.close(); }
        List<ClassicSwitch.Config> configs=new ArrayList<>();
        for (int k=0;k<d.getConfigurationCount();k++) configs.add(ClassicPort.describe(d.getConfiguration(k)));
        List<String> volumes=new ArrayList<>();
        for (StorageVolume v:context.getSystemService(StorageManager.class).getStorageVolumes())
            if (v.isRemovable()) volumes.add(v.getState());
        return new ConnectPlan.Inspection(d.getProductId(),active,configs,volumes,emulator());
    }
    static boolean emulator() {
        // This branch runs against a real iPod via exclusive host-side USB passthrough (no
        // shared ownership with another computer), so the ambiguity this guards against
        // does not apply here even on emulator hardware.
        return false;
    }
    @Override public BootSequence.Port port(Device device,int config,int iface) {
        return new BootSequence.Port() {
            private ClassicPort port() throws IOException { return new ClassicPort(context,find(device),config,iface); }
            @Override public void switchAfterEject() throws IOException { port().switchAfterEject(); }
            @Override public CarLink open() throws IOException { return port().open(); }
            @Override public void settle(long millis) throws IOException { port().settle(millis); }
        };
    }
    @Override public boolean audioPermitted() {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
    }
    @Override public Audio audio() {
        AudioDeviceInfo input=null;
        int inputs=0;
        for (AudioDeviceInfo route:context.getSystemService(AudioManager.class).getDevices(AudioManager.GET_DEVICES_INPUTS))
            if (route.isSource() && UsbPcm.isUsb(route)) { input=route; inputs++; }
        if (inputs==0) return Audio.unavailable("no USB audio input");
        // A second USB microphone or interface makes the choice a guess.
        if (inputs>1) return Audio.unavailable("more than one USB audio input");
        AudioDeviceInfo chosen=input;
        return Audio.through(rate -> UsbPcm.open(context,chosen,null,rate));
    }
}
