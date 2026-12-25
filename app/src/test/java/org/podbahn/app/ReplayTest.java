package org.podbahn.app;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ReplayTest {
    private static List<String> fixture(String name) throws IOException, URISyntaxException {
        Path path=Paths.get(ReplayTest.class.getResource("/replay/"+name+".replay").toURI());
        return Replay.load(path);
    }
    private static void play(String name) throws Exception {
        Replay.run(name,fixture(name));
    }

    @Test public void identifyAndReadMetadata() throws Exception { play("metadata"); }
    @Test public void trackChangeArrivingMidRefresh() throws Exception { play("track-change"); }
    @Test public void authenticationRequired() throws Exception { play("auth-required"); }
    @Test public void detachDuringSkip() throws Exception { play("detach-during-skip"); }
    @Test public void silentDeviceExpiresOnVirtualTime() throws Exception { play("timeout"); }

    private static int firstWrite(List<String> lines,int from) {
        for (int i=from;i<lines.size();i++) if (lines.get(i).startsWith(">")) return i;
        throw new AssertionError("no write");
    }
    private static void diverges(List<String> lines,String where) {
        try {
            Replay.run("mutated",lines);
            fail("accepted a mutated transcript");
        } catch (Replay.Diverged d) {
            assertTrue(d.getMessage(),d.getMessage().contains(where));
        }
    }

    @Test public void aMissingWriteIsReportedAtThatStep() throws Exception {
        List<String> lines=new ArrayList<>(fixture("metadata"));
        int at=firstWrite(lines,0);
        lines.remove(at);
        diverges(lines,"line "+(at+1)+":");
    }
    @Test public void anExpectedWriteThatNeverHappensIsReported() throws Exception {
        List<String> lines=new ArrayList<>(fixture("metadata"));
        int at=firstWrite(lines,0);
        int outcome=at;
        while (!lines.get(outcome).startsWith("= ")) outcome++;
        lines.add(outcome,lines.get(at));
        diverges(lines,"line "+(outcome+1)+":");
    }
    @Test public void reorderedWritesAreReported() throws Exception {
        List<String> lines=new ArrayList<>(fixture("metadata"));
        int first=firstWrite(lines,0), second=firstWrite(lines,first+1);
        String swap=lines.get(first);
        lines.set(first,lines.get(second));
        lines.set(second,swap);
        diverges(lines,"line "+(first+1)+":");
    }
    @Test public void aChangedByteIsReported() throws Exception {
        List<String> lines=new ArrayList<>(fixture("metadata"));
        int at=firstWrite(lines,0);
        lines.set(at,lines.get(at).replace(" 55 "," 56 "));
        diverges(lines,"line "+(at+1)+":");
    }
}
