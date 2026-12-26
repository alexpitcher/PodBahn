package org.podbahn.app;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Read-only reader for the track list in iPod_Control/iTunes/iTunesDB, the library of an iPod in
 * disk mode. No accessory session or authentication is involved. The file is untrusted input:
 * every length is checked before use. Compressed (iTunesCDB) databases are not handled.
 */
final class ITunesDb {
    static final class Track {
        String title="", artist="", album="", genre="", path="";
        int lengthMs, number;
    }
    private static final int MAX_TRACKS=100_000, MAX_STRING=4096;
    private final ByteBuffer data;

    private ITunesDb(byte[] bytes) { data=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); }

    static List<Track> tracks(byte[] bytes) throws IOException {
        return new ITunesDb(bytes).read();
    }

    private List<Track> read() throws IOException {
        int header=chunk(0,"mhbd",data.capacity());
        int end=total(0,data.capacity());
        for (int at=header; at<end; ) {
            int body=at+chunk(at,"mhsd",end), next=at+total(at,end);
            if (number(at+12)==1) return list(body,next);
            at=next;
        }
        throw new IOException("no track list");
    }

    private List<Track> list(int at,int end) throws IOException {
        int header=chunk(at,"mhlt",end), count=number(at+8);
        if (count<0 || count>MAX_TRACKS) throw new IOException("track count");
        List<Track> tracks=new ArrayList<>();
        for (int item=at+header, i=0; i<count; i++) {
            int size=chunk(item,"mhit",end), whole=total(item,end);
            if (size<48) throw new IOException("short track record");
            Track track=new Track();
            track.lengthMs=number(item+40);
            track.number=number(item+44);
            strings(track,item+size,item+whole,number(item+12));
            tracks.add(track);
            item+=whole;
        }
        return tracks;
    }

    private void strings(Track track,int at,int end,int count) throws IOException {
        for (int i=0; i<count; i++) {
            chunk(at,"mhod",end);
            int whole=total(at,end), type=number(at+12);
            if (type>=1 && type<=5) {
                if (whole<40) throw new IOException("short string record");
                int length=number(at+28);
                if (length<0 || length>MAX_STRING || length>whole-40) throw new IOException("string length");
                byte[] raw=new byte[length];
                for (int b=0; b<length; b++) raw[b]=data.get(at+40+b);
                String value=new String(raw,number(at+24)==2 ? StandardCharsets.UTF_8 : StandardCharsets.UTF_16LE);
                if (type==1) track.title=value;
                else if (type==2) track.path=path(value);
                else if (type==3) track.album=value;
                else if (type==4) track.artist=value;
                else track.genre=value;
            }
            at+=whole;
        }
    }

    /** ":iPod_Control:Music:F00:ABCD.mp3" becomes a relative path that cannot leave the volume. */
    private static String path(String value) throws IOException {
        String result=value.replace(':','/');
        while (result.startsWith("/")) result=result.substring(1);
        for (String part:result.split("/"))
            if (part.equals("..") || part.indexOf('\\')>=0) throw new IOException("unsafe track path");
        return result;
    }

    /** Checks the tag and returns the header length. */
    private int chunk(int at,String tag,int end) throws IOException {
        if (at<0 || at>end-12) throw new IOException("truncated at "+tag);
        for (int i=0; i<4; i++) if (data.get(at+i)!=tag.charAt(i)) throw new IOException("expected "+tag);
        int header=number(at+4);
        if (header<12 || header>end-at) throw new IOException("bad "+tag+" header");
        return header;
    }

    private int total(int at,int end) throws IOException {
        int size=number(at+8);
        if (size<12 || size>end-at) throw new IOException("bad record length");
        return size;
    }

    private int number(int at) throws IOException {
        if (at<0 || at>data.capacity()-4) throw new IOException("truncated");
        return data.getInt(at);
    }
}
