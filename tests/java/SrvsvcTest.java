package com.pocketcommander.mobile;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
final class SrvsvcTest {
    static int count;
    static void ok(boolean value){if(!value)throw new AssertionError("check "+count);count++;}
    static byte[] hex(String s){byte[] b=new byte[s.length()/2];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(s.substring(i*2,i*2+2),16);return b;}
    // Independently encoded MS-SRVS NDR32 fixtures using Impacket 0.13.0, with only synthetic resource names.
    static final byte[] ALL=hex("0100000001000000f18d000005000000e1450000050000007ad30000000000007f0c00002aa80000000000808e8300000af7000001000000c81b00005cdc000003000000a0f70000e24100000000000087ad0000070000000000000007000000140430043d043d044b0435040000abab0600000000000000060000001e0431044904350435040000090000000000000009000000410052004300480049005600450024000000abab070000000000000007000000480069006400640065006e000000abab0800000000000000080000005000720069006e0074006500720000000900000000000000090000004e006f00740020006400690073006b000000abab05000000000000000500000049005000430024000000abab05000000000000000500000050006900700065000000abab0900000000000000090000004200410044005c0050004100540048000000abab08000000000000000800000049006e00760061006c006900640000000500000045d800000000000000000000");
    static final byte[] EMPTY=hex("010000000100000009280000000000000000000000000000ec9b00000000000000000000");
    static final byte[] MORE=hex("0100000001000000548a000001000000c09900000100000058e80000000000007d14000005000000000000000500000044004100540041000000abab0100000000000000010000000000bfbf020000009798000063000000ea000000");
    static final byte[] SECOND=hex("010000000100000098dd000002000000877f000002000000b944000000000000249d00009ece000000000000579b000005000000000000000500000064006100740061000000abab0100000000000000010000000000abab0600000000000000060000004f00740068006500720000000100000000000000010000000000bfbf02000000606500000000000000000000");
    static byte[] pdu(int call,int type,int flags,byte[] body){return ByteBuffer.allocate(body.length+16).order(ByteOrder.LITTLE_ENDIAN).put((byte)5).put((byte)0).put((byte)type).put((byte)flags).putInt(0x10).putShort((short)(body.length+16)).putShort((short)0).putInt(call).put(body).array();}
    static byte[] bindAck(){return pdu(1,12,3,hex("b810b810000000000d005c504950455c73727673766300000100000000000000045d888aeb1cc9119fe808002b10486002000000"));}
    static byte[] response(int call,int flags,byte[] stub){return pdu(call,2,flags,ByteBuffer.allocate(stub.length+8).order(ByteOrder.LITTLE_ENDIAN).putInt(stub.length).putInt(0).put(stub).array());}
    static byte[] join(byte[] a,byte[] b){byte[] r=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,r,a.length,b.length);return r;}
    static class FakePipe implements Srvsvc.Pipe{
        final Deque<byte[]> replies=new ArrayDeque<>(),fragments=new ArrayDeque<>();final List<byte[]> requests=new ArrayList<>();final int chunk;
        FakePipe(int chunk,byte[]... replies){this.chunk=chunk;this.replies.addAll(Arrays.asList(replies));}
        public byte[] exchange(byte[] request)throws IOException{requests.add(request);if(!fragments.isEmpty()||replies.isEmpty())throw new IOException("Unexpected request");byte[] r=replies.remove();for(int p=0;p<r.length;p+=chunk)fragments.add(Arrays.copyOfRange(r,p,Math.min(p+chunk,r.length)));return read();}
        public byte[] read()throws IOException{if(fragments.isEmpty())throw new IOException("Unexpected read");return fragments.remove();}
    }
    interface Checked {void run()throws Exception;}
    static void fail(Checked checked)throws Exception{try{checked.run();throw new AssertionError("Expected invalid response");}catch(IOException expected){count++;}}
    public static void main(String[] args)throws Exception{
        Srvsvc.Page page=Srvsvc.parsePage(ALL);ok(page.entries.size()==5);ok(page.entries.get(0).name.equals("Данные"));ok(page.entries.get(1).hidden());ok(!page.entries.get(2).disk());ok(!page.entries.get(3).disk());ok(!new Srvsvc.ShareEntry("IPC$",0).disk());ok(Srvsvc.parsePage(EMPTY).entries.isEmpty());
        FakePipe p=new FakePipe(11,bindAck(),join(response(2,1,Arrays.copyOfRange(ALL,0,84)),response(2,2,Arrays.copyOfRange(ALL,84,ALL.length))));List<Srvsvc.ShareEntry> entries=Srvsvc.enumerate(p);ok(entries.size()==2);ok(entries.get(0).name.equals("Данные"));ok(entries.get(1).name.equals("ARCHIVE$"));ok(p.requests.size()==2);ok(Arrays.equals(p.requests.get(0),Srvsvc.bind()));ok(Arrays.equals(p.requests.get(1),Srvsvc.request(2,0)));
        FakePipe pages=new FakePipe(65536,bindAck(),response(2,3,MORE),response(3,3,SECOND));entries=Srvsvc.enumerate(pages);ok(entries.size()==2);ok(entries.get(1).name.equals("Other"));ok(Arrays.equals(pages.requests.get(2),Srvsvc.request(3,99)));
        ok(Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(2,3,EMPTY))).isEmpty());
        byte[] denied=EMPTY.clone();denied[denied.length-4]=5;try{Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(2,3,denied)));throw new AssertionError();}catch(Srvsvc.RpcError e){ok(e.code==5);}
        fail(()->Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(2,3,MORE),response(3,3,MORE))));fail(()->Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(9,3,ALL))));fail(()->Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(2,2,ALL))));
        fail(()->Srvsvc.enumerate(new FakePipe(65536,bindAck(),response(2,1,ALL))));fail(()->Srvsvc.enumerate(new FakePipe(65536,bindAck(),join(response(2,3,ALL),new byte[]{0}))));byte[] badBind=bindAck();badBind[badBind.length-1]=1;fail(()->Srvsvc.enumerate(new FakePipe(65536,badBind,response(2,3,ALL))));
        for(int i=0;i<ALL.length;i++){final byte[] cut=Arrays.copyOf(ALL,i);fail(()->Srvsvc.parsePage(cut));}
        byte[] wrongLevel=ALL.clone();wrongLevel[0]=2;fail(()->Srvsvc.parsePage(wrongLevel));byte[] tooMany=ALL.clone();tooMany[12]=(byte)0xff;tooMany[13]=(byte)0xff;fail(()->Srvsvc.parsePage(tooMany));byte[] wrongArray=ALL.clone();wrongArray[20]=4;fail(()->Srvsvc.parsePage(wrongArray));
        List<Srvsvc.ShareEntry> unsorted=Arrays.asList(new Srvsvc.ShareEntry("A$",0),new Srvsvc.ShareEntry("B",0),new Srvsvc.ShareEntry("A",0),new Srvsvc.ShareEntry("Z$",0));List<Srvsvc.ShareEntry> sorted=Srvsvc.sorted(unsorted,"B");ok(sorted.get(0).name.equals("B"));ok(sorted.get(1).name.equals("A"));ok(sorted.get(2).name.equals("A$"));ok(sorted.get(3).name.equals("Z$"));
        System.out.println("PASS "+count+" SRVSVC protocol/filter/sort checks");
    }
}
