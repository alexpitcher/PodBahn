package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/** Databases here are synthetic. */
public class ITunesDbTest {
    private static byte[] record(String tag,int header,int third,byte[] body) {
        ByteBuffer b=ByteBuffer.allocate(header+body.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put(tag.getBytes(StandardCharsets.US_ASCII)).putInt(header).putInt(third);
        b.position(header);
        b.put(body);
        return b.array();
    }
    private static byte[] string(int type,String value) {
        byte[] text=value.getBytes(StandardCharsets.UTF_16LE);
        byte[] out=record("mhod",24,40+text.length,new byte[16+text.length]);
        ByteBuffer b=ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(12,type).putInt(24,1).putInt(28,text.length);
        System.arraycopy(text,0,out,40,text.length);
        return out;
    }
    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for (byte[] part:parts) out.write(part,0,part.length);
        return out.toByteArray();
    }
    private static byte[] database(String path) {
        byte[] strings=join(string(1,"Song"),string(2,path),string(3,"Album"),string(4,"Artist"));
        byte[] track=record("mhit",156,156+strings.length,strings);
        ByteBuffer t=ByteBuffer.wrap(track).order(ByteOrder.LITTLE_ENDIAN);
        t.putInt(12,4).putInt(40,185000).putInt(44,3);
        byte[] list=join(record("mhlt",92,1,new byte[0]),track);
        byte[] set=record("mhsd",96,96+list.length,list);
        ByteBuffer.wrap(set).order(ByteOrder.LITTLE_ENDIAN).putInt(12,1);
        return record("mhbd",104,104+set.length,set);
    }

    @Test public void readsATrack() throws IOException {
        List<ITunesDb.Track> tracks=ITunesDb.tracks(database(":iPod_Control:Music:F00:AAAA.mp3"));
        assertEquals(1,tracks.size());
        ITunesDb.Track t=tracks.get(0);
        assertEquals("Song",t.title);
        assertEquals("Artist",t.artist);
        assertEquals("Album",t.album);
        assertEquals("iPod_Control/Music/F00/AAAA.mp3",t.path);
        assertEquals(185000,t.lengthMs);
        assertEquals(3,t.number);
    }
    @Test(expected=IOException.class) public void refusesAPathOutsideTheVolume() throws IOException {
        ITunesDb.tracks(database(":..:..:secret"));
    }
    @Test public void truncationIsAnErrorNeverACrash() {
        byte[] whole=database(":iPod_Control:Music:F00:AAAA.mp3");
        for (int length=0; length<whole.length; length++) {
            try { ITunesDb.tracks(Arrays.copyOf(whole,length)); fail("accepted "+length); }
            catch (IOException expected) { }
        }
    }
}
