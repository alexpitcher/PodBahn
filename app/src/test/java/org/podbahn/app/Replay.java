package org.podbahn.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Plays a transcript fixture against the real CarLink and PlayerSession, on virtual time.
 *
 * <pre>
 * podbahn-replay 1      first line: format version
 * report ID SIZE        HID report definition, used in both directions
 * do ACTION             identify, identify-basic, refresh, next, changed or close
 * &gt; BYTES               the next report PodBahn must write, exactly
 * &lt; BYTES               the next report the device sends
 * + MILLIS              virtual time passes
 * ! detach              the device disappears at the next read
 * = OUTCOME             what the action above must produce
 * </pre>
 */
final class Replay implements CarLink.Reports {
    /** The first step at which the session and the fixture disagree. */
    static final class Diverged extends AssertionError {
        Diverged(String message) { super(message); }
    }

    private final String name;
    private final List<String> lines;
    private int next;
    private long nanos;
    private Diverged failure;

    private Replay(String name,List<String> lines) { this.name=name; this.lines=lines; }

    static void run(String name,List<String> lines) {
        new Replay(name,lines).play();
    }
    static List<String> load(Path file) throws IOException {
        return Files.readAllLines(file,StandardCharsets.UTF_8);
    }

    private Diverged diverged(String why) {
        String step=next<lines.size() ? "line "+(next+1)+": "+lines.get(next) : "end of fixture";
        Diverged d=new Diverged(name+" diverged at "+step+" -- "+why);
        if (failure==null) failure=d;
        return failure;
    }
    /** The next step, with blank lines, comments and elapsed time already applied. */
    private String peek() {
        while (next<lines.size()) {
            String line=lines.get(next).trim();
            if (line.startsWith("+ ")) nanos+=Long.parseLong(line.substring(2).trim())*1_000_000L;
            else if (!line.isEmpty() && !line.startsWith("#")) return line;
            next++;
        }
        return "";
    }
    private static byte[] bytes(String line) {
        String[] parts=line.substring(1).trim().split("\\s+");
        byte[] b=new byte[parts.length];
        for (int i=0;i<b.length;i++) b[i]=(byte)Integer.parseInt(parts[i],16);
        return b;
    }
    private static String text(byte[] report) {
        StringBuilder s=new StringBuilder();
        for (byte b:report) s.append(String.format(" %02x",b&255));
        return s.substring(1);
    }

    @Override public void write(byte[] report,int ms) {
        String step=peek();
        if (!step.startsWith(">")) throw diverged("unexpected write "+text(report));
        if (!text(bytes(step)).equals(text(report))) throw diverged("wrote "+text(report));
        next++;
        peek();
    }
    @Override public byte[] read(int ms) throws IOException {
        String step=peek();
        if (step.equals("! detach")) { next++; throw new IOException("device detached"); }
        if (!step.startsWith("<")) throw diverged("unexpected read");
        next++;
        peek();
        return bytes(step);
    }
    @Override public void close() {}

    private void play() {
        if (!peek().equals("podbahn-replay 1")) throw diverged("expected header podbahn-replay 1");
        next++;
        String[] report=peek().split(" ");
        if (!report[0].equals("report")) throw diverged("expected a report definition");
        next++;
        HidFraming framing=new HidFraming(new HidFraming.Definition(
            Integer.parseInt(report[1]),Integer.parseInt(report[2])));
        CarLink link=new CarLink(this,framing,framing);
        link.nanos=() -> nanos;
        PlayerSession player=new PlayerSession(link);
        for (String step=peek();!step.isEmpty();step=peek()) {
            if (!step.startsWith("do ")) throw diverged("expected an action; the session did less than the fixture");
            next++;
            String outcome;
            try {
                outcome=act(step.substring(3),link,player);
            } catch (IOException e) {
                outcome="error "+e.getMessage();
            }
            // CarLink wraps what it catches, so a divergence is rethrown as it was first seen.
            if (failure!=null) throw failure;
            String expected=peek();
            if (!expected.startsWith("= ")) throw diverged("action ended early with: "+outcome);
            if (!matches(expected.substring(2),outcome)) throw diverged("got: "+outcome);
            next++;
        }
    }
    private static boolean matches(String expected,String actual) {
        return expected.startsWith("error ")
            ? actual.startsWith("error ") && actual.contains(expected.substring(6))
            : actual.equals(expected);
    }
    private static String act(String action,CarLink link,PlayerSession player) throws IOException {
        switch (action) {
            case "identify": return "version "+link.identify();
            case "identify-basic": return "version "+link.identifyBasic();
            case "refresh": {
                PlayerSession.Snapshot s=player.refresh();
                return "track "+s.index+"|"+s.title+"|"+s.artist+"|"+s.album+"|"
                    +s.elapsedMs+"/"+s.durationMs+"|"+(s.playing?"playing":"paused");
            }
            case "next": player.control(Iap.NEXT); return "acknowledged";
            case "changed": return "changed "+link.takeChange();
            case "state": return "state "+link.state();
            case "close": link.close(); return "closed";
            default: throw new IllegalArgumentException("unknown action "+action);
        }
    }

    public static void main(String[] args) throws IOException {
        boolean ok=args.length>0;
        for (String arg:args) {
            Path file=Paths.get(arg);
            try {
                run(file.getFileName().toString(),load(file));
                System.out.println("OK "+file.getFileName());
            } catch (Diverged d) {
                System.out.println(d.getMessage());
                ok=false;
            }
        }
        System.exit(ok?0:1);
    }
}
