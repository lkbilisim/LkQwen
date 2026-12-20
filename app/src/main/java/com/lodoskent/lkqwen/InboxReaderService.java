package com.lodoskent.lkqwen;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.view.accessibility.*;
import java.util.*;
import java.util.function.Consumer;

/** Explicit bounded inbox scans and separately requested conversation operations. No idle capture, login-field or password access. */
public final class InboxReaderService extends AccessibilityService {
    private static volatile InboxReaderService active;
    private static final String PREF="mehir_inbox_access";
    private final Handler h=new Handler(Looper.getMainLooper());
    private Job job;
    private MessageJob messageJob;
    static Set<String> selected(Context c){return new HashSet<>(c.getSharedPreferences(PREF,MODE_PRIVATE).getStringSet("apps",Collections.emptySet()));}
    static boolean configured(Context c){return c.getSharedPreferences(PREF,MODE_PRIVATE).contains("apps");}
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
        InboxReaderService a=active;if(a==null||a.job!=null||a.messageJob!=null||!a.unlocked())return false;
        List<String> allowed=new ArrayList<>();Set<String> permitted=selected(a);
        for(String p:packages)if(permitted.contains(p)&&InboxSources.byPackage(p)!=null&&!allowed.contains(p))allowed.add(p);
        if(allowed.isEmpty())return false;
        a.job=new Job(allowed,important,cb);a.next();return true;
    }
    static boolean write(String pkg,MessageCommand command,Consumer<String> reply){
        InboxReaderService a=active;
        if(a==null||a.job!=null||a.messageJob!=null||!a.unlocked()||!selected(a).contains(pkg)||InboxSources.byPackage(pkg)==null)return false;
        a.messageJob=new MessageJob(pkg,command,reply);
        try{
            Intent i=a.getPackageManager().getLaunchIntentForPackage(pkg);
            if(i==null){a.finishMessage("Uygulama açılamadı. Mesaj değiştirilmedi.");return true;}
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);a.startActivity(i);a.later(a::messageStep,1700);
        }catch(RuntimeException ex){a.finishMessage("Android uygulamayı açamadı. Mesaj değiştirilmedi.");}
        return true;
    }
    private static final class MessageJob {
        final String pkg;final MessageCommand command;final Consumer<String> reply;
        int attempts,phase;boolean navigation;
        MessageJob(String p,MessageCommand c,Consumer<String> r){pkg=p;command=c;reply=r;}
    }
    private void finishMessage(String text){
        MessageJob m=messageJob;messageJob=null;h.removeCallbacksAndMessages(null);
        if(m!=null)m.reply.accept(text);
    }
    private static boolean exact(AccessibilityNodeInfo node,String expected){
        String t=VoiceText.normalized(node.getText()==null?"":node.getText().toString());
        String d=VoiceText.normalized(node.getContentDescription()==null?"":node.getContentDescription().toString());
        return !expected.isEmpty()&&(expected.equals(t)||expected.equals(d));
    }
    private static boolean resource(AccessibilityNodeInfo n,String pattern){
        String id=n.getViewIdResourceName();return id!=null&&id.matches("(?i).*"+pattern+".*");
    }
    private static void findNodes(AccessibilityNodeInfo n,List<AccessibilityNodeInfo> out,java.util.function.Predicate<AccessibilityNodeInfo> test,int depth,int[] visited){
        if(n==null||!n.isVisibleToUser()||n.isPassword()||depth>14||visited[0]++>700||out.size()>=8)return;
        if(test.test(n))out.add(n);
        for(int i=0;i<n.getChildCount();i++)findNodes(n.getChild(i),out,test,depth+1,visited);
    }
    private static List<AccessibilityNodeInfo> findNodes(AccessibilityNodeInfo root,java.util.function.Predicate<AccessibilityNodeInfo> test){
        List<AccessibilityNodeInfo> list=new ArrayList<>();findNodes(root,list,test,0,new int[]{0});return list;
    }
    private static boolean header(AccessibilityNodeInfo root,String name){
        return !findNodes(root,n->!n.isEditable()&&exact(n,name)&&resource(n,"(?:toolbar|action_bar|conversation_title|conversation_name|chat_title|contact_name|recipient_name|header|title|subject)")).isEmpty();
    }
    private static AccessibilityNodeInfo composer(AccessibilityNodeInfo root){
        List<AccessibilityNodeInfo> nodes=findNodes(root,n->n.isEditable()&&resource(n,"(?:message_input|message_edit|message_text|compose|composer|edit_text|chat_input|entry|input_text)"));
        return nodes.size()==1?nodes.get(0):null;
    }
    private static AccessibilityNodeInfo clickableRow(AccessibilityNodeInfo n){
        for(int i=0;i<5&&n!=null;i++,n=n.getParent()){
            if(!n.isVisibleToUser()||n.isPassword()||n.isEditable()||n.isScrollable())return null;
            if(n.isClickable()&&resource(n,"(?:row|conversation|chat|thread|inbox|dialog|item)"))return n;
        }
        return null;
    }
    private void messageStep(){
        MessageJob m=messageJob;if(m==null)return;
        if(!unlocked()||!selected(this).contains(m.pkg)){finishMessage("Telefon kilitlendi veya uygulama erişimi kaldırıldı. İşlem durdu.");return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(root==null||!m.pkg.contentEquals(root.getPackageName()==null?"":root.getPackageName())){
            if(++m.attempts<=4){later(this::messageStep,600);return;}
            finishMessage("Hedef uygulamanın açık ekranı doğrulanamadı. Mesaj işlemi durdu.");return;
        }
        String name=VoiceText.normalized(m.command.recipient);
        if(m.phase==0){
            if(header(root,name)&&(m.command.read?!hasInboxMarker(root,0,new int[]{0}):composer(root)!=null)){m.phase=1;later(this::messageStep,150);return;}
            if(!hasInboxMarker(root,0,new int[]{0})){
                if(!m.navigation){m.navigation=true;AccessibilityNodeInfo tab=findNavigation(root,0);
                    if(tab!=null&&tab.performAction(AccessibilityNodeInfo.ACTION_CLICK)){later(this::messageStep,1000);return;}}
                finishMessage("Gelen kutusu ekranı tanınmadı. Uygulamanın sohbet listesini açıp tekrar söyle; mesaj yazılmadı.");return;
            }
            List<AccessibilityNodeInfo> names=findNodes(root,n->!n.isEditable()&&exact(n,name));
            LinkedHashSet<AccessibilityNodeInfo> rows=new LinkedHashSet<>();
            for(AccessibilityNodeInfo node:names){AccessibilityNodeInfo row=clickableRow(node);if(row!=null)rows.add(row);}
            if(rows.size()!=1){finishMessage(rows.isEmpty()?"Alıcı açık sohbet listesinde birebir doğrulanamadı. İlgili sohbeti açıp tekrar söyle; mesaj yazılmadı.":"Aynı isimli birden fazla sohbet var. Hedef sohbeti kendin aç; mesaj yazılmadı.");return;}
            AccessibilityNodeInfo row=rows.iterator().next();
            if(!row.performAction(AccessibilityNodeInfo.ACTION_CLICK)){finishMessage("Sohbet açılamadı; mesaj yazılmadı.");return;}
            m.phase=1;m.attempts=0;later(this::messageStep,900);return;
        }
        if(!header(root,name)){
            if(++m.attempts<=3){later(this::messageStep,500);return;}
            finishMessage("Sohbet başlığındaki alıcı doğrulanamadı. Mesaj yazılmadı.");return;
        }
        if(m.command.read){
            if(hasInboxMarker(root,0,new int[]{0})){finishMessage("İleti yerine liste ekranı açık. İçerik okunmadı.");return;}
            List<AccessibilityNodeInfo> contents=findNodes(root,n->!n.isEditable()&&resource(n,"(?:message_text|message_body|bubble_text|text_message|message_content|body_text|mail_body|email_body)"));
            LinkedHashSet<String> parts=new LinkedHashSet<>();
            for(AccessibilityNodeInfo node:contents){
                String t=InboxEvidence.clean(node.getText());if(t.isEmpty())t=InboxEvidence.clean(node.getContentDescription());
                if(!t.isEmpty()&&!InboxEvidence.sensitive(t))parts.add(t);
            }
            if(parts.isEmpty()){finishMessage("İlgili ekran açıldı fakat ileti metni erişilebilir alanlarda doğrulanamadı. İçerik uydurmadım.");return;}
            finishMessage("Açılan "+m.command.recipient+" ekranındaki doğrulanan görünür ileti metinleri (tam geçmiş ve gönderen/zaman bilgisi garantisi yok):\n"+String.join("\n",parts));return;
        }
        AccessibilityNodeInfo edit=composer(root);
        if(edit==null){finishMessage("Mesaj yazma alanı güvenilir biçimde belirlenemedi. İşlem durdu.");return;}
        String current=edit.getText()==null?"":edit.getText().toString();
        if(m.phase==1){
            CharSequence hint=edit.getHintText();
            boolean empty=current.isEmpty()||edit.isShowingHintText()||(hint!=null&&current.contentEquals(hint)&&edit.isShowingHintText());
            if(!empty){finishMessage("Bu sohbette mevcut bir taslak var. Üzerine yazmadım.");return;}
            Bundle args=new Bundle();args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,m.command.body);
            if(!edit.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args)){finishMessage("Uygulama metin yazma işlemini kabul etmedi.");return;}
            m.phase=2;later(this::messageStep,500);return;
        }
        if(m.phase==2){
            if(!current.equals(m.command.body)){finishMessage("Yazılan metin ekranda doğrulanamadı. Gönderme işlemi yapılmadı; taslağı kontrol et.");return;}
            if(!m.command.send){finishMessage("Doğrulanan sohbete mesaj metni yazıldı. Taslak açık; gönderilmedi.");return;}
            List<AccessibilityNodeInfo> buttons=findNodes(root,n->n.isClickable()&&n.isEnabled()&&!n.isEditable()&&resource(n,"(?:send_button|button_send|send_message|send_btn|id/send|send$)")&&(exact(n,"gonder")||exact(n,"send")||exact(n,"mesaj gonder")));
            if(buttons.size()!=1){finishMessage("Mesaj yazıldı; güvenilir gönderme düğmesi doğrulanamadı. Taslak açık bırakıldı.");return;}
            if(!buttons.get(0).performAction(AccessibilityNodeInfo.ACTION_CLICK)){finishMessage("Mesaj yazıldı fakat gönderme düğmesi işlemi reddetti.");return;}
            m.phase=3;later(this::messageStep,700);return;
        }
        if(m.phase==3){
            finishMessage(current.isEmpty()||edit.isShowingHintText()?"Gönder düğmesine basıldı ve yazma alanı boşaldı. Karşı tarafa teslim durumu doğrulanmadı.":"Gönder düğmesine basıldı fakat yazma alanı boşalmadı. Tekrar göndermiyorum; durumu uygulamadan kontrol et.");
        }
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
        MessageJob m=messageJob;messageJob=null;if(m!=null)m.reply.accept("Mesaj işlemi durduruldu. Açık taslağı ve gönderim durumunu uygulamada kontrol et.");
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
        // Only try a uniquely identified, enabled inbox tab when the expected list is not visible.
        // Never open account/login controls or conversation rows as part of a report.
        if(!hasInboxMarker(root,0,new int[]{0})){
            if(!j.navigated){
                j.navigated=true;AccessibilityNodeInfo tab=findNavigation(root,0);
                if(tab!=null&&tab.performAction(AccessibilityNodeInfo.ACTION_CLICK)){later(this::inspect,1300);return;}
            }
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
        if(id!=null&&id.matches("(?i).*(?:conversation_list|conversations_row|chat_list|inbox_list|inbox_recycler|message_list|thread_list|direct_inbox|mail_list|email_list|message_row).*"))return true;
        if(!n.isClickable()&&(text.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar|direct messages")||desc.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar|direct messages")))return true;
        if(n.isSelected()&&(text.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar")||desc.matches("gelen kutusu|inbox|sohbetler|chats|messages|mesajlar")))return true;
        for(int i=0;i<n.getChildCount();i++)if(hasInboxMarker(n.getChild(i),depth+1,count))return true;
        return false;
    }
    private static AccessibilityNodeInfo findNavigation(AccessibilityNodeInfo n,int depth){
        List<AccessibilityNodeInfo> candidates=new ArrayList<>();
        navigationCandidates(n,depth,candidates,new int[]{0});
        return candidates.size()==1?candidates.get(0):null;
    }
    private static void navigationCandidates(AccessibilityNodeInfo n,int depth,List<AccessibilityNodeInfo> found,int[] visited){
        if(!visible(n)||depth>10||found.size()>1||visited[0]++>=500)return;
        String d=VoiceText.normalized(n.getContentDescription()==null?"":n.getContentDescription().toString());
        String t=VoiceText.normalized(n.getText()==null?"":n.getText().toString());
        String id=n.getViewIdResourceName(),labels="messages|mesajlar|direct|inbox|gelen kutusu|sohbetler|chats|direct messages";
        if(n.isClickable()&&n.isEnabled()&&depth>=2&&id!=null&&id.matches("(?i).*(?:tab|nav|toolbar|action_bar|bottom_bar|direct_button|inbox_button).*")
                &&(d.matches(labels)||t.matches(labels)))found.add(n);
        for(int i=0;i<n.getChildCount()&&found.size()<2;i++)navigationCandidates(n.getChild(i),depth+1,found,visited);
    }
    private static AccessibilityNodeInfo findScroll(AccessibilityNodeInfo n,int depth){
        if(!visible(n)||depth>10)return null;
        if(n.isScrollable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)!=0)return n;
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo a=findScroll(n.getChild(i),depth+1);if(a!=null)return a;}return null;
    }
}
