package org.podbahn.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** Java's decisions for the synthetic layouts in usb/matrix.txt. */
final class UsbMatrix {
    static final class Case {
        final String name;
        int devices=1, active=-1;
        final List<ClassicSwitch.Config> configs=new ArrayList<>();
        final Map<Integer,CarUsbProfile> profiles=new LinkedHashMap<>();
        /** "config N" or "switch" to the expected decision. */
        final Map<String,String> expected=new LinkedHashMap<>();
        private final Map<Integer,Integer> alternates=new LinkedHashMap<>();
        Case(String name) { this.name=name; }

        Map<String,String> actual() {
            Map<String,String> out=new LinkedHashMap<>();
            for (ClassicSwitch.Config c : configs) {
                String text=profiles.get(c.id).describe(c.id,active);
                StringJoiner tags=new StringJoiner(" ");
                if (text.contains(" storage")) tags.add("storage");
                if (text.contains(" HID-IN")) tags.add("hid-in");
                if (text.contains(" AudioStreaming-IN")) tags.add("audio-in");
                if (text.contains("candidate")) tags.add("candidate");
                out.put("config "+c.id,tags.length()==0 ? "-" : tags.toString());
            }
            out.put("switch",permission());
            return out;
        }
        /** Every target the guard would accept. A candidate on its own grants nothing. */
        private String permission() {
            StringJoiner allowed=new StringJoiner(",");
            for (ClassicSwitch.Config target : configs)
                for (ClassicSwitch.Interface h : target.interfaces) {
                    if (h.cls!=3) continue;
                    try {
                        ClassicSwitch.checkSole(devices);
                        ClassicSwitch.checkDescriptors(ClassicSwitch.PRODUCT,active,target.id,h.id,configs);
                        allowed.add(String.valueOf(target.id));
                        break;
                    } catch (IOException refused) { /* try the next interface */ }
                }
            return allowed.length()==0 ? "refuse" : "allow "+allowed;
        }
    }

    static List<Case> parse(List<String> lines) {
        List<Case> cases=new ArrayList<>();
        Case c=null;
        ClassicSwitch.Config config=null;
        ClassicSwitch.Interface face=null;
        int alternate=0;
        for (String raw : lines) {
            String line=raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] f=line.split("\\s+");
            switch (f[0]) {
                case "case": c=new Case(line.substring(5)); cases.add(c); break;
                case "apple-devices": c.devices=Integer.parseInt(f[1]); break;
                case "active": c.active=f[1].equals("unknown") ? -1 : Integer.parseInt(f[1]); break;
                case "config":
                    config=new ClassicSwitch.Config(Integer.parseInt(f[1]));
                    c.configs.add(config);
                    c.profiles.put(config.id,new CarUsbProfile());
                    break;
                case "interface":
                    face=new ClassicSwitch.Interface(Integer.parseInt(f[1]),Integer.parseInt(f[3]),Integer.parseInt(f[4]));
                    alternate=Integer.parseInt(f[2]);
                    config.interfaces.add(face);
                    c.profiles.get(config.id).seeInterface(face.cls);
                    break;
                case "endpoint": {
                    int address=Integer.parseInt(f[1],16), attributes=Integer.parseInt(f[2],16), packet=Integer.parseInt(f[3]);
                    face.endpoints.add(new ClassicSwitch.Endpoint(address&128,attributes&3,attributes,packet));
                    c.profiles.get(config.id).inspect(face.id,alternate,face.cls,face.sub,address,attributes,packet);
                    break;
                }
                case "expect":
                    if (f[1].equals("switch")) c.expected.put("switch",line.substring("expect switch ".length()));
                    else c.expected.put("config "+f[2],line.substring(("expect config "+f[2]+" ").length()));
                    break;
                default: throw new IllegalArgumentException("unknown line: "+line);
            }
        }
        return cases;
    }

    public static void main(String[] args) throws IOException {
        for (Case c : parse(Files.readAllLines(Paths.get(args[0]),StandardCharsets.UTF_8)))
            for (Map.Entry<String,String> e : c.actual().entrySet())
                System.out.println(c.name+"\t"+e.getKey()+"\t"+e.getValue());
    }
}
