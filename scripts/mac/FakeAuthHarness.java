package org.podbahn.app;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Bench-only: drives CarLink's real accessory-authentication handshake
 * (CoprocessorAuth's exact message framing) against a live iPod over HID,
 * backed by FakeAuthBus instead of a genuine coprocessor chip. Tests whether
 * this unit's firmware accepts a structurally-correct but unsigned
 * certificate and signature, as distinct from ad hoc malformed bytes.
 *
 * Usage: java org.podbahn.app.FakeAuthHarness PID BRIDGE_CMD...
 * (run only once the iPod is already switched into its HID configuration,
 * e.g. by scripts/mac-harness.sh switch --ejected)
 */
public final class FakeAuthHarness {
    private static HidFraming framing(HidReportLayout layout, HidReportLayout.Direction direction) {
        List<HidFraming.Definition> defs=new ArrayList<>();
        for (int id=1; id<=255; id++) {
            int size=layout.wireBytes(direction,id);
            if (size>=3) defs.add(new HidFraming.Definition(id,size));
        }
        return new HidFraming(defs.toArray(new HidFraming.Definition[0]));
    }

    public static void main(String[] args) throws Exception {
        if (args.length<2) { System.out.println("usage: PID BRIDGE_CMD..."); System.exit(2); }
        List<String> bridge=new ArrayList<>(args.length-1);
        for (int i=1;i<args.length;i++) bridge.add(args[i]);

        int exitCode=0;
        MacHarness.Bridge io=new MacHarness.Bridge(bridge);
        try {
            HidReportLayout layout=HidReportLayout.parse(io.descriptor);
            System.out.print("HID reports:\n"+layout.summary());
            CarLink link=new CarLink(io, framing(layout,HidReportLayout.Direction.INPUT),
                framing(layout,HidReportLayout.Direction.OUTPUT));
            // -Dpodbahn.certFile=PATH loads real (if not Apple-signed) certificate bytes,
            // e.g. a self-signed DER blob, instead of plain filler. Otherwise falls back
            // to a 1216-byte filler certificate; -Dpodbahn.authKind=1|2 writes that byte
            // as certificate byte 0, a guess at whatever field selects verifier kind
            // 1 (RSA) vs 2 (alternate).
            String certFile=System.getProperty("podbahn.certFile");
            CoprocessorAuth auth;
            if (certFile!=null) {
                byte[] cert=Files.readAllBytes(Paths.get(certFile));
                System.out.println("certFile="+certFile+" certLength="+cert.length);
                auth=new CoprocessorAuth(new FakeAuthBus(cert,0x200));
            } else {
                int kindMarker=Integer.getInteger("podbahn.authKind",-1);
                int certLength=Integer.getInteger("podbahn.certLength",1216);
                System.out.println("kindMarker="+kindMarker+" certLength="+certLength);
                auth=new CoprocessorAuth(new FakeAuthBus(certLength,0x200,kindMarker));
            }
            link.configure(auth,false);
            try {
                int version=link.identify();
                System.out.println("AUTHENTICATED. Extended Interface version "+version);
                PlayerSession.Snapshot s=new PlayerSession(link).refresh();
                System.out.println("Now playing #"+s.index+": "+s.title+" / "+s.artist+" / "+s.album
                    +"  "+s.elapsedMs/1000+"/"+s.durationMs/1000+"s "+(s.playing?"playing":"not playing"));

                CarLibrary lib=new CarLibrary(link);
                lib.reset();
                for (CarLibrary.Category c : CarLibrary.Category.values()) {
                    long n=lib.count(c);
                    System.out.println(c+": "+n+" records");
                    if (n>0) for (String name : lib.page(c,0,(int)Math.min(n,5)))
                        System.out.println("  "+name);
                }
                if (System.getProperty("podbahn.play")!=null) {
                    lib.select(CarLibrary.Category.TRACK,0);
                    lib.play(0);
                    Thread.sleep(2000);
                    PlayerSession.Snapshot s2=new PlayerSession(link).refresh();
                    System.out.println("After play: #"+s2.index+": "+s2.title+" / "+s2.artist+" / "+s2.album
                        +"  "+s2.elapsedMs/1000+"/"+s2.durationMs/1000+"s "+(s2.playing?"playing":"not playing"));
                }
            } catch (Exception e) {
                System.out.println("FAILED: "+e.getMessage());
                if (link.state()==CarLink.State.AUTH_REQUIRED)
                    System.out.println("(state: AUTH_REQUIRED -- firmware refused the unsigned response)");
                exitCode=1;
            } finally {
                link.close();
            }
        } finally {
            io.close();
            // Printed only now, after the live handshake is fully over, so logging
            // cannot add latency inside it.
            for (String line : CarLink.debugLog) System.out.println("DEBUG "+line);
        }
        if (exitCode!=0) System.exit(exitCode);
    }
}
