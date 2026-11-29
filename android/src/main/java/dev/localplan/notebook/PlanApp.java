package dev.localplan.notebook;

import android.app.Application;

public final class PlanApp extends Application {
    Account account;
    LocalApi api;
    int exitGeneration;

    @Override public void onCreate(){
        super.onCreate();
        account=new Account(this);
    }
    void closeApi(){
        if(api!=null){api.close();api=null;}
    }
}
