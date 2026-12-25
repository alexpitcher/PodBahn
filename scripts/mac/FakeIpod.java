package org.podbahn.app;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.Collections;

/** Test double for both helpers. Speaks their line protocols; never used with hardware. */
public final class FakeIpod {
    public static void main(String[] args) throws Exception {
        String mode=args[0];
        if (mode.equals("disks")) {
            if (args.length>1) System.out.println("/dev/disk9 (external, physical)");
            return;
        }
        if (mode.equals("usb")) {
            boolean set=args[1].equals("set");
            System.out.println("ACTIVE "+(set?args[2]:"1"));
            if (!set) System.out.println("DEVICE 1261 1 4\nCONFIG 1\nINTERFACE 0 8 6\nENDPOINT 128 2 2 512\nCONFIG 2\n"
                +"INTERFACE 1 1 2\nENDPOINT 128 1 9 192\nINTERFACE 2 3 0\nENDPOINT 128 3 3 64");
            return;
        }
        HidFraming hid=new HidFraming(new HidFraming.Definition(1,64));
        DemoTransport demo=new DemoTransport(()->0L);
        ArrayDeque<byte[]> replies=new ArrayDeque<>();
        // Report 1, 63 data bytes each way.
        System.out.println("DESC 85017508953f8102953f9102");
        BufferedReader in=new BufferedReader(new InputStreamReader(System.in));
        for (String line;(line=in.readLine())!=null;) {
            if (line.startsWith("R ")) {
                System.out.println(replies.isEmpty() ? "TIMEOUT" : "R "+MacHarness.hex(replies.remove()));
                continue;
            }
            byte[] report=MacHarness.hex(line.substring(2));
            byte[] p=Iap.payload(hid.decode(Collections.singletonList(report)));
            byte[] reply=null;
            if (p[0]==0 && p[1]==19) reply=mode.equals("auth") ? Iap.frame(0,20) : Iap.frame(0,2,0,19);
            else if (p[0]==0 && p[1]==15) reply=Iap.frame(0,16,p[2],1,9);
            else if (p[0]==3) reply=Iap.frame(3,27,0,1);
            else if (p[0]==4) reply=demo.exchange(hid.decode(Collections.singletonList(report)));
            if (reply!=null) replies.addAll(hid.encode(reply));
            System.out.println("OK "+report.length);
        }
    }
}
