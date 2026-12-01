package dev.pgs;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class BackupInventorySafetyTest {
    private static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);}
    private static String read(String s,int max)throws IOException{return BackupInput.readJson(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)),max);}
    private static void reject(String s,int max)throws Exception{try{read(s,max);throw new AssertionError("Accepted invalid backup");}catch(IOException expected){}}
    private static String repeat(String s,int n){StringBuilder b=new StringBuilder();while(n-->0)b.append(s);return b.toString();}
    public static void main(String[] args)throws Exception{
        check(read("{}",2).equals("{}"),"exact byte bound");
        check(read("\uFEFF{\"name\":\"ação\"}",100).equals("{\"name\":\"ação\"}"),"BOM/UTF-8");
        check(read("{\"name\":\"{[\\\"}]\"}",100).contains("name"),"quoted structure");
        reject("{}",1);reject("[]",100);reject("{}{}",100);reject("{\"x\":[}",100);
        reject("{\"x\":\"unterminated}",100);reject("{'x':1}",100);reject("{/*comment*/\"x\":1}",100);
        reject("{\"x\":\"a\nb\"}",100);reject("{\"x\":\"a\\\nb\"}",100);
        reject("{\"x\":"+repeat("[",64)+repeat("]",64)+"}",1000);
        check(read("{\"x\":"+repeat("[",63)+repeat("]",63)+"}",1000).length()>100,"depth bound");
        try{BackupInput.readJson(new ByteArrayInputStream(new byte[]{123,34,(byte)0xc3,34,125}),100);throw new AssertionError("invalid UTF-8");}
        catch(java.nio.charset.CharacterCodingException expected){}
        InputStream slow=new ByteArrayInputStream(new byte[]{123,125}){public synchronized int read(byte[] b,int off,int len){return 0;}};
        check(BackupInput.readJson(slow,2).equals("{}"),"zero-length reads terminate");
        Map<Integer,Integer> limits=new HashMap<>();limits.put(1,10);limits.put(2,0);limits.put(3,30);limits.put(4,10);limits.put(5,5);limits.put(6,100);
        Set<Integer> checked=new HashSet<>(Arrays.asList(1,2,4,5,6));
        List<ItemRulePreview.Row> rows=ItemRulePreview.describe(limits,checked,"1|A|25\n2|B|3\n3|Unchecked|100\n5|D|2\n5|D|20\n6|F|2");
        check(rows.size()==5,"unselected excluded");
        check(rows.get(0).excess()==15,"surplus");
        check(rows.get(1).zero()&&rows.get(1).excess()==3,"zero removes all");
        check(rows.get(2).count==-1&&rows.get(2).excess()==-1,"missing count not zero");
        check(rows.get(3).count==-1,"ambiguous count not trusted");
        check(rows.get(4).excess()==0,"no negative surplus");
        check(ItemRulePreview.containsZero(rows),"zero aggregate");
        check(rows.get(0).requiresAttention(),"positive surplus with a nonzero limit must be visible");
        check(rows.get(1).requiresAttention(),"zero limit must be visible");
        check(rows.get(2).requiresAttention()&&rows.get(3).requiresAttention(),"missing or ambiguous counts must be visible");
        check(!rows.get(4).requiresAttention(),"known no surplus can be summarized");
        check(new ItemRulePreview.Row(7,0,0,"Empty").requiresAttention(),"zero limit remains a future risk");
        check(!new ItemRulePreview.Row(8,10,10,"Equal").requiresAttention(),"equal count and nonzero limit is ordinary");
        check(ItemRulePreview.describe(limits,checked,null).get(0).count==-1,"null catalog unknown");
        check(limits.size()==6&&checked.size()==5,"read only");
        System.out.println("PASS: BackupInventorySafety");
    }
}
