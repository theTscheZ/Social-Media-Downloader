package at.aaron.socialdownloader;

import android.content.*;
import org.json.*;
import java.util.*;

final class Jobs {
    static final class Job {
        final String id;
        final Engine.Item item;
        final boolean audio;
        String status, note, uri;
        int progress;
        Job(String id,Engine.Item item,boolean audio,String status,String note,String uri,int progress) {
            this.id=id;this.item=item;this.audio=audio;this.status=status;this.note=note;this.uri=uri;this.progress=progress;
        }
    }
    private static ArrayList<Job> jobs;
    static synchronized List<Job> read(Context c) {
        if(jobs==null) {
            jobs=new ArrayList<>();
            try {
                JSONArray a=new JSONArray(c.getSharedPreferences("queue",0).getString("jobs","[]"));
                for(int i=0;i<a.length();i++) {
                    JSONObject o=a.getJSONObject(i);
                    String status=o.getString("status");
                    if("running".equals(status)) status="paused";
                    jobs.add(new Job(o.getString("id"),Engine.Item.from(o.getJSONObject("item")),
                        o.getBoolean("audio"),status,o.optString("note"),o.optString("uri"),o.optInt("progress")));
                }
            } catch(JSONException ignored) {}
        }
        return new ArrayList<>(jobs);
    }
    static synchronized void save(Context c) {
        JSONArray a=new JSONArray();
        try {
            for(Job j:jobs)
                a.put(new JSONObject().put("id",j.id).put("item",j.item.json()).put("audio",j.audio)
                    .put("status",j.status).put("uri",j.uri).put("note",j.note).put("progress",j.progress));
        } catch(JSONException e) { throw new IllegalStateException(e); }
        c.getSharedPreferences("queue",0).edit().putString("jobs",a.toString()).apply();
    }
    static synchronized void add(Context c,Engine.Item item,boolean audio) {
        read(c);
        boolean valid=Links.acceptsAudio(item.kind(),audio);
        jobs.add(new Job(UUID.randomUUID().toString(),item,audio,valid?"waiting":"failed",
            valid?"":"Bilder und GIFs haben keine Tonspur.","",0));
        save(c);
    }
    static synchronized void remove(Context c,Job j) {
        if(j.id.equals(DownloadService.active)) return;
        read(c);jobs.remove(j);save(c);
        DownloadService.clean(new java.io.File(c.getFilesDir(),"transfers/"+j.id));
    }
}
