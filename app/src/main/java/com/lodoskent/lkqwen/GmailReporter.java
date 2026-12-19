package com.lodoskent.lkqwen;

import android.app.Activity;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.text.Html;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.mail.*;
import javax.mail.internet.InternetAddress;
import com.sun.mail.imap.IMAPFolder;

/** Gmail report only: IMAPS, strict TLS, mailbox opened READ_ONLY, no SMTP or mailbox mutations. */
final class GmailReporter {
    private static final String KEY_ALIAS="lkqwen.gmail.local.v1";
    private static final Locale TR=Locale.forLanguageTag("tr-TR");
    private final SharedPreferences prefs;
    private volatile Store activeStore;
    private final AtomicBoolean cancelled=new AtomicBoolean(false);
    GmailReporter(Activity activity){prefs=activity.getSharedPreferences("gmail_reporter",Activity.MODE_PRIVATE);}
    boolean configured(){return !prefs.getString("account","").isEmpty()&&!prefs.getString("encrypted","").isEmpty();}
    String account(){return prefs.getString("account","");}
    private SecretKey key()throws Exception{
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(ks.containsAlias(KEY_ALIAS))return (SecretKey)ks.getKey(KEY_ALIAS,null);
        KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return g.generateKey();
    }
    void configure(String account,String appPassword)throws Exception{
        String email=account.trim();String password=appPassword.replaceAll("\\s+","");
        if(!email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))throw new IllegalArgumentException("Geçerli Gmail adresi yazın.");
        if(!password.matches("[A-Za-z0-9]{16}"))throw new IllegalArgumentException("Google'ın oluşturduğu 16 karakterli uygulama şifresi gerekir; normal hesap şifreni yazma.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] plaintext=password.getBytes(StandardCharsets.UTF_8);
        byte[] encrypted;
        try{encrypted=c.doFinal(plaintext);}finally{Arrays.fill(plaintext,(byte)0);}
        if(!prefs.edit().putString("account",email)
            .putString("encrypted",Base64.encodeToString(encrypted,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(c.getIV(),Base64.NO_WRAP)).commit())
            throw new IOException("Bağlantı bilgileri kaydedilemedi.");
    }
    private String password()throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(prefs.getString("iv",""),Base64.DEFAULT)));
        byte[] b=c.doFinal(Base64.decode(prefs.getString("encrypted",""),Base64.DEFAULT));
        try{return new String(b,StandardCharsets.UTF_8);}finally{Arrays.fill(b,(byte)0);}
    }
    void disconnect()throws Exception{
        boolean stored=prefs.edit().clear().commit();
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(KEY_ALIAS))ks.deleteEntry(KEY_ALIAS);
        if(!stored)throw new IOException("Bağlantı kaydının temizlendiği doğrulanamadı.");
    }
    void cancel(){
        cancelled.set(true);
        // Never block the UI trying to close an IMAP socket.
        Store s=activeStore;if(s!=null)new Thread(()->{try{s.close();}catch(Exception ignored){}},"gmail-close").start();
    }
    private void check()throws IOException{if(cancelled.get()||Thread.currentThread().isInterrupted())throw new IOException("Rapor iptal edildi.");}
    static final class Report{
        final String display,context;
        Report(String display,String context){this.display=display;this.context=context;}
    }
    private static class Entry{
        String sender,subject,date,excerpt;boolean unread;
    }
    private String clipped(String value,int limit){
        if(value==null)return "";String s=value.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]"," ").replaceAll("\\s+"," ").trim();
        return s.length()>limit?s.substring(0,limit)+"…":s;
    }
    private String sender(Message m)throws MessagingException{
        Address[] from=m.getFrom();if(from==null||from.length==0)return "Gönderen yok";
        Address a=from[0];
        if(a instanceof InternetAddress){InternetAddress ia=(InternetAddress)a;String name=ia.getPersonal();return clipped((name==null||name.isEmpty()?ia.getAddress():name+" <"+ia.getAddress()+">"),95);}
        return clipped(a.toString(),95);
    }
    private String textPart(Part p,int depth)throws Exception{
        check();if(depth>3)return "";
        String disposition=p.getDisposition();if(Part.ATTACHMENT.equalsIgnoreCase(disposition)||p.getFileName()!=null)return "";
        if(p.isMimeType("text/plain")||p.isMimeType("text/html")){
            try(InputStream in=p.getInputStream()){
                byte[] b=new byte[1536];int n=0,r;
                while(n<b.length&&(r=in.read(b,n,b.length-n))!=-1){check();n+=r;}
                java.nio.charset.Charset charset=StandardCharsets.UTF_8;
                try{String name=new javax.mail.internet.ContentType(p.getContentType()).getParameter("charset");if(name!=null)charset=java.nio.charset.Charset.forName(javax.mail.internet.MimeUtility.javaCharset(name));}catch(Exception ignored){}
                String data=new String(b,0,n,charset);
                if(p.isMimeType("text/html"))data=Html.fromHtml(data,Html.FROM_HTML_MODE_LEGACY).toString();
                return clipped(data,240);
            }
        }
        if(p.isMimeType("multipart/*")){
            Object content=p.getContent();if(!(content instanceof Multipart))return "";
            Multipart multi=(Multipart)content;int limit=Math.min(multi.getCount(),8);
            // Prefer plain text; attachments and embedded message content are never used.
            for(int i=0;i<limit;i++){BodyPart b=multi.getBodyPart(i);if(b.isMimeType("text/plain")){String v=textPart(b,depth+1);if(!v.isEmpty())return v;}}
            for(int i=0;i<limit;i++){String v=textPart(multi.getBodyPart(i),depth+1);if(!v.isEmpty())return v;}
        }
        return "";
    }
    private Folder importantFolder(Store store)throws MessagingException{
        for(Folder f:store.getDefaultFolder().list("*")){
            if(f instanceof IMAPFolder){for(String attr:((IMAPFolder)f).getAttributes())if("\\Important".equalsIgnoreCase(attr))return f;}
        }
        for(String name:new String[]{"[Gmail]/Important","[Google Mail]/Important","[Gmail]/Önemli"}){
            Folder f=store.getFolder(name);if(f.exists())return f;
        }
        return null;
    }
    Report fetch()throws Exception{
        if(!configured())throw new IOException("Önce Ayarlar > Gmail bağlantısı bölümünü tamamla.");
        cancelled.set(false);
        Properties p=new Properties();
        p.setProperty("mail.store.protocol","imaps");
        p.setProperty("mail.imaps.host","imap.gmail.com");
        p.setProperty("mail.imaps.port","993");
        p.setProperty("mail.imaps.ssl.enable","true");
        p.setProperty("mail.imaps.ssl.checkserveridentity","true");
        p.setProperty("mail.imaps.connectiontimeout","12000");
        p.setProperty("mail.imaps.timeout","16000");
        p.setProperty("mail.imaps.writetimeout","12000");
        p.setProperty("mail.imaps.peek","true");p.setProperty("mail.imaps.partialfetch","true");
        p.setProperty("mail.imaps.fetchsize","4096");
        Session session=Session.getInstance(p);session.setDebug(false);
        Store store=session.getStore("imaps");activeStore=store;Folder folder=null;
        try{
            store.connect("imap.gmail.com",993,account(),password());check();
            folder=importantFolder(store);check();
            if(folder==null)throw new IOException("Gmail Önemli etiket klasörü bulunamadı. Gmail'deki Önemli etiketinin IMAP'te gösterildiğini kontrol et.");
            folder.open(Folder.READ_ONLY);check();
            int total=folder.getMessageCount();
            if(total<=0)return new Report("Gmail Önemli klasöründe ileti bulunamadı.","");
            // Bound bandwidth and report scope. Select unread messages ahead of read ones in the latest 30.
            Message[] mail=folder.getMessages(Math.max(1,total-29),total);
            FetchProfile fp=new FetchProfile();fp.add(FetchProfile.Item.ENVELOPE);fp.add(FetchProfile.Item.FLAGS);folder.fetch(mail,fp);
            List<Message> ordered=new ArrayList<>();
            for(int i=mail.length-1;i>=0;i--)if(!mail[i].isSet(Flags.Flag.SEEN))ordered.add(mail[i]);
            for(int i=mail.length-1;i>=0;i--)if(mail[i].isSet(Flags.Flag.SEEN))ordered.add(mail[i]);
            List<Entry> entries=new ArrayList<>();
            for(int i=0;i<Math.min(6,ordered.size());i++){
                check();Message m=ordered.get(i);Entry e=new Entry();e.sender=sender(m);
                e.subject=clipped(m.getSubject(),130);if(e.subject.isEmpty())e.subject="(Konusuz)";
                Date date=m.getReceivedDate();if(date==null)date=m.getSentDate();
                e.date=date==null?"Tarih yok":DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,TR).format(date);
                e.unread=!m.isSet(Flags.Flag.SEEN);try{e.excerpt=textPart(m,0);}catch(Exception ignored){check();e.excerpt="";}
                entries.add(e);
            }
            StringBuilder display=new StringBuilder("Gmail • Önemli e-postalar\nSon "+mail.length+" önemli ileti tarandı; "+entries.size()+" ileti raporlandı. Okunmamış olanlar önce gösterilir.\n");
            StringBuilder ctx=new StringBuilder();int i=0;
            for(Entry e:entries){
                i++;display.append("\n").append(i).append(". ").append(e.subject).append(e.unread?"  [Okunmadı]":"").append("\n").append(e.sender).append(" • ").append(e.date);
                if(!e.excerpt.isEmpty())display.append("\n").append(e.excerpt);
                display.append('\n');
                String line=i+". "+clipped(e.subject,80)+" | "+clipped(e.sender,60)+" | "+clipped(e.excerpt,120)+"\n";
                if(ctx.length()+line.length()<=1500)ctx.append(line);
            }
            return new Report(display.toString(),ctx.toString());
        }catch(AuthenticationFailedException denied){throw new IOException("Gmail oturumu kabul etmedi. Ayarlardan uygulama şifresini ve hesabın iki adımlı doğrulamasını kontrol et.");}
        finally{
            if(folder!=null&&folder.isOpen())try{folder.close(false);}catch(Exception ignored){}
            try{store.close();}catch(Exception ignored){}activeStore=null;
        }
    }
}
