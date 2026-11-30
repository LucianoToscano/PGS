package dev.pgs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Bounded, UTF-8-strict local JSON input before the existing backup validator. */
final class BackupInput {
    private BackupInput() {}
    static final int MAX_DEPTH=64;
    static String readJson(InputStream in,int limit)throws IOException {
        if(in==null||limit<=0)throw new IOException("Invalid input");
        ByteArrayOutputStream out=new ByteArrayOutputStream(Math.min(limit,8192));
        byte[] buf=new byte[Math.min(limit,8192)];
        for(;;){
            int remaining=limit-out.size();
            if(remaining==0){
                if(in.read()!=-1)throw new IOException("Backup is too large");
                break;
            }
            int n=in.read(buf,0,Math.min(buf.length,remaining));
            if(n<0)break;
            if(n==0){
                int one=in.read();
                if(one<0)break;
                out.write(one);
            }else{
                if(n>remaining)throw new IOException("Backup is too large");
                out.write(buf,0,n);
            }
        }
        String json=StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(out.toByteArray())).toString();
        if(json.startsWith("\uFEFF"))json=json.substring(1);
        checkStructure(json);
        return json;
    }
    // Only a preflight: the existing JSON parser and schema validator remain mandatory.
    static void checkStructure(String json)throws IOException {
        char[] stack=new char[MAX_DEPTH];
        int depth=0;
        boolean quoted=false,escaped=false,started=false,ended=false;
        for(int i=0;i<json.length();i++){
            char ch=json.charAt(i);
            if(quoted){
                if(ch<32)throw new IOException("Invalid JSON string");
                if(escaped){escaped=false;continue;}
                if(ch=='\\'){escaped=true;continue;}
                if(ch=='"'){quoted=false;continue;}
                continue;
            }
            if(ch==' '||ch=='\n'||ch=='\r'||ch=='\t')continue;
            if(ended)throw new IOException("Unexpected data after JSON");
            if(!started){if(ch!='{')throw new IOException("JSON object required");started=true;}
            if(ch=='"'){quoted=true;continue;}
            if(ch=='\''||ch=='/'||ch=='#'||ch=='='||ch==';'||ch<32)
                throw new IOException("Nonstandard JSON syntax");
            if(ch=='{'||ch=='['){
                if(depth==MAX_DEPTH)throw new IOException("Backup nesting limit");
                stack[depth++]=ch;continue;
            }
            if(ch=='}'||ch==']'){
                if(depth==0||stack[depth-1]!=(ch=='}'?'{':'['))throw new IOException("Invalid JSON nesting");
                if(--depth==0)ended=true;
            }
        }
        if(!ended||depth!=0||quoted||escaped)throw new IOException("Incomplete JSON object");
    }
}
