package org.podbahn.app;

/** Transport-neutral player. Only the simulator is currently wired into the UI.
 * Exchange implementations must enforce a bounded timeout and serialize requests.
 */
public final class PlayerSession {
    public interface Transport { byte[] exchange(byte[] frame) throws java.io.IOException; }
    public static final class Snapshot {
        public final long index, durationMs, elapsedMs;
        public final String title, artist, album;
        public final boolean playing;
        Snapshot(long index,long durationMs,long elapsedMs,String title,String artist,String album,boolean playing){
            this.index=index; this.durationMs=durationMs; this.elapsedMs=elapsedMs;
            this.title=title; this.artist=artist; this.album=album; this.playing=playing;
        }
    }
    /** Indexed metadata used by the offline library. Count semantics on hardware remain unverified. */
    public static final class Track {
        public final long index;
        public final String title, artist, album;
        Track(long index,String title,String artist,String album) {
            this.index=index;this.title=title;this.artist=artist;this.album=album;
        }
    }
    /** GetCurrentPlayingTrackIndex answers -1 when nothing is queued. */
    static final long NO_TRACK=0xffffffffL;
    /** The queue moved during every attempt. Read again later. */
    static final class Unsettled extends java.io.IOException {
        Unsettled() { super("track changed during refresh"); }
    }
    private final Transport transport;
    public PlayerSession(Transport transport){this.transport=transport;}
    private byte[] read(int cmd,int minimum,byte[] request)throws java.io.IOException{
        return Iap.response(transport.exchange(request),cmd,minimum);
    }
    private String metadata(int cmd,long index)throws java.io.IOException{
        return Iap.string(read(cmd,1,Iap.indexed(cmd,index)),3);
    }
    /** Bounded demo library read. Never call repeatedly from the playback polling loop. */
    public synchronized java.util.List<Track> demoLibrary(int maximum)throws java.io.IOException {
        if(maximum<1 || maximum>1000) throw new IllegalArgumentException("library limit");
        long count=Iap.number(read(Iap.COUNT,4,Iap.command(Iap.COUNT)),3);
        if(count>maximum) throw new java.io.IOException("library exceeds demo limit");
        java.util.List<Track> tracks=new java.util.ArrayList<>();
        for(long i=0;i<count;i++) tracks.add(new Track(i,metadata(Iap.TITLE,i),metadata(Iap.ARTIST,i),metadata(Iap.ALBUM,i)));
        return java.util.Collections.unmodifiableList(tracks);
    }
    public synchronized Snapshot refresh()throws java.io.IOException{
        // Avoid presenting title/artist from a track that changed mid-query.
        for(int attempt=0;attempt<2;attempt++){
            long i=Iap.number(read(Iap.POSITION,4,Iap.command(Iap.POSITION)),3);
            if(i==NO_TRACK) {
                // There is no record to query, and play time fields are meaningless.
                int idle=Iap.u(read(Iap.STATUS,9,Iap.command(Iap.STATUS))[11]);
                if(idle>2) throw new java.io.IOException("unknown playback state");
                return new Snapshot(i,0,0,"","","",idle==1);
            }
            String t=metadata(Iap.TITLE,i),a=metadata(Iap.ARTIST,i),b=metadata(Iap.ALBUM,i);
            byte[] status=read(Iap.STATUS,9,Iap.command(Iap.STATUS));
            long end=Iap.number(read(Iap.POSITION,4,Iap.command(Iap.POSITION)),3);
            if(i!=end) continue;
            long duration=Iap.number(status,3),elapsed=Iap.number(status,7);
            int state=Iap.u(status[11]);
            if(state>2) throw new java.io.IOException("unknown playback state");
            return new Snapshot(i,duration,Math.min(duration,elapsed),t,a,b,state==1);
        }
        throw new Unsettled();
    }
    public synchronized void control(int control)throws java.io.IOException{
        if(control!=Iap.TOGGLE && control!=Iap.NEXT && control!=Iap.PREVIOUS) throw new IllegalArgumentException("unsupported control");
        Iap.acknowledge(transport.exchange(Iap.command(Iap.CONTROL,control)),Iap.CONTROL);
    }
    /** Sent once. The caller confirms by reading the position back. */
    public synchronized void seek(long millis)throws java.io.IOException{
        Iap.displayAcknowledge(transport.exchange(Iap.seek(millis)),Iap.SET_STATE_INFO);
    }
    public synchronized void jump(long index)throws java.io.IOException{
        Iap.acknowledge(transport.exchange(Iap.indexed(Iap.JUMP,index)),Iap.JUMP);
    }
}
