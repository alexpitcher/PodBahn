package org.podbahn.app;

import java.io.IOException;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ArtworkTest {
    // 3 x 2 pixels, rows padded to 8 bytes. Corners: red, green, blue, white.
    private static final int[] PIXELS={0xF800,0x0000,0x07E0, 0x001F,0x0000,0xFFFF};
    private static final int STRIDE=8, PADDING=0xAA;

    private static int[] grid(boolean bigEndian) {
        int[] data=new int[STRIDE*2];
        java.util.Arrays.fill(data,PADDING);
        for (int y=0;y<2;y++) for (int x=0;x<3;x++) {
            int v=PIXELS[y*3+x], at=y*STRIDE+x*2;
            data[at]=bigEndian ? v>>>8 : v&255;
            data[at+1]=bigEndian ? v&255 : v>>>8;
        }
        return data;
    }
    private static byte[] first(int format,int width,int height,int right,int bottom,int stride,int[] data) {
        int[] head={4,0,0x11,0,0,format,width>>>8,width&255,height>>>8,height&255,
            0,0,0,0,right>>>8,right&255,bottom>>>8,bottom&255,
            stride>>>24,stride>>>16&255,stride>>>8&255,stride&255};
        return join(head,data);
    }
    private static byte[] later(int sequence,int[] data) {
        return join(new int[]{4,0,0x11,sequence>>>8,sequence&255},data);
    }
    private static byte[] join(int[] head,int[] data) {
        int[] all=java.util.Arrays.copyOf(head,head.length+data.length);
        System.arraycopy(data,0,all,head.length,data.length);
        return Iap.frame(all);
    }
    private static int[] part(int[] data,int from,int to) { return java.util.Arrays.copyOfRange(data,from,to); }

    private static ArtworkImage image(int format) throws IOException {
        CarLibrary.Artwork art=new CarLibrary.Artwork();
        int[] data=grid(format==ArtworkImage.RGB565_BE);
        assertFalse(art.accept(first(format,3,2,2,1,STRIDE,part(data,0,5))));
        assertTrue(art.accept(later(1,part(data,5,data.length))));
        return ArtworkImage.decode(art);
    }

    @Test public void bothByteOrdersDecodeToTheSameCorners() throws IOException {
        int[] expected={0xffff0000,0xff000000,0xff00ff00, 0xff0000ff,0xff000000,0xffffffff};
        for (int format : new int[]{ArtworkImage.RGB565_LE,ArtworkImage.RGB565_BE}) {
            ArtworkImage decoded=image(format);
            assertArrayEquals(expected,decoded.argb);
            assertEquals(3,decoded.width);
            assertEquals(2,decoded.insetRight);
            assertEquals(1,decoded.insetBottom);
            assertEquals(24,decoded.bytes());
        }
    }

    private static void rejected(String reason,byte[]... frames) {
        CarLibrary.Artwork art=new CarLibrary.Artwork();
        IOException e=assertThrows(IOException.class,() -> {
            for (byte[] frame : frames) art.accept(frame);
            ArtworkImage.decode(art);
        });
        assertTrue(e.getMessage(),e.getMessage().contains(reason));
    }

    @Test public void nothingInvalidDecodes() {
        int[] data=grid(false);
        rejected("unsupported artwork format",first(1,3,2,3,2,STRIDE,data));
        rejected("unsupported artwork format",first(4,3,2,3,2,STRIDE,data));
        rejected("artwork size",first(2,0,2,0,0,STRIDE,data));
        rejected("artwork size",first(2,2049,2,0,0,STRIDE,data));
        rejected("artwork size",first(2,5,2,0,0,STRIDE,data));       // stride narrower than a row
        rejected("artwork size",first(2,3,2048,0,0,8192,data));      // 16 MiB, above the ceiling
        rejected("artwork inset",first(2,3,2,4,2,STRIDE,data));
        rejected("artwork incomplete",first(2,3,2,3,2,STRIDE,part(data,0,5)));
        rejected("artwork incomplete");
        rejected("artwork overflow",first(2,3,2,3,2,STRIDE,part(data,0,8)),later(1,data));
        rejected("artwork sequence",first(2,3,2,3,2,STRIDE,part(data,0,8)),
            first(2,3,2,3,2,STRIDE,part(data,0,8)));
        rejected("artwork sequence",first(2,3,2,3,2,STRIDE,part(data,0,4)),
            later(1,part(data,4,8)),later(1,part(data,4,8)));
    }

    @Test public void leastRecentlyUsedIsEvictedByBytes() throws IOException {
        ArtworkCache cache=new ArtworkCache(48); // two 24-byte images
        int session=cache.newSession();
        ArtworkImage a=image(2), b=image(2), c=image(2);
        assertTrue(cache.put(session,"x","a",a));
        assertTrue(cache.put(session,"x","b",b));
        assertNotNull(cache.get("x","a")); // now b is the oldest
        assertTrue(cache.put(session,"x","c",c));
        assertNull(cache.get("x","b"));
        assertEquals(48,cache.usedBytes());
        assertTrue(cache.put(session,"x","a",b)); // replacing does not grow
        assertEquals(48,cache.usedBytes());
        assertFalse(new ArtworkCache(23).put(0,"x","a",a));
    }

    @Test public void sharedTitlesStaySeparateAndOldSessionsAreRefused() throws IOException {
        ArtworkCache cache=new ArtworkCache(1000);
        int old=cache.newSession();
        ArtworkImage one=image(2), two=image(3);
        cache.put(old,"First Artist","Greatest Hits",one);
        cache.put(old,"Second Artist","Greatest Hits",two);
        assertTrue(cache.get("First Artist","Greatest Hits")==one);
        assertTrue(cache.get("Second Artist","Greatest Hits")==two);
        int next=cache.newSession();
        assertNull(cache.get("First Artist","Greatest Hits"));
        assertEquals(0,cache.usedBytes());
        assertFalse("a late reply from the old device",cache.put(old,"First Artist","Greatest Hits",one));
        assertTrue(cache.put(next,"First Artist","Greatest Hits",one));
    }
}
