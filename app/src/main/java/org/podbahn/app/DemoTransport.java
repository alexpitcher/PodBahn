package org.podbahn.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.LongSupplier;

/** Synthetic device, not a USB or audio implementation. No media files. */
public final class DemoTransport implements PlayerSession.Transport {
    public static final String[] TITLES={"Northbound","After the Rain","Midnight Junction","Autobahn Lights","Last Exit"};
    private static final String[] ARTISTS={"Signal Archive","Signal Archive","Night Transit","Night Transit","Signal Archive"};
    private static final String[] ALBUMS={"Road Sessions","Road Sessions","Night Service","Night Service","Road Sessions"};
    private final LongSupplier clock;
    private int index=0;
    private long elapsed=42000,last;
    private boolean playing=false;
    public DemoTransport(LongSupplier clock){this.clock=clock;last=clock.getAsLong();}
    private long duration(){return 216000+12000L*index;}
    private void tick(){long now=clock.getAsLong();if(playing) elapsed=Math.min(duration(),elapsed+Math.max(0,now-last));last=now;if(elapsed>=duration())playing=false;}
    private byte[] response(int cmd,int... data){
        int[] p=new int[data.length+3];p[0]=4;p[2]=cmd+1;System.arraycopy(data,0,p,3,data.length);return Iap.frame(p);
    }
    private static int[] number(long n){return new int[]{(int)(n>>>24)&255,(int)(n>>>16)&255,(int)(n>>>8)&255,(int)n&255};}
    private byte[] string(int cmd,String s){
        byte[] bytes=s.getBytes(StandardCharsets.UTF_8);int[] data=new int[bytes.length+1];
        for(int i=0;i<bytes.length;i++) data[i]=Iap.u(bytes[i]);return response(cmd,data);
    }
    private byte[] ack(int cmd,int status){return Iap.frame(4,0,1,status,0,cmd);}
    @Override public synchronized byte[] exchange(byte[] frame)throws IOException{
        byte[] p=Iap.payload(frame);
        if(p.length==7 && p[0]==3 && p[1]==Iap.SET_STATE_INFO && p[2]==Iap.TRACK_TIME) {
            tick();long to=Iap.number(p,3);
            if(to>duration()) return Iap.frame(3,0,4,Iap.SET_STATE_INFO);
            elapsed=to;return Iap.frame(3,0,0,Iap.SET_STATE_INFO);
        }
        if(p.length<3 || Iap.u(p[0])!=4 || p[1]!=0)throw new IOException("unsupported lingo");
        tick();int cmd=Iap.u(p[2]);
        switch(cmd){
            case Iap.POSITION:return response(cmd,number(index));
            case Iap.COUNT:return response(cmd,number(TITLES.length));
            case Iap.STATUS:
                int[] data=new int[9];System.arraycopy(number(duration()),0,data,0,4);
                System.arraycopy(number(elapsed),0,data,4,4);data[8]=playing?1:2;return response(cmd,data);
            case Iap.TITLE:case Iap.ARTIST:case Iap.ALBUM:
                if(p.length!=7)throw new IOException("missing track index");
                long n=Iap.number(p,3);if(n>=TITLES.length)throw new IOException("unknown track");
                return string(cmd,(cmd==Iap.TITLE?TITLES:cmd==Iap.ARTIST?ARTISTS:ALBUMS)[(int)n]);
            case Iap.CONTROL:
                if(p.length!=4)return ack(cmd,4);
                switch(Iap.u(p[3])){
                    case 10:playing=true;break;
                    case 11:playing=false;break;
                    case Iap.TOGGLE:if(elapsed>=duration())elapsed=0;playing=!playing;break;
                    case Iap.NEXT:index=(index+1)%TITLES.length;elapsed=0;break;
                    case Iap.PREVIOUS:index=(index+TITLES.length-1)%TITLES.length;elapsed=0;break;
                    default:return ack(cmd,4);
                }return ack(cmd,0);
            case Iap.JUMP:if(p.length!=7 || Iap.number(p,3)>=TITLES.length)return ack(cmd,4);
                index=(int)Iap.number(p,3);elapsed=0;return ack(cmd,0);
            default:throw new IOException("unsupported command");
        }
    }
}
