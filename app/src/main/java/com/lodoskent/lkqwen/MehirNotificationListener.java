package com.lodoskent.lkqwen;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
public final class MehirNotificationListener extends NotificationListenerService {
    private static volatile MehirNotificationListener active;
    @Override public void onListenerConnected(){super.onListenerConnected();active=this;refresh();}
    @Override public void onNotificationPosted(StatusBarNotification n){if(NotificationInbox.granted(this))NotificationInbox.accept(this,n);}
    @Override public void onNotificationRemoved(StatusBarNotification n){if(n!=null)NotificationInbox.remove(n.getKey());}
    @Override public void onListenerDisconnected(){if(active==this)active=null;NotificationInbox.clear();super.onListenerDisconnected();}
    @Override public void onDestroy(){if(active==this)active=null;NotificationInbox.clear();super.onDestroy();}
    static void refresh(){MehirNotificationListener a=active;if(a==null||!NotificationInbox.granted(a))return;try{StatusBarNotification[] ns=a.getActiveNotifications();if(ns!=null){NotificationInbox.clear();for(StatusBarNotification s:ns)NotificationInbox.accept(a,s);}}catch(RuntimeException ignored){}}
}
