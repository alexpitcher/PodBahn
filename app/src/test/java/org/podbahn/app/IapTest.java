package org.podbahn.app;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicLong;

public class IapTest {
    @Test public void goldenEnable(){assertArrayEquals(new byte[]{(byte)255,0x55,3,0,1,4,(byte)0xf8},Iap.mode(true));}
    @Test public void goldenPosition(){assertArrayEquals(new byte[]{(byte)255,0x55,3,4,0,0x1e,(byte)0xdb},Iap.command(Iap.POSITION));}
    @Test public void unsignedIndex(){assertEquals(0xffffffffL,Iap.number(Iap.payload(Iap.indexed(Iap.TITLE,0xffffffffL)),3));}
    @Test(expected=IllegalArgumentException.class) public void checksumReject(){byte[] f=Iap.mode(true);f[6]++;Iap.payload(f);}
    @Test(expected=IllegalArgumentException.class) public void truncationReject(){Iap.payload(new byte[]{(byte)255,0x55,3,4});}
    @Test(expected=IllegalArgumentException.class) public void noTerminator(){Iap.string(new byte[]{65},0);}
    @Test(expected=IllegalArgumentException.class) public void wrongResponse(){Iap.response(Iap.command(Iap.TITLE+1,0),Iap.ARTIST,1);}
    @Test(expected=IllegalArgumentException.class) public void declinedAck(){Iap.acknowledge(Iap.frame(4,0,1,2,0,Iap.CONTROL),Iap.CONTROL);}
    @Test public void demoPlayback()throws Exception{
        AtomicLong clock=new AtomicLong(1000);PlayerSession s=new PlayerSession(new DemoTransport(clock::get));
        assertEquals("Northbound",s.refresh().title);assertFalse(s.refresh().playing);
        s.control(Iap.TOGGLE);clock.addAndGet(2000);assertEquals(44000,s.refresh().elapsedMs);
        s.control(Iap.NEXT);assertEquals("After the Rain",s.refresh().title);assertEquals(0,s.refresh().elapsedMs);
        s.control(Iap.PREVIOUS);assertEquals(0,s.refresh().index);
        s.jump(4);assertEquals("Last Exit",s.refresh().title);
        s.control(Iap.TOGGLE);assertFalse(s.refresh().playing);
    }
    @Test(expected=IOException.class) public void transportDisconnect()throws Exception{
        new PlayerSession(f->{throw new IOException("disconnect");}).refresh();
    }
    @Test(expected=IllegalArgumentException.class) public void invalidJump()throws Exception{
        new PlayerSession(new DemoTransport(()->0L)).jump(99);
    }
}
