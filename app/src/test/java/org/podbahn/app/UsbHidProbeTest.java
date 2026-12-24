package org.podbahn.app;
import org.junit.Test;
import static org.junit.Assert.*;

public class UsbHidProbeTest {
    private static byte[] b(int... values) {
        byte[] result=new byte[values.length]; for(int i=0;i<values.length;i++)result[i]=(byte)values[i]; return result;
    }
    private static final byte[] CONFIG=b(9,2,45,0,2,5,0,128,50,
        9,4,7,0,0,3,0,0,0,9,0x21,0x11,1,0,1,0x22,8,0,
        9,4,7,1,0,3,0,0,0,9,0x21,0x11,1,0,1,0x22,10,0);
    @Test public void onlyActiveAlternateDescriptorMatches() {
        assertEquals(8,UsbHidProbe.reportLength(CONFIG,5,7,0));
        assertEquals(10,UsbHidProbe.reportLength(CONFIG,5,7,1));
        assertEquals(0,UsbHidProbe.reportLength(CONFIG,5,7,2));
        assertEquals(0,UsbHidProbe.reportLength(CONFIG,5,8,0));
        try { UsbHidProbe.reportLength(CONFIG,4,7,0); fail(); } catch(IllegalArgumentException expected){}
    }
    @Test public void requestsHaveExpectedDirectionRecipientLengthAndTimeout() {
        int[] calls={0};
        UsbHidProbe probe=new UsbHidProbe((type,request,value,index,buffer,timeout)->{
            assertEquals(500,timeout);
            int step=calls[0]++;
            switch(step) {
                case 0: assertEquals(0x80,type); assertEquals(8,request); assertEquals(0,value); assertEquals(0,index); assertEquals(1,buffer.length); buffer[0]=5; return 1;
                case 1: assertEquals(0x81,type); assertEquals(10,request); assertEquals(0,value); assertEquals(7,index); assertEquals(1,buffer.length); buffer[0]=1; return 1;
                case 2: case 3: assertEquals(0x80,type); assertEquals(6,request); assertEquals(0x0200,value); assertEquals(0,index); assertEquals(step==2?9:45,buffer.length); System.arraycopy(CONFIG,0,buffer,0,buffer.length); return buffer.length;
                case 4: assertEquals(0x81,type); assertEquals(6,request); assertEquals(0x2200,value); assertEquals(7,index); assertEquals(10,buffer.length); byte[] d=b(0x85,1,0x75,8,0x95,3,0x81,2,0x91,2); System.arraycopy(d,0,buffer,0,10); return 10;
                default: throw new AssertionError("unexpected USB transaction");
            }
        });
        assertEquals(5,probe.activeConfiguration()); assertEquals(1,probe.activeAlternate(7));
        int length=UsbHidProbe.reportLength(probe.configuration(0),5,7,1);
        HidReportLayout x=probe.layout(7,length);
        assertEquals(4,x.wireBytes(HidReportLayout.Direction.OUTPUT,1));
        assertEquals(5,calls[0]);
    }
    @Test public void failedAndPartialReadsDoNotBecomeValidReports() {
        UsbHidProbe rejected=new UsbHidProbe((t,r,v,i,b,ms)->-1);
        assertEquals(-1,rejected.activeConfiguration()); assertEquals(-1,rejected.activeAlternate(7));
        assertNull(rejected.configuration(0)); assertNull(rejected.layout(7,10));
        UsbHidProbe shortRead=new UsbHidProbe((t,r,v,i,b,ms)->b.length-1);
        assertNull(shortRead.configuration(0)); assertNull(shortRead.layout(7,10));
    }
    @Test public void rejectsMalformedConfigurationDescriptor() {
        byte[] broken=CONFIG.clone(); broken[18]=0;
        try { UsbHidProbe.reportLength(broken,5,7,0); fail(); } catch(IllegalArgumentException expected){}
    }
}