package org.podbahn.app;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** The refusal rules for the guarded Classic mode change, free of Android types. */
final class ClassicSwitch {
    static final int PRODUCT=0x1261;

    static final class Endpoint {
        final int direction, type, attributes, packet;
        Endpoint(int direction,int type,int attributes,int packet) {
            this.direction=direction; this.type=type; this.attributes=attributes; this.packet=packet;
        }
    }
    static final class Interface {
        final int id, cls, sub;
        final List<Endpoint> endpoints=new ArrayList<>();
        Interface(int id,int cls,int sub) { this.id=id; this.cls=cls; this.sub=sub; }
    }
    static final class Config {
        final int id;
        final List<Interface> interfaces=new ArrayList<>();
        Config(int id) { this.id=id; }
    }

    /** Active must hold storage; target must hold HID input and audio capture, and no storage. */
    static void checkDescriptors(int product,int active,int target,int hid,List<Config> configs)
            throws IOException {
        if (product!=PRODUCT || target<=0) throw new IOException("Classic only");
        boolean disk=false, found=false, input=false, capture=false;
        for (Config config : configs) {
            if (config.id==target) found=true;
            for (Interface h : config.interfaces) {
                if (config.id==active && h.cls==8) disk=true;
                if (config.id!=target) continue;
                if (h.cls==8) throw new IOException("storage in target");
                for (Endpoint ep : h.endpoints) {
                    if (ep.direction!=128 || (ep.packet&2047)==0) continue;
                    if (h.id==hid && h.cls==3 && ep.type==3) input=true;
                    if (h.cls==1 && h.sub==2 && ep.type==1 && (ep.attributes&48)!=16) capture=true;
                }
            }
        }
        if (active<=0 || active==target || !disk || !found || !input || !capture)
            throw new IOException("unexpected source or target configuration");
    }
    /** A switch needs one unambiguous device. */
    static void checkSole(int matches) throws IOException {
        if (matches!=1) throw new IOException("need exactly one matching Apple device");
    }
    /** Android's volume states. Anything but cleanly gone counts as in use. */
    static void checkRemovableVolume(String state) throws IOException {
        if (!"unmounted".equals(state) && !"removed".equals(state))
            throw new IOException("removable storage still present or busy");
    }
    private ClassicSwitch() {}
}
