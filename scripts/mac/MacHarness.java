package org.podbahn.app;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Runs PodBahn's own protocol classes against a USB iPod from a computer, without Android.
 * Control and metadata only: no audio and no authentication provider.
 *
 * Arguments: PID BRIDGE... -- USB... -- DISKS... -- ACTION [flags]
 */
public final class MacHarness {
    /** Longest wait for a helper beyond the USB timeout it was asked to use. */
    static final long HELPER_MS=Long.getLong("podbahn.helper.ms",10_000);

    /** A helper process. Every wait is bounded and the process is always reaped. */
    static final class Helper implements Closeable {
        private static final String EOF=new String("eof");
        private static final int STDERR_LIMIT=64*1024;
        final Process process;
        private final BlockingQueue<String> lines=new LinkedBlockingQueue<>();
        final PrintWriter out;

        Helper(List<String> command) throws IOException {
            process=new ProcessBuilder(command).start();
            out=new PrintWriter(process.getOutputStream(),true);
            daemon(() -> {
                try (BufferedReader r=new BufferedReader(
                        new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))) {
                    for (String line;(line=r.readLine())!=null;) lines.add(line);
                } catch (IOException ignored) { }
                lines.add(EOF);
            });
            // A full stderr pipe would stall the helper, so drain it and show only the start.
            daemon(() -> {
                try (InputStream err=process.getErrorStream()) {
                    byte[] block=new byte[4096];
                    for (int n,shown=0;(n=err.read(block))!=-1;) {
                        int room=Math.min(n,STDERR_LIMIT-shown);
                        if (room>0) { System.err.write(block,0,room); shown+=room; }
                    }
                } catch (IOException ignored) { }
            });
        }
        private static void daemon(Runnable work) {
            Thread t=new Thread(work);
            t.setDaemon(true);
            t.start();
        }
        /** The next line, or null at end of output. A silent helper is killed. */
        String line(long ms) throws IOException {
            try {
                String line=lines.poll(ms,TimeUnit.MILLISECONDS);
                if (line==EOF) { lines.add(EOF); return null; }
                if (line!=null) return line;
            } catch (InterruptedException e) { throw new IOException(e); }
            kill();
            throw new IOException("helper did not answer within "+ms+" ms");
        }
        private void kill() {
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
        public void close() {
            out.close();
            try {
                if (!process.waitFor(1,TimeUnit.SECONDS)) kill();
                process.waitFor(5,TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                kill();
                Thread.currentThread().interrupt();
            }
        }
    }

    /** HID reports through a helper process. */
    static final class Bridge implements CarLink.Reports {
        private final Helper helper;
        final byte[] descriptor;

        Bridge(List<String> command) throws IOException {
            helper=new Helper(command);
            try { descriptor=hex(expect("DESC ",HELPER_MS)); }
            catch (IOException e) { close(); throw e; }
        }
        private String expect(String prefix,long wait) throws IOException {
            String line=helper.line(wait);
            if (line==null || !line.startsWith(prefix))
                throw new IOException(line==null ? "HID helper stopped" : line);
            return line.substring(prefix.length());
        }
        public void write(byte[] report,int ms) throws IOException {
            helper.out.println("W "+hex(report));
            if (Integer.parseInt(expect("OK ",ms+HELPER_MS))!=report.length)
                throw new IOException("short HID write");
        }
        public byte[] read(int ms) throws IOException {
            helper.out.println("R "+ms);
            String line=helper.line(ms+HELPER_MS);
            if ("TIMEOUT".equals(line)) throw new IOException("HID input timeout");
            if (line==null || !line.startsWith("R ")) throw new IOException(line==null ? "HID helper stopped" : line);
            return hex(line.substring(2));
        }
        public void close() { helper.close(); }
    }

    static String hex(byte[] bytes) {
        StringBuilder s=new StringBuilder();
        for (byte b:bytes) s.append(String.format("%02x",b&255));
        return s.toString();
    }
    static byte[] hex(String s) {
        byte[] b=new byte[s.length()/2];
        for (int i=0;i<b.length;i++) b[i]=(byte)Integer.parseInt(s.substring(2*i,2*i+2),16);
        return b;
    }

    private static HidFraming framing(HidReportLayout layout,HidReportLayout.Direction direction) {
        List<HidFraming.Definition> defs=new ArrayList<>();
        for (int id=1;id<=255;id++) {
            int size=layout.wireBytes(direction,id);
            if (size>=3) defs.add(new HidFraming.Definition(id,size));
        }
        return new HidFraming(defs.toArray(new HidFraming.Definition[0]));
    }

    /** A one-shot helper, run once: a timeout is reported, never retried. */
    private static List<String> run(List<String> command) throws IOException {
        try (Helper helper=new Helper(command)) {
            List<String> lines=new ArrayList<>();
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(HELPER_MS);
            for (String line;(line=helper.line(left(end)))!=null;) lines.add(line);
            if (!helper.process.waitFor(left(end),TimeUnit.MILLISECONDS))
                throw new IOException("helper did not exit");
            if (helper.process.exitValue()!=0)
                throw new IOException(lines.isEmpty() ? "helper failed: "+command : String.join("; ",lines));
            return lines;
        } catch (InterruptedException e) { throw new IOException(e); }
    }
    private static long left(long end) {
        return Math.max(1,TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime()));
    }

    /** The Mac side of the guarded switch that ClassicPort performs on Android. */
    static final class MacPort implements BootSequence.Port {
        private final List<String> bridge, usb, disks;
        private final int product;
        MacPort(int product,List<String> bridge,List<String> usb,List<String> disks) {
            this.product=product; this.bridge=bridge; this.usb=usb; this.disks=disks;
        }
        public void switchAfterEject() throws IOException {
            if (product!=ClassicSwitch.PRODUCT) throw new IOException("Classic only");
            String bus=null, address=null;
            List<ClassicSwitch.Config> configs=new ArrayList<>();
            int active=-1;
            for (String line:run(with(usb,"describe"))) {
                String[] f=line.split(" ");
                if (f[0].equals("ACTIVE")) active=Integer.parseInt(f[1]);
                else if (f[0].equals("DEVICE")) {
                    if (Integer.parseInt(f[1],16)!=product) throw new IOException("device identity changed");
                    bus=f[2]; address=f[3];
                }
                else if (f[0].equals("CONFIG")) configs.add(new ClassicSwitch.Config(Integer.parseInt(f[1])));
                else if (f[0].equals("INTERFACE")) configs.get(configs.size()-1).interfaces.add(
                    new ClassicSwitch.Interface(num(f,1),num(f,2),num(f,3)));
                else if (f[0].equals("ENDPOINT")) {
                    List<ClassicSwitch.Interface> in=configs.get(configs.size()-1).interfaces;
                    in.get(in.size()-1).endpoints.add(new ClassicSwitch.Endpoint(num(f,1),num(f,2),num(f,3),num(f,4)));
                }
            }
            // The target is whichever configuration has HID and no storage. ClassicSwitch then vets it.
            int target=0, hid=-1, matches=0;
            for (ClassicSwitch.Config c:configs) {
                if (c.interfaces.stream().anyMatch(h -> h.cls==8)) continue;
                for (ClassicSwitch.Interface h:c.interfaces)
                    if (h.cls==3) { target=c.id; hid=h.id; matches++; break; }
            }
            if (matches!=1) throw new IOException("no single HID configuration");
            if (bus==null) throw new IOException("the USB helper did not identify the device");
            ClassicSwitch.checkDescriptors(product,active,target,hid,configs);
            for (String line:run(disks))
                if (!line.trim().isEmpty())
                    throw new IOException("an external disk is still attached; eject the iPod and unplug other drives");
            List<String> result=run(with(usb,"set",String.valueOf(target),bus,address,String.valueOf(active)));
            if (result.isEmpty() || !result.get(0).equals("ACTIVE "+target))
                throw new IOException("switch not confirmed");
            System.out.println("Configuration "+active+" -> "+target);
        }
        public CarLink open() throws IOException {
            IOException last=null;
            // macOS takes a moment to publish the HID interface after a configuration change.
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(HELPER_MS);
            for (int attempt=0;attempt<10 && (attempt==0 || System.nanoTime()<end);attempt++) {
                try {
                    Bridge io=new Bridge(bridge);
                    HidReportLayout layout=HidReportLayout.parse(io.descriptor);
                    System.out.print("HID reports:\n"+layout.summary());
                    return new CarLink(io,framing(layout,HidReportLayout.Direction.INPUT),
                        framing(layout,HidReportLayout.Direction.OUTPUT));
                } catch (IOException e) {
                    last=e;
                    settle(500);
                }
            }
            throw last;
        }
        public void settle(long millis) throws IOException {
            try { Thread.sleep(millis); }
            catch (InterruptedException e) { throw new IOException(e); }
        }
        private static int num(String[] f,int i) { return Integer.parseInt(f[i]); }
        private static List<String> with(List<String> base,String... more) {
            List<String> all=new ArrayList<>(base);
            all.addAll(Arrays.asList(more));
            return all;
        }
    }

    static int product(String id) throws IOException {
        if (!id.matches("[0-9a-fA-F]{4}")) throw new IOException("product ID must be four hex digits");
        return Integer.parseInt(id,16);
    }

    public static void main(String[] args) {
        List<List<String>> parts=new ArrayList<>();
        parts.add(new ArrayList<>());
        for (int i=1;i<args.length;i++) {
            if (args[i].equals("--") && parts.size()<4) parts.add(new ArrayList<>());
            else parts.get(parts.size()-1).add(args[i]);
        }
        try {
            if (parts.size()!=4 || parts.get(3).isEmpty()) throw new IOException("use scripts/mac-harness.sh");
            List<String> flags=parts.get(3);
            session(new MacPort(product(args[0]),parts.get(0),parts.get(1),parts.get(2)),flags.get(0),flags);
        } catch (IOException | RuntimeException e) {
            System.out.println("FAILED: "+e.getMessage());
            System.exit(1);
        }
    }

    private static void session(MacPort port,String action,List<String> flags) throws IOException {
        boolean switching=action.equals("switch");
        if (switching && !flags.contains("--ejected"))
            throw new IOException("eject the iPod in Finder first, then add --ejected");
        if (!switching && !action.equals("basic") && !action.equals("read")) throw new IOException("unknown action "+action);
        try (CarLink link=new BootSequence().connect(port,switching,switching,false)) {
            try {
                if (action.equals("read")) read(link,flags.contains("--albums"));
                else basic(link,flags.contains("--power"),flags.contains("--next"));
            } catch (IOException e) {
                if (link.state()==CarLink.State.AUTH_REQUIRED)
                    throw new IOException("AUTH_REQUIRED: the iPod asked for accessory authentication");
                throw e;
            }
        }
        System.out.println("OK");
    }
    private static void basic(CarLink link,boolean power,boolean next) throws IOException {
        System.out.println("Simple Remote version "+link.identifyBasic());
        if (power) System.out.println("Power status word "+link.powerStatus());
        if (next) {
            link.press(CarLink.Key.NEXT);
            System.out.println("Next sent. Check the iPod: nothing acknowledges it.");
        }
    }
    private static void read(CarLink link,boolean albums) throws IOException {
        System.out.println("Extended Interface version "+link.identify());
        PlayerSession.Snapshot s=new PlayerSession(link).refresh();
        System.out.println("Now playing #"+s.index+": "+s.title+" / "+s.artist+" / "+s.album
            +"  "+s.elapsedMs/1000+"/"+s.durationMs/1000+"s "+(s.playing?"playing":"not playing"));
        if (albums) System.out.println("Albums: "+new CarLibrary(link).page(CarLibrary.Category.ALBUM,0,3));
        System.out.println("(Remove titles before sharing this output.)");
    }
}
