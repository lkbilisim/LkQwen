package com.lodoskent.lkqwen;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.widget.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String MODEL_URL = "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/87e547fc268695ff509f27665c7002e98ed078bc/Qwen3.5-2B-Q6_K.gguf";
    private static final String SHA = "b808caa9b332f272b3ac26601afe13a72aa678f476ffff1a31be91e120ef8600";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final JSONArray history = new JSONArray();
    private volatile boolean canceled, closed;
    private volatile Process engine;
    private volatile HttpURLConnection active;
    private int port;
    private String key;
    private File model;
    private static final String MODEL_NAME = "Qwen3.5 2B Q6_K";
    private volatile String installedModelName;
    private TextView status, transcript;
    private EditText prompt;
    private ScrollView scroll;
    private Button download, importModel, send, stop, clear, mic, voice, doc;
    private MobileAssistant assistant;
    private boolean busy;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        // A new file avoids accidentally starting the legacy Q4 model after an update.
        model = new File(getFilesDir(), "model-q6-v1.gguf");
        installedModelName = getPreferences(0).getString("installedModelNameQ6", "GGUF modeli");
        getWindow().setStatusBarColor(0xff10221d);
        getWindow().setNavigationBarColor(0xff10221d);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(8));
        root.setBackgroundColor(0xff10221d);
        TextView title = new TextView(this);
        title.setText("LK Qwen • Asistan");
        title.setTextSize(28);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(0xff40d695);
        root.addView(title);
        status = new TextView(this);
        status.setTextColor(0xffc8d8cf);
        status.setPadding(0,dp(6),0,dp(6));
        root.addView(status);
        LinearLayout tools = new LinearLayout(this);
        download = button("Q6 indir");
        importModel = button("GGUF seç");
        clear = button("Temizle");
        tools.addView(download,new LinearLayout.LayoutParams(0,-2,1));
        tools.addView(importModel,new LinearLayout.LayoutParams(0,-2,1));
        tools.addView(clear,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(tools);
        LinearLayout assistantTools=new LinearLayout(this);
        mic=button("Mikrofon");
        voice=button("Ses: kapalı");
        doc=button("Metin dosyası");
        assistantTools.addView(mic,new LinearLayout.LayoutParams(0,-2,1));
        assistantTools.addView(voice,new LinearLayout.LayoutParams(0,-2,1));
        assistantTools.addView(doc,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(assistantTools);
        Button help=button("Asistan araçları");
        root.addView(help);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        transcript = new TextView(this);
        transcript.setTextSize(16);
        transcript.setTextColor(Color.WHITE);
        transcript.setTextIsSelectable(true);
        transcript.setPadding(dp(8),dp(12),dp(8),dp(12));
        scroll.addView(transcript);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        prompt = new EditText(this);
        prompt.setHint("Mesajını yaz...");
        prompt.setTextColor(Color.WHITE);
        prompt.setHintTextColor(0xffa9bdb3);
        prompt.setMaxLines(5);
        root.addView(prompt);
        LinearLayout actions = new LinearLayout(this);
        send = button("Gönder");
        stop = button("Durdur");
        actions.addView(send,new LinearLayout.LayoutParams(0,-2,2));
        actions.addView(stop,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions);
        setContentView(root);
        assistant=new MobileAssistant(this, message->status.setText(message));
        updateVoiceButton();
        mic.setOnClickListener(v -> startMic());
        voice.setOnClickListener(v -> {assistant.toggleSpeech();updateVoiceButton();});
        doc.setOnClickListener(v -> {
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("text/*").addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i,8);
        });
        help.setOnClickListener(v -> assistant.handle("yardım", message->
            new AlertDialog.Builder(this).setTitle("LK Qwen araçları").setMessage(message).setPositiveButton("Tamam",null).show()));
        try {
            JSONArray old = new JSONArray(getPreferences(0).getString("history","[]"));
            for(int i=0;i<old.length();i++) history.put(old.getJSONObject(i));
        } catch(Exception ignored) {}
        render("");
        idle();
        download.setOnClickListener(v -> new AlertDialog.Builder(this)
            .setTitle(MODEL_NAME).setMessage("Yaklaşık 1,57 GB Q6_K model internetten bir kez indirilir ve SHA-256 ile doğrulanır. Wi-Fi önerilir. Mevcut etkin model varsa değiştirilir.")
            .setNegativeButton("Vazgeç",null).setPositiveButton("İndir",(d,w)-> startDownload()).show());
        importModel.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i,7);
        });
        clear.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Sohbeti sil?")
            .setNegativeButton("Vazgeç",null).setPositiveButton("Sil",(d,w)->{
                while(history.length()>0) history.remove(history.length()-1);
                persist(); render("");
            }).show());
        send.setOnClickListener(v -> sendMessage());
        stop.setOnClickListener(v -> { cancel(); status.setText("Durduruluyor..."); });
    }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private Button button(String text) { Button b=new Button(this); b.setText(text); b.setAllCaps(false); return b; }
    private void updateVoiceButton(){voice.setText(assistant.speechEnabled()?"Ses: açık":"Ses: kapalı");}
    private void startMic(){
        if(busy)return;
        assistant.listen(text->{prompt.setText(text);prompt.setSelection(prompt.length());});
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==MobileAssistant.MIC_REQUEST){
            if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)startMic();
            else status.setText("Mikrofon izni verilmedi. Yazılı sohbet kullanılabilir.");
        }
    }
    private void setBusy(boolean value) {
        busy=value; send.setEnabled(!value);
        download.setEnabled(!value); importModel.setEnabled(!value); clear.setEnabled(!value); stop.setEnabled(value);
        mic.setEnabled(!value); voice.setEnabled(!value); doc.setEnabled(!value);
        if(value)assistant.stopListening();
    }
    private void idle() { setBusy(false); status.setText(model.isFile()?installedModelName+" • Yerel asistan":"Model yok • Araçlar kullanılabilir; sohbet için Q6 indir"); }
    private void ui(Runnable r) { runOnUiThread(()->{ if(!closed) r.run(); }); }
    private void begin(String text,Runnable action) { canceled=false; setBusy(true); status.setText(text); worker.execute(action); }
    private void fail(Exception e) { ui(()->{idle(); if(!canceled) status.setText("Hata: "+e.getMessage()); else status.setText("İşlem durduruldu.");}); }
    private void persist() { while(history.length()>100)history.remove(0); getPreferences(0).edit().putString("history",history.toString()).apply(); }
    private JSONObject message(String role,String content) throws JSONException { return new JSONObject().put("role",role).put("content",content); }
    private void render(String partial) {
        StringBuilder out=new StringBuilder();
        for(int i=0;i<history.length();i++) {
            JSONObject m=history.optJSONObject(i);
            if(m!=null) out.append("user".equals(m.optString("role"))?"Sen\n":"LK Qwen\n").append(m.optString("content")).append("\n\n");
        }
        if(!partial.isEmpty()) out.append("LK Qwen\n").append(partial);
        if(out.length()==0) out.append("Merhaba! Yerel asistan araçlarını model olmadan da kullanabilirsin. Sohbet için Qwen3.5 2B Q6_K modelini indir.");
        transcript.setText(out.toString()); scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
    }
    private void ensureNotCanceled() throws IOException { if(canceled||closed) throw new IOException("Durduruldu"); }
    private void startDownload() {
        begin("Q6_K model indiriliyor...",()->{
            try {
                stopEngine();
                HttpURLConnection c=(HttpURLConnection)new URL(MODEL_URL).openConnection();
                active=c; c.setConnectTimeout(20000); c.setReadTimeout(30000);
                if(c.getResponseCode()!=200) throw new IOException("HTTP "+c.getResponseCode());
                try(InputStream in=c.getInputStream()) { install(in,c.getContentLengthLong(),SHA); }
                ui(()->idle());
            } catch(Exception e) { fail(e); }
            finally { HttpURLConnection c=active; active=null; if(c!=null)c.disconnect(); }
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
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
                    ui(()->{idle();prompt.setText("Aşağıdaki metni özetle:\n\n"+excerpt);prompt.setSelection(prompt.length());
                        status.setText(truncated?"Dosyanın ilk 2000 karakteri hazır. Gönder'e basın.":"Metin hazır. Kontrol edip Gönder'e basın.");});
                }catch(Exception e){fail(e);}
            });
            return;
        }
        if(request!=7)return;
        begin("GGUF kopyalanıyor...",()->{
            try { stopEngine(); try(InputStream in=getContentResolver().openInputStream(uri)) {
                if(in==null) throw new IOException("Dosya açılamadı");
                install(in,-1,null);
            } ui(()->idle()); } catch(Exception e) { fail(e); }
        });
    }
    private void install(InputStream in,long length,String expected) throws Exception {
        File temp=new File(getFilesDir(),"model.part");
        try {
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            long total=0,last=0; byte[] b=new byte[1024*1024];
            try(FileOutputStream out=new FileOutputStream(temp)) {
                int n; while((n=in.read(b))!=-1) {
                    ensureNotCanceled(); out.write(b,0,n); digest.update(b,0,n); total+=n;
                    if(total-last>8*1024*1024) {
                        last=total; final long mb=total/1000000;
                        final String t=length>0?mb+" / "+length/1000000+" MB":mb+" MB";
                        ui(()->status.setText("Model: "+t));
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
            if(expected!=null && !expected.equals(hex.toString()))throw new IOException("SHA-256 doğrulaması başarısız");
            if(!temp.renameTo(model))throw new IOException("Model kaydedilemedi");
            installedModelName=SHA.equals(hex.toString())?MODEL_NAME:"İçe aktarılan GGUF";
            getPreferences(0).edit().putString("installedModelNameQ6",installedModelName).apply();
        } finally { if(temp.exists())temp.delete(); }
    }
    private void sendMessage() {
        String input=prompt.getText().toString().trim();
        if(input.isEmpty()||busy)return;
        assistant.stopListening();
        if(input.length()>3000){ status.setText("Mesaj çok uzun (en fazla 3000 karakter).");return; }
        if(input.toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).startsWith("görev:")){
            if(!model.isFile()){status.setText("Görev planlamak için önce Qwen3.5 2B Q6_K modelini indirin.");return;}
            String task=input.substring(input.indexOf(':')+1).trim();
            if(task.isEmpty()){status.setText("Görev açıklaması yazın.");return;}
            prompt.setText("");planTask(input,task);return;
        }
        if(assistant.handle(input,result->{
            if(closed)return;
            try{history.put(message("user",input));history.put(message("assistant",result));persist();}catch(Exception ignored){}
            render("");idle();assistant.speak(result);
        })){prompt.setText("");return;}
        if(!model.isFile()){status.setText("Sohbet için önce Qwen3.5 2B Q6_K modelini indirin.");return;}
        final String memory=assistant.memoryContext();
        try { history.put(message("user",input)); persist(); } catch(Exception e){return;}
        prompt.setText(""); render("");
        String snapshot=history.toString();
        begin("Yerel motor hazırlanıyor...",()->{
            StringBuilder answer=new StringBuilder();
            try {
                ensureEngine();
                ui(()->status.setText("Qwen cevap üretiyor..."));
                JSONArray h=new JSONArray(snapshot), messages=new JSONArray();
                messages.put(message("system","Sen LK Qwen, LK Bilişim'in yerel telefon asistanısın. Kullanıcının dilinde açık ve kısa cevap ver. Bilmediğin şeyi uydurma; telefon işlemlerini yapmış gibi konuşma. Araçlar yalnızca kullanıcının açık komutuyla uygulama üzerinden çalışır."+(memory.isEmpty()?"":"\nKullanıcının kaydettiği notlar (bilgi bağlamı):\n"+memory)));
                int start=h.length()-1, budget=2400;
                for(int i=h.length()-1;i>=0;i--){
                    int len=h.getJSONObject(i).optString("content").length();
                    if(i!=h.length()-1 && len>budget)break;
                    start=i; budget-=len;
                }
                while(start<h.length()-1 && !"user".equals(h.getJSONObject(start).optString("role")))start++;
                for(int i=start;i<h.length();i++)messages.put(h.getJSONObject(i));
                JSONObject body=new JSONObject().put("messages",messages).put("stream",true).put("max_tokens",384).put("temperature",0.7).put("top_p",0.9);
                HttpURLConnection c=local("/v1/chat/completions"); active=c;
                c.setRequestMethod("POST"); c.setDoOutput(true); c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
                if(c.getResponseCode()!=200)throw new IOException("Motor HTTP "+c.getResponseCode()+": "+readError(c));
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
                    String line; long lastRender=0; while((line=reader.readLine())!=null){
                        ensureNotCanceled(); if(!line.startsWith("data:"))continue;
                        String payload=line.substring(5).trim(); if("[DONE]".equals(payload))break;
                        JSONArray choices=new JSONObject(payload).optJSONArray("choices");
                        if(choices==null||choices.length()==0)continue;
                        JSONObject delta=choices.getJSONObject(0).optJSONObject("delta");
                        if(delta!=null && !delta.isNull("content")){
                            answer.append(delta.optString("content",""));
                            long now=android.os.SystemClock.uptimeMillis();
                            if(now-lastRender>=100){lastRender=now;final String s=answer.toString();ui(()->render(s));}
                        }
                    }
                }
                ensureNotCanceled();
                if(answer.length()==0)throw new IOException("Model boş cevap verdi");
                final String s=answer.toString();
                ui(()->{try{history.put(message("assistant",s));persist();}catch(Exception ignored){} render("");idle();assistant.speak(s);});
            } catch(Exception e) {
                stopEngine();
                final String s=answer.toString();ui(()->{if(!s.isEmpty()){try{history.put(message("assistant",s+" [yarım kaldı]"));persist();}catch(Exception ignored){}}render("");});
                fail(e);
            } finally { HttpURLConnection c=active;active=null;if(c!=null)c.disconnect(); }
        });
    }
    // An opt-in Qwen router, separate from chat. It can propose only a native tool command.
    private void planTask(String original,String task){
        begin("Qwen görev planlıyor...",()->{
            try{
                ensureEngine();
                JSONArray messages=new JSONArray();
                messages.put(message("system","Kullanıcı isteğini tek bir izinli telefon komutuna dönüştür. Yalnız JSON nesnesi döndür: {\"command\":\"komut\"}. İzinli biçimler: telefon durumu; saat kaç; uygulama aç: UYGULAMA; ayarlar aç; wi-fi ayarları; bluetooth ayarları; web ara: KONU; N dakika zamanlayıcı; hatırla: BİLGİ; notlarım. Desteklenmiyorsa {\"command\":\"\"}. Başka işlem, kod veya açıklama üretme."));
                messages.put(message("user",task));
                JSONObject body=new JSONObject().put("messages",messages).put("stream",false)
                    .put("max_tokens",120).put("temperature",0.1)
                    .put("response_format",new JSONObject().put("type","json_object"));
                HttpURLConnection c=local("/v1/chat/completions");active=c;
                c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes(StandardCharsets.UTF_8));}
                if(c.getResponseCode()!=200)throw new IOException("Planlama HTTP "+c.getResponseCode()+": "+readError(c));
                StringBuilder reply=new StringBuilder();
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(c.getInputStream(),StandardCharsets.UTF_8))){
                    char[] buffer=new char[1024];int n;
                    while((n=reader.read(buffer))!=-1){ensureNotCanceled();reply.append(buffer,0,n);if(reply.length()>65536)throw new IOException("Plan yanıtı çok uzun");}
                }
                ensureNotCanceled();
                String json=new JSONObject(reply.toString()).getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content");
                final String command=new JSONObject(json).optString("command","").trim();
                ui(()->{
                    if(canceled){idle();return;}
                    if(command.isEmpty()||command.length()>550||command.contains("\n")||!allowedPlannedCommand(command)){
                        finishTask(original,"Bu görev için desteklenen bir telefon aracı bulunamadı. 'yardım' yazarak araçları görebilirsin.");return;
                    }
                    AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Qwen görev önerisi")
                            .setMessage("Önerilen araç komutu:\n"+command+"\nÇalıştırılsın mı?")
                            .setNegativeButton("Vazgeç",(d,w)->finishTask(original,"Görev iptal edildi."))
                            .setPositiveButton("Onayla",(d,w)->{
                                if(!assistant.handle(command,result->finishTask(original,result)))
                                    finishTask(original,"Önerilen araç desteklenmiyor.");
                            }).create();
                    dialog.setOnCancelListener(d->finishTask(original,"Görev iptal edildi."));
                    dialog.show();
                });
            }catch(Exception e){stopEngine();fail(e);}
            finally{HttpURLConnection c=active;active=null;if(c!=null)c.disconnect();}
        });
    }
    private boolean allowedPlannedCommand(String command){
        String s=command.toLowerCase(java.util.Locale.forLanguageTag("tr-TR")).trim();
        return s.equals("telefon durumu")||s.equals("saat kaç")||s.equals("ayarlar aç")||
            s.equals("wi-fi ayarları")||s.equals("bluetooth ayarları")||s.equals("notlarım")||
            s.startsWith("uygulama aç:")||s.startsWith("web ara:")||s.startsWith("hatırla:")||
            s.matches("\\d{1,3}\\s*dakika\\s*zamanlayıcı( kur)?");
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
        try(ServerSocket socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=socket.getLocalPort();}
        key=UUID.randomUUID().toString()+UUID.randomUUID().toString();
        File binary=new File(getApplicationInfo().nativeLibraryDir,"liblkqwen.so");
        if(!binary.canExecute())throw new IOException("ARM64 motoru APK içinde bulunamadı");
        File log=new File(getCacheDir(),"engine.log");
        ProcessBuilder pb=new ProcessBuilder(binary.getAbsolutePath(),"-m",model.getAbsolutePath(),
            "--host","127.0.0.1","--port",Integer.toString(port),"--api-key",key,
            "-c","2048","-t","4","-tb","4","-ngl","0","-np","1","-b","128","-ub","64","--reasoning-budget","0","--chat-template-kwargs","{\"enable_thinking\":false}");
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
    private void cancel(){canceled=true;HttpURLConnection c=active;if(c!=null)c.disconnect();stopEngine();}
    @Override protected void onStop(){super.onStop();if(assistant!=null)assistant.stopListening();if(!busy)stopEngine();}
    @Override protected void onDestroy(){closed=true;if(assistant!=null)assistant.close();cancel();worker.shutdownNow();super.onDestroy();}
}
