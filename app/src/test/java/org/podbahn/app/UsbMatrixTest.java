package org.podbahn.app;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class UsbMatrixTest {
    @Test public void everyLayoutDecidesAsExpected() throws Exception {
        List<UsbMatrix.Case> cases=UsbMatrix.parse(Files.readAllLines(
            Paths.get(getClass().getResource("/usb/matrix.txt").toURI()),StandardCharsets.UTF_8));
        assertTrue(cases.size()>=10);
        for (UsbMatrix.Case c : cases) {
            Map<String,String> actual=c.actual();
            assertTrue(c.name,c.expected.containsKey("switch"));
            for (Map.Entry<String,String> expected : c.expected.entrySet())
                assertEquals(c.name+", "+expected.getKey(),expected.getValue(),actual.get(expected.getKey()));
        }
    }
}
