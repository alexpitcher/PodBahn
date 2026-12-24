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

/** Diagnostic-only UI. Never claims interfaces or switches configurations. */
public final class MainActivity extends ComponentActivity {
    private static final String USB_PERMISSION = "org.podbahn.app.USB_PERMISSION";
    private UsbManager manager;
    private final DiagnosticsController ui = new DiagnosticsController();
    private String currentReport = "";
    private boolean registered;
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
        ui.install(this, () -> startActivity(new Intent(this,DemoActivity.class)), this::refresh, this::share);
        IntentFilter filter = new IntentFilter(USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        registered = true;
        refresh();
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    @Override protected void onDestroy() { if (registered) unregisterReceiver(receiver); super.onDestroy(); }
    private void refresh() {
        List<DeviceRow> rows = new ArrayList<>();
        StringBuilder out = new StringBuilder("PodBahn 0.1.0 — USB diagnostic\nAndroid API: ").append(Build.VERSION.SDK_INT)
            .append("\nUSB host: ").append(getPackageManager().hasSystemFeature("android.hardware.usb.host")).append("\n");
        List<UsbDevice> list = manager == null ? new ArrayList<>() : new ArrayList<>(manager.getDeviceList().values());
        list.sort(Comparator.comparingInt(UsbDevice::getVendorId).thenComparingInt(UsbDevice::getProductId));
        int appleCount = 0;
        for (UsbDevice d : list) {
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
        currentReport=out.toString(); ui.update(status, currentReport, rows);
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
                       .append(" ").append(UsbReport.endpointType(ep.getType())).append(" packet ").append(ep.getMaxPacketSize()).append("\n");
                }
            }
        }
        if (allowed) {
            UsbDeviceConnection connection=manager.openDevice(d);
            if (connection == null) out.append("USB open returned no connection.\n");
            else {
                try { out.append("Descriptor types: ").append(UsbReport.descriptorSummary(connection.getRawDescriptors())).append("\n"); }
                finally { connection.close(); }
            }
        }
    }
    private void request(UsbDevice d) {
        if (manager.hasPermission(d)) { refresh(); return; }
        try {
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
