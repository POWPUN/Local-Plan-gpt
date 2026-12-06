package dev.localplan.notebook;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;

public final class Notebook extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Account account;
    private TextView status, answer;
    private Button models;
    private final ArrayList<String> modelNames=new ArrayList<>();
    private int selected=-1;
    private TextView identity,check;
    private String displayName="";
    private int canvasColor,cardColor,primary,onPrimary,INK,secondaryContainer;
    private com.google.android.material.dialog.MaterialAlertDialogBuilder dialog(){
        return new com.google.android.material.dialog.MaterialAlertDialogBuilder(this);
    }
    private int tone(int attr){
        android.util.TypedValue value=new android.util.TypedValue();
        getTheme().resolveAttribute(attr,value,true);
        return value.resourceId!=0?getColor(value.resourceId):value.data;
    }
    private android.content.SharedPreferences prefs(){return getSharedPreferences("appearance",MODE_PRIVATE);}
    @Override protected void attachBaseContext(android.content.Context base){
        android.content.SharedPreferences prefs=base.getSharedPreferences("appearance",MODE_PRIVATE);
        android.content.res.Configuration config=new android.content.res.Configuration();
        config.fontScale=0;
        config.setLocale(java.util.Locale.forLanguageTag(prefs.getString("language","th")));
        String mode=prefs.getString("mode","system");
        if(!mode.equals("system"))config.uiMode=mode.equals("dark")
            ?android.content.res.Configuration.UI_MODE_NIGHT_YES:android.content.res.Configuration.UI_MODE_NIGHT_NO;
        super.attachBaseContext(base.createConfigurationContext(config));
    }
    private void choose(String pref,String title,String[] labels,String[] values,String fallback){
        String current=prefs().getString(pref,fallback);
        dialog().setTitle(title).setSingleChoiceItems(labels,Arrays.asList(values).indexOf(current),(d,i)->{
            d.dismiss();
            if(!current.equals(values[i])){prefs().edit().putString(pref,values[i]).apply();recreate();}
        }).show();
    }
    private void selectModel(int index){
        selected=index;
        models.setText(index<0?getString(R.string.choose_model):modelNames.get(index)+"   ▾");
    }
    private PlanApp app;
    private boolean visible;
    private boolean backgroundAllowed(){return prefs().getBoolean("background",false) && ApiNotice.canNotify(this);}
    private void refreshNotice(){
        android.content.Intent intent=new android.content.Intent(this,ApiNotice.class);
        if(backgroundRow!=null)backgroundRow.setVisibility(backgroundAllowed()?View.GONE:View.VISIBLE);
        if(backgroundAllowed() && visible) startForegroundService(intent);
        else if(!backgroundAllowed()) stopService(intent);
    }
    private void configureBackground(){
        dialog().setTitle(R.string.background_question).setMessage(R.string.background_detail)
            .setCancelable(false)
            .setNegativeButton(R.string.foreground_only,(d,w)->{
                prefs().edit().putBoolean("background",false).apply();refreshNotice();
            })
            .setPositiveButton(R.string.allow_bg,(d,w)->{
                prefs().edit().putBoolean("background",true).apply();
                if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    !=android.content.pm.PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},41);
                }else completeBackgroundChoice();
            }).show();
    }
    private void completeBackgroundChoice(){
        if(ApiNotice.canNotify(this)){refreshNotice();return;}
        dialog().setMessage(R.string.permission_needed).setNegativeButton(R.string.cancel,null)
            .setPositiveButton(R.string.notification_settings,(d,w)->startActivity(new android.content.Intent(
                android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()))).show();
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==41 && !isFinishing())completeBackgroundChoice();
    }
    @Override protected void onStart(){super.onStart();visible=true;}
    @Override protected void onStop(){
        visible=false;
        if(!isChangingConfigurations() && !backgroundAllowed() && app.api!=null){stopApi();controls();}
        super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);out.putString("draft",prompt.getText().toString());
        out.putString("answer",answer.getText().toString());
        if(selected>=0 && selected<slugs.size())out.putString("model",slugs.get(selected));
    }
    private String restoreModel;
    private EditText prompt;
    private Button login, reload, send, logout;
    private final ArrayList<String> slugs = new ArrayList<>();
    private LocalApi api;
    private Button toggleApi, copyKey, resetKey;
    private com.google.android.material.loadingindicator.LoadingIndicator indicator;
    private LinearLayout chips;
    private ScrollView scroll;
    private LinearLayout accountCard,apiCard,chatCard;

    private boolean connected, busy, sessionChecked;
    private final Object lifecycle = new Object();
    private boolean resumed;
    @Override protected void onResume() {
        super.onResume();
        refreshNotice();
        synchronized (lifecycle) { resumed=true; lifecycle.notifyAll(); }
    }
    @Override protected void onPause() {
        synchronized (lifecycle) { resumed=false; }
        super.onPause();
    }
    private void awaitForeground() throws Exception {
        message(getString(R.string.verifying));
        synchronized (lifecycle) {
            while (!resumed) lifecycle.wait();
        }
    }
    private int dp(int x) { return Math.round(getResources().getDisplayMetrics().density*x); }
    private android.graphics.drawable.GradientDrawable fill(int color,int radius){
        android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private android.graphics.drawable.RippleDrawable surface(int color,int radius){
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((INK & 0xffffff)|0x26000000),fill(color,radius),null);
    }
    private TextView label(LinearLayout parent,String text,int size){
        TextView v=new TextView(this);v.setText(text);v.setTextColor(INK);v.setTextSize(size);parent.addView(v);return v;
    }
    private Button button(LinearLayout parent,String name,Runnable action){
        Button b=new Button(this);b.setText(name);b.setTextSize(15);b.setTextColor(INK);b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium",0));b.setStateListAnimator(null);
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setPadding(dp(16),dp(6),dp(16),dp(6));
        b.setBackground(surface(secondaryContainer,28));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(6);parent.addView(b,lp);b.setOnClickListener(v->action.run());return b;
    }
    private LinearLayout card(LinearLayout parent,String title){
        LinearLayout group=new LinearLayout(this);group.setOrientation(1);group.setPadding(dp(14),dp(12),dp(14),dp(14));
        android.graphics.drawable.GradientDrawable bg=fill(cardColor,23);bg.setStroke(dp(1),tone(com.google.android.material.R.attr.colorOutlineVariant));
        group.setBackground(bg);group.setElevation(dp(2));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(14);parent.addView(group,lp);
        if(title!=null) label(group,title,20).setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return group;
    }
    private void jump(View target){scroll.smoothScrollTo(0,Math.max(0,target.getTop()-dp(10)));}
    private androidx.drawerlayout.widget.DrawerLayout drawer;
    private Button backgroundRow;
    private final Button[] destinations=new Button[4];

    private void buildDrawer(FrameLayout content){
        drawer=new androidx.drawerlayout.widget.DrawerLayout(this);
        drawer.addView(content);
        ScrollView panel=new ScrollView(this);
        panel.setFillViewport(true);
        android.graphics.drawable.GradientDrawable shape=fill(cardColor,0);
        float radius=dp(26);
        shape.setCornerRadii(new float[]{0,0,radius,radius,radius,radius,0,0});
        panel.setBackground(shape);panel.setClipToOutline(true);
        int width=Math.min(getResources().getDisplayMetrics().widthPixels-dp(56),Math.max(dp(218),Math.min(dp(320),Math.round(getResources().getDisplayMetrics().widthPixels*.57f))));
        drawer.addView(panel,new androidx.drawerlayout.widget.DrawerLayout.LayoutParams(width,-1,Gravity.START));
        drawer.setDrawerTitle(Gravity.START,getString(R.string.navigate));
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);list.setGravity(Gravity.TOP);
        list.setPadding(dp(10),dp(14),dp(10),dp(24));panel.addView(list);
        View handle=new View(this);
        handle.setBackground(fill(tone(com.google.android.material.R.attr.colorOutline),3));
        LinearLayout.LayoutParams handleLayout=new LinearLayout.LayoutParams(dp(40),dp(4));
        handleLayout.gravity=Gravity.CENTER_HORIZONTAL;
        handleLayout.bottomMargin=Math.min(dp(120),getResources().getDisplayMetrics().heightPixels/8);
        list.addView(handle,handleLayout);
        panel.setOnApplyWindowInsetsListener((v,insets)->{
            list.setPadding(dp(10),dp(14)+insets.getSystemWindowInsetTop(),dp(10),dp(24)+insets.getSystemWindowInsetBottom());
            return insets;
        });
        String[] names={getString(R.string.home),getString(R.string.account_models),"Local API",getString(R.string.ask),
            getString(R.string.appearance),getString(R.string.language),getString(R.string.background)};
        int[] icons={R.drawable.nav_home,R.drawable.nav_account,R.drawable.nav_layers,R.drawable.nav_chat,
            R.drawable.nav_palette,R.drawable.nav_globe,R.drawable.nav_pulse};
        for(int i=0;i<names.length;i++){
            final int index=i;
            Button row=button(list,names[i],()->{
                drawer.closeDrawer(Gravity.START);
                if(index<4){
                    selectDestination(index);
                    if(index==0) scroll.smoothScrollTo(0,0);
                    else jump(new View[]{accountCard,apiCard,chatCard}[index-1]);
                }else if(busy){Toast.makeText(this,R.string.wait,Toast.LENGTH_SHORT).show();}
                else if(index==4)choose("mode",names[index],getResources().getStringArray(R.array.modes),new String[]{"system","light","dark"},"system");
                else if(index==5)choose("language",names[index],new String[]{"ไทย","English"},new String[]{"th","en"},"th");
                else configureBackground();
            });
            row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(icons[i],0,0,0);
            row.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(INK));
            row.setCompoundDrawablePadding(dp(16));row.setBackground(surface(cardColor,28));
            if(i<4)destinations[i]=row;
            if(i==6)backgroundRow=row;
        }
        selectDestination(0);setContentView(drawer);
    }
    private void selectDestination(int index){
        for(int i=0;i<destinations.length;i++){
            destinations[i].setSelected(i==index);
            destinations[i].setBackground(surface(i==index?secondaryContainer:cardColor,28));
        }
    }
    @Override public void onBackPressed(){
        if(drawer.isDrawerVisible(Gravity.START))drawer.closeDrawer(Gravity.START);
        else super.onBackPressed();
    }
    @Override public void onCreate(Bundle state) {
        boolean dark=(getResources().getConfiguration().uiMode & 48)==32;
        boolean dynamic=android.os.Build.VERSION.SDK_INT>=31;
        setTheme(dynamic?(dark?com.google.android.material.R.style.Theme_Material3_DynamicColors_Dark_NoActionBar:com.google.android.material.R.style.Theme_Material3_DynamicColors_Light_NoActionBar)
            :(dark?com.google.android.material.R.style.Theme_Material3_Dark_NoActionBar:com.google.android.material.R.style.Theme_Material3_Light_NoActionBar));
        super.onCreate(state);
        app=(PlanApp)getApplication(); account=app.account; api=app.api;
        INK=tone(com.google.android.material.R.attr.colorOnSurface);
        secondaryContainer=tone(com.google.android.material.R.attr.colorSecondaryContainer);
        primary=tone(androidx.appcompat.R.attr.colorPrimary);
        onPrimary=tone(com.google.android.material.R.attr.colorOnPrimary);
        cardColor=tone(com.google.android.material.R.attr.colorSurfaceContainer);
        canvasColor=dark?android.graphics.Color.BLACK:android.graphics.Color.WHITE;
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(canvasColor);
        getWindow().setStatusBarColor(canvasColor);
        getWindow().setNavigationBarColor(canvasColor);
        scroll=new ScrollView(this);root.addView(scroll);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout box=new LinearLayout(this);box.setOrientation(1);box.setPadding(dp(14),dp(8),dp(14),dp(32));
        box.setFocusableInTouchMode(true);scroll.addView(box);buildDrawer(root);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;
        });
        Button menu=button(box,"☰",()->{});menu.setLayoutParams(new LinearLayout.LayoutParams(dp(48),dp(48)));
        menu.setContentDescription(getString(R.string.navigate));menu.setOnClickListener(v->drawer.openDrawer(Gravity.START));
        LinearLayout hero=new LinearLayout(this);hero.setGravity(Gravity.CENTER_VERTICAL);box.addView(hero);
        LinearLayout heading=new LinearLayout(this);heading.setOrientation(1);
        hero.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        TextView title=label(heading,getString(R.string.app_name),27);title.setLetterSpacing(-.045f);title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        status=label(heading,getString(R.string.check_session),14);status.setBackground(fill(secondaryContainer,18));
        status.setPadding(dp(12),dp(5),dp(12),dp(5));status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        FrameLayout badge=new FrameLayout(this);hero.addView(badge,new LinearLayout.LayoutParams(dp(76),dp(86)));
        indicator=new com.google.android.material.loadingindicator.LoadingIndicator(this);
        indicator.setIndicatorColor(primary);indicator.setContainerColor(secondaryContainer);indicator.setIndicatorSize(dp(46));
        indicator.setContainerWidth(dp(64));indicator.setContainerHeight(dp(64));
        badge.addView(indicator,new FrameLayout.LayoutParams(dp(64),dp(64),Gravity.CENTER));
        check=new TextView(this);check.setText("✓");check.setTextSize(33);check.setGravity(Gravity.CENTER);
        check.setTextColor(onPrimary);check.setBackground(fill(primary,32));check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        badge.addView(check,new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.CENTER));
        accountCard=card(box,getString(R.string.account_models));
        identity=label(accountCard,"",18);identity.setTextIsSelectable(true);
        login = button(accountCard,getString(R.string.sign_in),() -> task(getString(R.string.waiting),() -> {
            account.login(this::awaitForeground); showAccount(); loadModels();
        }));
        logout = button(accountCard,getString(R.string.sign_out),() -> task(getString(R.string.signing_out),() -> {
            try { account.logout(); } finally { ui(() -> {
                connected=false; slugs.clear(); chips.removeAllViews(); modelNames.clear();selectModel(-1); answer.setText(""); prompt.setText("");
            }); }
            message(getString(R.string.signed_out));
        }));
        LinearLayout modelActions=card(box,null);
        reload=button(modelActions,getString(R.string.load_models),()->task(getString(R.string.loading_models),this::loadModels));
        reload.setTextColor(onPrimary);reload.setBackground(surface(primary,32));
        apiCard=card(box,"Local API");
        Button address=button(apiCard,LocalApi.BASE_URL+"   ⧉",this::copyUrl);
        address.setContentDescription(getString(R.string.copy_url)+" "+LocalApi.BASE_URL);

        toggleApi = button(apiCard,getString(R.string.start_api),() -> {
            if (api != null) { stopApi(); controls(); return; }
            int generation=app.exitGeneration;
            task(getString(R.string.starting),() -> {
                LocalApi opened=new LocalApi(account,new Vault(this,"local_api"));
                runOnUiThread(() -> {
                    if(isFinishing() || isDestroyed() || generation!=app.exitGeneration || (!visible && !backgroundAllowed())){opened.close();return;}
                    try {
                        app.api=api=opened;
                        refreshNotice();

                        status.setText(getString(R.string.api_ready));
                    } catch(RuntimeException e){app.closeApi();api=null;status.setText(getString(R.string.api_failed));}
                    controls();
                });
            });
        });
        copyKey = button(apiCard,getString(R.string.copy_key),() -> {
            if(api==null)return;
            android.content.ClipData clip=android.content.ClipData.newPlainText("Local API Key",api.key);
            if(android.os.Build.VERSION.SDK_INT>=33){
                android.os.PersistableBundle extras=new android.os.PersistableBundle();
                extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE,true);
                clip.getDescription().setExtras(extras);
            }
            getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
            status.setText(getString(R.string.key_copied));
        });
        label(apiCard,getString(R.string.models),15);
        HorizontalScrollView rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);apiCard.addView(rail);
        chips=new LinearLayout(this);rail.addView(chips);
        resetKey=button(apiCard,getString(R.string.reset_key),() -> dialog()
            .setMessage(getString(R.string.confirm_reset))
            .setNegativeButton(getString(R.string.cancel),null)
            .setPositiveButton(getString(R.string.reset),(dialog,which) -> {
                LocalApi current=api;
                if(current!=null) task(getString(R.string.resetting),() -> {
                    current.rotateKey(); message(getString(R.string.reset_done));
                });
            }).show());
        chatCard=card(box,getString(R.string.ask));
        models=button(chatCard,getString(R.string.choose_model),()->dialog().setTitle(R.string.choose_model)
            .setSingleChoiceItems(modelNames.toArray(new String[0]),selected,(d,i)->{selectModel(i);d.dismiss();}).show());
        button(chatCard,getString(R.string.usage_link),this::openUsage);
        prompt = new EditText(this); prompt.setMinLines(2); prompt.setHint(getString(R.string.enter)); chatCard.addView(prompt);
        send = button(chatCard,getString(R.string.ask),this::send);
        answer = label(chatCard,"",17); answer.setTextIsSelectable(true);
        prompt.setBackground(fill(tone(com.google.android.material.R.attr.colorSurfaceContainerHighest),16));prompt.setPadding(dp(14),dp(10),dp(14),dp(10));
        prompt.setTextColor(INK);
        if(state!=null){prompt.setText(state.getString("draft"));answer.setText(state.getString("answer"));restoreModel=state.getString("model");}
        task(getString(R.string.check_session),() -> {
            boolean saved;
            try { saved=account.vault.read().has("access"); }
            finally { ui(()->sessionChecked=true); }
            if(saved)showAccount();
            if(saved) loadModels(); else message(getString(R.string.sign_in_hint));
        });
        if(!prefs().contains("background"))configureBackground();
    }
    private void showAccount() throws Exception {
        JSONObject saved=account.vault.read();
        String initial=saved.optString("displayName",saved.optString("subject"));
        ui(()->{displayName=initial;connected=true;controls();});
        String resolved=account.displayName();ui(()->{displayName=resolved;controls();});
    }
    private void openUsage(){
        try{
            startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(Remote.PLAN_USAGE_URL)));
        }catch(android.content.ActivityNotFoundException e){message(getString(R.string.usage_browser_error));}
    }
    private void copyUrl(){
        android.content.ClipData clip=android.content.ClipData.newPlainText("Base URL",LocalApi.BASE_URL);
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);
        status.setText(getString(R.string.url_copied));
    }
    private void loadModels() throws Exception {
        JSONArray list = Remote.json(Remote.API+"/models",account.token(),null).getJSONArray("models");
        ArrayList<String> names=new ArrayList<>(), ids=new ArrayList<>();
        for(int i=0;i<list.length();i++){
            JSONObject m=list.getJSONObject(i);
            if("list".equals(m.optString("visibility"))) { ids.add(m.getString("slug")); names.add(m.getString("display_name")); }
        }
        ui(() -> {
            String preferred=restoreModel!=null?restoreModel:(selected>=0 && selected<slugs.size()?slugs.get(selected):null);
            slugs.clear(); slugs.addAll(ids);
            modelNames.clear();modelNames.addAll(names);
            chips.removeAllViews();
            for(int i=0;i<ids.size();i++){
                final int index=i;
                Button chip=button(chips,ids.get(i),()->{selectModel(index);jump(chatCard);});
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.rightMargin=dp(5);chips.getChildAt(i).setLayoutParams(lp);
                chip.setContentDescription(getString(R.string.select_model)+" "+ids.get(i));
            }
            selectModel(ids.isEmpty()?-1:Math.max(0,ids.indexOf(preferred)));restoreModel=null; status.setText(ids.isEmpty()?getString(R.string.no_models):getString(R.string.ready));
        });
    }
    private void send(){
        String input=prompt.getText().toString().trim(); int index=selected;
        if(input.isEmpty()){ prompt.setError(getString(R.string.empty)); return; }
        if(index<0 || index>=slugs.size()) return;
        String model=slugs.get(index); answer.setText("");
        task(getString(R.string.receiving),() -> {
            Remote.ask(account.token(),model,input,part -> ui(() -> answer.append(part)));
            message(getString(R.string.done));
        });
    }
    private String diagnostic(String message){
        android.content.res.Configuration thai=new android.content.res.Configuration(getResources().getConfiguration());
        thai.setLocale(Locale.forLanguageTag("th"));
        String[] originals=createConfigurationContext(thai).getResources().getStringArray(R.array.diagnostics);
        String[] localized=getResources().getStringArray(R.array.diagnostics);
        for(int i=0;i<originals.length;i++)message=message.replace(originals[i],localized[i]);
        return message;
    }
    private interface Job { void run() throws Exception; }
    private void ui(Runnable r){ runOnUiThread(() -> { if(!isFinishing() && !isDestroyed()) r.run(); }); }
    private void message(String value){ ui(() -> status.setText(value)); }
    private void controls(){
        indicator.setVisibility(busy?View.VISIBLE:View.GONE);check.setVisibility(busy?View.GONE:View.VISIBLE);
        login.setVisibility(sessionChecked && !connected?View.VISIBLE:View.GONE);logout.setVisibility(connected?View.VISIBLE:View.GONE);
        identity.setText(displayName);identity.setVisibility(connected?View.VISIBLE:View.GONE);
        toggleApi.setEnabled(!busy && connected);
        toggleApi.setText(api==null?getString(R.string.start_api):getString(R.string.stop_api));
        copyKey.setVisibility(api==null?View.GONE:View.VISIBLE);
        resetKey.setVisibility(api==null?View.GONE:View.VISIBLE);
        resetKey.setEnabled(!busy); copyKey.setEnabled(!busy);
        login.setEnabled(!busy && api==null); reload.setEnabled(!busy && connected); models.setEnabled(!busy && connected && !slugs.isEmpty());
        send.setEnabled(!busy && connected && !slugs.isEmpty()); logout.setEnabled(!busy && connected && api==null);
        for(Button b:new Button[]{toggleApi,copyKey,resetKey,login,reload,send,logout}) b.setAlpha(b.isEnabled()?1f:.53f);
    }
    private void task(String start,Job job){
        if(busy) return; busy=true; controls(); status.setText(start);
        worker.execute(() -> {
            try { job.run(); }
            catch(Exception e){
                String msg=e instanceof java.io.IOException ? e.getMessage() : null;
                message(msg==null ? getString(R.string.failed)+e.getClass().getSimpleName()+")" : diagnostic(msg));
            } finally { ui(() -> { busy=false; controls(); }); }
        });
    }
    private void stopApi(){
        if(api==null)return;
        app.closeApi();api=null;
        refreshNotice();
        status.setText(getString(R.string.stopped));
    }
    @Override protected void onDestroy(){ if(!isChangingConfigurations() && !backgroundAllowed())stopApi(); account.cancel(); worker.shutdownNow(); super.onDestroy(); }
}

