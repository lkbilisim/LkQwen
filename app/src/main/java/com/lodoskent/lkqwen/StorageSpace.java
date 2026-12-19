package com.lodoskent.lkqwen;

import android.content.Context;
import android.os.StatFs;
import android.os.storage.StorageManager;
import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** Free storage and system-managed allocation checks. Model transfers never delete user files. */
final class StorageSpace {
    private static final long MARGIN=32L*1024*1024;
    static long available(File directory){
        try{return new StatFs(directory.getAbsolutePath()).getAvailableBytes();}catch(RuntimeException ex){return -1;}
    }
    static void ensureCapacity(Context context,File directory,long length)throws IOException{
        if(length<=0)return;
        if(length>Long.MAX_VALUE-MARGIN)throw new IOException("Model için yeterli boş depolama alanı yok.");
        long requested=length+MARGIN,free=available(directory);
        if(free>=requested)return;
        StorageManager storage=context.getSystemService(StorageManager.class);
        if(storage!=null){
            try{
                UUID volume=storage.getUuidForPath(directory);
                if(storage.getAllocatableBytes(volume)>=requested){
                    // Android may reclaim evictable application cache; it never deletes personal documents here.
                    storage.allocateBytes(volume,requested);
                    return;
                }
            }catch(IOException|RuntimeException unavailable){/* use the clear, actionable error below */}
        }
        throw new IOException("Model için yeterli boş depolama alanı yok.");
    }
}
