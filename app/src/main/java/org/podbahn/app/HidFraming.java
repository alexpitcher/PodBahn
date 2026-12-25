/*
MIT License

Copyright (c) 2021 Andrew Onyshchuk

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
package org.podbahn.app;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** iAP-over-HID report link control ported from oandrew/ipod (MIT).
 * Report IDs/lengths MUST come from the physical device's HID descriptor.
 * This class works on complete report arrays, not raw USB endpoint packets.
 */
public final class HidFraming {
    public static final class Definition {
        public final int id, size;
        public Definition(int id,int size){
            if(id<1 || id>255 || size<3 || size>1024)throw new IllegalArgumentException("report definition");
            this.id=id;this.size=size;
        }
    }
    private final Definition[] defs;
    public HidFraming(Definition... defs){
        if(defs.length==0)throw new IllegalArgumentException("no reports");
        this.defs=defs.clone();
        for(int i=0;i<defs.length;i++)for(int j=0;j<i;j++)if(defs[i].id==defs[j].id)throw new IllegalArgumentException("duplicate ID");
    }
    private Definition pick(int remaining){
        Definition best=null,largest=null;
        for(Definition d:defs){
            if(largest==null || d.size>largest.size)largest=d;
            if(d.size-2>=remaining && (best==null || d.size<best.size))best=d;
        }
        return best==null?largest:best;
    }
    private Definition find(int id){
        for(Definition d:defs)if(d.id==id)return d;
        throw new IllegalArgumentException("unknown report ID");
    }
    public List<byte[]> encode(byte[] serialFrame){
        Iap.payload(serialFrame);
        // USB packets start at 0x55, not the UART 0xff preamble.
        byte[] packet=Arrays.copyOfRange(serialFrame,1,serialFrame.length);
        List<byte[]> reports=new ArrayList<>();
        for(int offset=0;offset<packet.length;){
            Definition d=pick(packet.length-offset);
            int n=Math.min(d.size-2,packet.length-offset);
            byte[] report=new byte[d.size];report[0]=(byte)d.id;
            report[1]=(byte)((offset>0?1:0)|(offset+n<packet.length?2:0));
            System.arraycopy(packet,offset,report,2,n);reports.add(report);offset+=n;
        }
        return reports;
    }
    public byte[] decode(List<byte[]> reports){
        if(reports.isEmpty() || reports.size()>4101)throw new IllegalArgumentException("report count");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        for(int i=0;i<reports.size();i++){
            byte[] report=reports.get(i);
            if(report.length<3 || report.length!=find(Iap.u(report[0])).size)throw new IllegalArgumentException("report size");
            int expected=(i>0?1:0)|(i<reports.size()-1?2:0);
            if(Iap.u(report[1])!=expected)throw new IllegalArgumentException("link sequence");
            out.write(report,2,report.length-2);
            if(out.size()>5123)throw new IllegalArgumentException("frame too large");
        }
        byte[] data=out.toByteArray();
        if(data.length<4 || Iap.u(data[0])!=0x55)throw new IllegalArgumentException("unsupported or truncated USB packet");
        int len=Iap.u(data[1])+3;
        if (len==3) {
            if (data.length<5) throw new IllegalArgumentException("long USB header");
            len=5+(Iap.u(data[2])<<8)+Iap.u(data[3]);
            if (len>4101) throw new IllegalArgumentException("long USB packet");
        }
        if(data.length<len)throw new IllegalArgumentException("truncated USB packet");
        for(int n=len;n<data.length;n++)if(data[n]!=0)throw new IllegalArgumentException("nonzero HID padding");
        byte[] serial=new byte[len+1];serial[0]=(byte)0xff;System.arraycopy(data,0,serial,1,len);
        Iap.payload(serial);return serial;
    }
}
