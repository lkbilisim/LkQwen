package com.lodoskent.lkqwen;

import java.util.regex.Pattern;

/** Extractive priority hints. Never invent a sender, date, event or action. */
final class ReportPriority {
    private static final Pattern URGENT=Pattern.compile("\\b(?:acil|urgent|son tarih|deadline|son gun|bugun son|odeme tarihi|vade|gecikme)\\b");
    private static final Pattern ACTION=Pattern.compile("\\b(?:randevu|toplanti|meeting|fatura|invoice|odeme|payment|onemli|important|onay gerekli|aksiyon|action required)\\b");
    static int score(String title,String body){
        String s=VoiceText.normalized((title==null?"":title)+" "+(body==null?"":body));
        if(URGENT.matcher(s).find())return 2;
        if(ACTION.matcher(s).find())return 1;
        return 0;
    }
    static String label(int score){return score==2?"Aciliyet ifadesi":score==1?"İşlem veya önem ifadesi":"";}
}
