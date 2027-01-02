package org.podbahn.app;

import java.util.ArrayList;
import java.util.List;

/** What to do with one permitted Apple device, decided from evidence alone. Free of Android types. */
final class ConnectPlan {
    /** Read from the device and from the host, never from anything a person asserted. */
    static final class Inspection {
        final int product, active;
        final List<ClassicSwitch.Config> configs;
        final List<String> removableVolumes;
        /** The host is an emulator, so another computer may still hold the disk. */
        final boolean passthrough;
        Inspection(int product,int active,List<ClassicSwitch.Config> configs,List<String> removableVolumes,boolean passthrough) {
            this.product=product; this.active=active; this.configs=configs;
            this.removableVolumes=removableVolumes; this.passthrough=passthrough;
        }
    }
    enum Block { MODE_UNKNOWN, NO_CONTROL, AMBIGUOUS, STORAGE_UNSUPPORTED, STORAGE_PASSTHROUGH, STORAGE_MOUNTED }

    final Block block;
    final int config, iface;
    final boolean switching, capture;
    private ConnectPlan(Block block,int config,int iface,boolean switching,boolean capture) {
        this.block=block; this.config=config; this.iface=iface; this.switching=switching; this.capture=capture;
    }
    private static ConnectPlan blocked(Block why) { return new ConnectPlan(why,0,-1,false,false); }

    static boolean released(List<String> volumes) {
        for (String state:volumes) if (!"unmounted".equals(state) && !"removed".equals(state)) return false;
        return true;
    }
    private static boolean storage(ClassicSwitch.Config c) {
        for (ClassicSwitch.Interface h:c.interfaces) if (h.cls==8) return true;
        return false;
    }
    /** Interface ids that offer HID with an interrupt input. */
    private static List<Integer> controls(ClassicSwitch.Config c) {
        List<Integer> ids=new ArrayList<>();
        for (ClassicSwitch.Interface h:c.interfaces) {
            if (h.cls!=3 || ids.contains(h.id)) continue;
            for (ClassicSwitch.Endpoint ep:h.endpoints)
                if (ep.direction==128 && ep.type==3 && (ep.packet&2047)>0) { ids.add(h.id); break; }
        }
        return ids;
    }
    private static boolean capture(ClassicSwitch.Config c) {
        for (ClassicSwitch.Interface h:c.interfaces) {
            if (h.cls!=1 || h.sub!=2) continue;
            for (ClassicSwitch.Endpoint ep:h.endpoints)
                if (ep.direction==128 && ep.type==1 && (ep.attributes&48)!=16 && (ep.packet&2047)>0) return true;
        }
        return false;
    }
    /** A disk the host may still be picking up: no volume listed yet, or one still being checked. */
    static boolean settling(Inspection seen) {
        if (seen.product!=0x1261 || seen.passthrough) return false;
        boolean disk=false;
        for (ClassicSwitch.Config c:seen.configs) if (c.id==seen.active && storage(c)) disk=true;
        return disk && (seen.removableVolumes.isEmpty() || seen.removableVolumes.contains("checking"));
    }
    static ConnectPlan decide(Inspection seen) {
        ClassicSwitch.Config active=null;
        for (ClassicSwitch.Config c:seen.configs) if (c.id==seen.active) active=c;
        if (seen.active<=0 || active==null) return blocked(Block.MODE_UNKNOWN);
        if (!storage(active)) {
            List<Integer> ids=controls(active);
            if (ids.isEmpty()) return blocked(Block.NO_CONTROL);
            if (ids.size()>1) return blocked(Block.AMBIGUOUS);
            return new ConnectPlan(null,active.id,ids.get(0),false,capture(active));
        }
        // Automatic mode changes stay limited to the previously supported Classic.
        if (seen.product!=0x1261) return blocked(Block.STORAGE_UNSUPPORTED);
        if (seen.passthrough) return blocked(Block.STORAGE_PASSTHROUGH);
        ClassicSwitch.Config target=null;
        int targets=0, iface=-1;
        for (ClassicSwitch.Config c:seen.configs) {
            if (c==active || storage(c) || !capture(c)) continue;
            List<Integer> ids=controls(c);
            if (ids.size()!=1) continue;
            target=c; iface=ids.get(0); targets++;
        }
        if (targets==0) return blocked(Block.NO_CONTROL);
        if (targets>1) return blocked(Block.AMBIGUOUS);
        if (!released(seen.removableVolumes)) return blocked(Block.STORAGE_MOUNTED);
        return new ConnectPlan(null,target.id,iface,true,true);
    }
}
