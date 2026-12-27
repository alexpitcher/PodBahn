package org.podbahn.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Database indices are relative to the device's current selection, not queue indices. */
final class CarLibrary {
    enum Category {
        PLAYLIST(1), ARTIST(2), ALBUM(3), GENRE(4), TRACK(5), COMPOSER(6);
        final int id;
        Category(int id) { this.id=id; }
    }
    private final CarLink link;
    CarLibrary(CarLink link) { this.link=link; }

    void reset() throws IOException { link.exchange(Iap.command(0x16)); }
    long count(Category c) throws IOException {
        byte[] reply=link.exchange(Iap.command(0x18,c.id));
        return Iap.number(Iap.response(reply,0x18,4),3);
    }
    void select(Category c,int index) throws IOException {
        synchronized(link) {
            if (index<0 || index>=count(c)) throw new IllegalArgumentException("selection");
            link.exchange(Iap.command(0x17,c.id,index>>>24,index>>>16&255,index>>>8&255,index&255));
        }
    }
    /** Starts playing the current database selection at this row. The row is not a queue index. */
    void play(int row) throws IOException {
        if (row<0) throw new IllegalArgumentException("row");
        link.exchange(Iap.indexed(Iap.PLAY_SELECTION,row));
    }
    List<String> page(Category c,int start,int limit) throws IOException {
        if (start<0 || limit<1 || limit>64) throw new IllegalArgumentException("page");
        synchronized(link) {
            int n=(int)Math.min(limit,count(c)-start);
            List<String> names=new ArrayList<>();
            if (n<=0) return names;
            link.request(Iap.command(0x1a,c.id,start>>>24,start>>>16&255,start>>>8&255,start&255,0,0,0,n), frame -> {
                byte[] p=Iap.response(frame,0x1a,5);
                if (Iap.number(p,3)!=(long)start+names.size()) throw new IOException("record out of order");
                names.add(Iap.string(p,7));
                return names.size()==n;
            });
            return names;
        }
    }
    static int word(byte[] p,int at) { return Iap.u(p[at])*256+Iap.u(p[at+1]); }

    static final class Artwork implements CarLink.Collector {
        int format,width,height,stride,sequence,used;
        int insetLeft,insetTop,insetRight,insetBottom;
        byte[] pixels;
        public boolean accept(byte[] frame) throws IOException {
            byte[] p=Iap.response(frame,0x10,sequence==0?0:3);
            if (sequence==0 && p.length<22) return true; // This track has no artwork.
            if (word(p,3)!=sequence) throw new IOException("artwork sequence");
            int offset=5;
            if (sequence==0) {
                format=Iap.u(p[5]);
                width=word(p,6);
                height=word(p,8);
                insetLeft=word(p,10);
                insetTop=word(p,12);
                insetRight=word(p,14);
                insetBottom=word(p,16);
                long row=Iap.number(p,18);
                if (width<1 || width>2048 || height<1 || height>2048 || row<1 ||
                        row>8192 || row*height>4194304) throw new IOException("artwork size");
                stride=(int)row;
                pixels=new byte[stride*height];
                offset=22;
            }
            if (p.length-offset>pixels.length-used) throw new IOException("artwork overflow");
            System.arraycopy(p,offset,pixels,used,p.length-offset);
            used+=p.length-offset;
            sequence++;
            return used==pixels.length;
        }
    }
    List<Integer> formats() throws IOException {
        byte[] p=Iap.response(link.exchange(Iap.command(14)),14,0);
        if ((p.length-3)%7!=0) throw new IOException("artwork format record");
        List<Integer> ids=new ArrayList<>();
        for (int i=3;i<p.length;i+=7) ids.add(word(p,i));
        return ids;
    }
    Artwork artwork(int queueIndex,int format) throws IOException {
        if (queueIndex<0 || format<0 || format>65535) throw new IllegalArgumentException("artwork");
        Artwork result=new Artwork();
        link.request(Iap.command(16,queueIndex>>>24,queueIndex>>>16&255,queueIndex>>>8&255,
            queueIndex&255,format>>>8,format&255,0,0,0,0),result);
        return result;
    }
}
