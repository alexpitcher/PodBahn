package org.podbahn.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A large invented database that builds each record only when asked. 500 artists with five
 * albums of twenty tracks each: 50,000 tracks. Models selection the way PodBahn assumes it
 * behaves; no real iPod's behaviour is established by this.
 */
final class SyntheticLibrary implements CarLink.Reports {
    static final int ARTISTS=500, ALBUMS_EACH=5, TRACKS_EACH=20;
    static final int TRACKS=ARTISTS*ALBUMS_EACH*TRACKS_EACH;

    private final HidFraming hid=new HidFraming(new HidFraming.Definition(1,64));
    private final ArrayDeque<byte[]> replies=new ArrayDeque<>();
    final List<Integer> commands=new ArrayList<>();
    long generated;
    /** Records removed from the track list, to move the count under a reader. */
    int removedTracks;
    /** Applied just before the next retrieval, after its count was already answered. */
    int removeBeforeRetrieve;
    private int artist=-1, album=-1;

    CarLink connect() throws IOException {
        CarLink link=new CarLink(this,hid,hid);
        link.identify();
        commands.clear();
        return link;
    }

    private long count(int category) {
        if (category==CarLibrary.Category.ARTIST.id) return ARTISTS;
        if (category==CarLibrary.Category.ALBUM.id) return artist<0 ? ARTISTS*ALBUMS_EACH : ALBUMS_EACH;
        if (category==CarLibrary.Category.TRACK.id)
            return album>=0 ? TRACKS_EACH : artist>=0 ? ALBUMS_EACH*TRACKS_EACH : TRACKS-removedTracks;
        return 0; // playlists, genres and composers are empty
    }
    /** Index within the current selection to a name. Every seventh artist and every album repeats. */
    private String name(int category,int index) {
        generated++;
        if (category==CarLibrary.Category.ARTIST.id)
            return index%7==0 ? "Various" : "Ärtist Ω "+index+" 🎵";
        if (category==CarLibrary.Category.ALBUM.id) {
            int owner=artist<0 ? index/ALBUMS_EACH : artist;
            return "Greatest Hits "+(artist<0 ? index%ALBUMS_EACH : index)+" of "+owner;
        }
        int ownerAlbum=album>=0 ? album : (artist>=0 ? artist*ALBUMS_EACH : 0)+index/TRACKS_EACH;
        return "Трек "+ownerAlbum+"."+(index%TRACKS_EACH);
    }
    private void reply(int... payload) { replies.addAll(hid.encode(Iap.frame(payload))); }
    private void number(int command,long n) {
        reply(4,0,command,(int)(n>>>24)&255,(int)(n>>>16)&255,(int)(n>>>8)&255,(int)n&255);
    }
    private void text(int command,Long index,String value) {
        byte[] b=value.getBytes(StandardCharsets.UTF_8);
        int head=index==null ? 3 : 7;
        int[] p=new int[head+b.length+1];
        p[0]=4; p[2]=command;
        if (index!=null) for (int i=0;i<4;i++) p[3+i]=(int)(index>>>(24-8*i))&255;
        for (int i=0;i<b.length;i++) p[head+i]=b[i]&255;
        reply(p);
    }

    @Override public void write(byte[] report,int ms) throws IOException {
        byte[] p=Iap.payload(hid.decode(Collections.singletonList(report)));
        if (p[0]==0) {
            if (p[1]==15) reply(0,16,p[2]&255,1,9);
            return;
        }
        int command=Iap.u(p[2]);
        commands.add(command);
        switch (command) {
            case 0x16: artist=album=-1; reply(4,0,1,0,0,command); break;
            case 0x18: number(0x19,count(Iap.u(p[3]))); break;
            case 0x17: {
                int category=Iap.u(p[3]), index=(int)Iap.number(p,4);
                if (category==CarLibrary.Category.ARTIST.id) { artist=index; album=-1; }
                else if (category==CarLibrary.Category.ALBUM.id) album=artist<0 ? index : artist*ALBUMS_EACH+index;
                reply(4,0,1,0,0,command);
                break;
            }
            case 0x1a: {
                int category=Iap.u(p[3]), start=(int)Iap.number(p,4), n=(int)Iap.number(p,8);
                removedTracks+=removeBeforeRetrieve;
                removeBeforeRetrieve=0;
                if (start+n>count(category)) reply(4,0,1,4,0,command);
                else for (int i=start;i<start+n;i++) text(0x1b,(long)i,name(category,i));
                break;
            }
            // The play queue is separate from the database selection above.
            case Iap.POSITION: number(Iap.POSITION+1,3); break;
            case Iap.TITLE: case Iap.ARTIST: case Iap.ALBUM: text(command+1,null,"Queued "+Iap.number(p,3)); break;
            case Iap.STATUS: reply(4,0,Iap.STATUS+1,0,1,0,0,0,0,0,0,1); break;
            default: throw new IOException("unexpected command "+command);
        }
    }
    @Override public byte[] read(int ms) throws IOException {
        if (replies.isEmpty()) throw new IOException("silent");
        return replies.remove();
    }
    @Override public void close() {}
}
