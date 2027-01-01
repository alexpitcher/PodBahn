/*******************************************************************************
 * Copyright (c) 2009 David Findlay
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *    - Redistributions of source code must retain the above copyright notice,
 *      this list of conditions and the following disclaimer.
 *    - Redistributions in binary form must reproduce the above copyright
 *      notice, this list of conditions and the following disclaimer in the
 *      documentation and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 ******************************************************************************/
package org.podbahn.app;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** iAP1 short-frame codec and lingo 0/4 commands adapted from arduinaap.
 * UART framing only; USB HID report encapsulation is a separate transport layer.
 */
public final class Iap {
    private Iap() {}
    public static final int NAME=0x14, STATUS=0x1c, POSITION=0x1e, TITLE=0x20,
        ARTIST=0x22, ALBUM=0x24, CONTROL=0x29, COUNT=0x35, JUMP=0x37;
    public static final int TOGGLE=1, NEXT=3, PREVIOUS=4;
    public static final int PLAY=10, PAUSE=11, PLAY_SELECTION=0x28;
    /** Display Remote (lingo 3). Position is GetiPodStateInfo/SetiPodStateInfo information type 0. */
    public static final int GET_STATE_INFO=0x0c, SET_STATE_INFO=0x0e, TRACK_TIME=0;
    public static byte[] display(int command,int... args) {
        int[] p=new int[2+args.length]; p[0]=3; p[1]=command;
        System.arraycopy(args,0,p,2,args.length); return frame(p);
    }
    public static byte[] seek(long millis) {
        if(millis<0 || millis>0xffffffffL) throw new IllegalArgumentException("position");
        return display(SET_STATE_INFO,TRACK_TIME,(int)(millis>>>24)&255,(int)(millis>>>16)&255,
            (int)(millis>>>8)&255,(int)millis&255);
    }
    /** A Display Remote ACK is 03 00 status command. */
    public static void displayAcknowledge(byte[] f,int command){
        byte[] p=payload(f);
        if(p.length!=4 || u(p[0])!=3 || u(p[1])!=0 || u(p[3])!=command)
            throw new IllegalArgumentException("command not acknowledged");
        if(u(p[2])!=0) throw new Rejected(command,u(p[2]));
    }
    public static byte[] mode(boolean advanced) { return frame(0,1,advanced ? 4 : 2); }
    public static byte[] command(int command,int... args) {
        int[] p = new int[3+args.length]; p[0]=4; p[2]=command;
        System.arraycopy(args,0,p,3,args.length); return frame(p);
    }
    public static byte[] indexed(int command,long index) {
        if(index<0 || index>0xffffffffL) throw new IllegalArgumentException("index");
        return command(command,(int)(index>>>24)&255,(int)(index>>>16)&255,(int)(index>>>8)&255,(int)index&255);
    }
    public static byte[] frame(int... payload) {
        if(payload.length<1 || payload.length>255) throw new IllegalArgumentException("short payload length");
        byte[] f=new byte[payload.length+4]; f[0]=(byte)255; f[1]=0x55; f[2]=(byte)payload.length;
        int sum=payload.length;
        for(int i=0;i<payload.length;i++){
            if(payload[i]<0 || payload[i]>255) throw new IllegalArgumentException("byte");
            f[i+3]=(byte)payload[i]; sum+=payload[i];
        }
        f[f.length-1]=(byte)-sum; return f;
    }
    public static byte[] payload(byte[] f) {
        if(f==null || f.length<5 || u(f[0])!=255 || u(f[1])!=0x55 ||
            f.length>4102) throw new IllegalArgumentException("frame");
        int header=3, length=u(f[2]);
        if (length==0) {
            if (f.length<7) throw new IllegalArgumentException("long header");
            header=5;
            length=(u(f[3])<<8)|u(f[4]);
            if (length<256) throw new IllegalArgumentException("noncanonical long frame");
        }
        if (f.length!=header+length+1) throw new IllegalArgumentException("length");
        int sum=0; for(int i=2;i<f.length;i++) sum+=u(f[i]);
        if((sum&255)!=0) throw new IllegalArgumentException("checksum");
        return Arrays.copyOfRange(f,header,f.length-1);
    }
    public static int u(byte b){return b&255;}
    /** Bench debug only: hex-dump a payload for diagnosing a live handshake. */
    public static String hexDebug(byte[] p) {
        StringBuilder s=new StringBuilder();
        for (byte b:p) s.append(String.format("%02x ",b&255));
        return s.toString();
    }
    public static long number(byte[] p,int offset){
        if(offset<0 || p.length-offset<4) throw new IllegalArgumentException("truncated integer");
        return ((long)u(p[offset])<<24)|((long)u(p[offset+1])<<16)|((long)u(p[offset+2])<<8)|u(p[offset+3]);
    }
    public static String string(byte[] p,int offset){
        if(offset<0 || offset>=p.length) throw new IllegalArgumentException("truncated string");
        int end=offset; while(end<p.length && p[end]!=0) end++;
        if(end==p.length) throw new IllegalArgumentException("unterminated string");
        return new String(p,offset,end-offset,StandardCharsets.UTF_8);
    }
    /** A complete, well-formed refusal. Framing is intact, so the session can continue. */
    public static final class Rejected extends IllegalArgumentException {
        Rejected(int command,int status){ super("command "+command+" rejected with status "+status); }
    }
    // Status 6 is "pending": the real reply is still to come, so it is not a refusal.
    private static void refusal(byte[] p,int command){
        if(p.length==6 && u(p[0])==4 && u(p[1])==0 && u(p[2])==1 && u(p[3])!=0 && u(p[3])!=6 &&
            u(p[4])==0 && u(p[5])==command) throw new Rejected(command,u(p[3]));
    }
    public static byte[] response(byte[] f,int command,int minimumData){
        // Check wire framing AND expected lingo/response code, never accept stale other commands.
        byte[] p=payload(f);
        refusal(p,command);
        if(p.length<3+minimumData || u(p[0])!=4 || u(p[1])!=0 || u(p[2])!=command+1)
            throw new IllegalArgumentException("unexpected response");
        return p;
    }
    public static void acknowledge(byte[] f,int command){
        byte[] p=payload(f);
        refusal(p,command);
        if(p.length!=6 || u(p[0])!=4 || u(p[1])!=0 || u(p[2])!=1 || u(p[3])!=0 ||
            u(p[4])!=0 || u(p[5])!=command) throw new IllegalArgumentException("command not acknowledged");
    }
}
