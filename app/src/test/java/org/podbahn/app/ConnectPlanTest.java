package org.podbahn.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConnectPlanTest {
    private static ClassicSwitch.Interface face(int id,int cls,int sub,int type) {
        ClassicSwitch.Interface h=new ClassicSwitch.Interface(id,cls,sub);
        h.endpoints.add(new ClassicSwitch.Endpoint(128,type,type==1 ? 5 : type,64));
        return h;
    }
    private static ClassicSwitch.Config config(int id,ClassicSwitch.Interface... faces) {
        ClassicSwitch.Config c=new ClassicSwitch.Config(id);
        c.interfaces.addAll(Arrays.asList(faces));
        return c;
    }
    private static final ClassicSwitch.Config DISK=config(1,face(0,8,6,2));
    private static final ClassicSwitch.Config CAR=config(2,face(0,1,2,1),face(2,3,0,3));

    private static ConnectPlan decide(int product,int active,List<String> volumes,boolean emulator) {
        return ConnectPlan.decide(new ConnectPlan.Inspection(product,active,Arrays.asList(DISK,CAR),volumes,emulator));
    }
    private static final List<String> NONE=Collections.emptyList();

    @Test public void accessoryModeConnectsWithoutSwitching() {
        ConnectPlan plan=decide(0x1261,2,NONE,false);
        assertNull(plan.block);
        assertFalse(plan.switching);
        assertTrue(plan.capture);
        assertEquals(2,plan.iface);
    }
    @Test public void aClassicInDiskModeSwitchesOnlyWhenTheHostHasReleasedStorage() {
        ConnectPlan plan=decide(0x1261,1,Arrays.asList("unmounted","removed"),false);
        assertTrue(plan.switching);
        assertEquals(2,plan.config);
        for (String state:new String[]{"mounted","mounted_ro","checking","ejecting","unmountable","bad_removal","unknown"})
            assertEquals(state,ConnectPlan.Block.STORAGE_MOUNTED,
                decide(0x1261,1,Arrays.asList("removed",state),false).block);
    }
    @Test public void otherModelsEmulatorsAndUnknownStateNeverSwitch() {
        assertEquals(ConnectPlan.Block.STORAGE_UNSUPPORTED,decide(0x1262,1,NONE,false).block);
        assertEquals(ConnectPlan.Block.STORAGE_PASSTHROUGH,decide(0x1261,1,NONE,true).block);
        assertEquals(ConnectPlan.Block.MODE_UNKNOWN,decide(0x1261,-1,NONE,false).block);
        assertEquals(ConnectPlan.Block.MODE_UNKNOWN,decide(0x1261,0,NONE,false).block);
    }
    @Test public void twoControlInterfacesAreNotGuessedBetween() {
        ConnectPlan.Inspection seen=new ConnectPlan.Inspection(0x1261,2,
            Arrays.asList(config(2,face(2,3,0,3),face(3,3,0,3))),new ArrayList<>(),false);
        assertEquals(ConnectPlan.Block.AMBIGUOUS,ConnectPlan.decide(seen).block);
    }
}
