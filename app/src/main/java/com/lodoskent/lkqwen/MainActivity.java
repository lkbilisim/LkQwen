package com.lodoskent.lkqwen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.os.Build;
import android.content.Context;
import android.view.inputmethod.InputMethodManager;
import android.text.InputType;
import android.graphics.drawable.GradientDrawable;
import android.widget.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String MODEL_URL = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/87e547fc268695ff509f27665c7002e98ed078bc/Qwen3.5-2B-Q6_K.gguf";
    private static final String QUALITY_URL="https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/main/Qwen3.5-4B-Q6_K.gguf";
    static final String QUALITY_SHA="fdedd781c9ce676ab66b018ca247ff78e8a33c98098a822c1e2d5075e7718f66";
    private static final String QUALITY_NAME="quality";
    static final String SHA = "b808caa9b332f272b3ac26601afe13a72aa678f476ffff1a31be91e120ef8600";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final JSONArray history = new JSONArray();
    private volatile boolean canceled, closed;
    private volatile Process engine;
    private volatile HttpURLConnection active;
    private int port;
    private String key;
    private File model;
    private static final String MODEL_NAME = "official";
    private volatile String installedModelName;
    private TextView status, modelTitle, modelSubtitle, notesBody, brandTitle, nameCaption, voiceState;
    private String assistantName;
    private static final int VOICE_WAKE_PERMISSION=49,VOICE_MANUAL_PERMISSION=50,SETUP_PERMISSION=51,VOICE_ENROLL_PERMISSION=52;
    private boolean setupShown;
    private DeviceTools device;
    private ModelVault vault;
    private EditText prompt;
    private ScrollView scroll;
    private TextView download, importModel, clear, voice;
    private View send, stop, mic, doc;
    private LinearLayout messages;
    private View welcome;
    private TextView partialBody;
    private View partialBubble;
    private ProgressBar modelProgress;
    private FrameLayout pageHost;
    private final View[] pages=new View[4];
    private final Skin.Glyph[] navIcons=new Skin.Glyph[4];
    private final TextView[] navLabels=new TextView[4];
    private final View[] navMarks=new View[4];
    private int selectedPage=0, historyRevision=0, displayedRevision=-1;
    private MobileAssistant assistant;
    private PhoneTools phone;
    private MessageTools messageTools;
    private GmailReporter gmail;
    private OutlookReporter outlook;
    private boolean busy;
    private ReminderTime.Result pendingReminder;
    private boolean pendingReminderPermission,wakeRestoreAttempted;
    private boolean activityResumed,inboxWaitingSettings;
    private String pendingInboxOriginal;
    private TaskIntent pendingInboxRequest;
    private long pendingInboxDeadline;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        model = new File(getFilesDir(), "model-q6-v1.gguf");
        assistantName=getPreferences(0).getString("assistant_name","Mehir AI");
        if(assistantName.equals("LK Qwen")){assistantName="Mehir AI";getPreferences(0).edit().putString("assistant_name",assistantName).apply();}
        vault=new ModelVault(this);device=new DeviceTools(this);
        installedModelName = getPreferences(0).getString("installedModelNameQ6", "imported");
        if(installedModelName.equals("Qwen3.5 2B Q6_K")){installedModelName=MODEL_NAME;getPreferences(0).edit().putString("installedModelNameQ6",MODEL_NAME).apply();}
        getWindow().setStatusBarColor(Skin.BG);
        getWindow().setNavigationBarColor(Skin.NAV);
        getWindow().getDecorView().setSystemUiVisibility(0);
        if(Build.VERSION.SDK_INT>=29)getWindow().setNavigationBarContrastEnforced(false);
        try {
            JSONArray old=new JSONArray(getPreferences(0).getString("history","[]"));
            for(int i=0;i<old.length();i++)history.put(old.getJSONObject(i));
        }catch(Exception ignored){}
        phone=new PhoneTools(this);messageTools=new MessageTools(this,phone);
        gmail=new GmailReporter(this);outlook=new OutlookReporter(this);
        restoreReminderDraft();
        buildInterface();
        assistant=new MobileAssistant(this, message->status.setText(message));
        updateVoiceButton();
        showPage(0);render("");idle();
        // Archive an existing official model, or restore a visible public copy without downloading.
        Uri existingBackup=QUALITY_NAME.equals(installedModelName)?vault.findQuality():vault.find();
        if(model.isFile()&&(MODEL_NAME.equals(installedModelName)||QUALITY_NAME.equals(installedModelName))&&Build.VERSION.SDK_INT>=29&&existingBackup==null&&!getPreferences(0).getBoolean("model_external_source",false))backupOfficial();
        else if(!model.isFile()&&existingBackup!=null)restoreModel(existingBackup,QUALITY_NAME.equals(installedModelName)?QUALITY_SHA:SHA);
        else if(!model.isFile()&&vault.findQuality()!=null)restoreModel(vault.findQuality(),QUALITY_SHA);
        else if(!model.isFile())status.setText(R.string.model_missing);
    }
    private String appVersion(){
        try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "0.7.4";}
    }
    private int dp(int n){return Skin.dp(this,n);}
    private LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private TextView label(String text,float size,int color,boolean bold){return Skin.text(this,text,size,color,bold);}
    private LinearLayout.LayoutParams lp(int width,int height){return new LinearLayout.LayoutParams(width<0?width:dp(width),height<0?height:dp(height));}
    private void gap(LinearLayout parent,int amount){View v=new View(this);parent.addView(v,lp(parent.getOrientation()==LinearLayout.VERTICAL?1:amount,parent.getOrientation()==LinearLayout.VERTICAL?amount:1));}
    private void divider(LinearLayout parent,int color,int height){
        View v=new View(this);v.setBackgroundColor(color);parent.addView(v,lp(-1,height));
    }
    private void pad(View view,int l,int t,int r,int b){view.setPadding(dp(l),dp(t),dp(r),dp(b));}
    private Skin.Glyph glyph(String type,int color,float size){return new Skin.Glyph(this,type,color).size(size);}
    private Skin.Glyph iconControl(String type,int color,float size,String description,boolean filled,Runnable action){
        Skin.Glyph v=glyph(type,color,size);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);v.setContentDescription(description);
        v.setFocusable(true);v.setClickable(true);
        v.setBackground(Skin.ripple(this,filled?Skin.gradient(this,0xff0799ff,0xff0758f0,100,0xff1d94ff):Skin.shape(this,0x00101b2d,100,0),100));
        v.setOnClickListener(x->action.run());return v;
    }
    private TextView action(String text,boolean primary,Runnable run){TextView t=Skin.action(this,text,primary);t.setOnClickListener(v->run.run());return t;}
    private ImageView artwork(int resource){ImageView i=new ImageView(this);i.setImageResource(resource);i.setScaleType(ImageView.ScaleType.FIT_CENTER);i.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return i;}
    private void buildInterface(){
        LinearLayout root=column();
        root.setBackground(Skin.gradient(this,0xff081321,0xff050d1b,0,0));
        // Android 15 draws edge-to-edge for target 35; older devices retain normal system bar insets.
        if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());
            v.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,ime.bottom));return insets;
        });
        LinearLayout header=row();pad(header,16,10,16,12);
        ImageView logo=artwork(R.drawable.lk_wordmark);header.addView(logo,lp(45,39));gap(header,11);
        View line=new View(this);line.setBackgroundColor(Skin.LINE);header.addView(line,lp(1,32));gap(header,11);
        LinearLayout brand=column();brandTitle=label(assistantName,22,Skin.WHITE,true);brandTitle.setMaxLines(1);brandTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);brand.addView(brandTitle,lp(-1,-2));gap(brand,3);
        brand.addView(label("Yerel telefon asistanı",12,Skin.MUTED,false),lp(-1,-2));
        header.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        Skin.Glyph gear=iconControl("gear",Skin.WHITE,23,"Ayarlar",false,()->showPage(3));
        gear.setBackground(Skin.ripple(this,Skin.shape(this,Skin.PANEL,60,Skin.LINE),60));
        header.addView(gear,lp(42,42));root.addView(header,lp(-1,-2));
        pageHost=new FrameLayout(this);root.addView(pageHost,new LinearLayout.LayoutParams(-1,0,1));
        pages[0]=buildChat();pages[1]=buildTools();pages[2]=buildMemory();pages[3]=buildSettings();
        for(View page:pages){pageHost.addView(page,new FrameLayout.LayoutParams(-1,-1));page.setVisibility(View.GONE);}
        View sep=new View(this);sep.setBackgroundColor(0xff1e344c);root.addView(sep,lp(-1,1));
        LinearLayout nav=row();nav.setGravity(Gravity.CENTER);nav.setBackgroundColor(Skin.NAV);pad(nav,7,6,7,3);
        String[] navText={"Sohbet","Araçlar","Hafıza","Ayarlar"};
        String[] navGlyph={"chat","tools","layers","gear"};
        for(int i=0;i<4;i++){
            final int index=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);
            item.setBackground(Skin.ripple(this,Skin.shape(this,0x00000000,10,0),10));item.setClickable(true);item.setFocusable(true);
            item.setContentDescription(navText[i]);
            navIcons[i]=glyph(navGlyph[i],Skin.MUTED,25);item.addView(navIcons[i],lp(36,29));gap(item,2);
            navLabels[i]=label(navText[i],12,Skin.MUTED,false);navLabels[i].setGravity(Gravity.CENTER);item.addView(navLabels[i],lp(-1,-2));gap(item,7);
            navMarks[i]=new View(this);navMarks[i].setBackground(Skin.shape(this,Skin.CYAN,3,0));item.addView(navMarks[i],lp(42,3));
            item.setOnClickListener(v->showPage(index));
            nav.addView(item,new LinearLayout.LayoutParams(0,dp(60),1));
        }
        root.addView(nav,lp(-1,-2));
        setContentView(root);
    }
    private LinearLayout buildChat(){
        LinearLayout chat=column();pad(chat,12,0,12,10);
        LinearLayout modelPanel=column();pad(modelPanel,11,11,11,11);
        modelPanel.setBackground(Skin.gradient(this,0xff102335,0xff0b1929,17,Skin.LINE));
        LinearLayout modelRow=row();
        Skin.Glyph layers=glyph("layers",0xff83d9fa,28);layers.setBackground(Skin.shape(this,0xff152a42,11,0xff355271));
        modelRow.addView(layers,lp(43,45));gap(modelRow,8);
        View line=new View(this);line.setBackgroundColor(Skin.LINE);modelRow.addView(line,lp(1,45));gap(modelRow,9);
        LinearLayout modelInfo=column();
        modelTitle=label(assistantName+" · Yerel model",16,Skin.WHITE,true);modelInfo.addView(modelTitle,lp(-1,-2));gap(modelInfo,4);
        modelSubtitle=label("Yerel yapay zekâ · 1,57 GB",12,Skin.MUTED,false);modelInfo.addView(modelSubtitle,lp(-1,-2));gap(modelInfo,5);
        LinearLayout modelState=row();Skin.Glyph info=glyph("info",Skin.MUTED,14);modelState.addView(info,lp(17,17));gap(modelState,3);
        status=label("Model kurulmadı",11,Skin.MUTED,false);status.setMaxLines(3);
        status.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Model durumu").setMessage(status.getText()).setPositiveButton("Tamam",null).show());
        modelState.addView(status,new LinearLayout.LayoutParams(0,-2,1));modelInfo.addView(modelState,lp(-1,-2));
        modelRow.addView(modelInfo,new LinearLayout.LayoutParams(0,-2,1));gap(modelRow,7);
        View split=new View(this);split.setBackgroundColor(Skin.LINE);modelRow.addView(split,lp(1,50));gap(modelRow,8);
        LinearLayout modelActions=column();download=action("Modeli indir",true,()->confirmDownload());
        download.setTextSize(12);pad(download,4,7,4,7);download.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_download_white,0,0,0);download.setCompoundDrawablePadding(dp(3));
        modelActions.addView(download,lp(-1,34));gap(modelActions,5);
        importModel=action("Model seç",false,()->pickModel());modelActions.addView(importModel,lp(-1,30));
        modelRow.addView(modelActions,lp(100,-2));
        modelPanel.addView(modelRow,lp(-1,-2));
        modelProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        modelProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(Skin.CYAN));
        modelProgress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Skin.CYAN));
        LinearLayout.LayoutParams progressParams=lp(-1,4);progressParams.topMargin=dp(10);modelPanel.addView(modelProgress,progressParams);modelProgress.setVisibility(View.GONE);
        chat.addView(modelPanel,lp(-1,-2));gap(chat,6);
        voiceState=label("",12,Skin.MUTED,true);pad(voiceState,10,8,10,8);
        voiceState.setBackground(Skin.ripple(this,Skin.shape(this,0xff102235,10,Skin.LINE),10));
        voiceState.setOnClickListener(v->toggleWake());voiceState.setFocusable(true);chat.addView(voiceState,lp(-1,-2));gap(chat,3);
        updateVoiceState(VoiceBridge.latestStatus());
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        FrameLayout viewport=new FrameLayout(this);
        welcome=buildWelcome();FrameLayout.LayoutParams welcomeLp=new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER);
        viewport.addView(welcome,welcomeLp);
        messages=column();pad(messages,2,9,2,10);messages.setVisibility(View.GONE);
        viewport.addView(messages,new FrameLayout.LayoutParams(-1,-2,Gravity.TOP));
        scroll.addView(viewport,new ScrollView.LayoutParams(-1,-2));
        chat.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        gap(chat,5);
        chat.addView(buildComposer(),lp(-1,-2));
        return chat;
    }
    private View buildWelcome(){
        LinearLayout v=column();v.setGravity(Gravity.CENTER);pad(v,0,18,0,22);
        ImageView orb=artwork(R.drawable.lk_orb);v.addView(orb,lp(132,120));gap(v,4);
        TextView greeting=label("Merhaba, LodosKent.",23,Skin.WHITE,true);greeting.setGravity(Gravity.CENTER);
        v.addView(greeting,lp(-1,-2));gap(v,7);
        TextView subtitle=label("Bugün sana nasıl yardımcı olabilirim?",14,Skin.MUTED,false);subtitle.setGravity(Gravity.CENTER);
        v.addView(subtitle,lp(-1,-2));gap(v,25);
        LinearLayout suggestions=row();String[] titles={"Telefon durumu","Notlarım","Görev planla"};
        String[] icons={"phone","notes","task"};
        for(int i=0;i<titles.length;i++){
            final int index=i;LinearLayout card=column();card.setGravity(Gravity.CENTER);pad(card,3,9,3,9);
            card.setBackground(Skin.ripple(this,Skin.gradient(this,0xff102335,0xff0c1929,15,Skin.LINE),15));
            card.setClickable(true);card.setFocusable(true);card.setContentDescription(titles[i]);
            card.addView(glyph(icons[i],Skin.CYAN,29),lp(33,34));gap(card,9);
            TextView t=label(titles[i],11.5f,Skin.WHITE,true);t.setGravity(Gravity.CENTER);t.setMaxLines(2);card.addView(t,lp(-1,-2));
            LinearLayout.LayoutParams cardLp=new LinearLayout.LayoutParams(0,dp(79),1);if(i>0)cardLp.leftMargin=dp(7);
            suggestions.addView(card,cardLp);card.setOnClickListener(x->{if(index==0)quickCommand("telefon durumu");else if(index==1)showPage(2);else prefill("Görev: ");});
        }
        v.addView(suggestions,lp(-1,-2));return v;
    }
    private View buildComposer(){
        LinearLayout bar=row();bar.setGravity(Gravity.CENTER_VERTICAL);pad(bar,5,5,5,5);
        bar.setBackground(Skin.gradient(this,0xff102335,0xff0b1929,19,Skin.LINE));
        doc=iconControl("attachment",Skin.MUTED,24,"Metin dosyası seç",false,()->pickDocument());
        bar.addView(doc,lp(38,44));View sep=new View(this);sep.setBackgroundColor(Skin.LINE);bar.addView(sep,lp(1,25));
        prompt=new EditText(this);prompt.setTextColor(Skin.WHITE);prompt.setHintTextColor(0xff8498b5);prompt.setTextSize(15);
        prompt.setBackground(null);prompt.setHint("Mesajını yaz...");prompt.setMaxLines(4);prompt.setMinHeight(dp(44));
        prompt.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        pad(prompt,10,9,3,9);bar.addView(prompt,new LinearLayout.LayoutParams(0,-2,1));
        mic=iconControl("mic",Skin.WHITE,24,"Mikrofon",false,()->startMic());bar.addView(mic,lp(38,44));
        View divider=new View(this);divider.setBackgroundColor(Skin.LINE);bar.addView(divider,lp(1,25));gap(bar,5);
        FrameLayout sendHost=new FrameLayout(this);send=iconControl("send",Skin.WHITE,22,"Gönder",true,()->sendMessage());
        stop=iconControl("stop",Skin.WHITE,21,"İşlemi durdur",true,()->{cancel();status.setText(R.string.stopping);});
        sendHost.addView(send,new FrameLayout.LayoutParams(-1,-1));sendHost.addView(stop,new FrameLayout.LayoutParams(-1,-1));stop.setVisibility(View.GONE);
        bar.addView(sendHost,lp(43,43));return bar;
    }
    private ScrollView detailScroll(LinearLayout content){
        ScrollView v=new ScrollView(this);v.setFillViewport(true);v.setVerticalScrollBarEnabled(false);
        pad(content,14,6,14,18);v.addView(content,new ScrollView.LayoutParams(-1,-2));return v;
    }
    private void section(LinearLayout page,String title,String sub){
        page.addView(label(title,25,Skin.WHITE,true),lp(-1,-2));if(!sub.isEmpty()){gap(page,6);TextView t=label(sub,13,Skin.MUTED,false);t.setLineSpacing(dp(2),1);page.addView(t,lp(-1,-2));}gap(page,18);
    }
    private void detailRow(LinearLayout group,String icon,String title,String sub,Runnable run){
        LinearLayout root=row();pad(root,12,12,12,12);
        root.setBackground(Skin.ripple(this,Skin.gradient(this,0xff102235,0xff0c1929,15,Skin.LINE),15));
        root.setFocusable(true);root.setClickable(true);root.setContentDescription(title+", "+sub);
        Skin.Glyph g=glyph(icon,Skin.CYAN,24);g.setBackground(Skin.shape(this,0xff19304a,10,0));root.addView(g,lp(43,43));gap(root,12);
        LinearLayout words=column();words.addView(label(title,15,Skin.WHITE,true),lp(-1,-2));gap(words,4);
        TextView description=label(sub,12,Skin.MUTED,false);description.setLineSpacing(dp(2),1);words.addView(description,lp(-1,-2));
        root.addView(words,new LinearLayout.LayoutParams(0,-2,1));gap(root,6);root.addView(glyph("chevron",Skin.MUTED,17),lp(20,26));
        root.setOnClickListener(v->{if(!busy)run.run();else Toast.makeText(this,"Bir işlem devam ediyor.",Toast.LENGTH_SHORT).show();});
        LinearLayout.LayoutParams item=lp(-1,-2);item.bottomMargin=dp(9);group.addView(root,item);
    }
    private View buildTools(){
        LinearLayout v=column();section(v,"Araçlar","Telefonunda yerel olarak çalışabilen asistan komutları.");
        detailRow(v,"apps","Uygulamalar","Telefonundaki tüm açılabilir uygulamalar",()->quickCommand("Uygulamalarımı göster"));
        detailRow(v,"apps","Oyunlar","Yüklü oyunları seç ve aç",()->quickCommand("Oyunlarımı göster"));
        detailRow(v,"phone","Eşimi ara","Tanımlı kişiye doğrudan telefon et",()->quickCommand("Karımı ara"));
        detailRow(v,"phone","Kişiyi ara","Rehberdeki adı veya telefon numarasını gir",()->prefill("Ara: "));
        detailRow(v,"clock","Alarm / uyandırma","Android Saat uygulamasında alarm kur",()->prefill("07:30'da beni uyandır"));
        detailRow(v,"attachment","Önemli e-postalar","Bağlı posta kutusu veya izinli uygulama gelen kutusu",()->quickCommand("Önemli mailleri raporla"));
        detailRow(v,"attachment","Okunmamış mesajlar","İzin verdiğin mesajlaşma uygulamalarını denetle",()->quickCommand("Okunmamış mesajlarımı oku"));
        detailRow(v,"clock","Hatırlatıcı ekle","Tarih, saat ve başlığı söyle",()->prefill("Yarın saat 09:00 "));
        detailRow(v,"clock","Hatırlatıcılarım","Gerçek planlanmış hatırlatıcıları göster",()->quickCommand("Hatırlatıcılarımı göster"));
        detailRow(v,"info","Bildirim raporu","Seçili uygulamalardan gelen bildirimleri özetle",()->quickCommand("Bildirimleri raporla"));
        detailRow(v,"phone","Telefon durumu","Pil, RAM ve boş depolama alanı",()->quickCommand("telefon durumu"));
        detailRow(v,"task","Görev planla","Doğal dilde telefon komutu planla",()->prefill("Görev: "));
        detailRow(v,"apps","Uygulama aç","Yüklü uygulamanın adını gir",()->prefill("Uygulama aç: "));
        detailRow(v,"clock","Saat ve tarih","Güncel yerel saat bilgisi",()->quickCommand("saat kaç"));
        detailRow(v,"clock","Zamanlayıcı","Dakika cinsinden süre ayarla",()->prefill("5 dakika zamanlayıcı"));
        detailRow(v,"wifi","Wi-Fi","Aç, kapat, ağ seç veya durumunu sor",()->prefill("Wi-Fi aç"));
        detailRow(v,"bluetooth","Bluetooth","Aç, kapat, eşleştirilmiş cihazları yönet",()->prefill("Bluetooth aç"));
        detailRow(v,"bluetooth","Bluetooth cihazları","Eşleştirilmiş cihaz listesini gör",()->quickCommand("Bluetooth cihazlarını listele"));
        detailRow(v,"gear","Fener","Telefonun kamera flaşını aç veya kapat",()->prefill("Fener aç"));
        detailRow(v,"gear","Ses seviyesi","Medya, zil ve alarm sesini yönet",()->prefill("Ses %50"));
        detailRow(v,"gear","Ekran parlaklığı","Telefon parlaklığını yüzdeyle ayarla",()->prefill("Parlaklığı %60 yap"));
        detailRow(v,"apps","Kamera","Telefonun kamerasını aç",()->quickCommand("Kamera aç"));
        detailRow(v,"clock","Alarmlar","Android Saat uygulamasındaki alarmlar",()->quickCommand("Alarmları göster"));
        detailRow(v,"attachment","SMS taslağı","Numara ve metni yaz, gönderimi Mesajlar'da yap",()->prefill("SMS yaz: "));
        detailRow(v,"clock","Takvim etkinliği","Etkinlik başlığını gir",()->prefill("Etkinlik ekle: "));
        detailRow(v,"search","Haritada ara","Konum veya adresi harita uygulamasında aç",()->prefill("Haritada ara: "));
        detailRow(v,"search","Web ara","Aramayı tarayıcıda aç",()->prefill("Web ara: "));
        detailRow(v,"attachment","Metin dosyası","Metni sohbet alanına aktar",()->{showPage(0);pickDocument();});
        return detailScroll(v);
    }
    private View buildMemory(){
        LinearLayout v=column();section(v,"Hafıza","Notlar yalnızca bu cihazda saklanır.");
        notesBody=label("Henüz kayıtlı not yok.",15,Skin.WHITE,false);notesBody.setTextIsSelectable(true);
        notesBody.setBackground(Skin.shape(this,Skin.PANEL,15,Skin.LINE));pad(notesBody,16,16,16,16);notesBody.setLineSpacing(dp(5),1.0f);
        v.addView(notesBody,lp(-1,-2));gap(v,14);
        detailRow(v,"plus","Yeni not","Asistan hafızasına bilgi ekle",()->newNote());
        detailRow(v,"trash","Hafızayı temizle","Sadece kaydedilmiş notları sil",()->assistant.handle("notlarımı sil",message->{refreshMemory();Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}));
        return detailScroll(v);
    }
    private View buildSettings(){
        LinearLayout v=column();section(v,"Ayarlar",assistantName+" ve yerel motorlarını yönet.");
        detailRow(v,"gear","İlk kurulum ve izinler","Telefon, ses, bildirim ve asistan yetkilerini yapılandır",()->setupPermissions());
        detailRow(v,"gear","Varsayılan telefon asistanı","Bu uygulamayı Android asistanı olarak seç",()->requestAssistantRole());
        detailRow(v,"gear","Asistanın adı","Asistanın kendisine vereceği isim",()->editAssistantName());
        nameCaption=label("Kullanılan isim: "+assistantName,12,Skin.CYAN,true);v.addView(nameCaption,lp(-1,-2));gap(v,12);
        detailRow(v,"mic","Sesle uyandırma","Yerel uyandırma motorunu aç veya durdur",()->toggleWake());
        detailRow(v,"mic","Uyandırma kelimesi","Geçerli: "+wakePhrase(),()->editWakePhrase());
        detailRow(v,"mic","Uyandırmayı dene","Yerel Türkçe anahtar kelime algılayıcısını test et",()->offerWakeEnrollment());
        detailRow(v,"mic","Ses tonu","On doğal yerel ses arasından seç ve dene",()->chooseVoiceStyle());
        detailRow(v,"info","Doğal ses lisansı","Yerel ses modelinin kullanım koşullarını görüntüle",()->voiceLicense(null));
        detailRow(v,"mic","Sesli sohbeti bitir","Dinleme oturumunu kapat; uyandırma açıksa beklemeye dön",()->endVoiceSession());
        detailRow(v,"mic","Sesli sohbet başlat","Yerel konuşma tanıma ve doğal ses",()->{showPage(0);startMic();});
        detailRow(v,"gear","Bildirim erişimi","Android'de bir kez bildirim erişimine izin ver",()->openNotificationAccess());
        detailRow(v,"attachment","Telefonumdaki hesaplar ve uygulamalar","Açık Gmail, Outlook ve mesajlaşma oturumlarını kullan",()->chooseInboxApps());
        detailRow(v,"gear","Uygulama erişim izni","Bir kez Android erişimi ver · ayrı hesap girişi yok",()->openInboxAccess());
        detailRow(v,"clock","Hatırlatıcı izinleri","Bildirim ve kesin alarm izinlerini yönet",()->requestReminderPermissions());
        detailRow(v,"attachment","Posta bildirimleri","Bildirim raporuna dahil edilen posta uygulamaları",()->chooseNotificationApps(true));
        detailRow(v,"apps","Bildirim uygulamalarını seç","Raporlamaya dahil edilecek diğer uygulamalar",()->chooseNotificationApps(false));
        detailRow(v,"trash","Bildirim hafızasını temizle","Yakalanan geçmişi sil; etkin bildirimler tekrar okunabilir",()->{NotificationInbox.clear();Toast.makeText(this,"Bildirim hafızası temizlendi.",Toast.LENGTH_SHORT).show();});
        detailRow(v,"download","Modeli indir","Dengeli / yüksek kalite · yerel yapay zekâ",()->{showPage(0);confirmDownload();});
        detailRow(v,"layers","Model seç / geri yükle","Mevcut model dosyanı seç; adı değişmiş olabilir",()->{showPage(0);pickModel();});
        detailRow(v,"download","Kalıcı model yedeği","Modeli uygulama dışındaki paylaşılan depolamaya kaydet",()->backupModel());
        detailRow(v,"phone","Eşimi tanımla","Rehberinden bir kez seçim yap",()->phone.configureSpouse(false,result->Toast.makeText(this,result,Toast.LENGTH_LONG).show()));
        detailRow(v,"attachment","Gelişmiş posta bağlantıları","İsteğe bağlı sunucu erişimi · varsayılan kapalı",()->openAdvancedMail());
        detailRow(v,"mic","Sesli komut","Açık: mikrofonla sürekli sohbet. Kapalı: tek seferlik dikte.",()->{
            boolean old=getPreferences(0).getBoolean("voice_auto",true);
            getPreferences(0).edit().putBoolean("voice_auto",!old).apply();
            Toast.makeText(this,!old?"Sesli komut otomatik gönderilecek.":"Sesli komut önce metin alanında gösterilecek.",Toast.LENGTH_LONG).show();
        });
        voice=action("Ses: kapalı",false,()->{assistant.toggleSpeech();updateVoiceButton();Toast.makeText(this,assistant.speechEnabled()?"Sesli yanıt açıldı.":"Sesli yanıt kapatıldı.",Toast.LENGTH_SHORT).show();});
        voice.setBackground(Skin.ripple(this,Skin.shape(this,Skin.PANEL,15,Skin.LINE),15));voice.setTextSize(15);v.addView(voice,lp(-1,52));gap(v,9);
        clear=action("Sohbeti temizle",false,()->confirmClear());clear.setTextColor(Skin.DANGER);
        clear.setBackground(Skin.ripple(this,Skin.shape(this,Skin.PANEL,15,Skin.LINE),15));clear.setTextSize(15);v.addView(clear,lp(-1,52));gap(v,18);
        LinearLayout info=column();pad(info,15,15,15,15);info.setBackground(Skin.shape(this,Skin.PANEL,15,Skin.LINE));
        info.addView(label("Yerel motor",15,Skin.WHITE,true),lp(-1,-2));gap(info,8);
        info.addView(label("Yerel yapay zekâ\nTürkçe konuşma tanıma\nDoğal seslendirme · sohbet oturumu\nHarici yapay zekâ API'si yok",13,Skin.MUTED,false),lp(-1,-2));gap(info,10);
        info.addView(label(assistantName+" · "+appVersion(),12,Skin.CYAN,true),lp(-1,-2));v.addView(info,lp(-1,-2));return detailScroll(v);
    }
    private void showPage(int index){
        if(index<0||index>=pages.length)return;
        if(busy&&index!=0){Toast.makeText(this,"İşlem sürüyor; önce durdurun.",Toast.LENGTH_SHORT).show();return;}
        if(selectedPage==0&&index!=0){prompt.clearFocus();((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(prompt.getWindowToken(),0);}
        selectedPage=index;
        for(int i=0;i<pages.length;i++){
            boolean selected=i==index;pages[i].setVisibility(selected?View.VISIBLE:View.GONE);
            navIcons[i].color(selected?Skin.CYAN:Skin.MUTED);navLabels[i].setTextColor(selected?Skin.CYAN:Skin.MUTED);
            navMarks[i].setVisibility(selected?View.VISIBLE:View.INVISIBLE);
            ((View)navLabels[i].getParent()).setSelected(selected);
        }
        if(index==2)refreshMemory();
    }
    private void quickCommand(String command){if(busy){Toast.makeText(this,"Bir işlem sürüyor.",Toast.LENGTH_SHORT).show();return;}showPage(0);prompt.setText(command);sendMessage();}
    private void prefill(String value){if(busy)return;showPage(0);prompt.setText(value);prompt.setSelection(prompt.length());prompt.requestFocus();prompt.post(()->((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(prompt,InputMethodManager.SHOW_IMPLICIT));}
    private void refreshMemory(){if(assistant!=null)assistant.handle("notlarım",message->notesBody.setText(message));}
    private void newNote(){
        EditText input=new EditText(this);input.setTextColor(Skin.WHITE);input.setHintTextColor(Skin.MUTED);input.setHint("Hatırlamamı istediğin bilgi");pad(input,12,10,12,10);input.setMaxLines(6);
        new AlertDialog.Builder(this).setTitle("Yeni not").setView(input).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",(dialog,w)->{
            String value=input.getText().toString().trim();if(!value.isEmpty())assistant.handle("hatırla: "+value,result->{refreshMemory();Toast.makeText(this,result,Toast.LENGTH_SHORT).show();});
        }).show();
    }
    private boolean hasPermission(String permission){return checkSelfPermission(permission)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    private void updateVoiceState(String state){
        if(voiceState==null)return;
        boolean wake=VoiceService.wakeRunning, running=VoiceService.running;
        String title=VoiceService.enrolling?"Uyandırma testi":wake?"Uyandırma açık · "+wakePhrase():"Uyandırma kapalı · Etkinleştirmek için dokun";
        if(!wake&&getPreferences(0).getBoolean("wake_enabled",false))title="Uyandırma seçili · Hizmet çalışmıyor";
        boolean showStatus=running||state.startsWith("Yerel ses motoru açılamadı")||state.startsWith("Android mikrofon")||state.startsWith("Mikrofon izni")||state.startsWith("Uyandırma tanıtımı")||state.startsWith("Uyandırma için");
        voiceState.setText(showStatus&&!state.isEmpty()?getString(R.string.voice_status_detail,title,state):title);
        voiceState.setTextColor(wake||VoiceService.dialogueRunning?Skin.CYAN:Skin.MUTED);
    }
    private void offerWakeEnrollment(){
        if(busy)return;
        new AlertDialog.Builder(this).setTitle("Uyandırmayı dene")
            .setMessage("Hazır Türkçe motor sesini tanıtmana gerek bırakmaz. Motor hazır olunca “"+wakePhrase()+"” de. Algılanınca sesli karşılık verir. Testteki ses kaydedilmez; bu bir kimlik doğrulama sistemi değildir.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Testi başlat",(d,w)->startVoiceInternal(true,true)).show();
    }
    private void startVoice(boolean wake){startVoiceInternal(wake,false);}
    private void startVoiceInternal(boolean wake,boolean enroll){
        if(busy)return;
        if(!getPreferences(0).getBoolean("neural_terms_seen",false)){voiceLicense(()->startVoiceInternal(wake,enroll));return;}
        if(!hasPermission(android.Manifest.permission.RECORD_AUDIO)){
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},enroll?VOICE_ENROLL_PERMISSION:wake?VOICE_WAKE_PERMISSION:VOICE_MANUAL_PERMISSION);return;
        }
        try{
            if(wake)getPreferences(0).edit().putBoolean("wake_enabled",true).apply();
            showPage(0);voiceState.setText(wake?R.string.wake_starting:R.string.voice_preparing);
            VoiceService.request(this,enroll?VoiceService.ENROLL:wake?VoiceService.START:VoiceService.MANUAL);
        }catch(RuntimeException ex){updateVoiceState("Android mikrofon hizmetini başlatamadı.");}
    }
    private String wakePhrase(){return getPreferences(0).getString("wake_phrase","hey "+assistantName.toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).split(" ")[0]);}
    private void toggleWake(){
        if(VoiceService.wakeRunning||VoiceService.enrolling||getPreferences(0).getBoolean("wake_enabled",false)){
            getPreferences(0).edit().putBoolean("wake_enabled",false).apply();VoiceService.request(this,VoiceService.STOP);voiceState.setText(R.string.wake_stopping);Toast.makeText(this,"Sesle uyandırma kapatıldı.",Toast.LENGTH_SHORT).show();return;
        }
        new AlertDialog.Builder(this).setTitle("Sesle uyandırma")
            .setMessage("Arka planda yalnızca yerel uyandırma kalıbı dinlenir; bekleme modunda konuşma metne dönüştürülmez. Ortam sesi kaydedilmez veya internete gönderilmez. '"
                +wakePhrase()+"' dediğinde sana sesli karşılık verir; ardından komutunu söyle. Ses tanıtımı gerekmez. Konuşma oturumunda tekrar uyandırmana gerek yok. 45 saniye sessizlikte veya 'sohbeti bitir' dediğinde beklemeye döner. Kilitli ekranda işlem yapılmaz. Bildirimden durdurabilirsin.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Etkinleştir",(d,w)->startVoice(true)).show();
    }
    private void editWakePhrase(){
        EditText t=new EditText(this);t.setSingleLine(true);t.setText(wakePhrase());
        t.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Uyandırma kelimesi").setMessage("Öneri: Hey + asistanın adı. İfadeyi değiştirdikten sonra Uyandırmayı dene seçeneğiyle test edebilirsin.")
            .setView(t).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",null).create();d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String phrase=t.getText().toString().trim().replaceAll("\\s+"," ");
            if(phrase.length()<3||!phrase.matches("[\\p{L}\\p{N} ]{3,48}")){t.setError("En az 3 karakterli bir kelime veya kısa ifade yaz.");return;}
            // Waiting service reads the changed phrase and rebuilds the keyword decoder.
            getPreferences(0).edit().putString("wake_phrase",phrase).putBoolean("wake_custom",true).apply();d.dismiss();rebuildSettings();updateVoiceState(VoiceBridge.latestStatus());Toast.makeText(this,"Uyandırma: "+phrase,Toast.LENGTH_SHORT).show();
        });
    }
    private void receiveVoice(String text,boolean wakeCommand){
        if(!closed&&!busy&&!hasWindowFocus()){prompt.postDelayed(()->{if(!closed&&!busy&&hasWindowFocus())receiveVoice(text,wakeCommand);else if(!closed)updateVoiceState("Önce ekrandaki seçimi tamamla; sonra tekrar konuş.");},500);return;}
        if(closed||busy){if(!closed)updateVoiceState("Bir işlem sürüyor; sesli komutu tekrar söyle.");return;}
        android.app.KeyguardManager kg=getSystemService(android.app.KeyguardManager.class);if(kg!=null&&kg.isDeviceLocked()){VoiceBridge.clear();return;}
        String command=VoiceText.cleanTranscript(text);
        if(command.isEmpty())return;
        String addressed=VoiceText.afterWake(command,wakePhrase());
        if(addressed!=null)command=VoiceText.cleanTranscript(addressed);
        if(command.isEmpty()){assistant.speak("Efendim, seni dinliyorum.");return;}
        final String recognized=command;
        showPage(0);prompt.setText(recognized);prompt.setSelection(prompt.length());
        if(wakeCommand||getPreferences(0).getBoolean("voice_auto",true)){
            String target=VoiceText.joinedCallTarget(recognized);
            if(target!=null&&phone.confirmJoinedCall(target,result->finishTask(recognized,result))){prompt.setText("");return;}
            sendMessage();
        }
    }
    private void setupPermissions(){
        java.util.ArrayList<String> perms=new java.util.ArrayList<>(),labels=new java.util.ArrayList<>();
        String[] ps={android.Manifest.permission.RECORD_AUDIO,android.Manifest.permission.READ_CONTACTS,android.Manifest.permission.CALL_PHONE,android.Manifest.permission.CAMERA};
        String[] names={"Mikrofon ve sesle uyandırma","Rehberde kişi bulma","Telefon araması","Kamera/fener"};
        for(int i=0;i<ps.length;i++)if(!hasPermission(ps[i])){perms.add(ps[i]);labels.add(names[i]);}
        if(Build.VERSION.SDK_INT>=31&&!hasPermission(android.Manifest.permission.BLUETOOTH_CONNECT)){perms.add(android.Manifest.permission.BLUETOOTH_CONNECT);labels.add("Bluetooth cihazları");}
        if(Build.VERSION.SDK_INT>=33&&!hasPermission(android.Manifest.permission.POST_NOTIFICATIONS)){perms.add(android.Manifest.permission.POST_NOTIFICATIONS);labels.add("Asistan bildirimleri");}
        if(perms.isEmpty()){setupSpecialPermissions();return;}
        boolean[] checked=new boolean[perms.size()];java.util.Arrays.fill(checked,true);
        new AlertDialog.Builder(this).setTitle(assistantName+" · İzinleri seç")
            .setMultiChoiceItems(labels.toArray(new String[0]),checked,(d,i,v)->checked[i]=v)
            .setNegativeButton("Şimdi değil",null).setPositiveButton("İzinleri ver",(d,w)->{
                java.util.ArrayList<String> selected=new java.util.ArrayList<>();
                for(int i=0;i<checked.length;i++)if(checked[i])selected.add(perms.get(i));
                if(selected.isEmpty())setupSpecialPermissions();else requestPermissions(selected.toArray(new String[0]),SETUP_PERMISSION);
            }).show();
    }
    private void setupSpecialPermissions(){
        new AlertDialog.Builder(this).setTitle("Android asistan ayarları").setItems(new String[]{
            "Varsayılan asistan · "+(assistantRoleHeld()?"Açık":"Ayarla"),
            "Bildirim erişimi · "+(NotificationInbox.granted(this)?"Açık":"Ayarla"),
            "Posta bildirim uygulamaları","Mesaj bildirim uygulamaları",
            "Gelen kutusu uygulamaları · "+(InboxReaderService.connected()?"Açık":"Ayarla"),
            "Alarm ve hatırlatıcı · "+(ReminderStore.ready(this)?"Hazır":"Ayarla"),
            "Sistem ayarları · "+(android.provider.Settings.System.canWrite(this)?"Açık":"Ayarla"),
            "Sesle uyandırmayı yönet","Android uygulama izinlerini yönet"},(d,n)->{
                switch(n){
                    case 0: requestAssistantRole();break;
                    case 1: openNotificationAccess();break;
                    case 2: chooseNotificationApps(true);break;
                    case 3: chooseNotificationApps(false);break;
                    case 4: chooseInboxApps();break;
                    case 5: requestReminderPermissions();break;
                    case 6: case 8: try{startActivity(new Intent(n==6?android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS:android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}catch(RuntimeException ex){Toast.makeText(this,"Android ayarı açılamadı.",Toast.LENGTH_SHORT).show();}break;
                    case 7: toggleWake();break;
                }
            }).setNegativeButton("Tamam",null).show();
    }
    private boolean assistantRoleHeld(){
        if(Build.VERSION.SDK_INT<29)return false;
        android.app.role.RoleManager r=getSystemService(android.app.role.RoleManager.class);
        return r!=null&&r.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)&&r.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT);
    }
    private void openNotificationAccess(){
        new AlertDialog.Builder(this).setTitle("Bildirim erişimi").setMessage("Android bildirim erişimine yalnızca sen izin verebilirsin. "+assistantName+" sadece seçtiğin uygulamaların bildirim önizlemelerini bu oturumda işler; tüm posta kutusuna erişmez ve bildirimleri internete göndermez.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Android ayarlarını aç",(d,w)->{
                try{startActivity(new Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(RuntimeException ex){Toast.makeText(this,"Bildirim erişimi ayarı açılamadı.",Toast.LENGTH_SHORT).show();}
            }).show();
    }
    private void chooseNotificationApps(boolean mail){
        Set<String> selected=NotificationInbox.selected(this,mail);
        android.content.pm.PackageManager pm=getPackageManager();
        java.util.LinkedHashMap<String,String> map=new java.util.LinkedHashMap<>();
        for(android.content.pm.ResolveInfo item:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(item.activityInfo==null||getPackageName().equals(item.activityInfo.packageName))continue;
            map.putIfAbsent(item.activityInfo.packageName,item.loadLabel(pm).toString());
        }
        java.util.ArrayList<String> packages=new java.util.ArrayList<>(map.keySet());packages.sort((a,b)->String.CASE_INSENSITIVE_ORDER.compare(map.get(a),map.get(b)));
        if(packages.isEmpty()){Toast.makeText(this,"Seçilebilir uygulama bulunamadı.",Toast.LENGTH_SHORT).show();return;}
        String[] names=new String[packages.size()];boolean[] checked=new boolean[names.length];
        for(int i=0;i<names.length;i++){String pkg=packages.get(i);names[i]=map.get(pkg);checked[i]=selected.contains(pkg);}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(mail?"Posta uygulamalarını seç":"Bildirim uygulamalarını seç")
            .setMultiChoiceItems(names,checked,(d,i,v)->{checked[i]=v;updateBulkChoiceLabel((AlertDialog)d,checked);})
            .setNeutralButton("Tümünü seç",null).setNegativeButton("Vazgeç",null)
            .setPositiveButton("Kaydet",(d,w)->{
                Set<String> chosen=new java.util.HashSet<>();for(int i=0;i<checked.length;i++)if(checked[i])chosen.add(packages.get(i));
                NotificationInbox.configure(this,mail,chosen);MehirNotificationListener.refresh();
                Toast.makeText(this,"Raporlanacak "+chosen.size()+" uygulama kaydedildi.",Toast.LENGTH_SHORT).show();
            }).create();
        setupBulkChoice(dialog,checked);
        dialog.show();
    }
    /** Select all visible and off-screen items without closing or saving the dialog. */
    private void setupBulkChoice(AlertDialog dialog,boolean[] checked){
        dialog.setOnShowListener(ignored->{
            updateBulkChoiceLabel(dialog,checked);
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
                boolean all=true;for(boolean item:checked)if(!item){all=false;break;}
                boolean next=!all;
                for(int i=0;i<checked.length;i++){
                    checked[i]=next;
                    dialog.getListView().setItemChecked(i,next);
                }
                updateBulkChoiceLabel(dialog,checked);
            });
        });
    }
    private void updateBulkChoiceLabel(AlertDialog dialog,boolean[] checked){
        android.widget.Button button=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if(button==null)return;
        boolean all=checked.length>0;
        for(boolean item:checked)if(!item){all=false;break;}
        button.setText(all?"Seçimi temizle":"Tümünü seç");
    }
    private boolean serverMailOptedIn(){return getPreferences(0).getBoolean("mail_server_opt_in",false);}
    private void openAdvancedMail(){
        boolean enabled=serverMailOptedIn();
        String[] choices={enabled?"Sunucu erişimini kapat":"Sunucu erişimini aç","Gmail sunucu bağlantısı","Outlook sunucu bağlantısı","Gmail bağlantısını kaldır","Outlook bağlantısını kaldır"};
        new AlertDialog.Builder(this).setTitle("İsteğe bağlı sunucu erişimi")
            .setItems(choices,(d,i)->{
                if(i==0){
                    if(enabled){getPreferences(0).edit().putBoolean("mail_server_opt_in",false).apply();Toast.makeText(this,"Telefon oturumları kullanılacak.",Toast.LENGTH_SHORT).show();}
                    else confirmServerMail(null);
                }else if(i==1||i==2){
                    Runnable setup=i==1?()->openGmailSetup(false,false):()->openOutlookSetup();
                    if(serverMailOptedIn())setup.run();else confirmServerMail(setup);
                }else disconnectMail(i==3);
            }).setNegativeButton("Kapat",null)
            .setNeutralButton("Bilgi",(d,w)->new AlertDialog.Builder(this).setTitle("Hesap girişi gerekli değil")
                .setMessage("Normal okuma telefonundaki açık oturumları kullanır. Bu gelişmiş seçenek yalnız doğrudan posta sunucusu bağlantısı isteyenler içindir; ayrı hesap yetkilendirmesi gerektirir. Açmadığın sürece sunucu bağlantısı kullanılmaz.")
                .setPositiveButton("Tamam",null).show()).show();
    }
    private void confirmServerMail(Runnable after){
        new AlertDialog.Builder(this).setTitle("İsteğe bağlı sunucu erişimi")
            .setMessage("Doğrudan posta sunucusuna erişimi etkinleştirmek istiyor musun? Bu seçenek ayrı hesap yetkilendirmesi gerektirir. Normal Mehir AI kullanımı için gerekli değildir.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Etkinleştir",(d,w)->{
                getPreferences(0).edit().putBoolean("mail_server_opt_in",true).apply();
                if(after!=null)after.run();
            }).show();
    }
    private void disconnectMail(boolean google){
        String name=google?"Gmail":"Outlook";
        new AlertDialog.Builder(this).setTitle(name+" sunucu bağlantısı")
            .setMessage("Yalnız Mehir AI içindeki ayrı sunucu bağlantısı silinsin mi? Telefonundaki uygulamanın oturumuna dokunulmaz.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Kaldır",(d,w)->begin(name+" bağlantısı kaldırılıyor...",()->{
                try{if(google)gmail.disconnect();else outlook.disconnect();ui(()->{idle();Toast.makeText(this,name+" bağlantısı kaldırıldı.",Toast.LENGTH_SHORT).show();});}
                catch(Exception ex){ui(()->{idle();Toast.makeText(this,name+" bağlantısı silinemedi.",Toast.LENGTH_SHORT).show();});}
            })).show();
    }
    private void openOutlookSetup(){
        LinearLayout box=column();pad(box,18,8,18,8);
        box.addView(label("Microsoft Entra'da kişisel/iş hesaplarına izin veren bir public client uygulaması kaydet ve Microsoft Graph Mail.Read (delegated) yetkisini ekle. Uygulama (istemci) kimliğini gir. Parola veya istemci sırrı girme. Microsoft sayfasında hesabına kendin giriş yapacaksın.",14,Skin.WHITE,false));
        EditText id=new EditText(this);id.setSingleLine(true);id.setHint("Uygulama (client) UUID");id.setText(outlook.client());box.addView(id,lp(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Outlook posta kutusu").setView(box).setNegativeButton("Vazgeç",null)
            .setNeutralButton("Microsoft kayıt kılavuzu",(d,w)->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app")));}catch(RuntimeException ignored){}})
            .setPositiveButton("Bağla",null).create();
        dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String client=id.getText().toString().trim();
            try{UUID.fromString(client);}catch(IllegalArgumentException ex){id.setError("Geçerli Microsoft uygulama kimliği gerekli.");return;}
            dialog.dismiss();
            begin("Microsoft yetkilendirmesi hazırlanıyor...",()->{
                try{
                    OutlookReporter.DeviceCode dc=outlook.start(client);
                    ui(()->{if(canceled){idle();return;}
                        AlertDialog login=new AlertDialog.Builder(this).setTitle("Microsoft hesabına bağlan")
                            .setMessage("Resmî Microsoft sayfasında bu tek kullanımlık kodu kendin gir: "+dc.userCode+"\nMehir AI yalnız posta okuma yetkisi ister. Kodu başka biriyle paylaşma.")
                            .setNegativeButton("İptal",(a,b)->{outlook.cancel();idle();})
                            .setPositiveButton("Microsoft'u aç",(a,b)->{
                                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(OutlookReporter.LOGIN)));}
                                catch(RuntimeException ex){outlook.cancel();idle();return;}
                                status.setText(R.string.outlook_auth_waiting);
                                worker.execute(()->{try{outlook.connect(dc);ui(()->{idle();Toast.makeText(this,"Outlook bağlantısı hazır.",Toast.LENGTH_LONG).show();});}
                                    catch(Exception ex){ui(()->{idle();if(!canceled)Toast.makeText(this,"Microsoft bağlantısı tamamlanamadı.",Toast.LENGTH_LONG).show();});}});
                            }).create();
                        login.setCancelable(false);login.show();
                    });
                }catch(Exception ex){ui(()->{idle();if(!canceled)Toast.makeText(this,"Microsoft uygulama kimliği veya yetkilendirme ayarı kabul edilmedi.",Toast.LENGTH_LONG).show();});}
            });
        }));dialog.show();
    }
    private void openInboxAccess(){openInboxAccess(false);}
    private void openInboxAccess(boolean forPending){
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Telefon uygulamalarına erişim")
            .setMessage("Gmail, Outlook ve mesajlaşma uygulamalarında mevcut telefon oturumun kullanılır; Mehir AI için tekrar hesap girişi gerekmez. Yalnız seçtiğin uygulamalara, açık okuma veya yazma isteğinde erişilir. Gelen kutusu taraması salt okunurdur. Belirli bir iletiyi açmak onu okundu işaretleyebilir. Parola alanları okunmaz. Android bu izni bir kez vermeni ister; istediğin zaman kapatabilirsin.")
            .setNegativeButton("Vazgeç",(d,w)->{if(forPending)clearPendingInbox();}).setPositiveButton("Android ayarlarını aç",(d,w)->{
                inboxWaitingSettings=forPending;
                try{startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));}
                catch(RuntimeException ex){if(forPending)clearPendingInbox();Toast.makeText(this,"Erişilebilirlik ayarı açılamadı.",Toast.LENGTH_SHORT).show();}
            }).create();
        dialog.setOnCancelListener(d->{if(forPending)clearPendingInbox();});dialog.show();
    }
    private void chooseInboxApps(){chooseInboxApps(null);}
    private void chooseInboxApps(Runnable after){
        Set<String> selected=InboxReaderService.selected(this);
        ArrayList<InboxSources.App> installed=new ArrayList<>();
        for(InboxSources.App a:InboxSources.APPS)if(getPackageManager().getLaunchIntentForPackage(a.pkg)!=null)installed.add(a);
        if(installed.isEmpty()){Toast.makeText(this,"Desteklenen ve açılabilir uygulama bulunamadı.",Toast.LENGTH_SHORT).show();return;}
        String[] names=new String[installed.size()];boolean[] checked=new boolean[names.length];
        for(int i=0;i<names.length;i++){names[i]=installed.get(i).label;checked[i]=!InboxReaderService.configured(this)||selected.contains(installed.get(i).pkg);}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Telefonumdaki uygulamalar · hesap girişi yok")
            .setMultiChoiceItems(names,checked,(d,i,v)->{checked[i]=v;updateBulkChoiceLabel((AlertDialog)d,checked);})
            .setNeutralButton("Tümünü seç",null).setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",(d,w)->{
                Set<String> apps=new HashSet<>();for(int i=0;i<checked.length;i++)if(checked[i])apps.add(installed.get(i).pkg);
                InboxReaderService.configure(this,apps);
                if(after!=null)after.run();
                else if(!apps.isEmpty()&&!InboxReaderService.connected())openInboxAccess();
                else Toast.makeText(this,apps.size()+" uygulama seçildi.",Toast.LENGTH_SHORT).show();
            }).create();
        setupBulkChoice(dialog,checked);
        dialog.show();
    }
    private boolean selectedInboxMatches(TaskIntent request){
        for(String pkg:InboxReaderService.selected(this)){
            InboxSources.App a=InboxSources.byPackage(pkg);
            if(a!=null&&MailAccessPolicy.matches(request,a)&&getPackageManager().getLaunchIntentForPackage(pkg)!=null)return true;
        }
        return false;
    }
    private void clearPendingInbox(){
        pendingInboxRequest=null;pendingInboxOriginal=null;pendingInboxDeadline=0;inboxWaitingSettings=false;
    }
    private void queueInbox(String original,TaskIntent request){
        if(!selectedInboxMatches(request)){Toast.makeText(this,"Bu isteğe uygun uygulama seçilmedi. Hiçbir ileti okunmadı.",Toast.LENGTH_LONG).show();return;}
        pendingInboxOriginal=original;pendingInboxRequest=request;
        pendingInboxDeadline=android.os.SystemClock.elapsedRealtime()+120000;
        if(InboxReaderService.connected())resumeInboxRequest(0);
        else openInboxAccess(true);
    }
    private void resumeInboxRequest(int retry){
        if(pendingInboxRequest==null||!activityResumed||closed)return;
        if(android.os.SystemClock.elapsedRealtime()>pendingInboxDeadline||busy||!selectedInboxMatches(pendingInboxRequest)){clearPendingInbox();return;}
        if(!InboxReaderService.connected()){
            if(retry<8){getWindow().getDecorView().postDelayed(()->resumeInboxRequest(retry+1),300);return;}
            clearPendingInbox();Toast.makeText(this,"Android erişimi verilmedi veya hizmet bağlanmadı. Hiçbir ileti okunmadı.",Toast.LENGTH_LONG).show();return;
        }
        String original=pendingInboxOriginal;TaskIntent request=pendingInboxRequest;
        clearPendingInbox();reportInbox(original,request);
    }
    private void reportInbox(String original,TaskIntent request){
        boolean mail=request.kind==TaskIntent.Kind.MAIL||request.kind==TaskIntent.Kind.GMAIL_BOX;
        boolean all=request.kind==TaskIntent.Kind.INBOX_ALL;
        boolean useGmail=(mail||all)&&MailAccessPolicy.useServer(serverMailOptedIn(),gmail.configured(),request.acceptsProvider("gmail"));
        boolean useOutlook=(mail||all)&&MailAccessPolicy.useServer(serverMailOptedIn(),outlook.configured(),request.acceptsProvider("outlook"));
        if(useGmail&&"gmail".equals(request.provider)){reportGmail(original,request.important,request.openGmail);return;}
        ArrayList<String> packages=new ArrayList<>();
        Set<String> selected=InboxReaderService.selected(this);
        ArrayList<String> omitted=new ArrayList<>();
        for(InboxSources.App a:InboxSources.APPS){
            if(!MailAccessPolicy.matches(request,a))continue;
            if(useGmail&&"gmail".equals(a.provider)||useOutlook&&"outlook".equals(a.provider))continue;
            if(getPackageManager().getLaunchIntentForPackage(a.pkg)==null)continue;
            if(selected.contains(a.pkg))packages.add(a.pkg);else omitted.add(a.label);
        }
        if(!useGmail&&!useOutlook&&(packages.isEmpty()||!InboxReaderService.connected())){
            String message=packages.isEmpty()?"Gelen kutusu için henüz bu isteğe uygun uygulama seçilmemiş.":"Android gelen kutusu erişim hizmeti henüz açık değil.";
            if(packages.isEmpty()&&omitted.isEmpty()){finishTask(original,"Bu isteğe uygun kurulu ve desteklenen uygulama bulunamadı. Hiçbir ileti okunmadı.");return;}
            finishTask(original,message+" Ayrı hesap girişi gerekmez. Uygulama seçimi ve Android erişimi tamamlanınca bu isteğin devam edecek.");
            if(packages.isEmpty())chooseInboxApps(()->queueInbox(original,request));else queueInbox(original,request);return;
        }
        showPage(0);setBusy(true);canceled=false;status.setText(R.string.inbox_reading);
        String omittedText=omitted.isEmpty()?"":"\nİzin verilmediği için taranmayan kurulu uygulamalar: "+String.join(", ",omitted)+".";
        if(useGmail||useOutlook){
            worker.execute(()->{
                StringBuilder data=new StringBuilder();
                if(useGmail)try{data.append(gmail.fetch(request.important).display).append('\n');}catch(Exception e){data.append("Gmail posta kutusu okunamadı. Bağlantıyı kontrol et.\n");}
                if(useOutlook&&!canceled)try{data.append(outlook.fetch(request.important)).append('\n');}catch(Exception e){data.append("Outlook posta kutusu okunamadı: Microsoft bağlantısını kontrol et.\n");}
                final String prefix=data.toString();
                ui(()->{if(canceled){idle();return;}startInboxScan(original,request,packages,prefix,omittedText);});
            });
        }else startInboxScan(original,request,packages,"",omittedText);
    }
    private void startInboxScan(String original,TaskIntent request,List<String> packages,String prefix,String omitted){
        if(packages.isEmpty()){finishReport(original,prefix+omitted);return;}
        if(!InboxReaderService.connected()){
            finishReport(original,prefix+"Diğer gelen kutuları taranmadı; Android erişim hizmeti açık değil."+omitted);
            openInboxAccess();return;
        }
        boolean started=InboxReaderService.scan(packages,request.important,data->ui(()->{
            if(canceled){idle();return;}finishReport(original,prefix+data+omitted);
            status.setText(R.string.inbox_report_ready);
        }));
        if(!started)finishReport(original,prefix+"Gelen kutusu taraması başlatılamadı. Telefon kilidini ve erişim izinlerini kontrol et."+omitted);
    }
    private void requestReminderPermissions(){
        if(Build.VERSION.SDK_INT>=33&&!hasPermission(android.Manifest.permission.POST_NOTIFICATIONS)){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},971);return;
        }
        if(!ReminderStore.exactAllowed(this)){
            new AlertDialog.Builder(this).setTitle("Kesin hatırlatıcı saati")
                .setMessage("Android'in belirtilen dakikada hatırlatıcıyı çalıştırabilmesi için Alarmlar ve hatırlatıcılar erişimini aç. İzin verilmeden hatırlatıcı planlanmış sayılmaz.")
                .setNegativeButton("Daha sonra",null).setPositiveButton("Ayarları aç",(d,w)->{try{ReminderStore.requestExact(this);}catch(RuntimeException ex){Toast.makeText(this,"Alarm izin ayarları açılamadı.",Toast.LENGTH_SHORT).show();}}).show();
        }else if(!ReminderStore.ready(this)){
            try{startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));}catch(RuntimeException ignored){}
        }else Toast.makeText(this,"Hatırlatıcı izinleri açık.",Toast.LENGTH_SHORT).show();
    }
    private void saveReminderDraft(ReminderTime.Result r,boolean waiting){
        pendingReminder=r;pendingReminderPermission=waiting;
        android.content.SharedPreferences.Editor e=getPreferences(0).edit();
        if(r==null){e.remove("reminder_draft").apply();return;}
        try{JSONObject o=new JSONObject();o.put("date",r.date.toString());o.put("time",r.time==null?"":r.time.toString());o.put("title",r.title);o.put("waiting",waiting);e.putString("reminder_draft",o.toString()).apply();}
        catch(Exception ex){e.remove("reminder_draft").apply();}
    }
    private void restoreReminderDraft(){
        try{String saved=getPreferences(0).getString("reminder_draft","");if(saved.isEmpty())return;
            JSONObject o=new JSONObject(saved);String t=o.getString("time");
            pendingReminder=new ReminderTime.Result(java.time.LocalDate.parse(o.getString("date")),t.isEmpty()?null:java.time.LocalTime.parse(t),o.getString("title"),null);
            pendingReminderPermission=o.optBoolean("waiting",false);
        }catch(Exception ex){saveReminderDraft(null,false);}
    }
    private void resumeReminderDraft(){
        if(!pendingReminderPermission||pendingReminder==null||!pendingReminder.complete()||!ReminderStore.ready(this)||busy)return;
        ReminderTime.Result r=pendingReminder;saveReminderDraft(null,false);
        try{finishTask("Bekleyen hatırlatıcı",ReminderStore.schedule(this,r));}
        catch(Exception ex){finishTask("Bekleyen hatırlatıcı","Hatırlatıcı planlanamadı: "+(ex.getMessage()==null?"Android zamanlama hatası.":ex.getMessage()));}
    }
    private boolean handleReminder(String input,String command){
        String norm=VoiceText.normalized(command);
        if(ReminderTime.listRequested(command)){
            saveReminderDraft(null,false);finishTask(input,ReminderStore.list(this));return true;
        }
        if(pendingReminder!=null&&norm.matches("iptal|vazgec|(?:hatirlaticiyi|gorevi|plani) iptal(?: et| eder misin| edebilir misin)?")){saveReminderDraft(null,false);finishTask(input,"Hatırlatıcı isteği iptal edildi.");return true;}
        ReminderCommand cancelRequest=ReminderCommand.cancel(command);
        if(cancelRequest!=null){
            saveReminderDraft(null,false);
            try{finishTask(input,ReminderStore.cancel(this,cancelRequest));}
            catch(RuntimeException ex){finishTask(input,"Hatırlatıcı iptal işlemi tamamlanamadı. Listeyi kontrol et.");}
            return true;
        }
        ReminderTime.Result result=null;
        if(pendingReminder!=null&&(!ReminderTime.requested(command)||norm.matches("hatirlaticiyi kaydet|plani kaydet"))){
            if(pendingReminder.time==null){
                java.time.LocalTime time=ReminderTime.followUpTime(command);
                if(time!=null)result=new ReminderTime.Result(pendingReminder.date,time,pendingReminder.title,null);
            }else if(norm.matches("kaydet|onayla|evet|tamam|hatirlaticiyi kaydet|plani kaydet"))result=pendingReminder;
            else if(pendingReminder.title.isEmpty()&&!ActionRouter.isInstruction(command)&&command.length()<=140)
                result=new ReminderTime.Result(pendingReminder.date,pendingReminder.time,command.trim(),null);
            if(result==null&&!pendingReminderPermission&&!ActionRouter.isInstruction(command)){finishTask(input,"Hatırlatıcı için saati açıkça söyle veya Vazgeç de.");return true;}
        }
        if(result==null&&!ReminderTime.requested(command))return false;
        if(result==null)result=ReminderTime.parse(command,java.time.LocalDateTime.now());
        saveReminderDraft(null,false);
        if(result.error!=null){finishTask(input,result.error);return true;}
        if(result.time==null){saveReminderDraft(result,false);finishTask(input,result.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM uuuu",java.util.Locale.forLanguageTag("tr-TR")))+" günü için saat kaçta hatırlatayım? Henüz planlamadım.");return true;}
        if(result.title.isEmpty()){saveReminderDraft(result,false);finishTask(input,"Ne hatırlatmamı istiyorsun? Henüz planlamadım.");return true;}
        if(!ReminderStore.ready(this)){saveReminderDraft(result,true);finishTask(input,"Hatırlatıcı henüz planlanmadı. Android erişimlerini açtığında isteğin otomatik tamamlanacak.");requestReminderPermissions();return true;}
        try{finishTask(input,ReminderStore.schedule(this,result));}catch(Exception e){finishTask(input,"Hatırlatıcı planlanamadı: "+(e.getMessage()==null?"Android zamanlama hatası.":e.getMessage()));}
        return true;
    }
    private void reportNotifications(String original,TaskIntent request){
        boolean mail=request.kind==TaskIntent.Kind.MAIL;
        if(!NotificationInbox.granted(this)){
            finishTask(original,"Android bildirim erişimi henüz verilmemiş. Hiçbir e-postayı veya bildirimi okumadım. Bir kez erişim verip tekrar söyle.");
            openNotificationAccess();return;
        }
        MehirNotificationListener.refresh();
        NotificationInbox.Report data=NotificationInbox.report(this,mail,request.important,request.provider);
        finishReport(original,data.display);status.setText(R.string.notification_report_ready);
        if(request.openGmail)assistant.handle("Gmail aç",result->status.setText(result));
    }
    private void requestAssistantRole(){
        try{
            if(Build.VERSION.SDK_INT>=29){
                android.app.role.RoleManager roles=(android.app.role.RoleManager)getSystemService(Context.ROLE_SERVICE);
                if(roles!=null&&roles.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)){
                    if(roles.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)){Toast.makeText(this,assistantName+" zaten varsayılan asistan.",Toast.LENGTH_SHORT).show();return;}
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT),10);return;
                }
            }
            startActivity(new Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS));
        }catch(RuntimeException ex){Toast.makeText(this,"Android varsayılan uygulamalar ayarından Asistan'ı seç.",Toast.LENGTH_LONG).show();}
    }
    private void voiceLicense(Runnable after){
        String full;
        try(InputStream in=getAssets().open("neural/MODEL-LICENSE.txt");ByteArrayOutputStream copy=new ByteArrayOutputStream()){byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)copy.write(buffer,0,n);full=new String(copy.toByteArray(),java.nio.charset.StandardCharsets.UTF_8);}
        catch(Exception ex){getPreferences(0).edit().putBoolean("neural_terms_seen",true).putBoolean("neural_terms_accepted",false).apply();status.setText(R.string.voice_license_error);if(after!=null)after.run();return;}
        TextView terms=label("Doğal yerel ses modeli Supertone tarafından OpenRAIL-M koşullarıyla sunulur. Kabul ettiğinde lisansın tamamı ve özellikle kullanım kısıtları (5. madde ve Ek A) geçerlidir. İstersen kabul etmeden cihazının çevrimdışı sesini kullanabilirsin.\n\n"+full,13,Skin.WHITE,false);
        terms.setTextIsSelectable(true);pad(terms,15,12,15,12);ScrollView scroll=new ScrollView(this);scroll.addView(terms);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Doğal ses · Kullanım koşulları").setView(scroll)
            .setNegativeButton("Cihaz sesini kullan",(d,w)->{getPreferences(0).edit().putBoolean("neural_terms_seen",true).putBoolean("neural_terms_accepted",false).apply();SpeechOutput.get(this).stop();if(after!=null)after.run();})
            .setPositiveButton("Kabul et",(d,w)->{getPreferences(0).edit().putBoolean("neural_terms_seen",true).putBoolean("neural_terms_accepted",true).apply();SpeechOutput.get(this).prewarm();if(after!=null)after.run();}).create();
        dialog.setOnCancelListener(d->{getPreferences(0).edit().putBoolean("neural_terms_seen",true).apply();if(after!=null)after.run();});dialog.show();
    }
    private void chooseVoiceStyle(){
        if(!SpeechOutput.get(this).neuralAllowed()){voiceLicense(()->{if(SpeechOutput.get(this).neuralAllowed())chooseVoiceStyle();});return;}
        String[] options=new String[10];for(int i=0;i<options.length;i++)options[i]="Doğal ses "+(i+1);
        int current=Math.max(0,Math.min(9,getPreferences(0).getInt("voice_style",0)));
        new AlertDialog.Builder(this).setTitle("Ses tonu").setSingleChoiceItems(options,current,(d,index)->{
            getPreferences(0).edit().putInt("voice_style",index).apply();d.dismiss();
            SpeechOutput output=SpeechOutput.get(this);if(!output.enabled()){Toast.makeText(this,"Önce sesli yanıtı aç.",Toast.LENGTH_SHORT).show();return;}
            output.speak("Merhaba, ben "+assistantName+". Seni dinliyorum.");
        }).setNegativeButton("Vazgeç",null).show();
    }
    private void endVoiceSession(){
        if(VoiceService.running){VoiceService.request(this,VoiceService.END);}
        SpeechOutput.get(this).stop();status.setText(R.string.voice_session_ended);
    }
    private void rebuildSettings(){
        pageHost.removeView(pages[3]);pages[3]=buildSettings();pageHost.addView(pages[3],new FrameLayout.LayoutParams(-1,-1));
        pages[3].setVisibility(selectedPage==3?View.VISIBLE:View.GONE);updateVoiceButton();
    }
    private void editAssistantName(){
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(assistantName);name.setSelectAllOnFocus(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});name.setHint("Örn. Mıtışık");
        LinearLayout content=column();pad(content,20,8,20,8);content.addView(name,lp(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Asistanın adı").setView(content)
            .setMessage("Bu isim başlıklarda, yanıtlarda, bildirimlerde ve uyandırmada kullanılır. Android uygulama adı Mehir AI olarak kalır.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Kaydet",null).create();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=name.getText().toString().trim().replaceAll("\\s+"," ");
            if(value.isEmpty()||!value.matches("[\\p{L}\\p{N} ._-]{1,32}")){name.setError("1–32 karakterli isim yaz; harf, rakam, boşluk, nokta veya tire kullanılabilir.");return;}
            assistantName=value;android.content.SharedPreferences.Editor edit=getPreferences(0).edit().putString("assistant_name",value);
            if(!getPreferences(0).getBoolean("wake_custom",false))edit.putString("wake_phrase","hey "+value.toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).split(" ")[0]);edit.apply();
            // Do not turn off the user’s wake preference when renaming the assistant.
            brandTitle.setText(value);modelTitle.setText(getString(R.string.model_title,value));historyRevision++;render("");dialog.dismiss();rebuildSettings();updateVoiceState(VoiceBridge.latestStatus());
            Toast.makeText(this,"Asistanın yeni adı: "+value,Toast.LENGTH_SHORT).show();
        });
    }
    private void backupModel(){
        if(busy)return;
        if(!model.isFile()){Toast.makeText(this,"Önce mevcut modeli seç veya indir.",Toast.LENGTH_LONG).show();return;}
        if(Build.VERSION.SDK_INT>=29&&(MODEL_NAME.equals(installedModelName)||QUALITY_NAME.equals(installedModelName))){backupOfficial();return;}
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE,QUALITY_NAME.equals(installedModelName)?ModelVault.QUALITY_FILE:ModelVault.FILE_NAME);
        startActivityForResult(i,9);
    }
    private void backupOfficial(){
        if(busy||!model.isFile())return;
        begin("Kalıcı model yedeği kopyalanıyor...",()->{
            try{
                vault.archive(model,this::ensureNotCanceled,this::backupProgress,QUALITY_NAME.equals(installedModelName));
                ui(()->{idle();status.setText(R.string.model_backup_present);});
            }catch(Exception ex){ui(()->{idle();status.setText(canceled?R.string.backup_stopped:R.string.backup_retry);});}
        });
    }
    private void backupProgress(long bytes){
        final int progress=(int)Math.min(100,100*bytes/Math.max(1,model.length()));
        ui(()->{status.setText(getString(R.string.model_backup_progress,progress));modelProgress.setVisibility(View.VISIBLE);modelProgress.setIndeterminate(false);modelProgress.setProgress(progress);});
    }
    private void restoreModel(Uri uri,boolean official){restoreModel(uri,official?SHA:null);}
    private void restoreModel(Uri uri,String expected){
        if(busy)return;
        begin("Mevcut model kopyalanıyor...",()->{
            try{
                stopEngine();try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Model dosyası açılamadı.");
                    install(in,-1,expected);
                }
                getPreferences(0).edit().putBoolean("model_external_source",true).apply();
                ui(()->{idle();status.setText(R.string.model_restored);});
            }catch(Exception ex){fail(ex);}
        });
    }
    private void confirmDownload(){
        if(busy)return;
        String[] profiles={"Dengeli · 1,57 GB (önerilen)","Yüksek kalite · 3,53 GB (deneysel)"};
        new AlertDialog.Builder(this).setTitle(assistantName+" · Yerel model seç")
            .setItems(profiles,(d,index)->{
                boolean quality=index==1;
                android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(mem);
                if(quality&&mem.totalMem<5_000_000_000L){Toast.makeText(this,"Bu cihazda yüksek kalite modeli için fiziksel bellek yetersiz.",Toast.LENGTH_LONG).show();return;}
                new AlertDialog.Builder(this).setTitle(profiles[index])
                    .setMessage(quality?"3,53 GB model indirilir ve SHA-256 ile doğrulanır. Daha yüksek zekâ kapasitesi, daha yavaş yanıt ve daha büyük RAM gereksinimi. Bu cihazda akıcılık garantisi yoktur. Ayrı kalıcı yedekle yaklaşık 7,06 GB depolama gerekir; mevcut dengeli yedek silinmez.":"1,57 GB model doğrulanarak indirilir. Çalışma kopyası ve kalıcı yedek için yaklaşık 3,14 GB yer gerekir. İki model eşzamanlı çalışmaz.")
                    .setNegativeButton("Vazgeç",null).setPositiveButton("İndir",(a,b)->startDownload(quality)).show();
            }).setNegativeButton("Vazgeç",null).show();
    }
    private void pickModel(){if(busy)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);i.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));startActivityForResult(i,7);}
    private void pickDocument(){if(busy)return;Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("text/*").addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,8);}
    private void confirmClear(){
        if(busy)return;new AlertDialog.Builder(this).setTitle("Sohbeti sil?").setMessage("Kayıtlı notlar ve model dosyası silinmez.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sil",(d,w)->{while(history.length()>0)history.remove(history.length()-1);persist();render("");showPage(0);}).show();
    }
    private void updateVoiceButton(){voice.setText(assistant.speechEnabled()?R.string.speech_on:R.string.speech_off);}
    private void startMic(){
        if(VoiceService.dialogueRunning||VoiceService.manualRunning){endVoiceSession();return;}
        if(busy)return;startVoice(false);
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(phone!=null&&phone.onPermissionResult(request,results))return;
        if(device!=null&&device.onPermission(request,results))return;
        if(request==SETUP_PERMISSION){setupSpecialPermissions();return;}
        if(request==971){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)requestReminderPermissions();return;}
        if(request==VOICE_WAKE_PERMISSION||request==VOICE_MANUAL_PERMISSION||request==VOICE_ENROLL_PERMISSION){if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){if(request==VOICE_ENROLL_PERMISSION)startVoiceInternal(true,true);else startVoice(request==VOICE_WAKE_PERMISSION);}else updateVoiceState("Mikrofon izni verilmedi.");return;}
    }
    private void enabled(View v,boolean value){v.setEnabled(value);v.setAlpha(value?1f:0.42f);}
    private void setBusy(boolean value) {
        if(value)showPage(0);
        busy=value;VoiceBridge.busy=value;send.setVisibility(value?View.GONE:View.VISIBLE);stop.setVisibility(value?View.VISIBLE:View.GONE);
        enabled(download,!value);enabled(importModel,!value);enabled(clear,!value);
        enabled(mic,!value||VoiceService.dialogueRunning);enabled(voice,!value);enabled(doc,!value);
        if(!value)modelProgress.setVisibility(View.GONE);
    }
    private void idle() {
        setBusy(false);boolean ready=model.isFile();
        boolean standard=!ready||MODEL_NAME.equals(installedModelName);
        modelTitle.setText(getString(R.string.model_title,assistantName));
        if(ready&&QUALITY_NAME.equals(installedModelName))modelSubtitle.setText(R.string.quality_model_subtitle);else modelSubtitle.setText(standard?R.string.standard_model_subtitle:R.string.imported_model_subtitle);
        status.setText(ready?R.string.model_ready:R.string.model_missing);
        download.setText(ready?R.string.model_refresh:R.string.model_download);updateVoiceState(VoiceBridge.latestStatus());
    }
    private void ui(Runnable r) { runOnUiThread(()->{ if(!closed) r.run(); }); }
    private void begin(String text,Runnable action) {
        canceled=false;setBusy(true);status.setText(text);
        boolean transfer=text.contains("indiriliyor")||text.contains("kopyalanıyor");
        modelProgress.setVisibility(transfer?View.VISIBLE:View.GONE);
        if(transfer)modelProgress.setIndeterminate(true);
        worker.execute(action);
    }
    private void fail(Exception e) { android.util.Log.w("MehirAI","Yerel işlem başarısız: "+e.getClass().getSimpleName());String reason=e.getMessage();ui(()->{idle(); if(!canceled){String message="İşlem tamamlanamadı. Yerel asistan motoru veya model yüklenemedi.";if(reason!=null&&(reason.startsWith("Model bütünlük")||reason.startsWith("Model için yeterli")||reason.startsWith("Seçilen dosya")||reason.startsWith("Eksik indirme")||reason.startsWith("Model dosyası beklenen")||reason.startsWith("Model kaydedilemedi")))message=reason;status.setText(message);}else status.setText(R.string.operation_stopped);}); }
    private void persist() {
        while(history.length()>100)history.remove(0);
        getPreferences(0).edit().putString("history",conversationHistory().toString()).apply();historyRevision++;
    }
    private JSONArray conversationHistory(){
        JSONArray safe=new JSONArray();
        for(int i=0;i<history.length();i++){
            JSONObject m=history.optJSONObject(i);if(m!=null&&!m.optBoolean("private_report",false))safe.put(m);
        }
        return safe;
    }
    /** Show actual provider data for this session; never store it on disk or feed it to a chat model. */
    private void finishReport(String original,String result){
        if(closed)return;
        try{
            history.put(message("user",original).put("private_report",true));
            history.put(message("assistant",result).put("private_report",true));persist();
        }catch(Exception ignored){}
        render("");idle();assistant.speak(result);
    }
    private JSONObject message(String role,String content) throws JSONException { return new JSONObject().put("role",role).put("content",content); }
    private LinearLayout bubble(boolean user,String text){
        LinearLayout bubble=column();pad(bubble,13,11,13,11);
        bubble.setBackground(Skin.shape(this,user?Skin.USER:Skin.PANEL,16,user?0xff28578c:Skin.LINE));
        bubble.addView(label(user?"Sen":assistantName,12,user?0xffa5c8ff:Skin.CYAN,true),lp(-1,-2));gap(bubble,7);
        TextView body=label(text,15,Skin.WHITE,false);body.setTextIsSelectable(true);body.setLineSpacing(dp(3),1.0f);
        bubble.addView(body,lp(-1,-2));
        LinearLayout.LayoutParams params=lp(-1,-2);params.bottomMargin=dp(10);
        if(user)params.leftMargin=dp(46);else params.rightMargin=dp(23);
        messages.addView(bubble,params);
        return bubble;
    }
    private void render(String partial) {
        if(displayedRevision!=historyRevision){
            messages.removeAllViews();partialBubble=null;partialBody=null;
            for(int i=0;i<history.length();i++){
                JSONObject m=history.optJSONObject(i);
                if(m!=null)bubble("user".equals(m.optString("role")),m.optString("content"));
            }
            displayedRevision=historyRevision;
        }
        if(partial.isEmpty()){
            if(partialBubble!=null){messages.removeView(partialBubble);partialBubble=null;partialBody=null;}
        }else{
            if(partialBubble==null){LinearLayout v=bubble(false,partial);partialBubble=v;partialBody=(TextView)v.getChildAt(v.getChildCount()-1);}
            else partialBody.setText(partial);
        }
        boolean empty=history.length()==0&&partial.isEmpty();
        welcome.setVisibility(empty?View.VISIBLE:View.GONE);messages.setVisibility(empty?View.GONE:View.VISIBLE);
        if(!empty&&selectedPage==0)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private void ensureNotCanceled() throws IOException { if(canceled||closed) throw new IOException("Durduruldu"); }
    private void startDownload(boolean quality) {
        begin("Yerel model indiriliyor...",()->{
            try {
                stopEngine();
                HttpURLConnection c=(HttpURLConnection)new URL(quality?QUALITY_URL:MODEL_URL).openConnection();
                active=c; c.setConnectTimeout(20000); c.setReadTimeout(30000);
                if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
                try(InputStream in=c.getInputStream()) { install(in,c.getContentLengthLong(),quality?QUALITY_SHA:SHA); }
                getPreferences(0).edit().putBoolean("model_external_source",false).apply();
                if(Build.VERSION.SDK_INT>=29){
                    try{
                        ui(()->{status.setText(R.string.model_backup_preparing);});
                        vault.archive(model,this::ensureNotCanceled,this::backupProgress,QUALITY_NAME.equals(installedModelName));
                        ui(()->{idle();status.setText(R.string.model_backup_present);});
                    }catch(Exception backupError){ui(()->{idle();status.setText(R.string.model_backup_failed);});}
                }else ui(()->{idle();status.setText(R.string.model_backup_reminder);});
            } catch(Exception e) { fail(e); }
            finally { HttpURLConnection c=active; active=null; if(c!=null)c.disconnect(); }
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(phone!=null&&phone.onActivityResult(request,result,data))return;
        if(device!=null&&device.onActivityResult(request,result))return;
        if(request==10){Toast.makeText(this,result==RESULT_OK?"Varsayılan asistan seçimi tamamlandı.":"Varsayılan asistan değiştirilmedi.",Toast.LENGTH_SHORT).show();return;}
        if(result!=RESULT_OK || data==null || data.getData()==null || busy) return;
        Uri uri=data.getData();
        if(request==8){
            begin("Metin dosyası okunuyor...",()->{
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Dosya açılamadı");
                    Reader reader=new InputStreamReader(in,StandardCharsets.UTF_8);
                    char[] buffer=new char[2001];int count=0,n;
                    while(count<buffer.length&&(n=reader.read(buffer,count,buffer.length-count))!=-1){ensureNotCanceled();count+=n;}
                    final boolean truncated=count>2000;
                    final String excerpt=new String(buffer,0,Math.min(count,2000));
                    ui(()->{idle();prompt.setText(getString(R.string.summarize_text_prompt,excerpt));prompt.setSelection(prompt.length());
                        status.setText(truncated?R.string.document_truncated:R.string.document_ready);});
                }catch(Exception e){fail(e);}
            });
            return;
        }
        if(request==9){
            begin("Model yedeği kopyalanıyor...",()->{
                try{vault.copy(model,uri,this::ensureNotCanceled,this::backupProgress);ui(()->{idle();status.setText(R.string.model_backup_ready);});}
                catch(Exception ex){fail(ex);}
            });return;
        }
        if(request!=7)return;
        try{if((data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0)getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(RuntimeException ignored){}
        restoreModel(uri,false);
    }
    private void install(InputStream in,long length,String expected) throws Exception {
        File temp=new File(getFilesDir(),"model.part");
        if(length>0)StorageSpace.ensureCapacity(this,getFilesDir(),length);
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            long total=0,last=0; byte[] b=new byte[1024*1024];
            try(FileOutputStream out=new FileOutputStream(temp)) {
                byte[] magic=new byte[4];new DataInputStream(in).readFully(magic);
                if(magic[0]!=71||magic[1]!=71||magic[2]!=85||magic[3]!=70)throw new IOException("Seçilen dosya geçerli bir GGUF modeli değil.");
                out.write(magic);digest.update(magic);total=4;
                int n; while((n=in.read(b))!=-1) {
                    ensureNotCanceled(); if(length>0&&total+n>length)throw new IOException("Model dosyası beklenen boyutu aştı.");out.write(b,0,n); digest.update(b,0,n); total+=n;
                    if(total-last>8*1024*1024) {
                        last=total; final long mb=total/1000000;
                        final String t=length>0?mb+" / "+length/1000000+" MB":mb+" MB";
                        final int progress=length>0?(int)Math.min(100,total*100/length):-1;
                        ui(()->{status.setText(getString(R.string.model_transfer_status,t));if(progress>=0){modelProgress.setIndeterminate(false);modelProgress.setProgress(progress);modelProgress.setVisibility(View.VISIBLE);}});
                    }
                }
                out.getFD().sync();
            }
            ensureNotCanceled();
            if(length>0 && total!=length) throw new IOException("Eksik indirme");
            if(total<1024*1024) throw new IOException("Dosya çok küçük");
            try(RandomAccessFile f=new RandomAccessFile(temp,"r")){
                if(f.readInt()!=0x47475546) throw new IOException("GGUF dosyası değil");
            }
            StringBuilder hex=new StringBuilder();
            for(byte x:digest.digest())hex.append(String.format(java.util.Locale.ROOT,"%02x",x & 255));
            if(expected!=null && !expected.equals(hex.toString()))throw new IOException("Model bütünlük kontrolü başarısız.");
            if(!temp.renameTo(model))throw new IOException("Model kaydedilemedi");
            installedModelName=SHA.equals(hex.toString())?MODEL_NAME:QUALITY_SHA.equals(hex.toString())?QUALITY_NAME:"imported";
            getPreferences(0).edit().putString("installedModelNameQ6",installedModelName).apply();
        } finally { if(temp.exists())temp.delete(); }
    }
    private void openGmailSetup(boolean reportAfter,boolean openAfter){
        LinearLayout box=column();pad(box,20,12,20,8);
        TextView instructions=label("Google hesabında iki adımlı doğrulamayı açıp Uygulama Şifreleri bölümünden 16 karakterli bir şifre oluştur. Normal Gmail şifreni burada kullanma. Bağlantı bilgisi yalnız bu cihazda şifreli saklanır; raporlama salt okunurdur.",14,Skin.WHITE,false);
        box.addView(instructions,lp(-1,-2));gap(box,10);
        EditText address=new EditText(this);address.setHint("Gmail adresi");address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        address.setTextColor(Skin.WHITE);address.setHintTextColor(Skin.MUTED);address.setText(gmail.account());box.addView(address,lp(-1,-2));
        EditText password=new EditText(this);password.setHint("16 karakterli uygulama şifresi");password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setTextColor(Skin.WHITE);password.setHintTextColor(Skin.MUTED);password.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);box.addView(password,lp(-1,-2));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Gmail bağlantısı").setView(box)
            .setNeutralButton("Şifre oluştur",null).setNegativeButton("Vazgeç",null).setPositiveButton("Bağlan",null).create();
        dialog.getWindow();dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://myaccount.google.com/apppasswords")));}
            catch(RuntimeException ex){Toast.makeText(this,"Tarayıcı açılamadı.",Toast.LENGTH_SHORT).show();}
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            final String email=address.getText().toString(),appPassword=password.getText().toString();
            dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);
            for(int button:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL})dialog.getButton(button).setEnabled(false);
            address.setEnabled(false);password.setEnabled(false);
            worker.execute(()->{
                try{
                    gmail.configure(email,appPassword);
                    ui(()->{
                        if(!dialog.isShowing())return;
                        password.setText("");dialog.dismiss();
                        if(reportAfter)reportGmail(openAfter);else Toast.makeText(this,"Bağlantı kaydedildi. Önemli e-posta raporuyla test edebilirsin.",Toast.LENGTH_LONG).show();
                    });
                }catch(Exception ex){
                    final String reason=ex instanceof IllegalArgumentException?ex.getMessage():"Bağlantı bilgisi güvenli biçimde saklanamadı.";
                    ui(()->{
                        if(!dialog.isShowing())return;
                        dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
                        for(int button:new int[]{AlertDialog.BUTTON_POSITIVE,AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL})dialog.getButton(button).setEnabled(true);
                        address.setEnabled(true);password.setEnabled(true);password.setError(reason);password.requestFocus();
                    });
                }
            });
        });
    }
    private void reportGmail(boolean openAfter){reportGmail("Gmail önemli e-postalarımı raporla",true,openAfter);}
    private void reportGmail(String original,boolean important,boolean openAfter){
        if(busy)return;
        showPage(0);render("");
        begin("Gmail iletileri okunuyor...",()->{
            try{
                GmailReporter.Report data=gmail.fetch(important);ensureNotCanceled();
                ui(()->{
                    if(canceled){idle();return;}
                    finishReport(original,data.display);status.setText(R.string.gmail_report_ready);
                    if(openAfter)assistant.handle("Gmail aç",result->status.setText(getString(R.string.gmail_report_open,result,assistantName)));
                });
            }catch(Exception ex){
                ui(()->{
                    if(canceled){idle();status.setText(R.string.report_stopped);return;}
                    String reason=ex instanceof IOException&&ex.getMessage()!=null?ex.getMessage():getString(R.string.gmail_connection_error);
                    finishTask(original,"Posta kutusu raporlanamadı. "+reason+" Herhangi bir iletiyi okumuş gibi rapor vermiyorum.");
                });
            }
        });
    }
    private String removeAddress(String input){
        String normalized=input.toLowerCase(java.util.Locale.forLanguageTag("tr-TR"));
        String name=assistantName.toLowerCase(java.util.Locale.forLanguageTag("tr-TR"));
        if(normalized.startsWith(name+",")||normalized.startsWith(name+" ")||normalized.startsWith(name+":"))
            return input.substring(assistantName.length()).replaceFirst("^[\\s,:]+","").trim();
        return input;
    }
    private boolean directAction(String input,String command){
        command=command.trim().replaceFirst("(?iu)^(?:lütfen|bana|benim için)\\s+","");
        String norm=DeviceTools.norm(command);
        TaskIntent request=TaskIntent.classify(command);
        // Time-critical actions and actual inbox access never fall through to generative chat.
        if(handleReminder(input,command))return true;
        if(request.kind==TaskIntent.Kind.GMAIL_BOX||request.kind==TaskIntent.Kind.MAIL||
            request.kind==TaskIntent.Kind.MESSAGES||request.kind==TaskIntent.Kind.INBOX_ALL){
            reportInbox(input,request);return true;
        }
        if(request.kind==TaskIntent.Kind.NOTIFICATIONS){reportNotifications(input,request);return true;}
        if(request.kind==TaskIntent.Kind.CLARIFY_MAIL){
            finishTask(input,"E-postalarını okumamı, önemli olanları raporlamamı, yoksa posta uygulamasını açmamı mı istiyorsun?");return true;
        }
        if(ActionRouter.isInformational(norm)&&AlarmCommand.parse(command).kind!=AlarmCommand.Kind.NEGATED)return false;
        if(norm.matches("(?:merhaba|selam|selamlar|günaydın|iyi akşamlar|iyi geceler)")){finishTask(input,"Merhaba! Seni dinliyorum. Nasıl yardımcı olayım?");return true;}
        if(norm.matches("(?:adın ne|ismin ne|sen kimsin|kendini tanıt|adını söyle|ismini söyle)")){
            finishTask(input,"Ben "+assistantName+". Telefonunda yerel çalışan kişisel asistanınım.");return true;
        }
        java.util.function.Consumer<String> reply=result->finishTask(input,result);
        if(AlarmCommand.parse(command).kind!=AlarmCommand.Kind.NONE)return phone.handle(command,reply);
        return device.handle(command,reply)||phone.handle(command,reply)||assistant.handle(command,reply);
    }
    private String brandAnswer(String text,String input){
        // The model is an implementation detail, never the visible assistant identity.
        return text.replaceAll("(?iu)\\b(?:LK\\s*Qwen|Qwen(?:3(?:\\.5)?(?:[- ]?(?:2B|4B))?)?)(?:\\s+Q6_K)?\\b",java.util.regex.Matcher.quoteReplacement(assistantName));
    }
    private void sendMessage() {
        String input=prompt.getText().toString().trim();
        if(input.isEmpty()||busy)return;
        clearPendingInbox();
        if(input.length()>3000){ status.setText(R.string.message_too_long);return; }
        String addressed=removeAddress(input);
        boolean task=addressed.toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).startsWith("görev:");
        String direct=task?addressed.substring(addressed.indexOf(':')+1).trim():addressed;
        if(direct.isEmpty()){finishTask(input,"Dinliyorum. Ne yapmamı istersin?");prompt.setText("");return;}
        MessageCommand messageCommand=MessageCommand.parse(direct);
        if(messageCommand!=null){
            prompt.setText("");showPage(0);canceled=false;setBusy(true);
            messageTools.run(messageCommand,result->ui(()->{if(canceled){idle();return;}finishReport(input,result);}));
            return;
        }
        TaskIntent intent=TaskIntent.classify(direct);
        if(ActionRouter.isCompound(direct)&&!intent.openGmail){prompt.setText("");finishTask(input,"Şimdilik tek seferde bir telefon görevi çalıştırabiliyorum. İlk komutu tek başına söyler misin?");return;}
        if(directAction(input,direct)){prompt.setText("");return;}
        if(intent.kind==TaskIntent.Kind.DEVICE||(task&&!ActionRouter.isInformational(direct))){
            if(!model.isFile()){status.setText(R.string.plan_model_required);assistant.speak("Bu isteği planlayabilmem için önce yerel modeli seçmelisin.");return;}
            prompt.setText("");planTask(input,direct);return;
        }
        if(!model.isFile()){status.setText(R.string.chat_model_required);assistant.speak("Sohbet edebilmem için önce yerel modeli seçmelisin.");return;}
        final String memory=assistant.memoryContext();
        // Feed completed, non-private history to the actual upstream agent.
        JSONArray prior=conversationHistory();
        JSONArray window=new JSONArray();
        int start=prior.length(), budget=1800;
        for(int i=prior.length()-1;i>=0;i--){
            JSONObject item=prior.optJSONObject(i);if(item==null)break;
            int length=item.optString("content").length();
            if(length>budget)break;
            start=i;budget-=length;
        }
        while(start<prior.length()&&!"user".equals(prior.optJSONObject(start).optString("role")))start++;
        for(int i=start;i<prior.length();i++)window.put(prior.optJSONObject(i));
        final String snapshot=window.toString();
        try { history.put(message("user",input)); persist(); } catch(Exception e){return;}
        prompt.setText(""); render("");
        begin("Yerel asistan hazırlanıyor...",()->{
            try {
                ensureEngine();
                ui(()->status.setText(getString(R.string.chat_answering,assistantName)));
                JSONObject result=new UltronTransport(this::completeLocal).run(this,direct,snapshot,assistantName,memory,false);
                ensureNotCanceled();
                final String reply=brandAnswer(result.getString("content"),input);
                if(reply.trim().isEmpty())throw new IOException("Yerel ajan boş cevap verdi");
                ui(()->{try{history.put(message("assistant",reply));persist();}catch(Exception ignored){}render("");idle();assistant.speak(reply);});
            } catch(Exception e) { stopEngine();fail(e); }
        });
    }
    // This is the upstream OpenUltron tool-calling loop, not a JSON-only imitation.
    private void planTask(String original,String task){
        begin(assistantName+" görev planlıyor...",()->{
            try{
                ensureEngine();
                JSONObject result=new UltronTransport(this::completeLocal).run(this,task,"[]",assistantName,"",true);
                ensureNotCanceled();
                final String command=result.isNull("command")?"":result.optString("command","").trim();
                ui(()->{
                    if(canceled){idle();return;}
                    if(command.isEmpty()||!ActionRouter.allowed(command)||ActionRouter.isCompound(command)){
                        finishTask(original,"Bu isteği güvenilir bir telefon komutuna dönüştüremedim. Komutu biraz daha açık söyler misin?");return;
                    }
                    idle();
                    if(!ActionRouter.needsReview(command,task)){
                        if(!directAction(original,command))finishTask(original,"Bu araç kullanılamadı.");
                        return;
                    }
                    AlertDialog dialog=new AlertDialog.Builder(this).setTitle(assistantName+" · Komut ayrıntısı")
                        .setMessage("Anladığım komut:\n"+command+"\nBu doğru mu?")
                        .setNegativeButton("Vazgeç",(d,w)->finishTask(original,"Görev iptal edildi."))
                        .setPositiveButton("Çalıştır",(d,w)->{if(!directAction(original,command))finishTask(original,"Araç kullanılamadı.");}).create();
                    dialog.setOnCancelListener(d->finishTask(original,"Görev iptal edildi."));dialog.show();
                });
            }catch(Exception e){stopEngine();fail(e);}
        });
    }
    private String completeLocal(String body)throws Exception{
        ensureNotCanceled();
        HttpURLConnection c=local("/v1/chat/completions");active=c;
        try{
            c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()){out.write(body.getBytes(StandardCharsets.UTF_8));}
            if(c.getResponseCode()!=200)throw new IOException("Yerel motor HTTP "+c.getResponseCode());
            StringBuilder response=new StringBuilder();
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
                char[] buffer=new char[2048];int n;
                while((n=reader.read(buffer))!=-1){ensureNotCanceled();response.append(buffer,0,n);if(response.length()>262144)throw new IOException("Motor yanıtı çok uzun");}
            }
            ensureNotCanceled();return response.toString();
        }finally{active=null;c.disconnect();}
    }
    private void finishTask(String original,String result){
        if(closed)return;
        try{history.put(message("user",original));history.put(message("assistant",result));persist();}catch(Exception ignored){}
        render("");idle();assistant.speak(result);
    }
    private String readError(HttpURLConnection c) {
        try(InputStream in=c.getErrorStream()){if(in==null)return "";byte[] b=new byte[1024];int n=in.read(b);return n>0?new String(b,0,n,StandardCharsets.UTF_8):"";}catch(Exception e){return "";}
    }
    private HttpURLConnection local(String path)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL("http://127.0.0.1:"+port+path).openConnection(java.net.Proxy.NO_PROXY);
        c.setConnectTimeout(3000);c.setReadTimeout(180000);c.setRequestProperty("Authorization","Bearer "+key);return c;
    }
    private void ensureEngine()throws Exception {
        ensureNotCanceled();
        if(engine!=null&&engine.isAlive())return;
        boolean large=QUALITY_NAME.equals(installedModelName)||model.length()>3_000_000_000L;
        if(large){
            android.app.ActivityManager am=(android.app.ActivityManager)getSystemService(Context.ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mem=new android.app.ActivityManager.MemoryInfo();am.getMemoryInfo(mem);
            if(mem.totalMem<5_000_000_000L||mem.lowMemory)throw new IOException("Yüksek kalite modeli için telefonun belleği yetersiz. Diğer uygulamaları kapat veya dengeli modeli seç.");
        }
        try(ServerSocket socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
        key=UUID.randomUUID().toString()+UUID.randomUUID().toString();
        File binary=new File(getApplicationInfo().nativeLibraryDir,"liblkqwen.so");
        if(!binary.canExecute())throw new IOException("ARM64 motoru APK içinde bulunamadı");
        File log=new File(getCacheDir(),"engine.log");
        ProcessBuilder pb=new ProcessBuilder(binary.getAbsolutePath(),"-m",model.getAbsolutePath(),
            "--host","127.0.0.1","--port",Integer.toString(port),"--api-key",key,
            "--jinja","--alias","mehir-local","-c",large?"2048":"4096","-t","4","-tb","4","-ngl","0","-np","1","-b","128","-ub","64","--reasoning","off");
        pb.directory(getFilesDir());pb.redirectErrorStream(true);pb.redirectOutput(log);
        engine=pb.start();
        for(int i=0;i<240;i++){
            ensureNotCanceled();
            if(!engine.isAlive())throw new IOException("Motor açılamadı. "+tail(log));
            HttpURLConnection c=null;
            try { c=local("/health");c.setReadTimeout(1000);if(c.getResponseCode()==200)return; }
            catch(IOException ignored){}finally{if(c!=null)c.disconnect();}
            Thread.sleep(500);
        }
        throw new IOException("Model yükleme zaman aşımı. "+tail(log));
    }
    private String tail(File f){try(RandomAccessFile r=new RandomAccessFile(f,"r")){int n=(int)Math.min(r.length(),700);byte[] b=new byte[n];r.seek(r.length()-n);r.readFully(b);return new String(b,StandardCharsets.UTF_8);}catch(Exception e){return "";}}
    private synchronized void stopEngine(){Process p=engine;engine=null;if(p!=null)p.destroyForcibly();}
    private void cancel(){clearPendingInbox();canceled=true;if(assistant!=null)assistant.stopSpeech();if(gmail!=null)gmail.cancel();if(outlook!=null)outlook.cancel();InboxReaderService.cancel();HttpURLConnection c=active;if(c!=null)c.disconnect();stopEngine();}
    @Override protected void onResume(){super.onResume();activityResumed=true;VoiceBridge.attach(this::receiveVoice,this::updateVoiceState,()->{if(busy)cancel();if(assistant!=null)assistant.stopSpeech();});MehirNotificationListener.refresh();ReminderStore.restore(this);resumeReminderDraft();if(inboxWaitingSettings)resumeInboxRequest(0);
        if(!wakeRestoreAttempted&&!VoiceService.running&&VoiceLifecyclePolicy.restore(getPreferences(0).getBoolean("wake_enabled",false),hasPermission(android.Manifest.permission.RECORD_AUDIO),getPreferences(0).getBoolean("neural_terms_seen",false))){
            wakeRestoreAttempted=true;
            try{VoiceService.request(this,VoiceService.START);}catch(RuntimeException ex){updateVoiceState("Android mikrofon hizmetini yeniden başlatamadı.");}
        }
        if(!busy&&!setupShown&&!getPreferences(0).getBoolean("setup6_seen",false)){setupShown=true;getPreferences(0).edit().putBoolean("setup6_seen",true).apply();new AlertDialog.Builder(this).setTitle(assistantName+" · İlk kurulum").setMessage("Mikrofon, rehber ve diğer telefon erişimlerini isteğine göre tek seferde yapılandır. Uyandırma motorunu istersen ayrıca aç.").setNegativeButton("Daha sonra",null).setPositiveButton("Ayarla",(d,w)->setupPermissions()).show();}
        else if(!busy&&!getPreferences(0).getBoolean("neural_terms_seen",false)&&!setupShown){setupShown=true;voiceLicense(null);}}
    @Override protected void onPause(){activityResumed=false;VoiceBridge.detach();super.onPause();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(!busy)showPage(0);}
    @Override protected void onStop(){super.onStop();if(!busy)stopEngine();}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW&&!busy)stopEngine();}
    @Override protected void onDestroy(){closed=true;VoiceBridge.busy=false;if(assistant!=null)assistant.close();cancel();worker.shutdownNow();super.onDestroy();}
}


