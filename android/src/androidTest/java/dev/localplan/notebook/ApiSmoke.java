package dev.localplan.notebook;

import android.app.Instrumentation;
import android.os.Bundle;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

public final class ApiSmoke extends Instrumentation {
    @Override public void onCreate(Bundle args){ super.onCreate(args); usage=args!=null && "true".equals(args.getString("usage")); appearance=args!=null && "true".equals(args.getString("appearance")); start(); }
    private String request(String path,String key,JSONObject body,int expected) throws Exception {
        try(Socket socket=new Socket("127.0.0.1",8080)){
            socket.setSoTimeout(120000);
            String payload=body==null?"":body.toString();
            byte[] bytes=payload.getBytes(StandardCharsets.UTF_8);
            String header=(body==null?"GET ":"POST ")+path+" HTTP/1.1\r\nHost: "+LocalApi.HOST+
                "\r\nAuthorization: Bearer "+key+"\r\nContent-Type: application/json\r\nContent-Length: "+bytes.length+"\r\n\r\n";
            socket.getOutputStream().write(header.getBytes(StandardCharsets.US_ASCII));
            socket.getOutputStream().write(bytes);
            ByteArrayOutputStream response=new ByteArrayOutputStream();
            byte[] buf=new byte[2048];int n;
            while((n=socket.getInputStream().read(buf))!=-1)response.write(buf,0,n);
            String[] parts=response.toString("UTF-8").split("\r\n\r\n",2);
            if(!parts[0].startsWith("HTTP/1.1 "+expected+" "))throw new IOException(path+" HTTP "+parts[0].split(" ")[1]);
            return parts[1];
        }
    }
    private boolean usage;
    private void usageTest(){
        Bundle result=new Bundle();
        android.content.IntentFilter filter=new android.content.IntentFilter(android.content.Intent.ACTION_VIEW);
        filter.addDataScheme("https");filter.addDataAuthority("chatgpt.com",null);
        filter.addDataPath("/settings/usage",android.os.PatternMatcher.PATTERN_LITERAL);
        ActivityMonitor monitor=addMonitor(filter,null,true);
        android.content.SharedPreferences prefs=getTargetContext().getSharedPreferences("appearance",0);
        String previous=prefs.getString("language",null);
        int code=0;
        try{
            for(String language:new String[]{"th","en"}){
                prefs.edit().putString("language",language).commit();
                Notebook n=(Notebook)startActivitySync(new android.content.Intent(getTargetContext(),Notebook.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                try{
                    int hits=monitor.getHits();
                    runOnMainSync(()->{
                        android.widget.TextView link=find(n.getWindow().getDecorView(),n.getString(R.string.usage_link));
                        if(!(link instanceof android.widget.Button))throw new AssertionError("usage button missing");
                        link.performClick();
                    });
                    if(monitor.getHits()!=hits+1)throw new IOException("Usage destination did not match");
                    result.putString(language,"button opened ChatGPT settings/usage");
                }finally{runOnMainSync(n::finish);waitForIdleSync();}
            }
            code=-1;
        }catch(Exception e){result.putString("failure",e.getMessage());}
        finally{removeMonitor(monitor);prefs.edit().putString("language",previous).commit();}
        finish(code,result);
    }
    private boolean appearance;
    private android.widget.TextView find(android.view.View view,String text){
        if(view instanceof android.widget.TextView && text.contentEquals(((android.widget.TextView)view).getText()))return (android.widget.TextView)view;
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                android.widget.TextView match=find(group.getChildAt(i),text);if(match!=null)return match;
            }
        }
        return null;
    }
    private void appearanceTest(){
        Bundle result=new Bundle();
        android.content.SharedPreferences prefs=getTargetContext().getSharedPreferences("appearance",0);
        String oldMode=prefs.getString("mode",null),oldLang=prefs.getString("language",null);
        int code=0;
        try{
            for(String mode:new String[]{"dark","light","system"}){
                boolean en=!mode.equals("light");
                prefs.edit().putString("mode",mode).putString("language",en?"en":"th").commit();
                android.content.Intent open=new android.content.Intent(getTargetContext(),Notebook.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                Notebook activity=(Notebook)startActivitySync(open);
                try{
                    boolean[] pass={false};
                    long until=android.os.SystemClock.elapsedRealtime()+45000;
                    while(!pass[0] && android.os.SystemClock.elapsedRealtime()<until){
                        runOnMainSync(()->{
                            android.view.View root=activity.getWindow().getDecorView();
                            android.view.View check=find(root,"✓"),login=find(root,en?"Sign in with ChatGPT":"เข้าสู่ระบบด้วย ChatGPT");
                            int night=activity.getResources().getConfiguration().uiMode & 48;
                            pass[0]=find(root,"Local Plan gpt")!=null && check!=null && check.getVisibility()==0 && login!=null
                                && login.getVisibility()==8 && (mode.equals("system") || night==(mode.equals("dark")?32:16));
                        });
                        if(!pass[0])Thread.sleep(250);
                    }
                    if(!pass[0])throw new IOException("UI check failed: "+mode);
                    runOnMainSync(()->find(activity.getWindow().getDecorView(),"☰").performClick());
                    waitForIdleSync();
                    result.putString(mode,en?"English, menu, idle, signed in":"Thai, menu, idle, signed in");
                }finally{runOnMainSync(activity::finish);waitForIdleSync();}
            }
            code=-1;
        }catch(Exception e){result.putString("failure",e.getMessage());}
        finally{prefs.edit().putString("mode",oldMode).putString("language",oldLang).commit();}
        finish(code,result);
    }
    @Override public void onStart(){
        if(usage){usageTest();return;}
        if(appearance){appearanceTest();return;}
        Bundle results=new Bundle();int result=0;
        Account account=new Account(getTargetContext());
        Vault testKeys=new Vault(getTargetContext(),"local_api_smoke");
        try {
            String oldKey;
            try(LocalApi first=new LocalApi(account,testKeys)){oldKey=first.key;}
            try(LocalApi second=new LocalApi(account,new Vault(getTargetContext(),"local_api_smoke"))){
                if(!oldKey.equals(second.key)) throw new IOException("key changed after reopen");
                second.rotateKey();
                request("/v1/models",oldKey,null,401);
                oldKey=second.key;
            }
            try(LocalApi api=new LocalApi(account,testKeys)){
            if(!oldKey.equals(api.key)) throw new IOException("rotation not saved");
            results.putString("key_lifecycle","persistent, rotated, previous key rejected");
            request("/health","",null,200);
            request("/v1/models","wrong",null,401);
            results.putString("transport","health 200, invalid key 401");
            JSONArray models=new JSONObject(request("/v1/models",api.key,null,200)).getJSONArray("data");
            results.putInt("models",models.length());
            String model=models.getJSONObject(0).getString("id");
            String prompt="Reply with OK.";
            JSONObject message=new JSONObject().put("role","user").put("content",prompt);
            JSONObject chat=new JSONObject().put("model",model).put("messages",new JSONArray().put(message)).put("stream",true);
            chat.put("temperature",1).put("top_p",1).put("n",1).put("frequency_penalty",0)
                .put("stop",JSONObject.NULL).put("max_tokens",1024)
                .put("stream_options",new JSONObject().put("include_usage",true));
            String stream=request("/chat/completions",api.key,chat,200);
            if(!stream.contains("prompt_tokens"))throw new IOException("missing usage");
            if(!stream.contains("chat.completion.chunk") || !stream.contains("data: [DONE]"))throw new IOException("chat stream incomplete");
            results.putString("chat_stream","completed");
            JSONObject body=new JSONObject().put("model",model).put("input",prompt);
            JSONObject response=new JSONObject(request("/v1/responses",api.key,body,200));
            if(!"completed".equals(response.optString("status")))throw new IOException("response incomplete");
            results.putString("responses","completed");
            result=-1;
            }
        }catch(Exception e){results.putString("failure",e.getMessage());}
        finish(result,results);
    }
}
