package at.aaron.socialdownloader;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import java.util.*;
import java.util.concurrent.*;

// Work and the latest result belong to the process/service, not an Activity instance.
// Search results intentionally stay in memory (private, expiring media URLs).
public final class SearchService extends Service {
    record Search(String url, boolean authenticated, boolean running, List<Engine.Item> items,
                  String error, boolean canLogin) {}
    private static volatile Search current;
    private static final String CHANNEL="searches";
    private static final int NOTICE=44;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean started,destroyed;
    private PowerManager.WakeLock wakeLock;

    static Search current(){return current;}
    static boolean begin(Context c,String url,boolean authenticated) {
        if(current!=null&&current.running())return false;
        current=new Search(url,authenticated,true,Collections.emptyList(),"",false);
        try {
            c.startForegroundService(new Intent(c,SearchService.class));
        } catch(RuntimeException e) {
            current=new Search(url,authenticated,false,Collections.emptyList(),
                "Suche konnte nicht im Hintergrund gestartet werden. Versuch es erneut.",false);
        }
        return true;
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Mediensuche",NotificationManager.IMPORTANCE_LOW));
        startForeground(NOTICE,notice("Suche Medien …"),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        if(started)return START_NOT_STICKY;
        Search task=current;
        if(task==null||!task.running()){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return START_NOT_STICKY;}
        started=true;
        wakeLock=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"MediaDownloader:Search");
        wakeLock.acquire(15*60*1000L);
        worker.execute(()->{
            Search result=search(getApplicationContext(),task);
            main.post(()->{
                if(!destroyed&&current==task)current=result;
                started=false;
                if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            });
        });
        return START_NOT_STICKY;
    }
    private static Search search(Context c,Search task) {
        String url=task.url(), instagram=InstagramSession.post(url);
        boolean authenticated=task.authenticated();
        while(true) {
            try {
                List<Engine.Item> found=Engine.inspect(c,url,authenticated);
                return new Search(url,authenticated,false,Collections.unmodifiableList(new ArrayList<>(found)),"",false);
            } catch(Exception e) {
                if(!authenticated&&!instagram.isEmpty()&&InstagramSession.usable()&&InstagramSession.retryWithAccount(e)){
                    authenticated=true;url=instagram;continue;
                }
                String msg=instagram.isEmpty()?DownloadService.safeFailure(e):InstagramSession.searchFailure(e,authenticated);
                return new Search(url,authenticated,false,Collections.emptyList(),msg,!instagram.isEmpty()&&!InstagramSession.blocked(e));
            }
        }
    }
    private Notification notice(String title){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class).putExtra("openSearch",true)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Media Downloader").setContentText(title).setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setProgress(0,0,true).build();
    }
    @Override public void onTimeout(int startId,int type){
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){
        destroyed=true;
        if(started&&current!=null&&current.running()){
            Search task=current;
            current=new Search(task.url(),task.authenticated(),false,Collections.emptyList(),"Suche wurde unterbrochen. Versuch es erneut.",false);
        }
        if(wakeLock!=null&&wakeLock.isHeld())wakeLock.release();
        worker.shutdownNow();super.onDestroy();
    }
}
