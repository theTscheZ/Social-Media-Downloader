package at.aaron.socialdownloader;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;


public final class MainActivity extends Activity {
    private static final int BG=0xff10131c,CARD=0xff1c2231,BORDER=0xff333d54,FG=0xfff0f2fd,
        DIM=0xffb7c0d7,ACCENT=0xffbdc8ff,INK=0xff1b2856,RED=0xffffb4ad;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private LinearLayout root,home,history,results,entries,switchRow;
    private TextView status,count;
    private EditText link;
    private Switch auto;
    private boolean viewingHistory=false,audioOnly=false,shareInput=false;
    private SearchService.Search shownSearch;
    private List<Engine.Item> items=Collections.emptyList();
    private ArrayList<CheckBox> selections=new ArrayList<>();
    private String lastClipboard="", lastHistory="", historyKey="";
    private final Runnable tick=new Runnable() {public void run(){ renderQueue();renderSearch();ui.postDelayed(this,450); }};
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setSystemUiVisibility(0);
        root=column(0);root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v,i)->{
            if(Build.VERSION.SDK_INT<30) {
                root.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
            }
            android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            root.setPadding(a.left,a.top,a.right,a.bottom);return i;
        });
        setContentView(root);root.requestApplyInsets();
        LinearLayout banner=column(0); banner.setPadding(dp(20),dp(10),dp(20),dp(13));
        LinearLayout titleRow=row();
        titleRow.addView(text("Media Downloader",29,FG,true),new LinearLayout.LayoutParams(0,-2,1));
        var accounts=new ImageButton(this);
        accounts.setImageResource(android.R.drawable.ic_menu_preferences);
        accounts.setColorFilter(ACCENT);
        accounts.setContentDescription("Konten");
        accounts.setBackgroundResource(android.R.drawable.list_selector_background);
        accounts.setOnClickListener(v->showAccounts());
        titleRow.addView(accounts,new LinearLayout.LayoutParams(dp(48),dp(48)));
        banner.addView(titleRow);
        switchRow=row();banner.addView(switchRow);root.addView(banner);
        FrameLayout body=new FrameLayout(this);
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        home=scroll(body); history=scroll(body);
        body.setBackgroundColor(BG);
        makeHome();
        entries=column(9);history.addView(entries);
        tabs(false);
        if(b!=null) {
            link.setText(b.getString("url",""));lastClipboard=b.getString("clipboard","");
            shareInput=b.getBoolean("shareInput",false);tabs(b.getBoolean("history"));
            historyKey=b.getString("historyKey","");lastHistory="";renderQueue();
        } else {
            SearchService.Search previous=SearchService.current();
            if(previous!=null)link.setText(previous.url());
            acceptShare(getIntent());
        }
        if(getIntent().getBooleanExtra("openSearch",false))tabs(false);
        renderSearch();
    }
    private LinearLayout scroll(FrameLayout body) {
        ScrollView s=new ScrollView(this);s.setClipToPadding(false);s.setFillViewport(true);body.addView(s,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout l=column(12); l.setPadding(dp(17),dp(0),dp(17),dp(22));
        s.addView(l,new ScrollView.LayoutParams(-1,-2));return l;
    }
    private void tabs(boolean historyTab) {
        viewingHistory=historyTab;
        ((View)home.getParent()).setVisibility(historyTab?View.GONE:View.VISIBLE);
        ((View)history.getParent()).setVisibility(historyTab?View.VISIBLE:View.GONE);
        switchRow.removeAllViews();
        switchRow.addView(button("Neuer Download",!historyTab,()->{tabs(false);maybeAutoPaste();}),weight());
        switchRow.addView(button("Verlauf",historyTab,()->{historyKey="";tabs(true);}),weight());
        lastHistory="";renderQueue();
    }
    private void makeHome() {
        LinearLayout card=card();home.addView(card);
        card.addView(text("Link zum Beitrag",19,FG,true));
        LinearLayout field=row();field.setBackground(shape(BG,BORDER,16));card.addView(field);
        link=new EditText(this);link.setTextSize(15);link.setTextColor(FG);link.setHintTextColor(DIM);
        link.setHint("https://…");link.setSingleLine(true);link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        link.setBackgroundColor(Color.TRANSPARENT);link.setPadding(dp(13),0,0,0);
        field.addView(link,new LinearLayout.LayoutParams(0,dp(52),1));
        ImageButton paste=new ImageButton(this);paste.setImageResource(R.drawable.ic_paste);
        paste.setContentDescription("Link einfügen");paste.setBackgroundResource(android.R.drawable.list_selector_background);
        field.addView(paste,new LinearLayout.LayoutParams(dp(54),dp(52)));
        paste.setOnClickListener(v->paste(false));
        auto=new Switch(this);auto.setText("Neue kopierte Links automatisch einfügen");auto.setTextColor(FG);auto.setTextSize(14);
        auto.setChecked(getPreferences(0).getBoolean("autoPaste",false));card.addView(auto);
        auto.setOnCheckedChangeListener((b,x)->{
            getPreferences(0).edit().putBoolean("autoPaste",x).apply();
            if(x)maybeAutoPaste();
        });
        card.addView(button("Medien suchen",true,this::inspect),full());
        status=text("",13,DIM,false);status.setVisibility(View.GONE);card.addView(status);
        results=column(9);home.addView(results);
    }
    private void inspect() { inspect(false); }
    private void inspect(boolean authenticated) {
        SearchService.Search previous=SearchService.current();
        if(previous!=null&&previous.running())return;
        String s=Links.fromText(link.getText());
        if(s.isEmpty()){link.setError("Füge einen gültigen HTTPS-Link ein.");return;}
        link.setText(s);
        ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(link.getWindowToken(),0);
        SearchService.begin(this,s,authenticated);
        promptNotifications();
        renderSearch();
    }
    private void renderSearch() {
        SearchService.Search search=SearchService.current();
        if(search==null||search==shownSearch)return;
        shownSearch=search;
        results.removeAllViews();selections=new ArrayList<>();count=null;
        if(search.running()) {
            status.setVisibility(View.VISIBLE);status.setTextColor(DIM);
            status.setText((search.authenticated()?"Suche mit Instagram-Anmeldung …":"Suche Medien …")+"\n"+search.url());
            return;
        }
        items=search.items();
        if(search.error().isEmpty()) {
            status.setVisibility(View.VISIBLE);status.setTextColor(DIM);
            status.setText("Ergebnisse für: "+search.url());showItems();return;
        }
        status.setVisibility(View.VISIBLE);status.setTextColor(RED);status.setText(search.error()+"\n"+search.url());
        if(search.canLogin()) {
            if(InstagramSession.usable()&&!search.authenticated())
                results.addView(button("Mit Instagram-Anmeldung erneut suchen",true,()->{
                    link.setText(search.url());inspect(true);
                }));
            results.addView(button("Bei Instagram anmelden",false,()->startActivityForResult(
                new Intent(this,InstagramLoginActivity.class).putExtra("instagramPost",InstagramSession.post(search.url())),44)));
        }
        results.addView(button("Beitrag im Browser öffnen",false,()->open(Uri.parse(search.url()),false)));
    }
    private void promptNotifications() {
        if(Build.VERSION.SDK_INT>=33&&!getPreferences(0).getBoolean("notificationPrompt",false)&&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            getPreferences(0).edit().putBoolean("notificationPrompt",true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},40);
        }
    }
    private void showItems() {
        results.removeAllViews();selections=new ArrayList<>();
        LinearLayout c=card();results.addView(c);
        c.addView(text("Medien",19,FG,true));
        RadioGroup mode=new RadioGroup(this);mode.setOrientation(RadioGroup.HORIZONTAL);
        RadioButton whole=radio("Original / Video"),audio=radio("Nur Audio");
        mode.addView(whole);mode.addView(audio);mode.check(audioOnly?audio.getId():whole.getId());
        mode.setOnCheckedChangeListener((g,id)-> {audioOnly=id==audio.getId(); updateCount();});
        c.addView(mode);
        c.addView(button("Auswahl umschalten",false,()->{
            boolean anyOff=selections.stream().anyMatch(x->!x.isChecked());
            for(CheckBox cb:selections)cb.setChecked(anyOff);
        }));
        for(int i=0;i<items.size();i++) {
            Engine.Item item=items.get(i);
            String type=switch(item.kind()){case "image"->"Bild / GIF";case "audio"->"Audio";default->"Video";};
            LinearLayout mediaRow=row();c.addView(mediaRow,full());
            ImageView image=preview(item,"",106,78,false);
            mediaRow.addView(image,new LinearLayout.LayoutParams(dp(106),dp(78)));
            image.setOnClickListener(v->openPreview(item,""));
            CheckBox cb=new CheckBox(this);
            cb.setText((i+1)+" · "+type+"\n"+item.title());
            cb.setTextColor(FG);cb.setTextSize(14);cb.setChecked(true);cb.setMaxLines(4);
            cb.setOnCheckedChangeListener((b,v)->updateCount());
            mediaRow.addView(cb,new LinearLayout.LayoutParams(0,-2,1));selections.add(cb);
        }
        count=text("",13,DIM,false);c.addView(count);
        c.addView(button("Auswahl herunterladen",true,()->{
            int selected=0,hiddenInvalid=0;
            boolean recordInHistory=!Jobs.historyPaused(this);
            for(int i=0;i<selections.size();i++)if(selections.get(i).isChecked()){
                selected++;
                if(!Jobs.add(this,items.get(i),audioOnly,recordInHistory) && !recordInHistory)hiddenInvalid++;
            }
            if(selected==0){toast("Wähle mindestens ein Medium.");return;}
            if(hiddenInvalid>0)toast("Bilder und GIFs haben keine Tonspur.");
            if(hiddenInvalid==selected)return;
            DownloadService.kick(this);
            promptNotifications();
            if(recordInHistory){historyKey="";tabs(true);}
        }),full());
        updateCount();
    }
    private void showAccounts() {
        String instagram=InstagramSession.usable()?"Instagram · Anmeldung vorhanden":"Instagram · Anmelden";
        new AlertDialog.Builder(this).setTitle("Konten").setItems(new String[]{instagram},(dialog,index)->
            startActivityForResult(new Intent(this,InstagramLoginActivity.class),44))
            .setNegativeButton("Schließen",null).show();
    }
    private void updateCount(){
        if(count==null)return;
        long selected=selections.stream().filter(CompoundButton::isChecked).count();
        count.setText(selected+" ausgewählt");
    }
    private ImageView preview(Engine.Item item,String local,int w,int h,boolean fit) {
        ImageView image=new ImageView(this);
        image.setLayoutParams(new LinearLayout.LayoutParams(w<0?w:dp(w),dp(h)));
        image.setBackground(shape(BG,BORDER,12));
        image.setClipToOutline(true);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setPadding(dp(13),dp(13),dp(13),dp(13));
        image.setImageResource("audio".equals(item.kind())?android.R.drawable.ic_media_play:
            "video".equals(item.kind())?android.R.drawable.ic_media_play:android.R.drawable.ic_menu_gallery);
        image.setColorFilter(DIM);
        image.setContentDescription("Vorschau: "+item.title());
        Previews.bind(image,item,local,fit);
        return image;
    }
    private void openPreview(Engine.Item item,String local) {
        LinearLayout frame=column(0);
        frame.setBackgroundColor(BG);
        frame.setPadding(dp(12),dp(12),dp(12),dp(12));
        frame.addView(preview(item,local,-1,Math.min(440,Math.max(180,getResources().getConfiguration().screenHeightDp/2)),true));
        new AlertDialog.Builder(this).setTitle(item.title()).setView(frame)
            .setPositiveButton("Schließen",null).show();
    }
    private void openGroup(String key) {
        historyKey=key;lastHistory="";
        ((ScrollView)history.getParent()).scrollTo(0,0);
        renderQueue();
    }
    private void renderQueue() {
        if(!viewingHistory || entries==null)return;
        List<Jobs.Job> jobs=Jobs.read(this);
        jobs.removeIf(j->!j.recordInHistory);
        LinkedHashMap<String,List<Jobs.Job>> groups=new LinkedHashMap<>();
        for(int i=jobs.size()-1;i>=0;i--) {
            Jobs.Job j=jobs.get(i);
            groups.computeIfAbsent(PostLinks.key(j.item.source()),k->new ArrayList<>()).add(j);
        }
        if(!historyKey.isEmpty()&&!groups.containsKey(historyKey))historyKey="";
        boolean detail=!historyKey.isEmpty(), historyPaused=Jobs.historyPaused(this),paused=DownloadService.paused(this);
        StringBuilder s=new StringBuilder(historyKey).append('|').append(paused).append(historyPaused);
        for(Jobs.Job j:detail?groups.get(historyKey):jobs) {
            s.append(j.id).append(j.status).append(j.uri);
            if(detail)s.append(j.progress).append(j.note);
        }
        if(lastHistory.contentEquals(s))return;lastHistory=s.toString();
        ScrollView scroll=(ScrollView)history.getParent();
        int oldY=scroll.getScrollY();
        entries.removeAllViews();
        if(detail) {
            List<Jobs.Job> group=new ArrayList<>(groups.get(historyKey));
            Collections.reverse(group);
            var head=card();entries.addView(head);
            head.addView(button("← Verlauf",false,()->openGroup("")),full());
            head.addView(text(group.get(0).item.title(),21,FG,true));
            for(Jobs.Job j:group)addJobCard(j);
            if(group.stream().noneMatch(j->j.id.equals(DownloadService.active))) {
                entries.addView(button("Gruppe aus Verlauf entfernen",false,()->new AlertDialog.Builder(this)
                    .setTitle("Gruppe aus Verlauf entfernen?")
                    .setNegativeButton("Abbrechen",null).setPositiveButton("Entfernen",(d,w)->{
                        if(group.stream().noneMatch(j->j.id.equals(DownloadService.active))) {
                            for(Jobs.Job j:group)Jobs.remove(this,j);
                            openGroup("");
                        }
                    }).show()),full());
            }
        } else {
            var head=card();entries.addView(head);
            head.addView(text("Downloadverlauf",21,FG,true));
            head.addView(button(historyPaused?"Verlauf fortsetzen":"Verlauf pausieren",false,()->{
                Jobs.setHistoryPaused(this,!historyPaused);renderQueue();
            }));
            head.addView(button(paused?"Warteschlange fortsetzen":"Warteschlange pausieren",false,()->{
                if(paused) {
                    for(Jobs.Job j:Jobs.read(this))if("paused".equals(j.status) && "Warteschlange pausiert".equals(j.note)){
                        j.status="waiting"; j.note="";
                    }
                    Jobs.save(this);
                }
                DownloadService.setPaused(this,!paused);renderQueue();
            }));
            if(groups.isEmpty())entries.addView(text("Noch keine Downloads.",15,DIM,false));
            int cols=getResources().getConfiguration().screenWidthDp>=600?3:2;
            int index=0;
            LinearLayout line=null;
            for(var group:groups.entrySet()){
                if(index%cols==0){
                    line=row();line.setGravity(Gravity.TOP);entries.addView(line,full());
                }
                addHistoryTile(line,group.getKey(),group.getValue());
                index++;
            }
            if(line!=null&&index%cols!=0)for(int i=index%cols;i<cols;i++)line.addView(new View(this),weight());
        }
        if(oldY>0)scroll.post(()->scroll.scrollTo(0,oldY));
    }
    private void addHistoryTile(LinearLayout line,String key,List<Jobs.Job> jobs) {
        var tile=card();line.addView(tile,weight());
        Jobs.Job cover=jobs.stream().filter(j->!j.item.preview().isEmpty()||!j.uri.isEmpty()).findFirst().orElse(jobs.get(0));
        tile.addView(preview(cover.item,cover.uri,-1,112,false));
        TextView title=text(jobs.get(0).item.title(),15,FG,true);
        title.setMaxLines(2);title.setMinLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(title);
        long finished=jobs.stream().filter(j->"done".equals(j.status)).count();
        tile.addView(text(finished+"/"+jobs.size()+" gespeichert",12,DIM,false));
        tile.setFocusable(true);tile.setClickable(true);tile.setOnClickListener(v->openGroup(key));
    }
    private void addJobCard(Jobs.Job j) {
        var c=card();entries.addView(c);
        LinearLayout header=row();c.addView(header,full());
        ImageView image=preview(j.item,j.uri,92,68,false);header.addView(image);
        image.setOnClickListener(v->openPreview(j.item,j.uri));
        LinearLayout info=column(4);info.setPadding(dp(10),0,0,0);
        header.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        info.addView(text(j.item.title(),17,FG,true));
        String state=switch(j.status) {case "running"->"Läuft";case "paused"->"Pausiert";case "done"->"Gespeichert";
            case "failed"->"Fehlgeschlagen";default->"Wartet";};
        info.addView(text((j.audio?"NUR AUDIO":"MEDIUM")+"  ·  "+state,12,"failed".equals(j.status)?RED:ACCENT,true));
        if(!j.note.trim().isEmpty())c.addView(text(j.note,13,DIM,false));
        if("running".equals(j.status)) {
            ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
            p.setMax(100);p.setProgress(j.progress);c.addView(p,full());
        }
        LinearLayout actions=row();c.addView(actions);
        switch(j.status) {
            case "running" -> actions.addView(button("Pausieren",false,DownloadService::pauseCurrent),weight());
            case "waiting" -> actions.addView(button("Pausieren",false,()->change(j,"paused")),weight());
            case "paused","failed" -> {
                if(Links.acceptsAudio(j.item.kind(),j.audio))
                    actions.addView(button("paused".equals(j.status)?"Fortsetzen":"Erneut versuchen",true,()->{
                        change(j,"waiting");DownloadService.setPaused(this,false);renderQueue();
                    }),weight());
            }
            case "done" -> actions.addView(button("Öffnen",true,()->open(Uri.parse(j.uri),true)),weight());
            default -> {}
        }
        if(!j.id.equals(DownloadService.active)) actions.addView(button("Entfernen",false,()->new AlertDialog.Builder(this)
            .setTitle("Aus Verlauf entfernen?")
            .setNegativeButton("Abbrechen",null).setPositiveButton("Entfernen",(d,w)->{
                Jobs.remove(this,j);renderQueue();
            }).show()),weight());
    }
    @Override public void onBackPressed(){
        if(viewingHistory&&!historyKey.isEmpty())openGroup("");
        else super.onBackPressed();
    }
    private void change(Jobs.Job j,String state){
        j.status=state;j.note="";Jobs.save(this);renderQueue();
    }
    private void maybeAutoPaste() {
        if(auto!=null&&auto.isChecked()&&!viewingHistory&&hasWindowFocus())paste(true);
    }
    private void paste(boolean automatic) {
        try {
            ClipboardManager cb=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            ClipData data=cb.getPrimaryClip();
            String s=data==null||data.getItemCount()==0?"":Links.fromText(data.getItemAt(0).getText());
            if(automatic&&shareInput) {
                // A just-shared URL wins over whatever was already in the clipboard.
                shareInput=false;if(!s.isEmpty())lastClipboard=s;return;
            }
            if(s.isEmpty()){if(!automatic)toast("Kein HTTPS-Link in der Zwischenablage.");return;}
            if(automatic&&!ClipboardLinks.shouldPaste(s,lastClipboard))return;
            lastClipboard=s;link.setText(s);link.setSelection(s.length());
        } catch(SecurityException ignored) {}
    }
    private void open(Uri u,boolean media) {
        Intent i=new Intent(Intent.ACTION_VIEW,u);
        if(media)i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {startActivity(i);}catch(ActivityNotFoundException e){toast("Keine passende App zum Öffnen gefunden.");}
    }
    private void acceptShare(Intent i){
        if(!Intent.ACTION_SEND.equals(i.getAction()))return;
        String s=Links.fromText(i.getCharSequenceExtra(Intent.EXTRA_TEXT));
        if(!s.isEmpty()){shareInput=true;link.setText(s);tabs(false);}
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==44 && resultCode==RESULT_OK && data!=null) {
            String post=InstagramSession.post(data.getStringExtra("instagramPost"));
            if(!post.isEmpty()) {link.setText(post);tabs(false);inspect(true);}
            else toast("Instagram-Anmeldung vorhanden.");
        }
    }
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);acceptShare(i);if(i.getBooleanExtra("openSearch",false)){tabs(false);renderSearch();}}
    @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused)maybeAutoPaste();}
    @Override protected void onResume(){super.onResume();ui.post(tick);ui.post(this::maybeAutoPaste);}
    @Override protected void onPause(){ui.removeCallbacks(tick);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putString("url",link.getText().toString());
        b.putString("clipboard",lastClipboard);b.putBoolean("shareInput",shareInput);b.putBoolean("history",viewingHistory);b.putString("historyKey",historyKey);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private LinearLayout.LayoutParams full(){return new LinearLayout.LayoutParams(-1,-2);}
    private LinearLayout.LayoutParams weight(){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(2),dp(2),dp(2),dp(2));return p;}
    private int dp(int d){return Math.round(d*getResources().getDisplayMetrics().density);}
    private LinearLayout column(int gap){
        LinearLayout box=new LinearLayout(this){@Override public void addView(View child,int index,ViewGroup.LayoutParams lp){
            if(gap>0&&lp instanceof LinearLayout.LayoutParams p)p.bottomMargin=Math.max(p.bottomMargin,dp(gap));super.addView(child,index,lp);
        }};box.setOrientation(LinearLayout.VERTICAL);return box;
    }
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private LinearLayout card(){LinearLayout c=column(8);c.setPadding(dp(15),dp(14),dp(15),dp(9));c.setBackground(shape(CARD,BORDER,18));return c;}
    private GradientDrawable shape(int color,int border,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;}
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;
    }
    private Button button(String text,boolean primary,Runnable work){
        Button b=new Button(this);b.setText(text);b.setTextSize(13);b.setAllCaps(false);b.setTextColor(primary?INK:ACCENT);
        b.setMinHeight(dp(46));b.setMinimumHeight(dp(46));b.setPadding(dp(8),dp(4),dp(8),dp(4));
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x447c91e0),
            shape(primary?ACCENT:0xff242e46,0,13),null));b.setOnClickListener(v->work.run());return b;
    }
    private RadioButton radio(String label){RadioButton r=new RadioButton(this);r.setId(View.generateViewId());
        r.setText(label);r.setTextColor(FG);r.setTextSize(13);return r;}
}
