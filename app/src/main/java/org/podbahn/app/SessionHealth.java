package org.podbahn.app;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * What the current connection has actually done, for the Debug screen and the hardware test.
 * Holds stage names and counts only: no identifiers, titles or packet data.
 */
final class SessionHealth {
    enum Terminal { NONE, DETACHED, FOCUS_LOST, STOPPED, CLOSED, FAILED }
    private static final int LIMIT=80;

    private final LongSupplier millis;
    /** Already redacted lines, as they happen. */
    private java.util.function.Consumer<String> mirror=line -> {};
    private final ArrayDeque<String> log=new ArrayDeque<>();
    private long started, metadataAt=-1, frames;
    private String stage="none", route="not requested", failure="", lastFailed="";
    private Terminal terminal=Terminal.NONE;

    SessionHealth(LongSupplier millis) { this.millis=millis; started=millis.getAsLong(); }

    synchronized void mirror(java.util.function.Consumer<String> to) { mirror=to; }
    /** A new attempt. The previous failed one stays available. */
    synchronized void begin() {
        log.clear();
        started=millis.getAsLong();
        metadataAt=-1; frames=0; stage="none"; route="not requested"; failure=""; terminal=Terminal.NONE;
    }
    /** Another try within the same attempt keeps the log. */
    synchronized void retry(String why) { terminal=Terminal.NONE; failure=""; note(why); }
    synchronized void note(String text) {
        if (log.size()==LIMIT) log.removeFirst();
        String line=String.format(Locale.ROOT,"+%.1fs %s",(millis.getAsLong()-started)/1000.0,redact(text));
        log.addLast(line);
        mirror.accept(line);
    }
    /** A stage that completed. */
    synchronized void reached(String name) { stage=name; note(name); }
    synchronized void metadata() { metadataAt=millis.getAsLong(); }
    synchronized void route(String status) {
        if (!status.equals(route)) { route=status; note("audio: "+status); }
    }
    synchronized void frames(long count) { frames=count; }
    /** The first terminal reason wins: later cleanup must not hide an interruption. */
    synchronized void end(Terminal reason,Throwable cause) {
        if (terminal!=Terminal.NONE) return;
        terminal=reason;
        failure=cause==null ? "" : redact(cause.getClass().getSimpleName()+": "+cause.getMessage());
        note("ended: "+reason+(failure.isEmpty() ? "" : " ("+failure+")"));
        if (reason==Terminal.FAILED || reason==Terminal.DETACHED || reason==Terminal.FOCUS_LOST) {
            lastFailed="";
            lastFailed=body();
        }
    }
    synchronized Terminal terminal() { return terminal; }
    synchronized long frames() { return frames; }
    synchronized boolean healthy() { return terminal==Terminal.NONE && metadataAt>=0; }

    static String redact(String text) {
        if (text==null) return "";
        String clean=text.replaceAll("/dev/\\S+","<device>")
            .replaceAll("(?i)\\b(serial|uuid)\\s*[:=]\\s*\\S+","$1=<redacted>")
            .replaceAll("(?i)\\b[0-9a-f]{8,}\\b","<id>");
        return clean.length()>200 ? clean.substring(0,200) : clean;
    }
    private String body() {
        long now=millis.getAsLong();
        StringBuilder out=new StringBuilder()
            .append("Last stage: ").append(stage)
            .append("\nElapsed: ").append((now-started)/1000).append("s")
            .append("\nMetadata: ").append(metadataAt<0 ? "never" : (now-metadataAt)/1000+"s old")
            .append("\nAudio: ").append(route)
            .append("\nFrames delivered: ").append(frames)
            .append("\nEnded: ").append(terminal);
        if (!failure.isEmpty()) out.append(" · ").append(failure);
        out.append('\n');
        for (String line:log) out.append(line).append('\n');
        return out.toString();
    }
    /** Reading never touches USB or the running session. */
    synchronized String report() {
        String out="PodBahn session report (no titles or identifiers)\n\n"+body();
        if (!lastFailed.isEmpty() && terminal==Terminal.NONE) out+="\nPrevious failed attempt\n"+lastFailed;
        return out;
    }
}
