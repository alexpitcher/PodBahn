package org.podbahn.app;

import java.io.IOException;

/**
 * A real Apple accessory certificate (bundled at {@code assets/accessory_cert.bin}), paired
 * with a non-functional signature. This authenticates only against firmware whose
 * device-signature check has been patched to always succeed -- e.g. RepriseOS's
 * iap-auth-bypass extension on an iPod Classic -- see docs/authentication.md. A stock
 * iPod performs a genuine signature check and rejects the mock response, refusing
 * authenticated lingoes. There is no real coprocessor here: CONTROL, RESPONSE_LENGTH and
 * RESPONSE are all answered immediately with fixed values, since the patched firmware
 * never actually verifies the signature bytes.
 */
final class ReplayAuthBus implements CoprocessorAuth.Bus {
    private static final int DEVICE_ID=0x04, PROTOCOL_MAJOR=0x02, CONTROL=0x10,
        RESPONSE_LENGTH=0x11, RESPONSE=0x12, CERTIFICATE_LENGTH=0x30, CERTIFICATE=0x31, PAGE=128;
    private final byte[] certificate;
    private final int deviceId;

    ReplayAuthBus(byte[] certificate, int deviceId) throws IOException {
        if (certificate.length<1 || certificate.length>1280) throw new IOException("certificate length");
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
        if (register==CONTROL && length==1) return new byte[] {0x10};
        if (register==RESPONSE_LENGTH && length==2) return new byte[] {0,(byte)0x80};
        if (register==RESPONSE) return new byte[length]; // no real signature is ever produced
        throw new IOException("ReplayAuthBus: unexpected read register 0x"+Integer.toHexString(register));
    }
    public void write(int register, byte[] data, int timeoutMs) { }
    public void close() { }
}
