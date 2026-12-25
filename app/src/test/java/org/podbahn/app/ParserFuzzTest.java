package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.*;

/**
 * Device-controlled bytes must be parsed or cleanly rejected. Seeds are fixed so
 * a failure reproduces; set PODBAHN_FUZZ to a round count for a longer local run.
 */
public class ParserFuzzTest {
    private static final int ROUNDS=Integer.parseInt(
        System.getenv().getOrDefault("PODBAHN_FUZZ","20000"));
    private interface Parser { void parse(byte[] input) throws Exception; }

    private static byte[] mutate(Random r,byte[] seed) {
        byte[] out=seed.clone();
        if (r.nextInt(4)==0) out=Arrays.copyOf(out,r.nextInt(out.length+16));
        for (int n=r.nextInt(5); n>=0 && out.length>0; n--) {
            int at=r.nextInt(out.length);
            int[] edges={0,1,2,0x55,0x7f,0x80,0xfe,0xff,r.nextInt(256)};
            out[at]=(byte)edges[r.nextInt(edges.length)];
        }
        return out;
    }
    private static void fuzz(Parser parser,byte[]... seeds) {
        Random r=new Random(0x1AB);
        for (int i=0;i<ROUNDS;i++) {
            byte[] input=mutate(r,seeds[r.nextInt(seeds.length)]);
            try { parser.parse(input); }
            catch (IllegalArgumentException | IOException expected) { }
            catch (Exception | Error bug) {
                throw new AssertionError("round "+i+" input "+Arrays.toString(input),bug);
            }
        }
    }
    private static byte[] b(int... values) {
        byte[] out=new byte[values.length];
        for (int i=0;i<values.length;i++) out[i]=(byte)values[i];
        return out;
    }

    @Test public void frames() {
        fuzz(in -> {
            byte[] p=Iap.payload(in);
            assertTrue(p.length>0);
        },Iap.command(Iap.STATUS),Iap.frame(4,0,33,65,0));
    }
    @Test public void typedReplies() {
        // Mutate the payload and re-frame, so the checksum does not hide the parsers.
        fuzz(in -> {
            if (in.length<1 || in.length>255) return;
            int[] p=new int[in.length];
            for (int i=0;i<in.length;i++) p[i]=in[i]&255;
            byte[] frame=Iap.frame(p);
            try { Iap.acknowledge(frame,Iap.CONTROL); } catch (IllegalArgumentException expected) { }
            byte[] reply=Iap.response(frame,Iap.TITLE,1);
            Iap.string(reply,3);
        },b(4,0,33,65,0),b(4,0,1,4,0,41));
    }
    @Test public void artworkPackets() {
        fuzz(in -> {
            if (in.length<1 || in.length>255) return;
            int[] p=new int[in.length];
            for (int i=0;i<in.length;i++) p[i]=in[i]&255;
            CarLibrary.Artwork art=new CarLibrary.Artwork();
            byte[] frame=Iap.frame(p);
            art.accept(frame);
            art.accept(frame);
        },b(4,0,17,0,0,2,0,2,0,1,0,0,0,0,0,2,0,1,0,0,0,4,1,2),b(4,0,17,0,1,3,4));
    }
    @Test public void hidReports() {
        HidFraming hid=new HidFraming(new HidFraming.Definition(1,8),new HidFraming.Definition(2,32));
        List<byte[]> split=new HidFraming(new HidFraming.Definition(1,8)).encode(Iap.command(Iap.STATUS,1,2,3,4));
        fuzz(in -> {
            List<byte[]> reports=new ArrayList<>(split);
            reports.set(Math.abs(Arrays.hashCode(in)%reports.size()),in);
            hid.decode(reports);
            hid.decode(Collections.singletonList(in));
        },split.get(0),split.get(1),hid.encode(Iap.mode(true)).get(0));
    }
    @Test public void reportDescriptors() {
        fuzz(in -> HidReportLayout.parse(in).summary(),
            b(0x85,1,0x75,8,0x95,3,0x81,2,0x91,2),b(0x75,8,0x95,4,0xa4,0x95,2,0x91,2,0xb4,0x81,2));
    }
    @Test public void configurationDescriptors() {
        fuzz(in -> UsbHidProbe.reportLength(in,5,7,0),
            b(9,2,27,0,1,5,0,128,50, 9,4,7,0,0,3,0,0,0, 9,0x21,0x11,1,0,1,0x22,8,0));
    }
}
