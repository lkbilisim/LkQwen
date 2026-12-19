package com.lodoskent.lkqwen;

import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Verified, unmodified, pinned Turkish model assets, unpacked only once. */
final class VoiceAssets {
    static final String REVISION="032365c4fbe10411e3ae367b5f2e8eabb0711a82";
    static final String[] FILES={"encoder.int8.onnx","decoder.onnx","joiner.int8.onnx","command-encoder.int8.onnx","command-decoder.onnx","command-joiner.int8.onnx","rnnlm.int8.onnx","tokens.txt","assistant-hotwords.txt"};
    private static boolean checked;
    static synchronized File seda(Context c)throws Exception{
        File dir=new File(c.getFilesDir(),"voice-seda-"+REVISION.substring(0,12));
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Türkçe ses modeli klasörü açılamadı.");
        Map<String,String> expected=new HashMap<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(c.getAssets().open("seda/SHA256SUMS.txt"),StandardCharsets.UTF_8))){
            String line;while((line=r.readLine())!=null){String[] fields=line.trim().split("\\s+",2);if(fields.length==2)expected.put(fields[1],fields[0]);}
        }
        for(String filename:FILES){
            String wanted=expected.get(filename);if(wanted==null||!wanted.matches("[0-9a-f]{64}"))throw new IOException("Ses modeli bütünlük bilgisi eksik.");
            File target=new File(dir,filename);
            if(target.isFile()&&(checked||digest(target).equals(wanted)))continue;
            File temp=new File(dir,filename+".part");try{
                try(InputStream in=c.getAssets().open("seda/"+filename);FileOutputStream out=new FileOutputStream(temp)){
                    byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Durduruldu");out.write(b,0,n);}out.getFD().sync();
                }
                if(!digest(temp).equals(wanted)||!temp.renameTo(target))throw new IOException("Türkçe ses modeli bütünlük kontrolü başarısız.");
            }finally{if(temp.exists())temp.delete();}
        }
        checked=true;return dir;
    }
    private static String digest(File f)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(f)){byte[] b=new byte[262144];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Durduruldu");sha.update(b,0,n);}}
        StringBuilder hash=new StringBuilder();for(byte x:sha.digest())hash.append(String.format(Locale.ROOT,"%02x",x&255));return hash.toString();
    }
}
