package com.lodoskent.lkqwen;
import android.content.*;
public final class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(ReminderStore.isFire(i)){if(i.getData()!=null)ReminderStore.fire(c,i.getData().getSchemeSpecificPart());}
        else if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())||Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())||"android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(i.getAction()))ReminderStore.restore(c);
    }
}
