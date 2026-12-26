package org.podbahn.app;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

/** Issue #30: how a session ended is recorded, and survives the next attempt. */
public class SessionHealthTest {
    private long now;
    private final SessionHealth health=new SessionHealth(() -> now);

    @Test public void cleanupCannotHideAnInterruption() {
        health.begin();
        health.reached("track metadata read");
        health.metadata();
        assertTrue(health.healthy());
        health.end(SessionHealth.Terminal.DETACHED,null);
        health.end(SessionHealth.Terminal.CLOSED,null);
        assertEquals(SessionHealth.Terminal.DETACHED,health.terminal());
        assertFalse(health.healthy());
    }
    @Test public void theLastFailureOutlivesAReconnect() {
        health.begin();
        health.reached("USB inspected");
        health.end(SessionHealth.Terminal.FAILED,new IOException("iAP session ended: HID input timeout"));
        now=5000;
        health.begin();
        health.metadata();
        String report=health.report();
        assertTrue(report,report.contains("Previous failed attempt"));
        assertTrue(report,report.contains("HID input timeout"));
    }
    @Test public void reportsCarryNoDevicePathsOrSerials() {
        health.begin();
        health.note("open /dev/bus/usb/001/004 serial=000A27001D2B3C4D id 8842001122334455");
        String report=health.report();
        assertFalse(report,report.contains("/dev/bus"));
        assertFalse(report,report.contains("000A27001D2B3C4D"));
        assertFalse(report,report.contains("8842001122334455"));
    }
    @Test public void theLogIsBounded() {
        health.begin();
        for (int i=0;i<500;i++) health.note("line "+i);
        assertTrue(health.report().length()<4000);
        assertFalse(health.report().contains("line 100\n"));
    }
}
