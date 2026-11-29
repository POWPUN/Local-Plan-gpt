package dev.localplan.notebook;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

public final class ApiNotice extends Service {
    static final String CHANNEL="background_silent";
    private static final String EXIT="dev.localplan.notebook.EXIT";
    static boolean canNotify(Context context){
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled() && (channel==null || channel.getImportance()!=NotificationManager.IMPORTANCE_NONE);
    }
    @Override public int onStartCommand(Intent intent,int flags,int id){
        PlanApp app=(PlanApp)getApplication();
        if(intent!=null && EXIT.equals(intent.getAction())){
            app.exitGeneration++;
            app.closeApi();
            app.account.cancel();
            for(ActivityManager.AppTask task:getSystemService(ActivityManager.class).getAppTasks())task.finishAndRemoveTask();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return START_NOT_STICKY;
        }
        Context localized=Account.languageContext(this);
        NotificationManager manager=getSystemService(NotificationManager.class);
        NotificationChannel channel=new NotificationChannel(CHANNEL,localized.getString(R.string.background),NotificationManager.IMPORTANCE_LOW);
        channel.setSound(null,null);
        channel.enableVibration(false);
        channel.setShowBadge(false);
        manager.createNotificationChannel(channel);
        int pendingFlags=PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,Notebook.class),pendingFlags);
        PendingIntent close=PendingIntent.getService(this,1,new Intent(this,ApiNotice.class).setAction(EXIT),pendingFlags);
        Notification.Builder notification=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(app.api==null?localized.getString(R.string.background_running):localized.getString(R.string.notice)+" · "+LocalApi.HOST)
            .setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,localized.getString(R.string.close_app),close).build());
        if(android.os.Build.VERSION.SDK_INT>=31)notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        startForeground(1,notification.build());
        return START_NOT_STICKY;
    }
    @Override public IBinder onBind(Intent intent){return null;}
}
