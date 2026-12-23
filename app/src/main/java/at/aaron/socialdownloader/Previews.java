package at.aaron.socialdownloader;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Previews {
    private static final long FILE_LIMIT=5L*1024*1024, CACHE_LIMIT=24L*1024*1024;
    private static final int MAX_SIDE=1024;
    private static final Handler UI=new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKERS=Executors.newFixedThreadPool(3);
    private static final LruCache<String,Bitmap> CACHE=new LruCache<>(12*1024*1024) {
        @Override protected int sizeOf(String key, Bitmap value){return value.getByteCount();}
    };
    private static final Map<String,List<Consumer<Bitmap>>> IN_FLIGHT=new HashMap<>();
    private static final LruCache<String,Long> MISS=new LruCache<>(160);

    private Previews(){}
    static void bind(ImageView view,Engine.Item item,String localUri,boolean fit) {
        String remote=item.preview();
        String key=(!remote.isEmpty()?remote:"")+'\n'+localUri;
        view.setTag(key);
        if(remote.isEmpty() && localUri.isEmpty())return;
        Context c=view.getContext().getApplicationContext();
        var ref=new java.lang.ref.WeakReference<>(view);
        Consumer<Bitmap> display=bitmap->{
            ImageView target=ref.get();
            if(target==null || !key.equals(target.getTag()) || bitmap==null)return;
            target.setPadding(0,0,0,0);
            target.setScaleType(fit?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);
            target.setImageDrawable(null);
            target.setColorFilter(null);
            target.setImageBitmap(bitmap);
        };
        Bitmap ready=CACHE.get(key);
        if(ready!=null){display.accept(ready);return;}
        Long fail=MISS.get(key);
        if(fail!=null && System.currentTimeMillis()-fail<120_000L)return;
        if(IN_FLIGHT.containsKey(key)) {
            var waiters=IN_FLIGHT.get(key);
            if(waiters.size()<60)waiters.add(display);
            return;
        }
        IN_FLIGHT.put(key,new ArrayList<>(Collections.singletonList(display)));
        WORKERS.execute(()->{
            Bitmap result=null;
            try {
                if(!localUri.isEmpty() && "content".equals(Uri.parse(localUri).getScheme())) {
                    try {result=c.getContentResolver().loadThumbnail(Uri.parse(localUri),new Size(720,540),null);}
                    catch(IOException | RuntimeException ignored){}
                }
                if(result==null&&!remote.isEmpty())result=remote(c,remote);
            } catch(Exception ignored){}
            Bitmap loaded=result;
            UI.post(()-> {
                var waiters=IN_FLIGHT.remove(key);
                if(loaded!=null)CACHE.put(key,loaded); else MISS.put(key,System.currentTimeMillis());
                if(waiters!=null)for(var callback:waiters)callback.accept(loaded);
            });
        });
    }
    private static Bitmap remote(Context c,String url) throws Exception {
        if(!Links.isHttps(url))return null;
        File dir=new File(c.getCacheDir(),"post-previews");
        if(!dir.isDirectory()&&!dir.mkdirs()&&!dir.isDirectory())return null;
        File file=new File(dir,filename(url));
        Bitmap cached=decode(file);
        if(cached!=null){file.setLastModified(System.currentTimeMillis());return cached;}
        File pending=File.createTempFile("preview-",".part",dir);
        try {
            if(!fetch(url,pending))return null;
            Bitmap image=decode(pending);
            if(image==null)return null;
            // Keep a downsampled poster for the history, not the original media.
            File packed=File.createTempFile("poster-",".part",dir);
            try {
                boolean saved;
                try(FileOutputStream out=new FileOutputStream(packed)) {
                    saved=image.compress(Bitmap.CompressFormat.WEBP,84,out);
                }
                if(saved && packed.renameTo(file))trim(dir);
            } finally {packed.delete();}
            return image;
        } finally {pending.delete();}
    }
    private static Bitmap decode(File file) {
        if(!file.isFile())return null;
        var bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;
        BitmapFactory.decodeFile(file.getPath(),bounds);
        if(bounds.outWidth<=0 || bounds.outHeight<=0)return null;
        int sample=1;
        while(Math.max(bounds.outWidth,bounds.outHeight)/sample>MAX_SIDE)sample*=2;
        var options=new BitmapFactory.Options();options.inSampleSize=sample;
        return BitmapFactory.decodeFile(file.getPath(),options);
    }
    private static String filename(String url) throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
        StringBuilder text=new StringBuilder(70);
        for(byte b:digest)text.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
        return text+".preview";
    }
    private static synchronized void trim(File dir) {
        File[] files=dir.listFiles((d,n)->n.endsWith(".preview"));
        if(files==null)return;
        Arrays.sort(files,Comparator.comparingLong(File::lastModified));
        long bytes=0;
        for(File f:files)bytes+=f.length();
        for(File f:files)if(bytes>CACHE_LIMIT){long before=f.length();if(f.delete())bytes-=before;}
    }
    private static boolean publicHost(String host) throws Exception {
        for(InetAddress addr:InetAddress.getAllByName(host)){
            byte[] raw=addr.getAddress();
            int a=raw[0]&255,b=raw[1]&255;
            if(addr.isAnyLocalAddress()||addr.isLoopbackAddress()||addr.isLinkLocalAddress()||addr.isSiteLocalAddress()||
                addr.isMulticastAddress()||(raw.length==16&&(a&254)==252)||
                (raw.length==4&&(a==0||(a==100&&b>=64&&b<=127))))return false;
        }
        return true;
    }
    private static boolean fetch(String url,File dest) throws Exception {
        for(int i=0;i<4;i++){
            if(!Links.isHttps(url))return false;
            URI uri=URI.create(url);
            if(!publicHost(uri.getHost()))return false;
            var c=(HttpURLConnection)uri.toURL().openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(5000);c.setReadTimeout(6000);
                c.setRequestProperty("Accept","image/*");
                int code=c.getResponseCode();
                if(code>=300&&code<400){
                    String next=c.getHeaderField("Location");
                    if(next==null)return false;
                    url=uri.resolve(next).toString();continue;
                }
                if(code!=200||c.getContentLengthLong()>FILE_LIMIT)return false;
                String type=String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
                if(!type.startsWith("image/")&&!type.startsWith("application/octet-stream"))return false;
                try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(dest)){
                    byte[] data=new byte[32768];long total=0;
                    for(int n;(n=in.read(data))!=-1;){
                        total+=n;if(total>FILE_LIMIT)return false;out.write(data,0,n);
                    }
                    return total>0;
                }
            } finally {c.disconnect();}
        }
        return false;
    }
}
