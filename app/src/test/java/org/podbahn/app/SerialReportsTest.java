package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A scripted iPod on a serial line that delivers one byte at a time, with noise first. */
public class SerialReportsTest {
    private static final class Line implements SerialReports.Uart {
        final ArrayDeque<Byte> incoming=new ArrayDeque<>();
        final List<byte[]> sent=new ArrayList<>();
        void reply(int... payload) { for (byte b:Iap.frame(payload)) incoming.add(b); }
        void noise(int... bytes) { for (int b:bytes) incoming.add((byte)b); }
        public void write(byte[] data,int ms) { sent.add(data.clone()); }
        public int read(byte[] into,int ms) {
            if (incoming.isEmpty()) return 0;
            into[0]=incoming.remove();
            return 1;
        }
        public void close() {}
    }
    private static CarLink link(Line line) {
        return new CarLink(new SerialReports(line),SerialReports.framing(),SerialReports.framing());
    }

    @Test public void identifiesAndBrowsesWithoutAuthentication() throws IOException {
        Line line=new Line();
        line.noise(0,0xff,0x13,0xff,0x55,0x02,0x00,0x00,0x00);
        line.reply(0,16,4,1,10);
        CarLink link=link(line);
        assertEquals(266,link.identify());
        assertArrayEquals(Iap.frame(0,1,4),line.sent.get(0));
        line.reply(4,0,25,0,0,0,2);
        line.reply(4,0,27,0,0,0,0,65,0);
        line.reply(4,0,27,0,0,0,1,66,0);
        assertEquals(Arrays.asList("A","B"),new CarLibrary(link).page(CarLibrary.Category.ALBUM,0,2));
    }
    @Test(expected=IOException.class) public void silenceFails() throws IOException {
        new SerialReports(new Line()).read(20);
    }
}
