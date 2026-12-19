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
        System.out.println("AlarmTime: all checks passed");
    }
}
