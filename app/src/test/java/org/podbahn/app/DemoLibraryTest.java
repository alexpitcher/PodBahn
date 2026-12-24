package org.podbahn.app;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.List;

public class DemoLibraryTest {
    @Test public void readsTracksFromSimulatedProtocol() throws Exception {
        DemoTransport device=new DemoTransport(()->0L);
        HidFraming framing=new HidFraming(new HidFraming.Definition(1,6),new HidFraming.Definition(2,10));
        PlayerSession session=new PlayerSession(frame->framing.decode(framing.encode(device.exchange(framing.decode(framing.encode(frame))))));
        List<PlayerSession.Track> tracks=session.demoLibrary(100);
        assertEquals(5,tracks.size());
        assertEquals("Night Transit",tracks.get(2).artist);
        assertEquals("Night Service",tracks.get(2).album);
        session.jump(tracks.get(4).index);
        assertEquals(tracks.get(4).title,session.refresh().title);
    }
    @Test(expected=IOException.class) public void refusesAnOversizedDemoLibrary() throws Exception {
        new PlayerSession(new DemoTransport(()->0L)).demoLibrary(2);
    }
}