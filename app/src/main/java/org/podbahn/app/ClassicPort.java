package org.podbahn.app;

import android.content.Context;
import android.hardware.usb.*;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Never unmounts disks, detaches drivers or matches a different device. */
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
    static ClassicSwitch.Config describe(UsbConfiguration cfg) {
        ClassicSwitch.Config result=new ClassicSwitch.Config(cfg.getId());
        for (int i=0;i<cfg.getInterfaceCount();i++) {
            UsbInterface h=cfg.getInterface(i);
            ClassicSwitch.Interface out=new ClassicSwitch.Interface(h.getId(),h.getInterfaceClass(),h.getInterfaceSubclass());
            for (int j=0;j<h.getEndpointCount();j++) {
                UsbEndpoint ep=h.getEndpoint(j);
                out.endpoints.add(new ClassicSwitch.Endpoint(ep.getDirection(),ep.getType(),ep.getAttributes(),ep.getMaxPacketSize()));
            }
            result.interfaces.add(out);
        }
        return result;
    }
    public void switchAfterEject() throws IOException {
        check();
        if (config<=0) throw new IOException("no candidate configuration");
        int matches=0;
        for (UsbDevice d:manager.getDeviceList().values())
            if (d.getVendorId()==0x05ac && d.getProductId()==device.getProductId()) matches++;
        ClassicSwitch.checkSole(matches);
        UsbDeviceConnection usb=manager.openDevice(device);
        try {
            if (usb==null) throw new IOException("cannot inspect active mode");
            UsbHidProbe probe=new UsbHidProbe((t,r,v,i,b,ms)->usb.controlTransfer(t,r,v,i,b,b.length,ms));
            int active=probe.activeConfiguration();
            List<ClassicSwitch.Config> configs=new ArrayList<>();
            UsbConfiguration target=null;
            for (int k=0;k<device.getConfigurationCount();k++) {
                UsbConfiguration cfg=device.getConfiguration(k);
                if (cfg.getId()==config) target=cfg;
                configs.add(describe(cfg));
            }
            ClassicSwitch.checkDescriptors(active,config,iface,configs);
            for (StorageVolume vol:context.getSystemService(StorageManager.class).getStorageVolumes())
                if (vol.isRemovable()) ClassicSwitch.checkRemovableVolume(vol.getState());
            if (probe.activeConfiguration()!=active || !usb.setConfiguration(target))
                throw new IOException("switch not confirmed; refresh USB report");
            // A passthrough link (real hardware reached through an extra USB layer) can take a
            // moment to report the new configuration back; a bare host would already show it.
            int seen = probe.activeConfiguration();
            for (int tries=0; seen!=config && tries<10; tries++) {
                android.os.SystemClock.sleep(200);
                seen = probe.activeConfiguration();
            }
            if (seen!=config) throw new IOException("switch not confirmed; refresh USB report");
        } finally { if (usb!=null) usb.close(); }
    }
}
