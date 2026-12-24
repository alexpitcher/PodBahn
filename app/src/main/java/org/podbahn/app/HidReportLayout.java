package org.podbahn.app;

import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.Map;
import java.util.TreeMap;

/** Bounded USB HID report descriptor parser. Reports wire lengths only, never usage values. */
final class HidReportLayout {
    enum Direction { INPUT, OUTPUT, FEATURE }
    private static final int LIMIT = 4096;
    private static final class Globals {
        long size, count;
        int id;
        Globals copy() { Globals g = new Globals(); g.size=size; g.count=count; g.id=id; return g; }
    }
    private final Map<Direction, Map<Integer, Long>> bits = new EnumMap<>(Direction.class);
    private boolean numbered;

    static HidReportLayout parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > LIMIT)
            throw new IllegalArgumentException("descriptor length");
        HidReportLayout result = new HidReportLayout();
        Globals g = new Globals();
        ArrayDeque<Globals> stack = new ArrayDeque<>();
        for (int i=0; i<bytes.length;) {
            int prefix = bytes[i++] & 255;
            if (prefix == 0xfe) {
                if (bytes.length-i < 2) throw new IllegalArgumentException("truncated long item");
                int n = bytes[i++] & 255; i++;
                if (n > bytes.length-i) throw new IllegalArgumentException("truncated long item");
                throw new IllegalArgumentException("unsupported long item");
            }
            int n=prefix&3; if(n==3)n=4;
            if (n > bytes.length-i) throw new IllegalArgumentException("truncated item");
            long value=0;
            for(int j=0;j<n;j++) value|=(long)(bytes[i++]&255)<<(8*j);
            int type=(prefix>>2)&3, tag=prefix>>4;
            if(type==1) {
                switch(tag) {
                    case 7: g.size=value; break;
                    case 8:
                        if(n!=1 || value<1 || value>255) throw new IllegalArgumentException("report ID");
                        g.id=(int)value; result.numbered=true; break;
                    case 9: g.count=value; break;
                    case 10:
                        if(n!=0 || stack.size()>=32) throw new IllegalArgumentException("global push");
                        stack.push(g.copy()); break;
                    case 11:
                        if(n!=0 || stack.isEmpty()) throw new IllegalArgumentException("global pop");
                        g=stack.pop(); break;
                    default: break;
                }
            } else if(type==0 && (tag==8 || tag==9 || tag==11)) {
                Direction d=tag==8?Direction.INPUT:tag==9?Direction.OUTPUT:Direction.FEATURE;
                if(g.size<1 || g.count<1 || g.size>LIMIT*8L || g.count>LIMIT*8L)
                    throw new IllegalArgumentException("report size/count");
                long extra=g.size*g.count;
                Map<Integer,Long> byId=result.bits.computeIfAbsent(d,k->new TreeMap<>());
                long total=byId.getOrDefault(g.id,0L)+extra;
                if(total>LIMIT*8L) throw new IllegalArgumentException("report too large");
                byId.put(g.id,total);
            }
        }
        if(!stack.isEmpty() || result.bits.isEmpty()) throw new IllegalArgumentException("incomplete descriptor");
        if(result.numbered) for(Map<Integer,Long> byId:result.bits.values())
            if(byId.containsKey(0)) throw new IllegalArgumentException("mixed report IDs");
        return result;
    }
    int wireBytes(Direction direction,int id) {
        Long count=bits.getOrDefault(direction,java.util.Collections.emptyMap()).get(id);
        if(count==null) return 0;
        return (int)((count+7)/8)+(id==0?0:1);
    }
    String summary() {
        StringBuilder out=new StringBuilder();
        for(Direction d:Direction.values()) {
            Map<Integer,Long> reports=bits.get(d);
            if(reports==null)continue;
            for(int id:reports.keySet()) out.append("      ").append(d).append(" report ")
                .append(id==0?"unnumbered":String.valueOf(id)).append(": ")
                .append(wireBytes(d,id)).append(" wire bytes\n");
        }
        return out.toString();
    }
}
