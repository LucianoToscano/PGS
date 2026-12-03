package dev.pgs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Bounded image-import policy, independent of Android and the joystick input state. */
final class JoystickSkinPolicy {
    private JoystickSkinPolicy(){}
    static final int MAX_BYTES=4*1024*1024,MAX_DIMENSION=4096,MAX_DECODED=512;
    static boolean mime(String mime){
        return "image/png".equals(mime)||"image/jpeg".equals(mime)||"image/webp".equals(mime);
    }
    static int sample(int width,int height){
        if(width<1||height<1||width>MAX_DIMENSION||height>MAX_DIMENSION)
            throw new IllegalArgumentException("Image dimensions must be between 1 and 4096 pixels.");
        int sample=1;
        while((Math.max(width,height)+sample-1)/sample>MAX_DECODED)sample*=2;
        return sample;
    }
    static boolean decoded(int width,int height){
        return width>0&&height>0&&width<=MAX_DECODED&&height<=MAX_DECODED;
    }
    static byte[] readBounded(InputStream in)throws IOException{
        if(in==null)throw new IOException("Image unavailable.");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[8192];
        for(int n;(n=in.read(buffer))!=-1;){
            if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException("Image import cancelled.");
            if(n==0){int one=in.read();if(one<0)break;if(out.size()>=MAX_BYTES)throw new IOException("Image exceeds 4 MiB.");out.write(one);continue;}
            if(n>MAX_BYTES-out.size())throw new IOException("Image exceeds 4 MiB.");
            out.write(buffer,0,n);
        }
        return out.toByteArray();
    }
}
