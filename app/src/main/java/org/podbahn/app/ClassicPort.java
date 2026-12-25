package org.podbahn.app;

import android.content.Context;
import android.hardware.usb.*;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.IOException;

/** Instrumentation-only use. Never unmount disks, detach drivers or match a different device. */
final class ClassicPort implements BootSequence.Port {
    private final Context context;
    private final UsbManager manager;
    private final UsbDevice device;
    private final int config,iface;
    ClassicPort(Context context, UsbDevice device,int config,int iface) {
        this.context=context;
        manager=context.getSystemService(UsbManager.class);
        this.device=device;
        this.config=config;
        this.iface=iface;
    }
    private void check() throws IOException {
        UsbDevice now=manager.getDeviceList().get(device.getDeviceName());
        if (now==null || now.getVendorId()!=0x05ac || now.getProductId()!=device.getProductId()
                || !manager.hasPermission(now)) throw new IOException("USB changed; rediscover");
    }
    public CarLink open() throws IOException {
        check();
        return AndroidReports.open(manager,device,config,iface);
    }
    public void settle(long millis) throws IOException {
        try {
            for (long left=millis;left>0;left-=500) {
                Thread.sleep(Math.min(500,left));
                check();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("warmup interrupted",e);
        }
    }
    public void switchAfterEject() throws IOException {
        check();
        if (device.getProductId()!=0x1261 || config<=0) throw new IOException("Classic only");
        UsbDeviceConnection usb=manager.openDevice(device);
        try {
            if (usb==null) throw new IOException("cannot inspect active mode");
            UsbHidProbe probe=new UsbHidProbe((t,r,v,i,b,ms)->usb.controlTransfer(t,r,v,i,b,b.length,ms));
            int active=probe.activeConfiguration();
            boolean disk=false, input=false, capture=false;
            UsbConfiguration target=null;
            for (int k=0;k<device.getConfigurationCount();k++) {
                UsbConfiguration cfg=device.getConfiguration(k);
                if (cfg.getId()==config) target=cfg;
                for (int i=0;i<cfg.getInterfaceCount();i++) {
                    UsbInterface h=cfg.getInterface(i);
                    int cls=h.getInterfaceClass();
                    if (cfg.getId()==active && cls==8) disk=true;
                    if (cfg.getId()!=config) continue;
                    if (cls==8) throw new IOException("storage in target");
                    for (int j=0;j<h.getEndpointCount();j++) {
                        UsbEndpoint ep=h.getEndpoint(j);
                        if (ep.getDirection()!=128 || ep.getMaxPacketSize()==0) continue;
                        if (h.getId()==iface && cls==3 && ep.getType()==3) input=true;
                        if (cls==1 && h.getInterfaceSubclass()==2 && ep.getType()==1 &&
                                (ep.getAttributes()&48)!=16) capture=true;
                    }
                }
            }
            if (active<=0 || active==config || !disk || target==null || !input || !capture)
                throw new IOException("unexpected source or target configuration");
            for (StorageVolume vol:context.getSystemService(StorageManager.class).getStorageVolumes()) {
                if (vol.isRemovable() && !Environment.MEDIA_UNMOUNTED.equals(vol.getState()) &&
                        !Environment.MEDIA_REMOVED.equals(vol.getState()))
                    throw new IOException("removable storage still present or busy");
            }
            if (probe.activeConfiguration()!=active || !usb.setConfiguration(target) ||
                    probe.activeConfiguration()!=config)
                throw new IOException("switch not confirmed; refresh USB report");
        } finally { if (usb!=null) usb.close(); }
    }
}
