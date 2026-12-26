package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The chip here is a fake with made-up bytes; no real certificate or signature is involved. */
public class CoprocessorAuthTest {
    private static final class FakeChip implements CoprocessorAuth.Bus {
        final byte[] certificate=new byte[300];
        byte[] challenge;
        boolean started, closed;
        int major=2;
        FakeChip() { for (int i=0;i<certificate.length;i++) certificate[i]=(byte)i; }
        public byte[] read(int register,int length,int timeoutMs) {
            byte[] out=new byte[length];
            if (register==0x02) out[0]=(byte)major;
            else if (register==0x04) out[2]=2;
            else if (register==0x30) { out[0]=1; out[1]=44; }
            else if (register>=0x31 && register<=0x33) System.arraycopy(certificate,(register-0x31)*128,out,0,length);
            else if (register==0x10) out[0]=(byte)(started?0x10:0);
            else if (register==0x11) out[1]=(byte)128;
            else if (register==0x12) java.util.Arrays.fill(out,(byte)0x5a);
            return out;
        }
        public void write(int register,byte[] data,int timeoutMs) {
            if (register==0x21) challenge=data.clone();
            if (register==0x10) started=true;
        }
        public void close() { closed=true; }
    }
    private static byte[] payload(byte[] frame) { return Iap.payload(frame); }

    @Test public void certificateGoesOutInSections() throws IOException {
        FakeChip chip=new FakeChip();
        CoprocessorAuth auth=new CoprocessorAuth(chip);
        assertEquals(0x200,auth.deviceId());
        ByteArrayOutputStream joined=new ByteArrayOutputStream();
        List<Integer> indices=new ArrayList<>();
        byte[] request={0,0x14};
        for (int i=0;i<3;i++) {
            byte[] p=payload(auth.respond(request,1000));
            assertEquals(0x15,p[1]); assertEquals(2,p[2]); assertEquals(2,p[5]);
            indices.add((int)p[4]);
            joined.write(p,6,p.length-6);
            request=new byte[] {0,2,0,0x15};
        }
        assertEquals(java.util.Arrays.asList(0,1,2),indices);
        assertArrayEquals(chip.certificate,joined.toByteArray());
        assertThrows(IOException.class,()->auth.respond(new byte[] {0,2,0,0x15},1000));
    }
    @Test public void challengeIsSignedByTheChip() throws IOException {
        FakeChip chip=new FakeChip();
        byte[] request=new byte[23]; request[1]=0x17; request[2]=7; request[21]=9; request[22]=1;
        byte[] p=payload(new CoprocessorAuth(chip).respond(request,1000));
        assertEquals(0x18,p[1]); assertEquals(130,p.length);
        assertEquals(20,chip.challenge.length);
        assertEquals(7,chip.challenge[0]); assertEquals(9,chip.challenge[19]);
    }
    @Test public void otherProtocolVersionsAreRefused() {
        FakeChip chip=new FakeChip(); chip.major=3;
        assertThrows(IOException.class,()->new CoprocessorAuth(chip));
    }
    /** The whole exchange through CarLink, as an iPod drives it. */
    @Test public void fullHandshakeReachesExtendedInterface() throws IOException {
        byte[] challenge=new byte[23]; challenge[1]=0x17;
        int[] ask=new int[23]; for (int i=0;i<23;i++) ask[i]=challenge[i];
        List<byte[]> ipod=new ArrayList<>(java.util.Arrays.asList(
            Iap.frame(0,2,0,19), Iap.frame(0,0x14), Iap.frame(0,2,0,0x15), Iap.frame(0,2,0,0x15),
            Iap.frame(0,0x16,0), Iap.frame(0,0x27,0), Iap.frame(ask), Iap.frame(0,0x19,0),
            Iap.frame(0,2,6,5,0,0,3,232), Iap.frame(0,2,0,5), Iap.frame(0,16,4,1,10)));
        List<byte[]> sent=new ArrayList<>();
        HidFraming framing=new HidFraming(new HidFraming.Definition(1,64));
        CarLink link=new CarLink(new CarLink.Reports() {
            final java.util.ArrayDeque<byte[]> queue=new java.util.ArrayDeque<>();
            public void write(byte[] report,int ms) { sent.add(report.clone()); }
            public byte[] read(int ms) {
                if (queue.isEmpty()) queue.addAll(framing.encode(ipod.remove(0)));
                return queue.remove();
            }
            public void close() {}
        },framing,framing);
        link.configure(new CoprocessorAuth(new FakeChip()),false);
        assertEquals(266,link.identify());
        assertTrue(link.authenticated());
        assertTrue(ipod.isEmpty());
    }
}
