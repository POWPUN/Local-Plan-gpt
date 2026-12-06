package dev.localplan.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.cert.Certificate;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

/** Isolated upstream and encrypted fixtures; local HTTP, platform secret storage and stream handling are real. */
public final class DesktopSmoke {
    private static final String answer="เริ่มเกม";
    private static final AtomicReference<JSONObject> submitted=new AtomicReference<>();
    static void require(boolean condition,String label){if(!condition)throw new AssertionError(label);}
    static void choose(javax.swing.JButton item){
        require(item.isEnabled(),"enabled menu action: "+item.getText());
        item.doClick();
    }
    static javax.swing.JCheckBox findSwitch(java.awt.Container parent,String name){
        for(java.awt.Component child:parent.getComponents()){
            if(child instanceof javax.swing.JCheckBox toggle && name.equals(toggle.getAccessibleContext().getAccessibleName()))return toggle;
            if(child instanceof java.awt.Container nested){
                var match=findSwitch(nested,name);
                if(match!=null)return match;
            }
        }
        return null;
    }
    static class Upstream extends HttpsURLConnection {
        ByteArrayOutputStream body=new ByteArrayOutputStream();
        Upstream(URL u){super(u);}
        public void connect(){} public void disconnect(){} public boolean usingProxy(){return false;}
        public String getCipherSuite(){return "";} public Certificate[] getServerCertificates(){return null;}
        public Certificate[] getLocalCertificates(){return null;}
        public int getResponseCode(){return 200;}
        public OutputStream getOutputStream(){return body;}
        public InputStream getInputStream(){
            String result;
            if(url.getPath().equals("/v1/models"))result="{\"models\":[{\"visibility\":\"list\",\"display_name\":\"Test Model\",\"slug\":\"fixture\"}]}";
            else if(url.getPath().equals("/v1/responses")){
                JSONObject request=new JSONObject(body.toString(StandardCharsets.UTF_8));submitted.set(request);
                require(request.getBoolean("stream")&&!request.getBoolean("store"),"SIWC flags");
                result="data: "+new JSONObject().put("type","response.output_text.delta").put("delta",answer)+"\n\n"
                    +"data: {\"type\":\"response.completed\",\"response\":{\"id\":\"fixture\",\"object\":\"response\",\"status\":\"completed\",\"usage\":{\"input_tokens\":2,\"output_tokens\":1,\"total_tokens\":3}}}\n\n";
            }else throw new AssertionError(url.getPath());
            return new ByteArrayInputStream(result.getBytes(StandardCharsets.UTF_8));
        }
    }
    static String call(int port,String path,String key,JSONObject payload,int expected) throws Exception {
        HttpURLConnection c=(HttpURLConnection)URI.create("http://127.0.0.1:"+port+path).toURL().openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(4000);c.setReadTimeout(10000);c.setRequestProperty("Authorization","Bearer "+key);
        if(payload!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
            try(OutputStream out=c.getOutputStream()){out.write(payload.toString().getBytes(StandardCharsets.UTF_8));}}
        try{require(c.getResponseCode()==expected,path+" "+c.getResponseCode());
            try(InputStream in=expected<400?c.getInputStream():c.getErrorStream()){return new String(in.readAllBytes(),StandardCharsets.UTF_8);}
        }finally{c.disconnect();}
    }
    static void waitUi(DesktopNotebook ui) throws Exception {
        long deadline=System.nanoTime()+30_000_000_000L;
        while(System.nanoTime()<deadline){
            boolean[] idle={false};
            javax.swing.SwingUtilities.invokeAndWait(()->idle[0]=!ui.busy);
            if(idle[0])return;
            Thread.sleep(50);
        }
        throw new AssertionError("UI timeout");
    }
    static void uiTest(Path tmp,int port) throws Exception {
        java.util.prefs.Preferences prefs=java.util.prefs.Preferences.userRoot().node("dev/localplan/tests/"+UUID.randomUUID());
        DesktopNotebook[] ref=new DesktopNotebook[1];
        try {
            javax.swing.SwingUtilities.invokeAndWait(()->{ref[0]=new DesktopNotebook(tmp,prefs);ref[0].port=port;});
            DesktopNotebook ui=ref[0];
            ui.account.vault.save(new JSONObject().put("access","test-only").put("displayName","Test account").put("expires",System.currentTimeMillis()+1000000));
            javax.swing.SwingUtilities.invokeAndWait(ui::open);waitUi(ui);
            javax.swing.SwingUtilities.invokeAndWait(()->{
                prefs.putBoolean("motion",true);ui.render();
                ui.navigate(true);
                require(((DesktopNotebook.Workspace)ui.content).entrance.value()>0,"page transition starts");
            });
            long transitionDeadline=System.nanoTime()+2_000_000_000L;
            boolean[] settled={false};
            while(!settled[0] && System.nanoTime()<transitionDeadline){
                javax.swing.SwingUtilities.invokeAndWait(()->settled[0]=((DesktopNotebook.Workspace)ui.content).entrance.value()==0f);
                if(!settled[0])Thread.sleep(20);
            }
            require(settled[0],"page transition finishes");
            javax.swing.SwingUtilities.invokeAndWait(()->{
                prefs.putBoolean("motion",false);ui.navigate(false);
                require(((DesktopNotebook.Workspace)ui.content).entrance.value()==0f,"reduced motion applies immediately");
            });
            javax.swing.SwingUtilities.invokeAndWait(()->{
                require(ui.connected && "fixture".equals(ui.choice),"account catalog in window");
                prefs.put("mode","light");prefs.put("language","en");ui.render();
                ui.frame.setSize(1000,700);ui.frame.validate();
                ui.prompt.setText("draft");
                require(((DesktopNotebook.Workspace)ui.content).wide,"wide workspace");
                ui.navigation.preferences.doClick();ui.frame.validate();
                require(ui.settings && !ui.prompt.isShowing(),"settings page replaces the Run workspace");
                if(java.awt.SystemTray.isSupported()){
                    var minimize=findSwitch(ui.content,"Minimize to system tray");
                    var close=findSwitch(ui.content,"Close to system tray");
                    minimize.doClick();
                    require(prefs.getBoolean("minimizeToTray",false)&&!close.isSelected(),"independent minimize preference");
                    close.doClick();
                    require(prefs.getBoolean("closeToTray",false),"close preference saved");
                }
                ui.navigation.run.doClick();ui.frame.validate();
                require(ui.prompt.isShowing() && "draft".equals(ui.prompt.getText()),"draft survives navigation");
                ui.portPicker.setValue(54321);
                require(ui.address.getText().equals("http://127.0.0.1:54321/v1"),"URL tracks selected port");
                ui.portPicker.setValue(port);
                ui.frame.setSize(460,640);ui.frame.validate();
                require(!((DesktopNotebook.Workspace)ui.content).wide,"compact workspace");
                require("draft".equals(ui.prompt.getText()),"draft survives snap");
                ui.frame.setSize(1000,700);ui.frame.validate();
                require("Ask a question".equals(ui.t("ask"))&&!ui.dark(),"English light");
                prefs.put("mode","dark");prefs.put("language","th");ui.render();
                require("ส่งคำถาม".equals(ui.t("ask"))&&ui.dark(),"Thai dark");
                ui.prompt.setText("Start");
                var key=javax.swing.KeyStroke.getKeyStroke("ctrl ENTER");
                var root=ui.frame.getRootPane();
                Object action=root.getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).get(key);
                root.getActionMap().get(action).actionPerformed(null);
                require(ui.prompt.getCursor().getType()==java.awt.Cursor.WAIT_CURSOR,"wait cursor over editor");
                require(ui.frame.getCursor().getType()==java.awt.Cursor.WAIT_CURSOR,"busy window cursor");
            });waitUi(ui);
            javax.swing.SwingUtilities.invokeAndWait(()->{
                require(ui.prompt.getCursor().getType()!=java.awt.Cursor.WAIT_CURSOR,"editor cursor restored after response");
                ui.job("loading_models",()->{throw new IOException("fixture load failure");});
                require(ui.modelPicker.getCursor().getType()==java.awt.Cursor.WAIT_CURSOR,"wait cursor while loading models");
            });waitUi(ui);
            javax.swing.SwingUtilities.invokeAndWait(()->{
                require(ui.frame.getCursor().getType()!=java.awt.Cursor.WAIT_CURSOR &&
                    ui.modelPicker.getCursor().getType()!=java.awt.Cursor.WAIT_CURSOR,"cursor restored after error");
            });
            javax.swing.SwingUtilities.invokeAndWait(()->{require(answer.equals(ui.answer.getText()),"visible answer");ui.toggleApi();});waitUi(ui);
            require(call(port,"/health","",null,200).contains("true"),"UI API start");
            if(java.awt.SystemTray.isSupported()){
                javax.swing.SwingUtilities.invokeAndWait(()->{
                    require(ui.tray!=null,"tray available with Run visible");
                    TrayMenu menu=ui.trayMenu;
                    var rightClick=new java.awt.event.MouseEvent(ui.frame,java.awt.event.MouseEvent.MOUSE_RELEASED,
                        System.currentTimeMillis(),0,0,0,1,true,java.awt.event.MouseEvent.BUTTON3);
                    for(var listener:ui.tray.getMouseListeners())listener.mouseReleased(rightClick);
                    require(menu.window.isShowing() && menu.api.isShowing(),"tray right-click opens action menu");
                    require(menu.copyKey.isEnabled(),"copy key available when API is running");
                    for(var item:List.of(menu.run,menu.api,menu.copyUrl,menu.copyKey,menu.settings,menu.credits,menu.quit))
                        require(item.getFont().canDisplayUpTo(item.getText())==-1,"menu font supports "+item.getText());
                    menu.dismiss();
                    prefs.putBoolean("closeToTray",true);prefs.putBoolean("background",true);
                    ui.closeWindow();choose(menu.api);
                    require(ui.api==null && !ui.frame.isVisible() && !menu.copyKey.isEnabled(),"tray stops API while hidden");
                    choose(menu.api);
                    require(!menu.api.isEnabled(),"tray prevents duplicate starts");
                });
                waitUi(ui);
                require(call(port,"/health","",null,200).contains("true"),"tray started local HTTP listener");
                javax.swing.SwingUtilities.invokeAndWait(()->{
                    require(!ui.frame.isVisible(),"background start keeps window hidden");
                    TrayMenu menu=ui.trayMenu;
                    choose(menu.settings);
                    require(ui.settings && ui.frame.isVisible(),"tray opens Settings");
                    prefs.put("language","en");ui.render();
                    require(menu.credits.getText().equals("View credits"),"tray language follows app");
                    choose(menu.run);require(!ui.settings && ui.frame.isVisible(),"tray opens Run");
                    prefs.put("language","th");ui.render();
                });
                System.out.println("PASS: installed tray menu, Thai glyph coverage, hidden API start/stop, Run, Settings and language change");
            }
            javax.swing.SwingUtilities.invokeAndWait(()->{
                if(java.awt.SystemTray.isSupported()){
                    prefs.putBoolean("background",true);prefs.putBoolean("closeToTray",true);ui.closeWindow();
                    require(!ui.frame.isVisible()&&ui.tray!=null,"background tray");ui.restore();
                    require(ui.frame.isVisible()&&ui.tray!=null&&ui.api!=null,"restore keeps tray controls and background API running");
                }
                ui.toggleApi();require(ui.api==null,"UI API stop");
                if(java.awt.SystemTray.isSupported()){
                    prefs.putBoolean("minimizeToTray",true);
                    ui.frame.dispatchEvent(new java.awt.event.WindowEvent(ui.frame,java.awt.event.WindowEvent.WINDOW_ICONIFIED));
                    require(!ui.frame.isVisible()&&ui.tray!=null,"minimize to tray without running API");ui.restore();
                }
            });
            System.out.println("PASS: account window, themes, languages, model selection, streamed answer, start/stop, background when available");
        }finally{
            if(ref[0]!=null)javax.swing.SwingUtilities.invokeAndWait(()->{
                if(ref[0].api!=null)ref[0].api.close();
                if(ref[0].tray!=null)java.awt.SystemTray.getSystemTray().remove(ref[0].tray);
                if(ref[0].trayMenu!=null)ref[0].trayMenu.window.dispose();
                ref[0].worker.shutdownNow();ref[0].frame.dispose();
            });
            prefs.removeNode();
            if(ref[0]!=null){ref[0].account.vault.clear();ref[0].keyVault.clear();}
        }
    }
    public static void main(String[] args) throws Exception {
        URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){
            protected URLConnection openConnection(URL url){return new Upstream(url);}
        }:null);
        Path tmp=Files.createTempDirectory("local-plan-smoke");
        Vault keys=new Vault(tmp.resolve("key"),true);
        Vault session=new Vault(tmp.resolve("session"),false);
        Account account=new Account(session);
        try{
            Path link=tmp.resolve(DesktopPlatform.NAME.equals("Windows")?"Startup link.lnk":"startup.desktop");
            DesktopPlatform startup=new DesktopPlatform(link,ProcessHandle.current().info().command().orElseThrow());
            startup.setEnabled(true);require(startup.enabled()&&Files.size(link)>0,"isolated desktop startup entry");
            startup.setEnabled(false);require(!startup.enabled(),"remove isolated startup shortcut");
            session.save(new JSONObject().put("access","test-only").put("expires",System.currentTimeMillis()+1000000));
            if(Files.exists(tmp.resolve("session")))
                require(!Files.readString(tmp.resolve("session"),StandardCharsets.ISO_8859_1).contains("test-only"),"encryption");
            require("test-only".equals(session.read().optString("access")),"vault round trip");
            int port;try(ServerSocket probe=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=probe.getLocalPort();}
            String rotated;
            try(LocalApi api=new LocalApi(account,keys,port)){
                call(port,"/health","",null,200);
                call(port,"/v1/models","invalid",null,401);
                require(call(port,"/v1/models",api.key,null,200).contains("fixture"),"models");
                String old=api.key;api.rotateKey();rotated=api.key;
                call(port,"/v1/models",old,null,401);
                JSONObject chat=new JSONObject().put("model","fixture").put("messages",new JSONArray().put(new JSONObject().put("role","user").put("content","Start")));
                require(call(port,"/v1/chat/completions",api.key,chat,200).contains(answer),"chat JSON");
                String stream=call(port,"/chat/completions",api.key,chat.put("stream",true).put("stream_options",new JSONObject().put("include_usage",true)),200);
                require(stream.contains(answer)&&stream.contains("[DONE]")&&stream.contains("prompt_tokens"),"chat SSE");
                JSONObject response=new JSONObject().put("model","fixture").put("input","Start");
                require(call(port,"/v1/responses",api.key,response,200).contains("completed"),"responses JSON");
                require(call(port,"/responses",api.key,response.put("stream",true),200).contains("event: response.completed"),"responses SSE");
                require(submitted.get().getJSONArray("input").getJSONObject(0).getString("content").equals("Start"),"content");
                StringBuilder delta=new StringBuilder();
                require(Remote.ask(account.token(),"fixture","Start",delta::append).equals(answer)&&delta.toString().equals(answer),"UI stream");
            }
            try(LocalApi api=new LocalApi(account,keys,port)){require(rotated.equals(api.key),"key persistence");}
            uiTest(tmp,port);
            account.logout();require(!session.read().has("access"),"logout");
            System.out.println("PASS: secret storage, health, authentication, catalog, rotation, restart, chat JSON/SSE, responses JSON/SSE, incremental text, logout");
        } finally {session.clear();keys.clear();Files.deleteIfExists(tmp);}
    }
}

