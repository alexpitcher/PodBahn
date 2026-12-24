package org.podbahn.app;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.List;

public class HidFramingTest {
    private final HidFraming hid=new HidFraming(new HidFraming.Definition(1,6),new HidFraming.Definition(2,10));
    @Test public void singleReport(){
        byte[] frame=Iap.mode(true);List<byte[]> r=hid.encode(frame);
        assertEquals(1,r.size());
        assertArrayEquals(new byte[]{2,0,0x55,3,0,1,4,(byte)0xf8,0,0},r.get(0));
        assertArrayEquals(frame,hid.decode(r));
    }
    @Test public void splitAndReassemble(){
        byte[] frame=Iap.frame(4,0,0x21,65,66,67,68,69,70,71,72,73,74,75,0);
        List<byte[]> r=hid.encode(frame);
        assertEquals(3,r.size());assertEquals(2,r.get(0)[1]);assertEquals(3,r.get(1)[1]);assertEquals(1,r.get(2)[1]);
        assertArrayEquals(frame,hid.decode(r));
    }
    @Test(expected=IllegalArgumentException.class) public void missingFinal(){List<byte[]> r=hid.encode(Iap.indexed(Iap.TITLE,1));hid.decode(r.subList(0,1));}
    @Test(expected=IllegalArgumentException.class) public void unknownId(){List<byte[]> r=hid.encode(Iap.mode(true));r.get(0)[0]=99;hid.decode(r);}
    @Test(expected=IllegalArgumentException.class) public void badPadding(){List<byte[]> r=hid.encode(Iap.mode(true));r.get(0)[9]=1;hid.decode(r);}
    @Test public void loopbackSession()throws Exception{
        DemoTransport d=new DemoTransport(()->0L);
        PlayerSession s=new PlayerSession(frame->hid.decode(hid.encode(d.exchange(hid.decode(hid.encode(frame))))));
        assertEquals("Northbound",s.refresh().title);s.control(Iap.NEXT);assertEquals("After the Rain",s.refresh().title);
    }
}
