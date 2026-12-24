package org.podbahn.app;

/** Standard USB IN control requests only. No interface claims, SET requests, or media data. */
final class UsbHidProbe {
    interface Reader { int read(int requestType,int request,int value,int index,byte[] buffer,int timeout); }
    private static final int TIMEOUT=500, LIMIT=4096;
    private final Reader reader;
    UsbHidProbe(Reader reader){this.reader=reader;}
    int activeConfiguration() { return single(0x80,8,0); }
    int activeAlternate(int intf) { return single(0x81,10,intf); }
    private int single(int type,int request,int index) {
        byte[] b=new byte[1];
        return reader.read(type,request,0,index,b,TIMEOUT)==1?b[0]&255:-1;
    }
    /** Returns the declared report descriptor length from the matching HID interface only. */
    static int reportLength(byte[] config,int configuration,int intf,int alt) {
        if(config==null || config.length<9 || config[0]!=9 || config[1]!=2 ||
            u16(config,2)!=config.length || (config[5]&255)!=configuration)
            throw new IllegalArgumentException("configuration descriptor");
        boolean match=false; int found=0;
        for(int i=9;i<config.length;) {
            if(config.length-i<2) throw new IllegalArgumentException("truncated descriptor");
            int size=config[i]&255, type=config[i+1]&255;
            if(size<2 || size>config.length-i) throw new IllegalArgumentException("descriptor length");
            if(type==4) {
                if(size<9) throw new IllegalArgumentException("interface descriptor");
                match=(config[i+2]&255)==intf && (config[i+3]&255)==alt && (config[i+5]&255)==3;
            } else if(type==0x21 && match) {
                if(size<6 || size<6+3*(config[i+5]&255)) throw new IllegalArgumentException("HID descriptor");
                for(int j=6;j<6+3*(config[i+5]&255);j+=3) {
                    if((config[i+j]&255)==0x22) {
                        if(found!=0) throw new IllegalArgumentException("duplicate report descriptor");
                        found=u16(config,i+j+1);
                        if(found<1 || found>LIMIT) throw new IllegalArgumentException("report descriptor length");
                    }
                }
            }
            i+=size;
        }
        return found;
    }
    byte[] configuration(int index) {
        if(index<0||index>255) throw new IllegalArgumentException("configuration index");
        byte[] header=new byte[9];
        if(reader.read(0x80,6,0x0200|index,0,header,TIMEOUT)!=9) return null;
        int length=u16(header,2);
        if(header[0]!=9 || header[1]!=2 || length<9 || length>LIMIT) return null;
        byte[] full=new byte[length];
        return reader.read(0x80,6,0x0200|index,0,full,TIMEOUT)==length?full:null;
    }
    HidReportLayout layout(int intf,int length) {
        if(intf<0 || intf>255 || length<1 || length>LIMIT) throw new IllegalArgumentException("report descriptor request");
        byte[] report=new byte[length];
        return reader.read(0x81,6,0x2200,intf,report,TIMEOUT)==length?HidReportLayout.parse(report):null;
    }
    private static int u16(byte[] x,int i){return (x[i]&255)|((x[i+1]&255)<<8);}
}
