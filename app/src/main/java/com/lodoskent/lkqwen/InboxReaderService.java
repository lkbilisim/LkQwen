package com.lodoskent.lkqwen;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;
import java.util.function.Consumer;

/** Explicit, bounded, read-only list scan. Never captures in background/idle, never opens
 * a message, types, sends, dismisses, changes unread flags or reads password fields. */
public final class InboxReaderService extends AccessibilityService {
    private static volatile InboxReaderService active;
    private static final String PREF="mehir_inbox_access";
    private final Handler h=new Handler(Looper.getMainLooper());
    private Job job;
    static Set<String> selected(Context c){return new HashSet<>(c.getSharedPreferences(PREF,MODE_PRIVATE).getStringSet("apps",Collections.emptySet()));}
    static void configure(Context c,Set<String> apps){
        Set<String> valid=new HashSet<>();for(String p:apps)if(InboxSources.byPackage(p)!=null)valid.add(p);
        c.getSharedPreferences(PREF,MODE_PRIVATE).edit().putStringSet("apps",valid).apply();
    }
    static boolean connected(){return active!=null;}
    @Override protected void onServiceConnected(){super.onServiceConnected();active=this;}
    @Override public void onAccessibilityEvent(AccessibilityEvent event){/* No continuous notification or screen recording. */}
    @Override public void onInterrupt(){abort();}
    @Override public boolean onUnbind(Intent i){abort();if(active==this)active=null;return super.onUnbind(i);}
    @Override public void onDestroy(){abort();if(active==this)active=null;super.onDestroy();}
    static void cancel(){InboxReaderService a=active;if(a!=null)a.abort();}
    private boolean unlocked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&!k.isDeviceLocked();}
    static boolean scan(List<String> packages,boolean important,Consumer<String> cb){
        InboxReaderService a=active;if(a==null||a.job!=null||!a.unlocked())return false;
        List<String> allowed=new ArrayList<>();Set<String> permitted=selected(a);
        for(String p:packages)if(permitted.contains(p)&&InboxSources.byPackage(p)!=null&&!allowed.contains(p))allowed.add(p);
        if(allowed.isEmpty())return false;
        a.job=new Job(allowed,important,cb);a.next();return true;
    }
    private static final class Job {
        final List<String> pkgs;final boolean important;final Consumer<String> cb;
        final StringBuilder report=new StringBuilder("Uygulama gelen kutusu taraması (salt okunur)\nYalnız ekranda açıkça okunmamış işareti bulunan satırlar; tam geçmiş veya tüm mesaj gövdeleri değildir.\n");
        int index=-1,pages,attempts;boolean navigated;
        final LinkedHashSet<String> rows=new LinkedHashSet<>();
        Job(List<String> p,boolean i,Consumer<String> c){pkgs=p;important=i;cb=c;}
    }
    private void abort(){
        Job j=job;job=null;h.removeCallbacksAndMessages(null);
        if(j!=null)j.cb.accept("Gelen kutusu taraması durduruldu. Hiçbir ileti değiştirilmedi.");
    }
    private void later(Runnable r,long delay){h.postDelayed(r,delay);}
    private String label(String pkg){InboxSources.App a=InboxSources.byPackage(pkg);return a==null?pkg:a.label;}
    private void next(){
        Job j=job;if(j==null)return;
        if(!unlocked()){abort();return;}
        if(++j.index>=j.pkgs.size()){finish();return;}
        j.rows.clear();j.pages=0;j.attempts=0;j.navigated=false;
        String pkg=j.pkgs.get(j.index);
        if(!selected(this).contains(pkg)){j.report.append("\n").append(label(pkg)).append(": izin kaldırıldı.\n");next();return;}
        try{
            Intent i=getPackageManager().getLaunchIntentForPackage(pkg);
            if(i==null){j.report.append("\n").append(label(pkg)).append(": uygulama açılamadı.\n");next();return;}
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);startActivity(i);later(this::inspect,1800);
        }catch(RuntimeException ex){j.report.append("\n").append(label(pkg)).append(": Android uygulamayı açamadı.\n");next();}
    }
    private void inspect(){
        Job j=job;if(j==null)return;
        if(!unlocked()){abort();return;}
        String pkg=j.pkgs.get(j.index);
        if(!selected(this).contains(pkg)){closeSource("izin kaldırıldı");return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null||!pkg.contentEquals(root.getPackageName()==null?"":root.getPackageName())){
            if(++j.attempts<5){later(this::inspect,700);return;}
            closeSource("uygulamanın etkin ekranı doğrulanamadı");return;
        }
        // Do not click actual conversation rows. These exact navigation controls only open a list.
        InboxSources.App app=InboxSources.byPackage(pkg);
        if(!j.navigated&&app!=null&&Arrays.asList("instagram","twitter","facebook").contains(app.provider)){
            j.navigated=true;
            AccessibilityNodeInfo tab=findNavigation(root,0);
            if(tab!=null&&tab.performAction(AccessibilityNodeInfo.ACTION_CLICK)){later(this::inspect,1300);return;}
        }
        if(!hasInboxMarker(root,0,new int[]{0})){
            if(++j.attempts<3){later(this::inspect,700);return;}
            closeSource("gelen kutusu ekranı doğrulanamadı; uygulamada Mesajlar/Gelen kutusu ekranını açıp tekrar dene");return;
        }
        collectRows(root,j.rows,0,new int[]{0});
        j.pages++;
        if(j.pages<3&&j.rows.size()<12){
            AccessibilityNodeInfo scroll=findScroll(root,0);
            if(scroll!=null&&scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)){later(this::inspect,650);return;}
        }
        closeSource(j.rows.isEmpty()?"okunmamış satır açıkça doğrulanamadı (sıfır mesaj anlamına gelmez)":"");
    }
    private void closeSource(String note){
        Job j=job;if(j==null)return;
        j.report.append("\n").append(label(j.pkgs.get(j.index))).append(" — ").append(j.pages).append(" ekran\n");
        if(!note.isEmpty())j.report.append(note).append('\n');
        List<String> rows=new ArrayList<>(j.rows);
        if(j.important)rows.sort((a,b)->Integer.compare(ReportPriority.score(b,""),ReportPriority.score(a,"")));
        int n=0;for(String row:rows){if(n++>=8)break;j.report.append("\n").append(n).append(". ").append(row).append('\n');}
        if(rows.size()>8)j.report.append("Diğer doğrulanan satırlar rapor sınırı nedeniyle gösterilmiyor.\n");
        next();
    }
    private void finish(){
        Job j=job;job=null;if(j==null)return;
        if(!unlocked()){j.cb.accept("Telefon kilitlendi; tarama durdu.");return;}
        try{Intent i=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(i);}catch(RuntimeException ignored){}
        j.cb.accept(j.report.toString());
    }
    private static boolean visible(AccessibilityNodeInfo n){return n!=null&&n.isVisibleToUser()&&!n.isPassword()&&!n.isEditable();}
    private static void fields(AccessibilityNodeInfo n,List<InboxEvidence.Field> out,int depth){
        if(!visible(n)||depth>5||out.size()>=24)return;
        String id=n.getViewIdResourceName();String text=InboxEvidence.clean(n.getText()),desc=InboxEvidence.clean(n.getContentDescription());
        if(id!=null||!text.isEmpty())out.add(new InboxEvidence.Field(id,text));
        if(!desc.isEmpty()&&!desc.equals(text))out.add(new InboxEvidence.Field(id,desc));
        for(int k=0;k<n.getChildCount()&&out.size()<24;k++)fields(n.getChild(k),out,depth+1);
    }
    private static void collectRows(AccessibilityNodeInfo n,Set<String> rows,int depth,int[] visit){
        if(!visible(n)||depth>12||visit[0]++>=600||rows.size()>=12)return;
        // List rows are clickable, non-scroll containers. Ignore page-level root and controls.
        if(depth>=2&&n.isClickable()&&!n.isScrollable()){
            List<InboxEvidence.Field> f=new ArrayList<>();fields(n,f,0);
            if(!f.isEmpty()&&f.size()<24){String result=InboxEvidence.reportRow(f);
                if(!result.isEmpty()){rows.add(result);return;}}
        }
        for(int i=0;i<n.getChildCount();i++)collectRows(n.getChild(i),rows,depth+1,visit);
    }
    private static boolean hasInboxMarker(AccessibilityNodeInfo n,int depth,int[] count){
        if(!visible(n)||depth>10||count[0]++>500)return false;
        String id=n.getViewIdResourceName(),text=VoiceText.normalized(n.getText()==null?"":n.getText().toString());
        String desc=VoiceText.normalized(n.getContentDescription()==null?"":n.getContentDescription().toString());
        if(id!=null&&id.matches("(?i).*(?:conversation_list|conversations_row|chat_list|inbox_list|message_list|thread_list|direct_inbox|mail_list|message_row).*"))return true;
        if(!n.isClickable()&&(text.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar|direct messages")||desc.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar|direct messages")))return true;
        if(n.isSelected()&&(text.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar")||desc.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar")))return true;
        for(int i=0;i<n.getChildCount();i++)if(hasInboxMarker(n.getChild(i),depth+1,count))return true;
        return false;
    }
    private static AccessibilityNodeInfo findNavigation(AccessibilityNodeInfo n,int depth){
        if(!visible(n)||depth>10)return null;
        String d=VoiceText.normalized(n.getContentDescription()==null?"":n.getContentDescription().toString());
        String t=VoiceText.normalized(n.getText()==null?"":n.getText().toString());
        String id=n.getViewIdResourceName();
        if(n.isClickable()&&depth>=2&&id!=null&&id.matches("(?i).*(?:tab|nav|toolbar|action_bar|bottom_bar|direct_button|inbox_button).*")
                &&(d.matches("messages|mesajlar|direct|inbox|sohbetler")||t.matches("messages|mesajlar|direct|inbox|sohbetler")))return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo a=findNavigation(n.getChild(i),depth+1);if(a!=null)return a;}return null;
    }
    private static AccessibilityNodeInfo findScroll(AccessibilityNodeInfo n,int depth){
        if(!visible(n)||depth>10)return null;
        if(n.isScrollable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0)return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo a=findScroll(n.getChild(i),depth+1);if(a!=null)return a;}return null;
    }
}
