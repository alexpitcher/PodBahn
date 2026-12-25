package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class CarUsbProfileTest {
    @Test public void preservesInactiveConfigurationAndAlternate() {
        CarUsbProfile p = new CarUsbProfile();
        p.inspect(3,0,3,0,129,3,64);
        p.inspect(4,2,1,2,130,5,192);
        String report = p.describe(7,1);
        assertTrue(report.contains("7 (inactive)"));
        assertTrue(report.contains("AudioStreaming-IN(if=4,alt=2,ep=0x82)"));
        assertTrue(report.contains("candidate"));
    }

    @Test public void excludesFeedbackOutputAndOtherConfigurations() {
        CarUsbProfile p = new CarUsbProfile();
        p.inspect(1,0,8,6,129,2,512);
        p.inspect(2,0,3,0,130,3,64);
        p.inspect(3,1,1,2,131,17,4);
        p.inspect(3,1,1,2,4,1,192);
        p.inspect(3,0,1,2,132,1,0);
        assertFalse(p.describe(1,1).contains("AudioStreaming"));
        assertTrue(p.describe(1,1).contains("storage"));
        CarUsbProfile other = new CarUsbProfile();
        other.inspect(3,1,1,2,131,1,192);
        assertFalse(other.describe(2,-1).contains("candidate"));
        assertTrue(other.describe(2,-1).contains("active unknown"));
    }
}
