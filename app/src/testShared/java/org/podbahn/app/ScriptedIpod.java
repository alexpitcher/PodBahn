package org.podbahn.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * A scripted iPod at the HID report boundary: identification, Extended Interface, database
 * browsing, position and seek, artwork. It shares only the frame codec with the app.
 */
public class ScriptedIpod implements CarLink.Reports {
    public static final class Song {
        final String title, artist, album;
        Song(String title,String artist,String album) { this.title=title; this.artist=artist; this.album=album; }
    }
    public final HidFraming hid=new HidFraming(new HidFraming.Definition(1,63));
    public final List<Song> songs=new ArrayList<>();
    /** Commands received, as lingo:command. */
    public final List<String> seen=Collections.synchronizedList(new ArrayList<>());

    // Faults and variations a test may set at any time.
    public volatile boolean refusePlay, refuseSeek, ignoreSeek, noSeekLingo, needsAuth, silent, noArtwork;
    public volatile int closes;

    private final ArrayDeque<byte[]> replies=new ArrayDeque<>();
    private final List<byte[]> fragments=new ArrayList<>();
    private List<Integer> queue=new ArrayList<>();
    private List<Integer> selection=new ArrayList<>();
    private int position;
    private boolean digitalAudio;
    private long elapsed=42000;
    private boolean playing;

    public ScriptedIpod() {
        String[][] records={
            {"Relay","Radio Coast","Static","Carrier"},
            {"Glasshouse","Arden","Botanica","Pane"},
            {"Night Service","Night Transit","Midnight Junction","Autobahn Lights"},
            {"Road Sessions","Signal Archive","Northbound","After the Rain","Last Exit"},
            {"Low Sun","Mae Field","Late Summer","Dusk"},
            {"Meridian","August Blue","Pacific","Tide"},
            {"Telemetry","Line Eight","Return Path","Uplink"}};
        for (String[] r:records) for (int i=2;i<r.length;i++) songs.add(new Song(r[i],r[1],r[0]));
        for (int i=0;i<songs.size();i++) queue.add(i);
        selection=new ArrayList<>(queue);
        position=indexOf("Northbound");
    }
    private int indexOf(String title) {
        for (int i=0;i<songs.size();i++) if (songs.get(i).title.equals(title)) return i;
        throw new IllegalArgumentException(title);
    }
    public synchronized String nowPlaying() { return songs.get(queue.get(position)).title; }
    public synchronized boolean isPlaying() { return playing; }
    public synchronized long elapsed() { return elapsed; }
    public int count(String command) {
        int n=0;
        synchronized(seen) { for (String s:seen) if (s.equals(command)) n++; }
        return n;
    }

    @Override public synchronized void write(byte[] report,int timeout) throws IOException {
        fragments.add(report);
        if ((report[1]&2)!=0) return;
        byte[] p=Iap.payload(hid.decode(fragments));
        fragments.clear();
        if (silent) return;
        handle(p);
    }
    @Override public synchronized byte[] read(int timeout) throws IOException {
        byte[] next=replies.poll();
        if (next==null) throw new IOException("HID input timeout");
        return next;
    }
    @Override public synchronized void close() { closes++; replies.clear(); fragments.clear(); }

    private void reply(int... payload) { replies.addAll(hid.encode(Iap.frame(payload))); }
    private void extended(int command,byte... data) {
        int[] p=new int[3+data.length]; p[0]=4; p[2]=command;
        for (int i=0;i<data.length;i++) p[3+i]=data[i]&255;
        reply(p);
    }
    private static byte[] number(long n) { return new byte[]{(byte)(n>>>24),(byte)(n>>>16),(byte)(n>>>8),(byte)n}; }
    private static byte[] join(byte[]... parts) {
        int n=0; for (byte[] p:parts) n+=p.length;
        byte[] out=new byte[n]; int at=0;
        for (byte[] p:parts) { System.arraycopy(p,0,out,at,p.length); at+=p.length; }
        return out;
    }
    private static byte[] text(String s) {
        byte[] b=s.getBytes(StandardCharsets.UTF_8);
        return Arrays.copyOf(b,b.length+1);
    }
    private void acknowledge(int command,int status) { reply(4,0,1,status,0,command); }

    /** Names in the current selection, one category at a time, sorted as an iPod would. */
    private List<String> names(int category) {
        List<String> out=new ArrayList<>();
        if (category==5) { for (int i:selection) out.add(songs.get(i).title); return out; }
        for (int i:selection) {
            String name=category==2 ? songs.get(i).artist : songs.get(i).album;
            if (!out.contains(name)) out.add(name);
        }
        Collections.sort(out);
        return out;
    }
    private long duration() { return 216000+1000L*queue.get(position); }

    private void handle(byte[] p) throws IOException {
        int lingo=p[0]&255, command=p[1]&255;
        if (lingo==0) {
            seen.add("0:"+command);
            if (command==19) {
                digitalAudio=(p[4]&4)!=0;
                if (noSeekLingo && (p[5]&8)!=0) reply(0,2,4,19);
                else reply(0,2,0,19);
                if (needsAuth) reply(0,20);
                else if (digitalAudio) reply(10,2);
            } else if (command==5) {
                reply(0,2,0,5);
                if (digitalAudio) reply(10,4,0,0,0xac,0x44);
            }
            else if (command==15) reply(0,16,p[2]&255,1,14);
            return;
        }
        if (lingo==10) { seen.add("10:"+command); return; }
        if (lingo==3) {
            seen.add("3:"+command);
            if (command==Iap.GET_STATE_INFO) {
                byte[] at=number(elapsed);
                reply(3,13,0,at[0]&255,at[1]&255,at[2]&255,at[3]&255);
            } else if (command==Iap.SET_STATE_INFO) {
                if (refuseSeek) reply(3,0,7,command);
                else {
                    if (!ignoreSeek) elapsed=Iap.number(p,3);
                    reply(3,0,0,command);
                }
            }
            return;
        }
        int cmd=p[2]&255;
        seen.add("4:"+cmd);
        switch (cmd) {
            case Iap.POSITION: extended(31,number(position)); break;
            case Iap.COUNT: extended(0x36,number(queue.size())); break;
            case Iap.TITLE: case Iap.ARTIST: case Iap.ALBUM: {
                Song s=songs.get(queue.get((int)Iap.number(p,3)));
                extended(cmd+1,text(cmd==Iap.TITLE ? s.title : cmd==Iap.ARTIST ? s.artist : s.album));
                break;
            }
            case Iap.STATUS:
                extended(29,join(number(duration()),number(elapsed),new byte[]{(byte)(playing?1:2)}));
                break;
            case Iap.CONTROL: {
                int c=p[3]&255;
                if (c==Iap.PLAY && refusePlay) { acknowledge(cmd,4); break; }
                if (c==Iap.PLAY) playing=true;
                else if (c==Iap.PAUSE) playing=false;
                else if (c==Iap.NEXT) { position=(position+1)%queue.size(); elapsed=0; }
                else if (c==Iap.PREVIOUS) { position=(position+queue.size()-1)%queue.size(); elapsed=0; }
                acknowledge(cmd,0);
                break;
            }
            case 0x16:
                selection=new ArrayList<>();
                for (int i=0;i<songs.size();i++) selection.add(i);
                acknowledge(cmd,0);
                break;
            case 0x17: {
                int category=p[3]&255;
                String name=names(category).get((int)Iap.number(p,4));
                List<Integer> kept=new ArrayList<>();
                for (int i:selection)
                    if (name.equals(category==2 ? songs.get(i).artist : songs.get(i).album)) kept.add(i);
                selection=kept;
                acknowledge(cmd,0);
                break;
            }
            case 0x18: extended(0x19,number(names(p[3]&255).size())); break;
            case 0x1a: {
                List<String> all=names(p[3]&255);
                int start=(int)Iap.number(p,4), n=(int)Iap.number(p,8);
                for (int i=start;i<start+n && i<all.size();i++) extended(0x1b,join(number(i),text(all.get(i))));
                break;
            }
            case Iap.PLAY_SELECTION:
                queue=new ArrayList<>(selection);
                position=(int)Iap.number(p,3);
                elapsed=0; playing=true;
                acknowledge(cmd,0);
                break;
            case 14: extended(15,new byte[]{4,1,(byte)0,(byte)64,(byte)0,(byte)64,0}); break;
            case 16: {
                if (noArtwork) { extended(17,new byte[]{0,0}); break; }
                // 64x64 RGB565, a flat colour per album with a light disc.
                int side=64, stride=side*2;
                Song s=songs.get(queue.get((int)Iap.number(p,3)));
                int base=(s.album.hashCode()&0x7bef)|0x0208;
                byte[] pixels=new byte[stride*side];
                for (int y=0;y<side;y++) for (int x=0;x<side;x++) {
                    int v=(x-40)*(x-40)+(y-26)*(y-26)<100 ? 0xff36 : base;
                    pixels[y*stride+x*2]=(byte)v; pixels[y*stride+x*2+1]=(byte)(v>>8);
                }
                int sent=0, sequence=0;
                while (sent<pixels.length) {
                    int chunk=Math.min(200,pixels.length-sent);
                    byte[] head=sequence==0
                        ? new byte[]{0,0,2,0,(byte)side,0,(byte)side,0,0,0,0,0,(byte)side,0,(byte)side,0,0,0,(byte)stride}
                        : new byte[]{(byte)(sequence>>8),(byte)sequence};
                    extended(17,join(head,Arrays.copyOfRange(pixels,sent,sent+chunk)));
                    sent+=chunk; sequence++;
                }
                break;
            }
            default: acknowledge(cmd,4);
        }
    }
}
