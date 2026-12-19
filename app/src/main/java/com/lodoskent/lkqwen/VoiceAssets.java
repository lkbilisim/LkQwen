package com.lodoskent.lkqwen;

import android.content.Context;
import java.io.*;
import java.security.MessageDigest;
import java.util.zip.*;

/** Bundled models are extracted once, without network access. */
final class VoiceAssets {
    static final String WHISPER_SHA="422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898";
    private static boolean whisperChecked;
    private static boolean verified(File file)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");byte[] b=new byte[262144];
        try(InputStream in=new FileInputStream(file)){int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Durduruldu");sha.update(b,0,n);}}
        StringBuilder hash=new StringBuilder();for(byte x:sha.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",x&255));return WHISPER_SHA.equals(hash.toString());
    }
    static synchronized File whisper(Context c)throws Exception{
        File target=new File(c.getFilesDir(),"voice-whisper-base-q5_1-v1.bin");
        if(target.isFile()&&target.length()>50000000){if(whisperChecked||verified(target)){whisperChecked=true;return target;}if(!target.delete())throw new IOException("Bozuk ses modeli yenilenemedi.");}
        File temp=new File(c.getFilesDir(),"voice-whisper.part");MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try{
            try(InputStream in=c.getAssets().open("voice/whisper-base-q5_1.bin");FileOutputStream out=new FileOutputStream(temp)){
                byte[] buffer=new byte[262144];int n;long total=0;while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("Durduruldu");total+=n;if(total>100000000)throw new IOException("Model çok büyük");sha.update(buffer,0,n);out.write(buffer,0,n);}out.getFD().sync();
            }
            StringBuilder hash=new StringBuilder();for(byte b:sha.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
            if(!WHISPER_SHA.equals(hash.toString())||!temp.renameTo(target))throw new IOException("Whisper model doğrulaması başarısız.");
            whisperChecked=true;return target;
        }finally{if(temp.exists())temp.delete();}
    }
    static synchronized File vosk(Context c)throws Exception{
        File root=new File(c.getFilesDir(),"voice-vosk-tr-0.3"),marker=new File(root,".ready");
        File model=new File(root,"vosk-model-small-tr-0.3");
        if(marker.isFile()&&(new File(model,"am/final.mdl").isFile()||new File(model,"final.mdl").isFile()))return model;
        delete(root);if(!root.mkdirs())throw new IOException("Ses modeli klasörü açılamadı.");
        long total=0;String canonical=root.getCanonicalPath()+File.separator;
        try(ZipInputStream zip=new ZipInputStream(c.getAssets().open("voice/vosk-tr.zip"))){
            ZipEntry e;byte[] b=new byte[65536];int entries=0;
            while((e=zip.getNextEntry())!=null){
                if(Thread.currentThread().isInterrupted())throw new IOException("Durduruldu");
                if(++entries>5000)throw new IOException("Ses arşivi sınırı aşıldı");
                File f=new File(root,e.getName());if(!f.getCanonicalPath().startsWith(canonical))throw new IOException("Geçersiz arşiv yolu");
                if(e.isDirectory()){f.mkdirs();continue;}File parent=f.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Model dizini açılamadı");
                try(FileOutputStream out=new FileOutputStream(f)){int n;while((n=zip.read(b))!=-1){total+=n;if(total>250L*1024*1024)throw new IOException("Model arşivi çok büyük");out.write(b,0,n);}}
            }
            if(!new File(model,"am/final.mdl").isFile()&&!new File(model,"final.mdl").isFile())throw new IOException("Türkçe ses modeli eksik");
            if(!marker.createNewFile())throw new IOException("Ses modeli işaretlenemedi");
            return model;
        }catch(Exception ex){delete(root);throw ex;}
    }
    private static void delete(File f){File[] files=f.listFiles();if(files!=null)for(File x:files)delete(x);f.delete();}
}
