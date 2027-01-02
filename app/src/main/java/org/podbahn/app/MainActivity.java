package org.podbahn.app;

import androidx.activity.ComponentActivity;
import org.podbahn.app.ui.DiagnosticsController;
import org.podbahn.app.ui.DeviceRow;
import androidx.core.content.ContextCompat;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.*;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** The Debug screen. Never claims interfaces or switches configurations. */
public final class MainActivity extends ComponentActivity {
    private static final String USB_PERMISSION = "org.podbahn.app.USB_PERMISSION";
    private UsbManager manager;
    private final DiagnosticsController ui = new DiagnosticsController();
    private String currentReport = "";
    private boolean registered;
    private final ExecutorService inspections = Executors.newSingleThreadExecutor();
    private Future<?> inspection;
    private int generation;
    private boolean sweeping;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (USB_PERMISSION.equals(intent.getAction())) {
                // Trust the USB manager's permission state, not supplied broadcast extras.
                refresh();
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction()) ||
                       UsbManager.ACTION_USB_DEVICE_DETACHED.equals(intent.getAction())) refresh();
        }
    };
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        manager = (UsbManager) getSystemService(USB_SERVICE);
        ui.install(this, this::finish, this::refresh, this::share, this::sweep);
        IntentFilter filter = new IntentFilter(USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        registered = true;
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() {
        generation++;
        if (inspection != null) inspection.cancel(true);
        inspections.shutdownNow();
        if (registered) unregisterReceiver(receiver);
        super.onDestroy();
    }
    private void refresh() {
        if (isDestroyed()) return;
        int token = ++generation;
        if (inspection != null) inspection.cancel(true);
        PodBahnApp app=(PodBahnApp)getApplication();
        String session=app.health().report();
        // A running session owns the device: reading the report must not open it again.
        if (app.controller().getActive()) {
            currentReport=session+"\nUSB descriptors are not re-read while the iPod is in use.";
            ui.update("iPod session active", currentReport, new ArrayList<>(), true, sweeping);
            return;
        }
        currentReport = session+"\nInspection in progress. Refresh again after connecting the iPod.";
        ui.update("Inspecting USB devices…", currentReport, new ArrayList<>());
        inspection = inspections.submit(() -> {
            try { inspect(token); }
            catch (RuntimeException e) {
                runOnUiThread(() -> {
                    if (generation != token || isDestroyed()) return;
                    currentReport = "USB inspection failed. Reconnect and refresh; no configuration changes attempted.";
                    ui.update("USB inspection unavailable", currentReport, new ArrayList<>());
                });
            }
        });
    }
    private void inspect(int token) {
        List<DeviceRow> rows = new ArrayList<>();
        StringBuilder out = new StringBuilder("PodBahn 0.1.0 — USB diagnostic\nAndroid API: ").append(Build.VERSION.SDK_INT)
            .append("\nUSB host: ").append(getPackageManager().hasSystemFeature("android.hardware.usb.host")).append("\n");
        List<UsbDevice> list = manager == null ? new ArrayList<>() : new ArrayList<>(manager.getDeviceList().values());
        list.sort(Comparator.comparingInt(UsbDevice::getVendorId).thenComparingInt(UsbDevice::getProductId));
        int appleCount = 0;
        for (UsbDevice d : list) {
            if (Thread.currentThread().isInterrupted()) return;
            if (!UsbReport.isApple(d.getVendorId())) continue;
            appleCount++;
            boolean allowed = manager.hasPermission(d);
            String name = "Apple USB " + UsbReport.hex16(d.getVendorId()) + ":" + UsbReport.hex16(d.getProductId());
            rows.add(new DeviceRow(name, allowed ? "USB permission granted" : "Tap to grant USB permission", () -> request(d)));
            out.append("\n").append(name).append("\nPermission: ").append(allowed).append("\n");
            try { appendDescriptorInfo(out,d,allowed); }
            catch (RuntimeException e) { out.append("Inspection interrupted (device may have disconnected).\n"); }
        }
        String status = appleCount == 0 ? "Waiting for an iPod" : appleCount+" Apple USB device(s) · iAP capability unknown";
        out.append("\nOther USB devices: ").append(list.size()-appleCount).append("\nNo configuration or interface changes attempted.\n");
        String report=((PodBahnApp)getApplication()).health().report()+"\n"+out;
        runOnUiThread(() -> {
            if (token != generation || isDestroyed()) return;
            currentReport=report;
            ui.update(status, currentReport, rows);
        });
    }
    private void appendDescriptorInfo(StringBuilder out, UsbDevice d, boolean allowed) {
        for (int c=0;c<d.getConfigurationCount();c++) {
            UsbConfiguration config=d.getConfiguration(c);
            out.append("Config ").append(config.getId()).append(" · ").append(config.getInterfaceCount()).append(" interfaces\n");
            for (int i=0;i<config.getInterfaceCount();i++) {
                UsbInterface intf=config.getInterface(i);
                out.append("  Interface ").append(intf.getId()).append(" alt ").append(intf.getAlternateSetting())
                   .append(" · ").append(UsbReport.interfaceKind(intf.getInterfaceClass()))
                   .append(" subclass ").append(intf.getInterfaceSubclass()).append(" protocol ").append(intf.getInterfaceProtocol()).append("\n");
                for (int e=0;e<intf.getEndpointCount();e++) {
                    UsbEndpoint ep=intf.getEndpoint(e);
                    out.append("    ").append(ep.getDirection()==UsbConstants.USB_DIR_IN?"IN":"OUT")
                       .append(" ").append(UsbReport.endpointType(ep.getType())).append(" address ").append(UsbReport.hex16(ep.getAddress())).append(" packet ").append(ep.getMaxPacketSize()).append("\n");
                }
            }
        }
        if (allowed) {
            UsbDeviceConnection connection=manager.openDevice(d);
            if (connection == null) out.append("USB open returned no connection.\n");
            else {
                try {
                    out.append("Descriptor types: ").append(UsbReport.descriptorSummary(connection.getRawDescriptors())).append("\n");
                    inspectHid(out,d,connection);
                }
                finally { connection.close(); }
            }
        }
    }
    private void inspectHid(StringBuilder out, UsbDevice device, UsbDeviceConnection connection) {
        UsbHidProbe probe=new UsbHidProbe((type,request,value,index,buffer,timeout) ->
            connection.controlTransfer(type,request,value,index,buffer,buffer.length,timeout));
        int active=probe.activeConfiguration();
        // Inspect cached descriptors even when the OS denies GET_CONFIGURATION.
        for (int c=0; c<device.getConfigurationCount(); c++) {
            UsbConfiguration cfg=device.getConfiguration(c);
            CarUsbProfile profile=new CarUsbProfile();
            for (int i=0; i<cfg.getInterfaceCount(); i++) {
                UsbInterface iface=cfg.getInterface(i);
                profile.seeInterface(iface.getInterfaceClass());
                for (int j=0; j<iface.getEndpointCount(); j++) {
                    UsbEndpoint ep=iface.getEndpoint(j);
                    profile.inspect(iface.getId(), iface.getAlternateSetting(), iface.getInterfaceClass(),
                        iface.getInterfaceSubclass(), ep.getAddress(), ep.getAttributes(), ep.getMaxPacketSize());
                }
            }
            out.append(profile.describe(cfg.getId(), active));
        }
        if(active<0) { out.append("Active configuration: unavailable (standard GET_CONFIGURATION rejected).\n"); return; }
        out.append("Active configuration: ").append(active).append("\n");
        if(active==0) { out.append("Device is unconfigured; no HID descriptor query.\n"); return; }
        for(int c=0;c<device.getConfigurationCount();c++) {
            UsbConfiguration config=device.getConfiguration(c);
            if(config.getId()!=active) continue;
            byte[] descriptor=null;
            int probes=0;
            java.util.HashSet<Integer> seen=new java.util.HashSet<>();
            for(int i=0;i<config.getInterfaceCount();i++) {
                if(Thread.currentThread().isInterrupted()) return;
                UsbInterface intf=config.getInterface(i);
                if(intf.getInterfaceClass()!=UsbConstants.USB_CLASS_HID || !seen.add(intf.getId())) continue;
                if(++probes>8) { out.append("HID probe limit reached.\n"); return; }
                int alt=probe.activeAlternate(intf.getId());
                out.append("  HID interface ").append(intf.getId()).append(" active alt: ").append(alt<0?"unavailable":String.valueOf(alt)).append("\n");
                if(alt<0) continue;
                try {
                    if(descriptor==null) descriptor=probe.configuration(c);
                    if(descriptor==null) { out.append("    Configuration descriptor unavailable.\n"); continue; }
                    int length=UsbHidProbe.reportLength(descriptor,active,intf.getId(),alt);
                    if(length==0) { out.append("    No active HID report descriptor declared.\n"); continue; }
                    HidReportLayout layout=probe.layout(intf.getId(),length);
                    if(layout==null) out.append("    Report descriptor unavailable (OS/device may deny unclaimed reads).\n");
                    else out.append("    HID report sizes (not proof of iAP):\n").append(layout.summary());
                } catch(IllegalArgumentException e) {
                    out.append("    HID descriptor unsupported or malformed; no further requests for this interface.\n");
                }
            }
            if(probes==0) out.append("No HID interfaces in the active configuration.\n");
            return;
        }
        out.append("Active configuration not present in Android enumeration.\n");
    }
    /** Runs every read endpoint the app knows against the live, authenticated device. */
    private void sweep() {
        PodBahnApp app=(PodBahnApp)getApplication();
        if (sweeping || !app.controller().getActive()) return;
        sweeping=true;
        currentReport=app.health().report()+"\nRunning full endpoint sweep…";
        ui.update("Running endpoint sweep…", currentReport, new ArrayList<>(), true, true);
        app.controller().sweep(() -> { sweeping=false; refresh(); });
    }
    private void request(UsbDevice d) {
        try {
            if (manager.hasPermission(d)) { refresh(); return; }
            // Mutable USB permission result is package-scoped; one-shot prevents reuse.
            int flags=PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending=PendingIntent.getBroadcast(this,d.getDeviceId(),new Intent(USB_PERMISSION).setPackage(getPackageName()),flags);
            manager.requestPermission(d,pending);
        } catch (RuntimeException e) { Toast.makeText(this,"USB device unavailable; reconnect and refresh",Toast.LENGTH_LONG).show(); refresh(); }
    }
    private void share() {
        Intent send=new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,currentReport);
        try { startActivity(Intent.createChooser(send,"Share PodBahn report")); }
        catch (android.content.ActivityNotFoundException e) {
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null) clipboard.setPrimaryClip(ClipData.newPlainText("PodBahn report",currentReport));
            Toast.makeText(this,"Report copied",Toast.LENGTH_SHORT).show();
        }
    }
}
