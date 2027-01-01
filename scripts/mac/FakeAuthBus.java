package org.podbahn.app;

import java.io.IOException;

/**
 * Bench-only stand-in for a genuine Apple authentication coprocessor. Answers
 * CoprocessorAuth's register reads with a correctly-shaped but unsigned
 * certificate and signature: plausible lengths and chunking, arbitrary
 * content. Never ship this: it exists to test whether this specific unit's
 * firmware checks the certificate/signature content, or only the protocol
 * shape. Not a genuine MFi credential; produces nothing a real iPod
 * authentication check should accept in general.
 */
final class FakeAuthBus implements CoprocessorAuth.Bus {
    private static final int DEVICE_ID=0x04, PROTOCOL_MAJOR=0x02, CONTROL=0x10,
        RESPONSE_LENGTH=0x11, RESPONSE=0x12, CHALLENGE_LENGTH=0x20, CHALLENGE=0x21,
        CERTIFICATE_LENGTH=0x30, CERTIFICATE=0x31, PAGE=128;
    private final int certificateLength;
    private final int deviceId;
    private final int kindMarker;

    FakeAuthBus(int certificateLength, int deviceId) { this(certificateLength,deviceId,-1); }

    /** kindMarker, if >=0, is written as certificate byte 0 instead of the filler counter:
     * a guess at whatever field picks verifier kind 1 (RSA) or 2 (alternate). -1 leaves it
     * as plain filler. */
    FakeAuthBus(int certificateLength, int deviceId, int kindMarker) {
        this.certificateLength=certificateLength;
        this.deviceId=deviceId;
        this.kindMarker=kindMarker;
    }

    private byte[] counter(int at, int n) {
        byte[] b=new byte[n];
        for (int i=0; i<n; i++) b[i]=(byte)(at+i);
        if (kindMarker>=0 && at==0 && n>0) b[0]=(byte)kindMarker;
        return b;
    }

    public byte[] read(int register, int length, int timeoutMs) throws IOException {
        if (register==PROTOCOL_MAJOR && length==1) return new byte[] {2};
        if (register==DEVICE_ID && length==4)
            return new byte[] {(byte)(deviceId>>>24),(byte)(deviceId>>>16),(byte)(deviceId>>>8),(byte)deviceId};
        if (register==CERTIFICATE_LENGTH && length==2)
            return new byte[] {(byte)(certificateLength>>>8),(byte)certificateLength};
        if (register>=CERTIFICATE && register<CERTIFICATE+(certificateLength+PAGE-1)/PAGE)
            return counter((register-CERTIFICATE)*PAGE, length);
        if (register==CONTROL && length==1) return new byte[] {0x10}; // ready immediately
        if (register==RESPONSE_LENGTH && length==2) return new byte[] {0,(byte)0x80}; // 128-byte signature
        if (register==RESPONSE) return counter(0x55, length); // arbitrary, unsigned
        throw new IOException("FakeAuthBus: unexpected read register 0x"+Integer.toHexString(register));
    }
    public void write(int register, byte[] data, int timeoutMs) { /* accepted, not inspected */ }
    public void close() { }
}
