package org.podbahn.app;

import android.content.Context;
import android.hardware.usb.*;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Never unmounts disks or matches a different device. Detaches the storage driver only after
 *  Android reports every removable volume released. */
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
        int active;
        UsbDeviceConnection usb=manager.openDevice(device);
        try {
            if (usb==null) throw new IOException("cannot inspect active mode");
            UsbHidProbe probe=new UsbHidProbe((t,r,v,i,b,ms)->usb.controlTransfer(t,r,v,i,b,b.length,ms));
            active=probe.activeConfiguration();
            List<ClassicSwitch.Config> configs=new ArrayList<>();
            for (int k=0;k<device.getConfigurationCount();k++) configs.add(describe(device.getConfiguration(k)));
            ClassicSwitch.checkDescriptors(active,config,iface,configs);
            checkReleased();
            if (probe.activeConfiguration()!=active) throw new IOException("USB changed; rediscover");
            detachStorage(active);
        } finally { if (usb!=null) usb.close(); }
        select(active);
    }
    private void checkReleased() throws IOException {
        for (StorageVolume vol:context.getSystemService(StorageManager.class).getStorageVolumes())
            if (vol.isRemovable()) ClassicSwitch.checkRemovableVolume(vol.getState());
    }
    private void checkReleasedSettling(long millis) throws IOException {
        try {
            for (long left=millis;;left-=250) {
                try { checkReleased(); return; }
                catch (IOException notYet) {
                    if (left<=0) throw notYet;
                    Thread.sleep(Math.min(250,left));
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("settle interrupted",e);
        }
    }
    /** Unmounting leaves the kernel's storage driver bound, and it then refuses the configuration
     *  change. A forced claim unbinds it. The connection is closed without releaseInterface,
     *  because that asks the kernel to bind the driver again. */
    private void detachStorage(int active) throws IOException {
        UsbDeviceConnection usb=manager.openDevice(device);
        if (usb==null) throw new IOException("cannot open storage");
        try {
            for (int k=0;k<device.getConfigurationCount();k++) {
                UsbConfiguration cfg=device.getConfiguration(k);
                if (cfg.getId()!=active) continue;
                for (int i=0;i<cfg.getInterfaceCount();i++) {
                    UsbInterface h=cfg.getInterface(i);
                    if (h.getInterfaceClass()!=UsbConstants.USB_CLASS_MASS_STORAGE) continue;
                    if (!usb.claimInterface(h,true)) throw new IOException("could not detach the storage driver");
                    eject(usb,h);
                }
            }
        } finally { usb.close(); }
    }
    /** Unmounting tells the iPod nothing, and it can then ignore accessory commands. Send what a
     *  computer's eject sends: allow removal, then eject. A refusal is logged, not fatal. */
    private static void eject(UsbDeviceConnection usb,UsbInterface h) {
        UsbEndpoint in=null,out=null;
        for (int i=0;i<h.getEndpointCount();i++) {
            UsbEndpoint e=h.getEndpoint(i);
            if (e.getType()!=UsbConstants.USB_ENDPOINT_XFER_BULK) continue;
            if (e.getDirection()==UsbConstants.USB_DIR_IN) in=e; else out=e;
        }
        if (in==null || out==null) { Log.i("PodBahn","eject: no bulk endpoints"); return; }
        int[][] commands={{0x1E,0,0,0,0,0},{0x1B,0,0,0,2,0}};
        for (int i=0;i<commands.length;i++) {
            byte[] send=ClassicSwitch.command(i+1,commands[i]), status=new byte[13];
            int sent=usb.bulkTransfer(out,send,send.length,2000);
            int got=sent==send.length?usb.bulkTransfer(in,status,status.length,5000):-1;
            Log.i("PodBahn","eject: command "+commands[i][0]+" sent="+sent+" reply="+got+" status="+(got==13?status[12]:-1));
        }
    }
    private void select(int active) throws IOException {
        check();
        UsbDeviceConnection usb=manager.openDevice(device);
        if (usb==null) throw new IOException("cannot open device to switch");
        try {
            UsbHidProbe probe=new UsbHidProbe((t,r,v,i,b,ms)->usb.controlTransfer(t,r,v,i,b,b.length,ms));
            // The eject just sent can leave the volume state briefly stale; give it a moment
            // to catch up rather than failing the whole attempt on one transient read.
            checkReleasedSettling(3000);
            UsbConfiguration target=null;
            for (int k=0;k<device.getConfigurationCount();k++)
                if (device.getConfiguration(k).getId()==config) target=device.getConfiguration(k);
            if (target==null || probe.activeConfiguration()!=active || !usb.setConfiguration(target) ||
                    probe.activeConfiguration()!=config)
                throw new IOException("switch not confirmed; refresh USB report");
        } finally { usb.close(); }
    }
}
