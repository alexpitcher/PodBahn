package org.podbahn.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.usb.*;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Diagnostic-only UI. Never claims interfaces or switches configurations. */
public final class MainActivity extends Activity {
    private static final int BG = 0xff151515, PANEL = 0xff242424, AMBER = 0xffe7a05a, WHITE = 0xfff5f5f5, MUTED = 0xffbcbcbc;
    private static final String USB_PERMISSION = "org.podbahn.app.USB_PERMISSION";
    private UsbManager manager;
    private LinearLayout devices;
    private TextView status, report;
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
        buildUi();
        IntentFilter filter = new IntentFilter(USB_PERMISSION);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, filter);
        registered = true;
        refresh();
    }
    @Override protected void onResume() { super.onResume(); if (devices != null) refresh(); }
    @Override protected void onDestroy() { if (registered) unregisterReceiver(receiver); super.onDestroy(); }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView text(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private GradientDrawable bg(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private void space(LinearLayout l, int height) { l.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height))); }
    private Button button(String label, View.OnClickListener listener) {
        Button b = new Button(this); b.setText(label); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(BG); b.setBackground(bg(AMBER, 6)); b.setMinHeight(dp(48)); b.setOnClickListener(listener);
        return b;
    }
    private void buildUi() {
        LinearLayout root = column(); root.setBackgroundColor(BG); root.setPadding(dp(20),dp(14),dp(20),dp(14));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(dp(20)+insets.getSystemWindowInsetLeft(), dp(14)+insets.getSystemWindowInsetTop(),
                         dp(20)+insets.getSystemWindowInsetRight(), dp(14)+insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout header = new LinearLayout(this); header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this); logo.setImageResource(org.podbahn.app.R.drawable.ic_podbahn);
        logo.setContentDescription(null); header.addView(logo,new LinearLayout.LayoutParams(dp(52),dp(52)));
        LinearLayout title = column(); title.setPadding(dp(12),0,0,0);
        TextView wordmark = text("",27,WHITE,true);
        android.text.SpannableString mark = new android.text.SpannableString("PodBahn");
        mark.setSpan(new android.text.style.ForegroundColorSpan(AMBER),3,7,0);
        wordmark.setText(mark); title.addView(wordmark); title.addView(text("Classic hardware. Modern roads.",12,MUTED,false));
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(button("Player preview",v -> startActivity(new Intent(this,DemoActivity.class))),new LinearLayout.LayoutParams(-2,dp(48)));
        root.addView(header); space(root,12);
        status = text("",17,WHITE,true); root.addView(status); space(root,10);
        LinearLayout content = new LinearLayout(this);
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        content.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        LinearLayout left = column(); left.setPadding(dp(12),dp(12),dp(12),dp(12)); left.setBackground(bg(PANEL,8));
        left.addView(text("Devices",18,AMBER,true)); space(left,8);
        ScrollView deviceScroll = new ScrollView(this); devices = column(); deviceScroll.addView(devices);
        left.addView(deviceScroll,new LinearLayout.LayoutParams(-1,0,1)); space(left,8);
        left.addView(button("Refresh devices",v->refresh()),new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout right = column(); right.setPadding(dp(12),dp(12),dp(12),dp(12)); right.setBackground(bg(PANEL,8));
        right.addView(text("Connection report",18,AMBER,true)); space(right,8);
        ScrollView reportScroll = new ScrollView(this); report = text("",13,WHITE,false); report.setTypeface(Typeface.MONOSPACE);
        reportScroll.addView(report); right.addView(reportScroll,new LinearLayout.LayoutParams(-1,0,1)); space(right,8);
        right.addView(button("Share redacted report",v->share()),new LinearLayout.LayoutParams(-1,dp(48)));
        LinearLayout.LayoutParams a = landscape ? new LinearLayout.LayoutParams(0,-1,2) : new LinearLayout.LayoutParams(-1,0,1);
        if (landscape) a.rightMargin=dp(12); else a.bottomMargin=dp(12);
        content.addView(left,a);
        content.addView(right,landscape ? new LinearLayout.LayoutParams(0,-1,3) : new LinearLayout.LayoutParams(-1,0,1));
        root.addView(content,new LinearLayout.LayoutParams(-1,0,1)); space(root,7);
        root.addView(text("USB diagnostics · live playback not enabled",12,MUTED,false));
        setContentView(root);
    }
    private void refresh() {
        devices.removeAllViews();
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
            TextView row = text(name+"\n"+(allowed?"USB permission granted":"Tap to grant USB permission"),15,WHITE,true);
            row.setPadding(dp(10),dp(12),dp(10),dp(12)); row.setBackground(bg(BG,6));
            row.setMinHeight(dp(56));
            row.setOnClickListener(v -> request(d)); devices.addView(row); space(devices,8);
            out.append("\n").append(name).append("\nPermission: ").append(allowed).append("\n");
            try { appendDescriptorInfo(out,d,allowed); }
            catch (RuntimeException e) { out.append("Inspection interrupted (device may have disconnected).\n"); }
        }
        if (appleCount == 0) {
            devices.addView(text("No Apple USB device detected.\nConnect an iPod using a data cable.",15,MUTED,false));
            status.setText("Waiting for an iPod");
        } else status.setText(appleCount+" Apple USB device(s) · iAP capability unknown");
        out.append("\nOther USB devices: ").append(list.size()-appleCount).append("\nNo configuration or interface changes attempted.\n");
        currentReport=out.toString(); report.setText(currentReport);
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
