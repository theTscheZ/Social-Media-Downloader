package at.aaron.socialdownloader;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import com.yausername.youtubedl_android.YoutubeDL;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DownloadService extends Service {
    static volatile String active="";
    private static volatile AtomicBoolean stop=new AtomicBoolean();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean running, destroyed;
    private PowerManager.WakeLock wakeLock;
    static boolean paused(Context c) { return c.getSharedPreferences("queue",0).getBoolean("paused",false); }
    static void setPaused(Context c,boolean value) {
        c.getSharedPreferences("queue",0).edit().putBoolean("paused",value).apply();
        if(value) pauseCurrent(); else kick(c);
    }
    static void kick(Context c) {
        if(!paused(c)) c.startForegroundService(new Intent(c,DownloadService.class));
    }
    static void pauseCurrent() {
        String id=active;
        if(id.isEmpty()) return;
        stop.set(true);
        killWhenReady(id,stop,0);
    }
    private static void killWhenReady(String id,AtomicBoolean flag,int attempt) {
        if(!flag.get() || !id.equals(active) || attempt>=100) return;
        if(YoutubeDL.getInstance().destroyProcessById(id)) return;
        new Handler(Looper.getMainLooper()).postDelayed(() -> killWhenReady(id,flag,attempt+1),100);
    }
    static void clean(File f) {
        File[] children=f.listFiles();if(children!=null) for(File child:children) clean(child);
        f.delete();
    }
    @Override public IBinder onBind(Intent i) {return null;}
    @Override public int onStartCommand(Intent i,int flags,int startId) {
        if(i!=null && "PAUSE".equals(i.getAction())) setPaused(this,true);
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("downloads","Downloads",NotificationManager.IMPORTANCE_LOW));
        startForeground(43,notification("Warteschlange",0),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if(!running) next();
        return START_NOT_STICKY;
    }
    private Notification notification(String title,int percent) {
        int f=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),f);
        PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,DownloadService.class).setAction("PAUSE"),f);
        return new Notification.Builder(this,"downloads").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Media Downloader").setContentText(title).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setProgress(100,percent,percent==0)
            .addAction(new Notification.Action.Builder(null,"Pause",pause).build()).build();
    }
    private void next() {
        Jobs.Job candidate=null;
        if(!paused(this)) for(Jobs.Job j:Jobs.read(this)) {
            if("waiting".equals(j.status)) {candidate=j;break;}
        }
        if(candidate==null) { running=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return; }
        running=true;
        wakeLock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"MediaDownloader:Download");
        wakeLock.acquire(6*60*60*1000L);
        Jobs.Job j=candidate;
        AtomicBoolean flag=new AtomicBoolean();
        stop=flag;active=j.id;j.status="running";j.note="";Jobs.save(this);
        var nm=getSystemService(NotificationManager.class);
        nm.notify(43,notification(j.item.title(),j.progress));
        worker.execute(() -> {
            String result="",error="";
            File dir=Jobs.transferDir(this,j);
            dir.mkdirs();
            try {
                int[] last={-10};
                File media=Engine.download(this,j.item,j.audio,dir,j.id,flag::get,p -> {
                    if(p-last[0]>=3) {
                        last[0]=p;
                        main.post(() -> {
                            if(!j.id.equals(active)) return;
                            j.progress=p;nm.notify(43,notification(j.item.title(),p));
                        });
                    }
                });
                result=publish(media,j.item.kind(),flag).toString();
                clean(dir);
            } catch (Exception e) {
                if(!flag.get()) error=safeFailure(e);
            }
            final String uri=result,note=error;
            main.post(() -> {
                j.uri=uri;j.note=flag.get() && paused(this) && uri.isEmpty()?"Warteschlange pausiert":note;
                j.status=!uri.isEmpty()?"done":flag.get()?"paused":"failed";
                if("done".equals(j.status))j.progress=100;
                active="";
                if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
                if(!j.recordInHistory && !"paused".equals(j.status)) Jobs.remove(this,j);
                else Jobs.save(this);
                if(!destroyed)next();
            });
        });
    }
    private Uri publish(File file,String kind,AtomicBoolean flag) throws IOException {
        String name=file.getName();
        int dot=name.lastIndexOf('.');
        String ext=dot>=0?name.substring(dot+1).toLowerCase(java.util.Locale.ROOT):"";
        String mime=MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if(mime==null) mime="application/octet-stream";
        ContentValues v=new ContentValues();
        v.put(MediaStore.Downloads.DISPLAY_NAME,name);
        v.put(MediaStore.Downloads.MIME_TYPE,mime);
        v.put(MediaStore.Downloads.RELATIVE_PATH,"Download/Media Downloader");
        v.put(MediaStore.Downloads.IS_PENDING,1);
        ContentResolver cr=getContentResolver();
        Uri dest=cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,v);
        if(dest==null) throw new IOException("Downloads-Ordner ist nicht verfügbar.");
        try {
            try(InputStream in=new FileInputStream(file);OutputStream out=cr.openOutputStream(dest)) {
                if(out==null) throw new IOException("Datei ist nicht beschreibbar.");
                byte[] b=new byte[65536];
                for(int n;(n=in.read(b))>=0;) {
                    if(flag.get()) throw new InterruptedIOException();
                    out.write(b,0,n);
                }
            }
            if(flag.get()) throw new InterruptedIOException();
            v.clear();v.put(MediaStore.Downloads.IS_PENDING,0);cr.update(dest,v,null,null);
            return dest;
        } catch(IOException | RuntimeException e) {cr.delete(dest,null,null);throw e;}
    }
    static String safeFailure(Exception e) {
        String message=String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
        if(message.contains("bei instagram anmelden"))return "Bei Instagram anmelden und erneut versuchen.";
        if(message.contains("sign in") || message.contains("login") || message.contains("403") ||
           message.contains("401") || message.contains("private") || message.contains("429"))
            return "Plattform verweigert den Zugriff. Öffne den Beitrag im Browser.";
        if(message.contains("keine tonspur") || message.contains("unvollständig") || message.contains("keine herunterladbaren")) return e.getMessage();
        if(message.contains("no space") || message.contains("enospc")) return "Nicht genug Speicherplatz.";
        if(message.contains("socket") || message.contains("timed out") || message.contains("unknownhost"))
            return "Netzwerkfehler. Versuch es erneut.";
        return "Kein abrufbares Medium gefunden oder Download fehlgeschlagen.";
    }
    @Override public void onTimeout(int startId,int type) {pauseCurrent();stopSelf();}
    @Override public void onDestroy() {destroyed=true;if(running)pauseCurrent();if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();worker.shutdown();super.onDestroy();}
}
