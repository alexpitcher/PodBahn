package org.podbahn.app;

import java.io.IOException;

/**
 * Bench-only stand-in for a genuine Apple authentication coprocessor. Answers
 * CoprocessorAuth's register reads with a correctly-shaped certificate and
 * signature: plausible lengths and chunking, content either arbitrary filler
 * or supplied bytes (e.g. a self-signed test certificate). Never ship this:
 * it exists to test whether this specific unit's firmware checks the
 * certificate/signature content, or only the protocol shape. Not a genuine
 * MFi credential; produces nothing a real iPod authentication check should
 * accept in general.
 */
final class FakeAuthBus implements CoprocessorAuth.Bus {
    private static final int DEVICE_ID=0x04, PROTOCOL_MAJOR=0x02, CONTROL=0x10,
        RESPONSE_LENGTH=0x11, RESPONSE=0x12, CHALLENGE_LENGTH=0x20, CHALLENGE=0x21,
        CERTIFICATE_LENGTH=0x30, CERTIFICATE=0x31, PAGE=128;
    private final byte[] certificate;
    private final int deviceId;

    FakeAuthBus(int certificateLength, int deviceId) { this(certificateLength,deviceId,-1); }

    /** kindMarker, if >=0, is written as certificate byte 0 instead of the filler counter:
     * a guess at whatever field picks verifier kind 1 (RSA) or 2 (alternate). -1 leaves it
     * as plain filler. */
    FakeAuthBus(int certificateLength, int deviceId, int kindMarker) {
        this.certificate=new byte[certificateLength];
        for (int i=0; i<certificateLength; i++) certificate[i]=(byte)i;
        if (kindMarker>=0 && certificateLength>0) certificate[0]=(byte)kindMarker;
        this.deviceId=deviceId;
    }

    /** Use real (if not Apple-signed) certificate bytes, e.g. a self-signed DER blob,
     * instead of filler -- to test whether the unit's certificate-parsing code wants a
     * well-formed certificate, as distinct from real Apple CA-signed content. */
    FakeAuthBus(byte[] certificate, int deviceId) {
        this.certificate=certificate;
        this.deviceId=deviceId;
    }

    public byte[] read(int register, int length, int timeoutMs) throws IOException {
        if (register==PROTOCOL_MAJOR && length==1) return new byte[] {2};
        if (register==DEVICE_ID && length==4)
            return new byte[] {(byte)(deviceId>>>24),(byte)(deviceId>>>16),(byte)(deviceId>>>8),(byte)deviceId};
        if (register==CERTIFICATE_LENGTH && length==2)
            return new byte[] {(byte)(certificate.length>>>8),(byte)certificate.length};
        if (register>=CERTIFICATE && register<CERTIFICATE+(certificate.length+PAGE-1)/PAGE) {
            int at=(register-CERTIFICATE)*PAGE;
            int n=Math.min(length, certificate.length-at);
            byte[] b=new byte[length];
            if (n>0) System.arraycopy(certificate,at,b,0,n);
            return b;
        }
        if (register==CONTROL && length==1) return new byte[] {0x10}; // ready immediately
        if (register==RESPONSE_LENGTH && length==2) return new byte[] {0,(byte)0x80}; // 128-byte signature
        if (register==RESPONSE) { byte[] b=new byte[length]; for (int i=0;i<length;i++) b[i]=(byte)(0x55+i); return b; } // arbitrary, unsigned
        throw new IOException("FakeAuthBus: unexpected read register 0x"+Integer.toHexString(register));
    }
    public void write(int register, byte[] data, int timeoutMs) { /* accepted, not inspected */ }
    public void close() { }
}
