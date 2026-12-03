package dev.pgs;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Optional private per-profile base image. Original assets, lock, arrow and input remain unchanged. */
final class JoystickSkin {
    private JoystickSkin(){}
    private static final String NAME="joystick-base-v1.png";
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"pgs-joystick-skin");t.setDaemon(true);return t;});
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final AtomicLong REVISION=new AtomicLong(1);
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    static long revision(){return REVISION.get();}

    private static String tr(String en,String pt){return "pt-BR".equals(I18n.language())?pt:I18n.t(en);}
    private static void note(Activity activity,String message){
        if(!activity.isFinishing()&&!activity.isDestroyed())Toast.makeText(activity,message,Toast.LENGTH_LONG).show();
    }
    private static File file(Context context){return AccountProfiles.file(context,NAME);}
    private static void owner(String expected)throws IOException{
        if(!expected.equals(AccountProfiles.currentId()))throw new IOException("Profile changed.");
    }
    private static byte[] stored(AtomicFile file)throws IOException{
        try(InputStream in=file.openRead()){return JoystickSkinPolicy.readBounded(in);}
    }
    private static Bitmap decode(byte[] bytes,boolean storedImage)throws IOException{
        BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);
        if(!JoystickSkinPolicy.mime(bounds.outMimeType)||(storedImage&&(!"image/png".equals(bounds.outMimeType)
            ||!JoystickSkinPolicy.decoded(bounds.outWidth,bounds.outHeight))))throw new IOException("Unsupported image.");
        int sample=JoystickSkinPolicy.sample(bounds.outWidth,bounds.outHeight);
        BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=sample;options.inPreferredConfig=Bitmap.Config.ARGB_8888;
        Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length,options);
        if(bitmap==null)throw new IOException("Image could not be decoded.");
        if(!JoystickSkinPolicy.decoded(bitmap.getWidth(),bitmap.getHeight())){bitmap.recycle();throw new IOException("Decoded image too large.");}
        return bitmap;
    }

    static void load(Context context,Consumer<Bitmap> done){
        Context app=context.getApplicationContext();String profile=AccountProfiles.currentId();
        IO.execute(()->{
            Bitmap bitmap=null;
            try{owner(profile);bitmap=decode(stored(new AtomicFile(file(app))),true);owner(profile);}
            catch(IOException|RuntimeException|OutOfMemoryError ignored){if(bitmap!=null)bitmap.recycle();bitmap=null;}
            Bitmap result=bitmap;
            MAIN.post(()->{if(!profile.equals(AccountProfiles.currentId())){if(result!=null)result.recycle();done.accept(null);}else done.accept(result);});
        });
    }

    static void importImage(Activity activity,Uri uri){
        if(uri==null||!"content".equals(uri.getScheme())){note(activity,tr("Choose an image from the system picker.","Escolha uma imagem pelo seletor do sistema."));return;}
        if(!BUSY.compareAndSet(false,true)){note(activity,tr("An image operation is already in progress.","Já existe uma operação de imagem em andamento."));return;}
        Context app=activity.getApplicationContext();String profile=AccountProfiles.currentId();
        IO.execute(()->{
            boolean success=false;Bitmap bitmap=null;
            try{
                owner(profile);
                byte[] bytes;
                try(InputStream in=app.getContentResolver().openInputStream(uri)){bytes=JoystickSkinPolicy.readBounded(in);}
                bitmap=decode(bytes,false);
                ByteArrayOutputStream encoded=new ByteArrayOutputStream();
                if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,encoded))throw new IOException("PNG encoding failed.");
                byte[] png=encoded.toByteArray();
                if(png.length==0||png.length>JoystickSkinPolicy.MAX_BYTES)throw new IOException("Encoded image too large.");
                owner(profile);
                AtomicFile target=new AtomicFile(file(app));FileOutputStream out=null;
                try{
                    out=target.startWrite();out.write(png);out.getFD().sync();target.finishWrite(out);out=null;
                }catch(IOException|RuntimeException e){if(out!=null)target.failWrite(out);throw e;}
                if(!Arrays.equals(png,stored(target)))throw new IOException("Image verification failed.");
                success=true;
            }catch(IOException|RuntimeException|OutOfMemoryError ignored){}
            finally{if(bitmap!=null)bitmap.recycle();if(success)REVISION.incrementAndGet();BUSY.set(false);}
            boolean ok=success;MAIN.post(()->note(activity,ok?tr("Joystick image saved for this profile.","Imagem do joystick salva neste perfil."):
                tr("Could not import image. Choose a valid PNG, JPEG or WebP up to 4 MiB and 4096 pixels.","Não foi possível importar. Use PNG, JPEG ou WebP válido de até 4 MiB e 4096 pixels.")));
        });
    }

    static void restore(Activity activity){
        if(!BUSY.compareAndSet(false,true)){note(activity,tr("An image operation is already in progress.","Já existe uma operação de imagem em andamento."));return;}
        Context app=activity.getApplicationContext();String profile=AccountProfiles.currentId();
        IO.execute(()->{
            boolean success=false;
            try{
                owner(profile);File base=file(app);new AtomicFile(base).delete();
                if(base.exists()||new File(base.getPath()+".bak").exists()||new File(base.getPath()+".new").exists())
                    throw new IOException("Could not remove custom image.");
                success=true;
            }catch(IOException|RuntimeException ignored){}
            finally{if(success)REVISION.incrementAndGet();BUSY.set(false);}
            boolean ok=success;MAIN.post(()->note(activity,ok?tr("Original joystick restored.","Joystick original restaurado."):
                tr("Could not restore original joystick.","Não foi possível restaurar o joystick original.")));
        });
    }
}
