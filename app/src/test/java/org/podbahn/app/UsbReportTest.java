package org.podbahn.app;
import org.junit.Test;
import static org.junit.Assert.*;
public class UsbReportTest {
    @Test public void identifiesVendorNotProtocol() { assertTrue(UsbReport.isApple(0x05ac)); assertFalse(UsbReport.isApple(0x1234)); }
    @Test public void stableHex() { assertEquals("05AC",UsbReport.hex16(0x05ac)); }
    @Test public void knownClassNames() { assertEquals("HID",UsbReport.interfaceKind(3)); assertEquals("audio",UsbReport.interfaceKind(1)); assertEquals("mass storage",UsbReport.interfaceKind(8)); }
    @Test public void unknownClass() { assertEquals("class 77",UsbReport.interfaceKind(77)); }
    @Test public void endpointKinds() { assertEquals("isochronous",UsbReport.endpointType(1)); assertEquals("interrupt",UsbReport.endpointType(3)); assertEquals("unknown",UsbReport.endpointType(-1)); }
    @Test public void summarizesWithoutPayload() { assertEquals("type=01 length=4; type=03 length=2; ",UsbReport.descriptorSummary(new byte[]{4,1,99,100,2,3})); }
    @Test public void malformedLengths() { assertEquals("malformed",UsbReport.descriptorSummary(new byte[]{0,1})); assertEquals("malformed",UsbReport.descriptorSummary(new byte[]{4,1})); assertEquals("truncated",UsbReport.descriptorSummary(new byte[]{1})); }
    @Test public void missingDescriptors() { assertEquals("unavailable",UsbReport.descriptorSummary(null)); }
}
