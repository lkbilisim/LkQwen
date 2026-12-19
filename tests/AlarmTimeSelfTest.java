package com.lodoskent.lkqwen;
import java.util.Arrays;
public final class AlarmTimeSelfTest {
    static void expect(String input,int h,int m){
        int[] actual=AlarmTime.parse(input);
        if(!Arrays.equals(actual,new int[]{h,m}))throw new AssertionError(input+": "+Arrays.toString(actual));
    }
    public static void main(String[] args){
        expect("Sabah 7 ye alarm kur",7,0);
        expect("Sabah yediye alarm kur",7,0);
        expect("Sabah saat yediye alarm kur",7,0);
        expect("Sabah 07:30'da beni uyandır",7,30);
        expect("Sabah 7 buçukta beni uyandır",7,30);
        expect("Akşam sekize alarm kur",20,0);
        expect("Saat dörde alarm kur",4,0);
        expect("Yirmi üçe alarm kur",23,0);
        if(AlarmTime.parse("99:99 alarm kur")!=null)throw new AssertionError("invalid time");
        expect("Sabah yedi otuzda beni uyandır",7,30);
        expect("Yarın sabah saat yedi kırk beşte alarm kur",7,45);
        expect("Akşam sekize çeyrek kala alarm kur",19,45);
        expect("Öğleden sonra iki otuz alarm kur",14,30);
        expect("Gece on iki alarm kur",0,0);
        expect("7 5 alarm kur",7,5);
        if(AlarmTime.parse("beş dakika sonra beni uyandır")!=null||AlarmTime.parse("19 Aralık 2026 alarm kur")!=null||AlarmTime.parse("sabah 12 alarm kur")!=null||AlarmTime.parse("yedi ya da sekiz alarm kur")!=null)throw new AssertionError("ambiguous or relative time parsed as absolute");
        if(!Integer.valueOf(5).equals(AlarmTime.relativeMinutes("beş dakika sonra beni uyandır"))||
           !Integer.valueOf(90).equals(AlarmTime.relativeMinutes("bir saat otuz dakika sonra alarm kur"))||
           !Integer.valueOf(45).equals(AlarmTime.durationMinutes("kırk beş dakika"))||
           AlarmTime.relativeMinutes("bir saat sonra veya iki saat sonra alarm kur")!=null)throw new AssertionError("relative duration");
        System.out.println("AlarmTime: all checks passed");
    }
}
