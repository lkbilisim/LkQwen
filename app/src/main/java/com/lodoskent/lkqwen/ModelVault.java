package com.lodoskent.lkqwen;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.*;
import java.util.function.LongConsumer;

/** A durable public GGUF backup. App-private runtime copy is kept for the native mmap engine. */
final class ModelVault {
    static final String FILE_NAME="MehirAI.gguf",QUALITY_FILE="MehirAI-Kalite.gguf";
    private static final String LEGACY_FILE="Qwen3.5-2B-Q6_K.gguf";
    static final String DIRECTORY=Environment.DIRECTORY_DOWNLOADS+"/MehirAI/";
    private static final String LEGACY_DIRECTORY=Environment.DIRECTORY_DOWNLOADS+"/LKQwen/";
    interface Check {void run()throws IOException;}
    private final ContentResolver resolver;
    ModelVault(Context c){resolver=c.getContentResolver();}
    Uri find(){
        if(Build.VERSION.SDK_INT<29)return null;
        // Model backup can have been renamed by the owner. Older directories are read-only compatibility paths.
        for(String dir:new String[]{DIRECTORY,LEGACY_DIRECTORY,Environment.DIRECTORY_DOWNLOADS+"/"}){
            try(Cursor c=resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.MediaColumns._ID,MediaStore.MediaColumns.SIZE},
                MediaStore.MediaColumns.RELATIVE_PATH+"=? AND "+MediaStore.MediaColumns.IS_PENDING+"=0 AND ("+
                MediaStore.MediaColumns.DISPLAY_NAME+" IN (?,?,?,?,?) OR "+MediaStore.MediaColumns.DISPLAY_NAME+" LIKE ?)",
                new String[]{dir,FILE_NAME,"mehirai.gguf","mehirai","MehirAI",LEGACY_FILE,"MehirAI (%.gguf"},
                MediaStore.MediaColumns.DATE_MODIFIED+" DESC")){
                while(c!=null&&c.moveToNext())if(c.getLong(1)>1024L*1024*1024)
                    return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));
            }catch(RuntimeException ignored){}
        }

        return null;
    }
    Uri findQuality(){
        if(Build.VERSION.SDK_INT<29)return null;
        try(Cursor c=resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,new String[]{MediaStore.MediaColumns._ID},
            MediaStore.MediaColumns.RELATIVE_PATH+"=? AND "+MediaStore.MediaColumns.IS_PENDING+"=0 AND "+MediaStore.MediaColumns.DISPLAY_NAME+"=?",
            new String[]{DIRECTORY,QUALITY_FILE},MediaStore.MediaColumns.DATE_MODIFIED+" DESC")){
            if(c!=null&&c.moveToFirst())return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));
        }catch(RuntimeException ignored){}
        return null;
    }
    Uri archive(File model,Check check,LongConsumer progress,boolean quality)throws IOException{
        if(Build.VERSION.SDK_INT<29)throw new IOException("Android 9 ve öncesinde model yedeği için dosya seçiciyi kullan.");
        Uri existing=quality?findQuality():find();
        if(existing!=null){
            try(Cursor c=resolver.query(existing,new String[]{MediaStore.MediaColumns.SIZE},null,null,null)){
                if(c!=null&&c.moveToFirst()&&c.getLong(0)==model.length()&&verified(existing,check,quality))return existing;
            }catch(java.io.FileNotFoundException|RuntimeException ignored){}
        }
        check.run();
        ContentValues values=new ContentValues();values.put(MediaStore.MediaColumns.DISPLAY_NAME,quality?QUALITY_FILE:FILE_NAME);
        values.put(MediaStore.MediaColumns.MIME_TYPE,"application/octet-stream");
        values.put(MediaStore.MediaColumns.RELATIVE_PATH,DIRECTORY);values.put(MediaStore.MediaColumns.IS_PENDING,1);
        Uri uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("Paylaşılan model dosyası oluşturulamadı.");
        boolean success=false;
        try{
            copy(model,uri,check,progress);
            ContentValues completed=new ContentValues();completed.put(MediaStore.MediaColumns.IS_PENDING,0);
            if(resolver.update(uri,completed,null,null)!=1)throw new IOException("Model yedeği tamamlanamadı.");
            success=true;return uri;
        }finally{if(!success)try{resolver.delete(uri,null,null);}catch(RuntimeException ignored){}}
    }
    private boolean verified(Uri uri,Check check,boolean quality)throws IOException{
        try(InputStream in=resolver.openInputStream(uri)){
            if(in==null)return false;
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            byte[] b=new byte[1024*1024];int n;
            while((n=in.read(b))!=-1){check.run();digest.update(b,0,n);}
            StringBuilder hash=new StringBuilder();for(byte x:digest.digest())hash.append(String.format(java.util.Locale.ROOT,"%02x",x&255));
            return (quality?MainActivity.QUALITY_SHA:MainActivity.SHA).equals(hash.toString());
        }catch(java.security.NoSuchAlgorithmException impossible){throw new IOException(impossible);}
    }
    void copy(File model,Uri uri,Check check,LongConsumer progress)throws IOException{
        long total=0,last=0;
        try(InputStream in=new FileInputStream(model);OutputStream out=resolver.openOutputStream(uri,"wt")){
            if(out==null)throw new IOException("Model yedeği açılamadı.");
            byte[] buf=new byte[1024*1024];int n;
            while((n=in.read(buf))!=-1){check.run();out.write(buf,0,n);total+=n;if(total-last>=16*1024*1024){last=total;progress.accept(total);}}
            out.flush();check.run();if(total!=model.length())throw new IOException("Model yedeği eksik.");
        }
    }
}

