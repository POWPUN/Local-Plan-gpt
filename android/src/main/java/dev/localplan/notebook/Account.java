package dev.localplan.notebook;

import android.content.*;
import android.net.Uri;
import java.util.Locale;

final class Account extends SessionAccount {
    private final Context context;
    Account(Context c) { super(new Vault(c)); context=c.getApplicationContext(); }
    static Context languageContext(Context context){
        android.content.res.Configuration cfg=new android.content.res.Configuration(context.getResources().getConfiguration());
        cfg.setLocale(Locale.forLanguageTag(context.getSharedPreferences("appearance",0).getString("language","th")));
        return context.createConfigurationContext(cfg);
    }

    @Override void openBrowser(String url) {
        context.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    @Override String callbackPage(boolean ok) {
        Context strings=languageContext(context);
                return ok
                    ? "<!doctype html><html><meta charset='utf-8'><meta name='color-scheme' content='light dark'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                      + "<title>"+strings.getString(R.string.browser_title)+"</title><main style='font:20px system-ui;padding:24px'><h2>"+strings.getString(R.string.browser_done)+"</h2>"
                      + "<p><a href='intent://resume#Intent;scheme=localplannotebook;package=dev.localplan.notebook;end'>"+strings.getString(R.string.browser_return)+"</a></p>"
                      + "<p>"+strings.getString(R.string.browser_hint)+"</p></main></html>"
                    : "Invalid request.";
    }
}
