package com.pocketcommander.mobile;

import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.JSONObject;

/** Strict QR and manual entry parser. Only the existing five-field pairing format is accepted. */
final class PairingCode {
    static final int MAX=4096;
    private PairingCode(){}
    static JSONObject parse(String text,String expectedIp,int expectedPort)throws Exception{
        if(text==null)throw invalid();
        text=text.trim();
        if(text.isEmpty()||text.length()>MAX||!text.matches("[A-Za-z0-9_-]+={0,2}"))throw invalid();
        byte[] bytes=Base64.getUrlDecoder().decode(text);
        String canonical=Base64.getUrlEncoder().encodeToString(bytes);
        if(!canonical.equals(text)&&!canonical.replaceAll("=+$","").equals(text))throw invalid();
        String json;
        try{json=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        finally{Arrays.fill(bytes,(byte)0);}
        Parser parser=new Parser(json);Map<String,Object> values=parser.parse();
        if(!values.keySet().equals(new HashSet<>(Arrays.asList("name","address","port","pin","token"))))throw invalid();
        String name=string(values,"name"),address=string(values,"address"),pin=string(values,"pin"),token=string(values,"token");
        Object p=values.get("port");
        if(!(p instanceof Integer)||name.trim().isEmpty()||name.length()>80||name.chars().anyMatch(c->Character.isISOControl(c)||c==0x2028||c==0x2029||c>=0x202A&&c<=0x202E||c>=0x2066&&c<=0x2069)||!SmbHistory.validHost(address)||!pin.matches("[a-fA-F0-9]{64}")||!token.matches("[A-Za-z0-9_-]{40,128}"))throw invalid();
        if(!new String(name.getBytes(StandardCharsets.UTF_8),StandardCharsets.UTF_8).equals(name))throw invalid();
        int port=(Integer)p;
        if(port<1024||port>65535||expectedIp!=null&&(!expectedIp.equals(address)||expectedPort!=port))throw invalid();
        JSONObject result=new JSONObject().put("name",name).put("address",address).put("port",port).put("pin",pin.toLowerCase(Locale.ROOT)).put("token",token);
        return result;
    }
    private static String string(Map<String,Object> values,String key)throws Exception{Object value=values.get(key);if(!(value instanceof String))throw invalid();return (String)value;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("Invalid pairing code");}
    private static final class Parser {
        final String s;int pos;
        Parser(String text){s=text;}
        void ws(){while(pos<s.length()&&" \t\r\n".indexOf(s.charAt(pos))>=0)pos++;}
        boolean eat(char c){ws();if(pos<s.length()&&s.charAt(pos)==c){pos++;return true;}return false;}
        void must(char c){if(!eat(c))throw invalid();}
        Map<String,Object> parse(){
            Map<String,Object> map=new HashMap<>();must('{');if(eat('}'))throw invalid();
            do{
                String key=quoted();must(':');if(map.containsKey(key)||map.size()>=5)throw invalid();ws();
                if(pos>=s.length())throw invalid();
                Object value=s.charAt(pos)=='"'?quoted():integer();map.put(key,value);
            }while(eat(','));
            must('}');ws();if(pos!=s.length())throw invalid();return map;
        }
        String quoted(){
            must('"');StringBuilder b=new StringBuilder();
            while(pos<s.length()){
                char c=s.charAt(pos++);
                if(c=='"')return b.toString();
                if(c<32)throw invalid();
                if(c=='\\'){
                    if(pos>=s.length())throw invalid();char e=s.charAt(pos++);
                    switch(e){
                        case '"':case '\\':case '/':b.append(e);break;
                        case 'b':b.append('\b');break;case 'f':b.append('\f');break;case 'n':b.append('\n');break;case 'r':b.append('\r');break;case 't':b.append('\t');break;
                        case 'u':if(pos+4>s.length())throw invalid();int v=0;for(int i=0;i<4;i++){char x=s.charAt(pos++);int h=Character.digit(x,16);if(h<0||x>127)throw invalid();v=v*16+h;}b.append((char)v);break;
                        default:throw invalid();
                    }
                }else b.append(c);
            }throw invalid();
        }
        Integer integer(){
            ws();int start=pos;if(pos>=s.length()||s.charAt(pos)<'0'||s.charAt(pos)>'9')throw invalid();
            if(s.charAt(pos++)!='0')while(pos<s.length()&&s.charAt(pos)>='0'&&s.charAt(pos)<='9'){if(pos-start>=6)throw invalid();pos++;}
            return Integer.valueOf(s.substring(start,pos));
        }
    }
}
