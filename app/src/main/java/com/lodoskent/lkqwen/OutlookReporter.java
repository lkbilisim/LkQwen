package com.lodoskent.lkqwen;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import org.json.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Real Microsoft Graph delegated Mail.Read, using a user-provisioned public client ID.
 * Account password stays in Microsoft's browser; only encrypted refresh credentials on device. */
final class OutlookReporter {
    private static final String AUTH="https://login.microsoftonline.com/common/oauth2/v2.0/";
    static final String LOGIN="https://microsoft.com/devicelogin";
    private static final String SCOPE="https://graph.microsoft.com/Mail.Read offline_access";
    private static final String ALIAS="mehir.outlook.refresh.v1";
    private final SharedPreferences prefs;
    private volatile boolean canceled;
    private volatile HttpURLConnection active;
    OutlookReporter(Context c){prefs=c.getSharedPreferences("outlook_reporter",Context.MODE_PRIVATE);}
    boolean configured(){return !prefs.getString("client","").isEmpty()&&!prefs.getString("refresh","").isEmpty();}
    String client(){return prefs.getString("client","");}
    void cancel(){canceled=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
    private void check()throws IOException{if(canceled||Thread.currentThread().isInterrupted())throw new IOException("İşlem iptal edildi.");}
    private SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(ALIAS))return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return g.generateKey();
    }
    private void save(String client,String refresh)throws Exception{
        if(refresh.isEmpty())throw new IOException("Microsoft kalıcı bağlantı izni vermedi.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] raw=refresh.getBytes(StandardCharsets.UTF_8),encrypted;
        try{encrypted=c.doFinal(raw);}finally{Arrays.fill(raw,(byte)0);}
        if(!prefs.edit().putString("client",client).putString("refresh",Base64.encodeToString(encrypted,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).commit())throw new IOException("Outlook bağlantısı kaydedilemedi.");
    }
    private String refresh()throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.DEFAULT)));
        byte[] plain=c.doFinal(Base64.decode(prefs.getString("refresh",""),Base64.DEFAULT));
        try{return new String(plain,StandardCharsets.UTF_8);}finally{Arrays.fill(plain,(byte)0);}
    }
    void disconnect()throws Exception{
        cancel();if(!prefs.edit().clear().commit())throw new IOException("Yerel bağlantı silinemedi.");
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(ALIAS))ks.deleteEntry(ALIAS);
    }
    static class DeviceCode{
        final String client,code,userCode;
        final int interval,expires;
        DeviceCode(String c,JSONObject json)throws JSONException{
            client=c;code=json.getString("device_code");userCode=json.getString("user_code");
            interval=Math.max(5,json.optInt("interval",5));expires=Math.min(900,json.optInt("expires_in",900));
        }
    }
    private static String form(String... pairs)throws Exception{
        StringBuilder b=new StringBuilder();for(int i=0;i<pairs.length;i+=2){if(i>0)b.append('&');b.append(URLEncoder.encode(pairs[i],"UTF-8")).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));}return b.toString();
    }
    private JSONObject request(String address,String data,String bearer)throws Exception{
        check();URL url=new URL(address);
        if(!"https".equals(url.getProtocol())||url.getUserInfo()!=null||url.getPort()!=-1||
            !(bearer==null?"login.microsoftonline.com".equals(url.getHost()):"graph.microsoft.com".equals(url.getHost())))throw new IOException("Bağlantı adresi doğrulanamadı.");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();active=c;
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(18000);
        c.setRequestProperty("Accept","application/json");
        if(bearer!=null){c.setRequestProperty("Authorization","Bearer "+bearer);c.setRequestProperty("Prefer","outlook.body-content-type=\"text\"");}
        if(data!=null){c.setRequestMethod("POST");c.setDoOutput(true);c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");}
        try{
            if(data!=null)try(OutputStream out=c.getOutputStream()){out.write(data.getBytes(StandardCharsets.UTF_8));}
            int status=c.getResponseCode();InputStream in=(status>=200&&status<300)?c.getInputStream():c.getErrorStream();
            if(in==null)throw new IOException("Microsoft hizmeti yanıt vermedi.");
            StringBuilder result=new StringBuilder();
            try(Reader r=new InputStreamReader(in,StandardCharsets.UTF_8)){char[] buf=new char[4096];int n;while((n=r.read(buf))!=-1){check();result.append(buf,0,n);if(result.length()>1200000)throw new IOException("Microsoft yanıtı rapor sınırını aştı.");}}
            JSONObject json=new JSONObject(result.toString());if(status>=300&&bearer!=null)throw new IOException("Outlook posta kutusu erişimi başarısız (HTTP "+status+").");
            return json;
        }finally{active=null;c.disconnect();}
    }
    DeviceCode start(String client)throws Exception{
        canceled=false;String id=client.trim();UUID.fromString(id);
        JSONObject data=request(AUTH+"devicecode",form("client_id",id,"scope",SCOPE),null);
        if(!data.has("device_code"))throw new IOException("Microsoft uygulama kimliğini kabul etmedi. Public client ve Mail.Read ayarlarını kontrol et.");
        return new DeviceCode(id,data);
    }
    void connect(DeviceCode dc)throws Exception{
        long end=android.os.SystemClock.elapsedRealtime()+dc.expires*1000L;int interval=dc.interval;
        while(android.os.SystemClock.elapsedRealtime()<end){
            Thread.sleep(interval*1000L);check();
            JSONObject j=request(AUTH+"token",form("grant_type","urn:ietf:params:oauth:grant-type:device_code","client_id",dc.client,"device_code",dc.code),null);
            if(j.has("access_token")){save(dc.client,j.optString("refresh_token",""));return;}
            String error=j.optString("error");
            if("authorization_pending".equals(error))continue;
            if("slow_down".equals(error)){interval+=5;continue;}
            throw new IOException("Microsoft yetkilendirmesi tamamlanmadı.");
        }
        throw new IOException("Microsoft oturum kodunun süresi doldu.");
    }
    private String token()throws Exception{
        String client=client(),old=refresh();
        JSONObject j=request(AUTH+"token",form("client_id",client,"grant_type","refresh_token","refresh_token",old,"scope",SCOPE),null);
        if(!j.has("access_token"))throw new IOException("Outlook yeniden yetkilendirme istiyor.");
        String update=j.optString("refresh_token","");if(!update.isEmpty())save(client,update);
        return j.getString("access_token");
    }
    private static String clip(String value,int n){String s=value.replaceAll("[\\p{Cntrl}]"," ").replaceAll("\\s+"," ").trim();return s.length()>n?s.substring(0,n)+"…":s;}
    String fetch(boolean important)throws Exception{
        if(!configured())throw new IOException("Outlook bağlantısı yok.");
        canceled=false;String token=token();
        String next="https://graph.microsoft.com/v1.0/me/mailFolders/inbox/messages?"+form("$filter","isRead eq false","$select","id,subject,from,receivedDateTime,bodyPreview,body,importance,isRead","$top","15");
        List<JSONObject> rows=new ArrayList<>();int pages=0;
        while(!next.isEmpty()&&pages<3){
            check();JSONObject j=request(next,null,token);JSONArray items=j.getJSONArray("value");
            for(int i=0;i<items.length();i++){JSONObject m=items.getJSONObject(i);if(m.has("isRead")&&!m.getBoolean("isRead"))rows.add(m);}
            next=j.optString("@odata.nextLink","");pages++;
        }
        rows.sort((a,b)->{if(important){int p=Boolean.compare("high".equals(b.optString("importance")),"high".equals(a.optString("importance")));if(p!=0)return p;}return b.optString("receivedDateTime").compareTo(a.optString("receivedDateTime"));});
        StringBuilder report=new StringBuilder("Outlook • Gerçek okunmamış gelen kutusu\n");
        report.append(rows.size()).append(" okunmamış ileti doğrulandı");
        if(!next.isEmpty())report.append(" (ilk ").append(pages).append(" sayfa; devamı taranmadı)");
        report.append(". Salt okunur; ileti metinleri rapor sınırına göre kısaltılabilir.\n");
        DateTimeFormatter fmt=DateTimeFormatter.ofPattern("d MMMM uuuu HH:mm",Locale.forLanguageTag("tr-TR"));
        for(int i=0;i<Math.min(rows.size(),8);i++){
            JSONObject m=rows.get(i),from=m.optJSONObject("from"),address=from==null?null:from.optJSONObject("emailAddress");
            String sender=address==null?"Gönderen bilinmiyor":clip(address.optString("name")+" "+address.optString("address"),150);
            String date=m.optString("receivedDateTime");try{date=Instant.parse(date).atZone(ZoneId.systemDefault()).format(fmt);}catch(DateTimeException ignored){}
            JSONObject body=m.optJSONObject("body");String text=body==null||!"text".equalsIgnoreCase(body.optString("contentType"))?m.optString("bodyPreview"):body.optString("content");
            report.append("\n").append(i+1).append(". ").append(clip(m.optString("subject","Konusuz"),160)).append("\n").append(sender).append(" • ").append(date.isEmpty()?"Zaman bilinmiyor":date);
            if("high".equals(m.optString("importance")))report.append(" [Yüksek önem]");
            if(!InboxEvidence.sensitive(text))report.append("\n").append(clip(text,1200));
        }
        return report.toString();
    }
}
