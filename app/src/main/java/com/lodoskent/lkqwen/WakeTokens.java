package com.lodoskent.lkqwen;

import java.io.BufferedReader;
import java.io.Reader;
import java.io.IOException;
import java.text.Normalizer;
import java.util.*;

/** Encodes an editable Turkish phrase into the supplied pretrained BPE vocabulary.
 * No acoustic learning, recognition, similarity scoring or audio is implemented here. */
final class WakeTokens {
    private static final int LIMIT=16;
    static String keywords(String phrase,Reader tokenFile)throws IOException{
        String value=Normalizer.normalize(phrase.trim().toLowerCase(Locale.forLanguageTag("tr-TR")),Normalizer.Form.NFC).replaceAll("\\s+"," ");
        if(value.length()<3||value.length()>48||!value.matches("[\\p{L}\\p{N} ]+"))throw new IOException("Uyandırma ifadesi geçersiz.");
        Set<String> vocab=new HashSet<>();
        try(BufferedReader reader=new BufferedReader(tokenFile)){
            String line;while((line=reader.readLine())!=null){int i=line.lastIndexOf(' ');if(i>0)vocab.add(line.substring(0,i));}
        }
        String target="▁"+value.replace(" ","▁");
        Map<Integer,List<List<String>>> memo=new HashMap<>();
        List<List<String>> encoded=segments(target,0,vocab,memo);
        if(encoded.isEmpty())throw new IOException("Uyandırma ifadesi yerel Türkçe modelin sözcüklerine dönüştürülemedi.");
        StringBuilder out=new StringBuilder();
        for(List<String> tokens:encoded)out.append(String.join(" ",tokens)).append(" @wake\n");
        return out.toString();
    }
    private static List<List<String>> segments(String target,int index,Set<String> vocab,Map<Integer,List<List<String>>> memo){
        if(index==target.length())return Collections.singletonList(Collections.emptyList());
        if(memo.containsKey(index))return memo.get(index);
        List<List<String>> candidates=new ArrayList<>();
        for(int end=target.length();end>index;end--){
            String token=target.substring(index,end);if(!vocab.contains(token))continue;
            for(List<String> tail:segments(target,end,vocab,memo)){List<String> item=new ArrayList<>();item.add(token);item.addAll(tail);candidates.add(item);}
        }
        candidates.sort((a,b)->{int n=Integer.compare(a.size(),b.size());if(n!=0)return n;for(int i=0;i<a.size();i++){n=a.get(i).compareTo(b.get(i));if(n!=0)return n;}return 0;});
        List<List<String>> result=new ArrayList<>(candidates.subList(0,Math.min(LIMIT,candidates.size())));memo.put(index,result);return result;
    }
}
