package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/** Every route to a USB mode change that must be refused. Descriptors are synthetic. */
public class ClassicSwitchTest {
    private static ClassicSwitch.Interface intf(int id,int cls,int sub,ClassicSwitch.Endpoint... endpoints) {
        ClassicSwitch.Interface result=new ClassicSwitch.Interface(id,cls,sub);
        result.endpoints.addAll(Arrays.asList(endpoints));
        return result;
    }
    private static ClassicSwitch.Endpoint ep(int direction,int type,int attributes,int packet) {
        return new ClassicSwitch.Endpoint(direction,type,attributes,packet);
    }
    private static ClassicSwitch.Config config(int id,ClassicSwitch.Interface... interfaces) {
        ClassicSwitch.Config result=new ClassicSwitch.Config(id);
        result.interfaces.addAll(Arrays.asList(interfaces));
        return result;
    }
    private final ClassicSwitch.Config disk=config(1,intf(0,8,6));
    private final ClassicSwitch.Interface hid=intf(2,3,0,ep(128,3,3,64));
    private final ClassicSwitch.Interface audio=intf(1,1,2,ep(128,1,5,192));

    private void allowed(int product,int active,int target,int iface,ClassicSwitch.Config... configs) throws IOException {
        ClassicSwitch.checkDescriptors(product,active,target,iface,Arrays.asList(configs));
    }
    private void refused(int product,int active,int target,int iface,ClassicSwitch.Config... configs) {
        List<ClassicSwitch.Config> all=Arrays.asList(configs);
        assertThrows(IOException.class,()->ClassicSwitch.checkDescriptors(product,active,target,iface,all));
    }

    @Test public void expectedClassicLayoutIsAllowed() throws IOException {
        allowed(0x1261,1,2,2,disk,config(2,audio,hid));
    }
    @Test public void onlyTheClassicProduct() {
        refused(0x1260,1,2,2,disk,config(2,audio,hid));
    }
    @Test public void unknownOrUnchangedActiveValue() {
        refused(0x1261,-1,2,2,disk,config(2,audio,hid));
        refused(0x1261,0,2,2,disk,config(2,audio,hid));
        refused(0x1261,2,2,2,disk,config(2,audio,hid));
    }
    @Test public void missingTarget() {
        refused(0x1261,1,0,2,disk,config(2,audio,hid));
        refused(0x1261,1,3,2,disk,config(2,audio,hid));
    }
    @Test public void activeMustBeStorage() {
        refused(0x1261,1,2,2,config(1,intf(0,255,0)),config(2,audio,hid));
    }
    @Test public void targetMustNotExposeStorage() {
        refused(0x1261,1,2,2,disk,config(2,audio,hid,intf(3,8,6)));
    }
    @Test public void chosenHidInterfaceNeedsInterruptInput() {
        refused(0x1261,1,2,9,disk,config(2,audio,hid));
        refused(0x1261,1,2,2,disk,config(2,audio));
        refused(0x1261,1,2,2,disk,config(2,audio,intf(2,3,0,ep(0,3,3,64))));
        refused(0x1261,1,2,2,disk,config(2,audio,intf(2,3,0,ep(128,2,2,64))));
        refused(0x1261,1,2,2,disk,config(2,audio,intf(2,3,0,ep(128,3,3,0))));
    }
    @Test public void captureNeedsAnAudioDataInput() {
        refused(0x1261,1,2,2,disk,config(2,hid));
        refused(0x1261,1,2,2,disk,config(2,hid,intf(1,1,1,ep(128,1,5,192))));
        refused(0x1261,1,2,2,disk,config(2,hid,intf(1,1,2,ep(0,1,9,192))));
        refused(0x1261,1,2,2,disk,config(2,hid,intf(1,1,2,ep(128,1,17,4))));
    }
    @Test public void onlyCleanlyGoneVolumesPass() throws IOException {
        ClassicSwitch.checkRemovableVolume("unmounted");
        ClassicSwitch.checkRemovableVolume("removed");
        for (String state : new String[]{"mounted","mounted_ro","ejecting","checking","bad_removal","unmountable","unknown",null})
            assertThrows(IOException.class,()->ClassicSwitch.checkRemovableVolume(state));
    }
}
