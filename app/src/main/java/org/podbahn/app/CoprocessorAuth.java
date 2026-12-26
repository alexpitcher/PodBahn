package org.podbahn.app;

import java.io.IOException;
import java.util.Arrays;

/**
 * Accessory authentication 2.0 using a genuine Apple authentication coprocessor. The chip holds the
 * certificate and private key; this class only moves bytes between it and the iPod.
 * Register map as published in Apple's HomeKit ADK (HAPMFiHWAuth). The bus is supplied by the
 * caller. Not yet tried against a physical chip or iPod.
 */
final class CoprocessorAuth implements AccessoryAuth {
    /** One coprocessor on an I2C bus. Implementations handle addressing and the chip's NACK retries. */
    interface Bus extends AutoCloseable {
        byte[] read(int register,int length,int timeoutMs) throws IOException;
        void write(int register,byte[] data,int timeoutMs) throws IOException;
        @Override void close() throws IOException;
    }
    private static final int DEVICE_ID=0x04, PROTOCOL_MAJOR=0x02, ERROR=0x05, CONTROL=0x10,
        RESPONSE_LENGTH=0x11, RESPONSE=0x12, CHALLENGE_LENGTH=0x20, CHALLENGE=0x21,
        CERTIFICATE_LENGTH=0x30, CERTIFICATE=0x31, PAGE=128;
    private final Bus bus;
    private final int deviceId;
    private byte[] certificate;
    private int section;

    CoprocessorAuth(Bus bus) throws IOException {
        this.bus=bus;
        int major=bus.read(PROTOCOL_MAJOR,1,1000)[0]&255;
        if (major!=2) throw new IOException("coprocessor protocol "+major+" is not 2.x");
        deviceId=(int)Iap.number(bus.read(DEVICE_ID,4,1000),0);
    }
    public int deviceId() { return deviceId; }

    public byte[] respond(byte[] p,int timeoutMs) throws IOException {
        if (p.length<2 || p[0]!=0) throw new IOException("not an authentication request");
        switch (p[1]&255) {
            case 0x14: // GetDevAuthenticationInfo
                int length=word(bus.read(CERTIFICATE_LENGTH,2,timeoutMs));
                if (length<1 || length>1280) throw new IOException("certificate length");
                certificate=new byte[length];
                for (int at=0; at<length; at+=PAGE) {
                    int n=Math.min(PAGE,length-at);
                    System.arraycopy(bus.read(CERTIFICATE+at/PAGE,n,timeoutMs),0,certificate,at,n);
                }
                section=0;
                return section();
            case 0x02: // previous section accepted
                if (certificate==null || (section+1)*PAGE>=certificate.length)
                    throw new IOException("unexpected section acknowledgement");
                section++;
                return section();
            case 0x16: return null;
            case 0x17: // GetDevAuthenticationSignature: challenge, then a retry counter
                if (p.length!=23) throw new IOException("challenge length");
                return sign(Arrays.copyOfRange(p,2,22),timeoutMs);
            case 0x19: return null;
            default: throw new IOException("unknown authentication request");
        }
    }

    private byte[] section() {
        int at=section*PAGE, n=Math.min(PAGE,certificate.length-at);
        int[] payload=new int[6+n];
        payload[1]=0x15; payload[2]=2; payload[4]=section; payload[5]=(certificate.length-1)/PAGE;
        for (int i=0; i<n; i++) payload[6+i]=certificate[at+i]&255;
        return Iap.frame(payload);
    }

    private byte[] sign(byte[] challenge,int timeoutMs) throws IOException {
        long end=System.nanoTime()+timeoutMs*1_000_000L;
        bus.write(CHALLENGE_LENGTH,new byte[] {0,(byte)challenge.length},left(end));
        bus.write(CHALLENGE,challenge,left(end));
        bus.write(RESPONSE_LENGTH,new byte[] {0,(byte)0x80},left(end));
        bus.write(CONTROL,new byte[] {1},left(end));
        int status;
        while ((status=bus.read(CONTROL,1,left(end))[0]&0x70)!=0x10) {
            if (status!=0) throw new IOException("coprocessor error "+(bus.read(ERROR,1,left(end))[0]&255));
            try { Thread.sleep(20); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("interrupted"); }
        }
        int length=word(bus.read(RESPONSE_LENGTH,2,left(end)));
        if (length<1 || length>128) throw new IOException("signature length");
        byte[] signature=bus.read(RESPONSE,length,left(end));
        int[] payload=new int[2+length];
        payload[1]=0x18;
        for (int i=0; i<length; i++) payload[2+i]=signature[i]&255;
        return Iap.frame(payload);
    }

    private static int left(long end) throws IOException {
        long ms=(end-System.nanoTime())/1_000_000L;
        if (ms<=0) throw new IOException("coprocessor timeout");
        return (int)ms;
    }
    private static int word(byte[] b) { return (b[0]&255)<<8 | (b[1]&255); }
    public void close() throws IOException { bus.close(); }
}
