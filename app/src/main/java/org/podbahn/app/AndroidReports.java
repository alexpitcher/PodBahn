package org.podbahn.app;

import android.hardware.usb.*;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

/** Owns a dedicated connection. Caller supplies the verified active HID interface. */
final class AndroidReports implements CarLink.Reports {
    private final UsbDeviceConnection usb;
    private final UsbInterface hid;
    private final UsbEndpoint in;
    private final int capacity;
    private boolean closed;

    private AndroidReports(UsbDeviceConnection usb, UsbInterface hid, UsbEndpoint in, int capacity) {
        this.usb=usb;
        this.hid=hid;
        this.in=in;
        this.capacity=capacity;
    }
    private static HidFraming definitions(HidReportLayout layout, HidReportLayout.Direction dir) {
        List<HidFraming.Definition> defs=new ArrayList<>();
        for (int id=1;id<=255;id++) {
            int size=layout.wireBytes(dir,id);
            if (size>=3) defs.add(new HidFraming.Definition(id,size));
        }
        return new HidFraming(defs.toArray(new HidFraming.Definition[0]));
    }
    static CarLink open(UsbManager manager, UsbDevice device, int configValue, int interfaceId)
            throws IOException {
        if (!UsbReport.isApple(device.getVendorId()) || !manager.hasPermission(device))
            throw new IOException("expected authorised Apple device");
        UsbDeviceConnection c=manager.openDevice(device);
        if (c==null) throw new IOException("USB open failed");
        boolean owned=false;
        try {
            UsbHidProbe probe=new UsbHidProbe((t,r,v,i,b,ms)->c.controlTransfer(t,r,v,i,b,b.length,ms));
            if (configValue<=0 || probe.activeConfiguration()!=configValue)
                throw new IOException("inactive USB configuration");
            for (int k=0;k<device.getConfigurationCount();k++) {
                UsbConfiguration cfg=device.getConfiguration(k);
                if (cfg.getId()!=configValue) continue;
                for (int i=0;i<cfg.getInterfaceCount();i++)
                    if (cfg.getInterface(i).getInterfaceClass()==8) throw new IOException("storage present");
                int alt=probe.activeAlternate(interfaceId);
                for (int i=0;i<cfg.getInterfaceCount();i++) {
                    UsbInterface h=cfg.getInterface(i);
                    if (h.getInterfaceClass()!=3 || h.getId()!=interfaceId || h.getAlternateSetting()!=alt) continue;
                    UsbEndpoint input=null;
                    for (int j=0;j<h.getEndpointCount();j++) {
                        UsbEndpoint e=h.getEndpoint(j);
                        if (e.getDirection()==UsbConstants.USB_DIR_IN && e.getType()==UsbConstants.USB_ENDPOINT_XFER_INT) {
                            if (input!=null) throw new IOException("ambiguous HID input");
                            input=e;
                        }
                    }
                    if (input==null || !c.claimInterface(h,false)) throw new IOException("HID unavailable");
                    int length=UsbHidProbe.reportLength(probe.configuration(k),configValue,interfaceId,alt);
                    HidReportLayout layout=probe.layout(interfaceId,length);
                    if (layout==null) throw new IOException("no report layout");
                    int capacity=0;
                    for (int id=1;id<=255;id++)
                        capacity=Math.max(capacity,layout.wireBytes(HidReportLayout.Direction.INPUT,id));
                    CarLink link=new CarLink(new AndroidReports(c,h,input,capacity),
                        definitions(layout,HidReportLayout.Direction.INPUT),
                        definitions(layout,HidReportLayout.Direction.OUTPUT));
                    owned=true;
                    return link;
                }
            }
            throw new IOException("active HID alternate missing");
        } catch (IllegalArgumentException e) {
            throw new IOException("unsupported HID descriptor",e);
        } finally { if (!owned) c.close(); }
    }
    public void write(byte[] report,int ms) throws IOException {
        // HID class SET_REPORT, Output, addressed to the interface.
        int n=usb.controlTransfer(0x21,9,0x0200|Iap.u(report[0]),hid.getId(),report,report.length,ms);
        if (n!=report.length) throw new IOException("short HID write");
    }
    public byte[] read(int ms) throws IOException {
        ByteBuffer buf=ByteBuffer.allocateDirect(capacity);
        UsbRequest req=new UsbRequest();
        try {
            if (!req.initialize(usb,in) || !req.queue(buf)) throw new IOException("HID queue failed");
            try {
                if (usb.requestWait(ms)!=req) throw new IOException("USB detached");
            } catch (TimeoutException e) {
                req.cancel();
                throw new IOException("HID input timeout",e);
            }
            buf.flip();
            byte[] report=new byte[buf.remaining()];
            buf.get(report);
            return report;
        } finally { req.close(); }
    }
    public void close() {
        if (!closed) {
            closed=true;
            try { usb.releaseInterface(hid); } finally { usb.close(); }
        }
    }
}
