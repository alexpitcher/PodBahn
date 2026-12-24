package org.podbahn.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class HidReportLayoutTest {
    private static byte[] b(int... values) {
        byte[] result=new byte[values.length];
        for(int i=0;i<values.length;i++)result[i]=(byte)values[i];
        return result;
    }
    @Test public void accumulatesBitsAndSeparatesDirections() {
        HidReportLayout x=HidReportLayout.parse(b(0x85,1,0x75,3,0x95,1,0x81,2,0x81,3,
            0x75,8,0x95,9,0x91,2,0x85,2,0x95,4,0x81,2,0xb1,2));
        assertEquals(2,x.wireBytes(HidReportLayout.Direction.INPUT,1));
        assertEquals(10,x.wireBytes(HidReportLayout.Direction.OUTPUT,1));
        assertEquals(5,x.wireBytes(HidReportLayout.Direction.INPUT,2));
        assertEquals(5,x.wireBytes(HidReportLayout.Direction.FEATURE,2));
        assertEquals(0,x.wireBytes(HidReportLayout.Direction.OUTPUT,2));
    }
    @Test public void globalStackAndUnnumberedReport() {
        HidReportLayout x=HidReportLayout.parse(b(0x75,8,0x95,4,0xa4,0x95,2,0x91,2,0xb4,0x81,2));
        assertEquals(4,x.wireBytes(HidReportLayout.Direction.INPUT,0));
        assertEquals(2,x.wireBytes(HidReportLayout.Direction.OUTPUT,0));
        assertTrue(x.summary().contains("INPUT report unnumbered: 4 wire bytes"));
    }
    @Test public void malformedDescriptorsFailClosed() {
        for(byte[] bad:new byte[][]{b(0x75),b(0xb4),b(0x85,0),b(0x75,8,0x95,4,0x81,2,0x85,1,0x91,2),
            b(0x75,8,0x97,255,255,255,255,0x81,2),b(0xfe,0,0),b(0x75,8,0x95,0,0x81,2)}) {
            try { HidReportLayout.parse(bad); fail("accepted malformed descriptor"); }
            catch(IllegalArgumentException expected) { }
        }
    }
}