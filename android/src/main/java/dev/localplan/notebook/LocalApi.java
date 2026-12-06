package dev.localplan.notebook;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

final class LocalApi implements AutoCloseable {
    static final String HOST = "127.0.0.1:8080";
    static final String BASE_URL="http://"+HOST+"/v1";
    private final Vault keyVault;
    volatile String key;
    private final Account account;
    private final ServerSocket listener;
    private volatile Socket active;
    LocalApi(Account account,Vault keyVault) throws Exception { this(account,keyVault,8080); }
    LocalApi(Account account,Vault keyVault,int port) throws Exception {
        this.account=account;
        this.keyVault=keyVault;
        synchronized(LocalApi.class){
            JSONObject saved=keyVault.read();
            if(saved.has("key")) key=saved.getString("key");
            else rotateKey();
        }
        listener=new ServerSocket(port,8,InetAddress.getByName("127.0.0.1"));
        new Thread(this::serve,"Local API").start();
    }
    void rotateKey() throws Exception {
        synchronized(LocalApi.class){
            byte[] random=new byte[32]; new SecureRandom().nextBytes(random);
            String fresh=Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            keyVault.save(new JSONObject().put("key",fresh));
            key=fresh;
        }
    }
    public void close(){
        try { listener.close(); } catch(IOException ignored){}
        try { Socket s=active; if(s!=null) s.close(); } catch(IOException ignored){}
    }
    private void serve(){
        while(!listener.isClosed()){
            try(Socket s=listener.accept()){
                active=s;
                if(listener.isClosed()) return;
                s.setSoTimeout(8000);
                Reply r=new Reply(s.getOutputStream());
                try { handle(new BufferedInputStream(s.getInputStream()),r); }
                catch(Bad e){ r.error(e.status,e.getMessage()); }
                catch(JSONException e){ r.error(400,"invalid_json"); }
                catch(Remote.HttpError e){ r.error(e.status,"upstream_http_"+e.status); }
                catch(Exception e){ r.error(502,"upstream_or_connection_error"); }
            }catch(IOException ignored){} finally { active=null; }
        }
    }
    static final class Bad extends IOException {
        final int status;
        Bad(int status,String message){super(message);this.status=status;}
    }
    private static String line(InputStream in,int limit) throws IOException {
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        while(b.size()<limit){
            int c=in.read(); if(c<0) throw new EOFException();
            if(c==10) return b.toString("US-ASCII").trim();
            b.write(c);
        }
        throw new Bad(431,"headers_too_large");
    }
    private void handle(InputStream in,Reply r) throws Exception {
        String[] request=line(in,2048).split(" ");
        if(request.length!=3) throw new Bad(400,"invalid_request");
        Map<String,String> h=new HashMap<>();
        for(int i=0;;i++){
            String l=line(in,4096); if(l.isEmpty()) break;
            if(i>=40) throw new Bad(431,"headers_too_large");
            int split=l.indexOf(':'); if(split<1) throw new Bad(400,"invalid_header");
            if(h.put(l.substring(0,split).toLowerCase(Locale.ROOT),l.substring(split+1).trim())!=null)
                throw new Bad(400,"duplicate_header");
        }
        if(!("127.0.0.1:"+listener.getLocalPort()).equals(h.get("host")) || h.containsKey("origin")) throw new Bad(403,"local_only");
        String path=request[1];
        if(Arrays.asList("/models","/chat/completions","/responses").contains(path)) path="/v1"+path;
        String route=request[0]+" "+path;
        if(route.equals("GET /health")){ r.json(200,new JSONObject().put("ok",true));return; }
        if(!MessageDigest.isEqual(("Bearer "+key).getBytes(StandardCharsets.UTF_8),
            h.getOrDefault("authorization","").getBytes(StandardCharsets.UTF_8))) throw new Bad(401,"invalid_local_key");
        if(route.equals("GET /v1/models")){
            JSONArray catalog=Remote.json(Remote.API+"/models",account.token(),null).getJSONArray("models");
            JSONArray models=new JSONArray();
            for(int i=0;i<catalog.length();i++){
                JSONObject m=catalog.getJSONObject(i);
                if("list".equals(m.optString("visibility"))) models.put(new JSONObject().put("id",m.getString("slug"))
                    .put("object","model").put("owned_by","openai").put("created",0));
            }
            r.json(200,new JSONObject().put("object","list").put("data",models));return;
        }
        boolean chat=route.equals("POST /v1/chat/completions");
        if(!chat && !route.equals("POST /v1/responses")) throw new Bad(404,"unknown_route");
        if(!"application/json".equalsIgnoreCase(h.getOrDefault("content-type","").split(";")[0].trim())) throw new Bad(415,"expected_json");
        if(h.containsKey("transfer-encoding")) throw new Bad(400,"use_content_length");
        int length;
        try{length=Integer.parseInt(h.getOrDefault("content-length",""));}catch(NumberFormatException e){throw new Bad(411,"length_required");}
        if(length<1 || length>262144) throw new Bad(413,"invalid_body_size");
        byte[] bytes=new byte[length]; new DataInputStream(in).readFully(bytes);
        JSONObject body=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        String model=body.getString("model");
        boolean stream=body.optBoolean("stream",false);
        Object raw=body.get(chat?"messages":"input");
        JSONArray messages=new JSONArray();
        if(!chat && raw instanceof String) messages.put(new JSONObject().put("role","user").put("content",raw));
        else if(raw instanceof JSONArray){
            JSONArray a=(JSONArray)raw;
            for(int i=0;i<a.length();i++){
                JSONObject m=a.getJSONObject(i); String role=m.getString("role");
                if(!Arrays.asList("system","developer","user","assistant").contains(role) || !(m.get("content") instanceof String))
                    throw new Bad(400,"text_messages_only");
                messages.put(new JSONObject().put("role",role.equals("system")?"developer":role).put("content",m.getString("content")));
            }
        }else throw new Bad(400,"invalid_input");
        if(messages.length()==0 || model.trim().isEmpty()) throw new Bad(400,"empty_input_or_model");
        if(body.optBoolean("store",false)) throw new Bad(400,"storage_unsupported");
        String guidance="Give age-appropriate answers for a teenage user.";
        if(!chat && body.has("instructions")) messages.put(0,prependInstruction(messages,body.getString("instructions")));
        JSONObject upstream=new JSONObject().put("model",model).put("input",messages).put("instructions",guidance).put("store",false).put("stream",true);
        boolean includeUsage=configure(body,upstream,chat);
        String id="chatcmpl-"+UUID.randomUUID();
        long created=System.currentTimeMillis()/1000;
        StringBuilder answer=new StringBuilder();
        JSONObject completed=Remote.events(account.token(),upstream,event->{
            String type=event.getString("type");
            if(stream && !r.started){
                r.start(200,"text/event-stream");
                if(chat) r.event(null,chunk(id,model,created,new JSONObject().put("role","assistant"),null).toString());
            }
            if(stream && !chat) r.event(type,event.toString());
            if(type.equals("response.output_text.delta")){
                String part=event.getString("delta");
                if(answer.length()+part.length()>1000000) throw new IOException("response_too_large");
                answer.append(part);
                if(stream && chat) r.event(null,chunk(id,model,created,new JSONObject().put("content",part),null).toString());
            }
        });
        if(stream){
            if(chat){r.event(null,chunk(id,model,created,new JSONObject(),"stop").toString());if(includeUsage){
                JSONObject usage=completed.getJSONObject("response").getJSONObject("usage");
                JSONObject summary=new JSONObject().put("prompt_tokens",usage.getInt("input_tokens"))
                    .put("completion_tokens",usage.getInt("output_tokens")).put("total_tokens",usage.getInt("total_tokens"));
                r.event(null,new JSONObject().put("id",id).put("model",model).put("created",created)
                    .put("object","chat.completion.chunk").put("choices",new JSONArray()).put("usage",summary).toString());
            }
            r.event(null,"[DONE]");}
        }else if(chat){
            JSONObject choice=new JSONObject().put("index",0).put("finish_reason","stop").put("message",new JSONObject().put("role","assistant").put("content",answer.toString()));
            r.json(200,new JSONObject().put("id",id).put("model",model).put("created",created).put("object","chat.completion").put("choices",new JSONArray().put(choice)));
        }else r.json(200,completed.getJSONObject("response"));
    }
    private static Bad unsupported(String field){
        return new Bad(400,"unsupported_parameter: "+field);
    }
    private static boolean configure(JSONObject body,JSONObject upstream,boolean chat) throws Exception {
        boolean includeUsage=false;
        Iterator<String> fields=body.keys();
        while(fields.hasNext()){
            String field=fields.next();
            if(body.isNull(field)) continue;
            Object value=body.get(field);
            switch(field){
                case "model": case "stream": case "store": continue;
                case "messages": if(chat) continue; break;
                case "input": case "instructions": if(!chat) continue; break;
                case "temperature": case "top_p":
                    if(!(value instanceof Number)) throw new Bad(400,"invalid_parameter: "+field);
                    if(((Number)value).doubleValue()!=1) upstream.put(field,value);
                    continue;
                case "max_tokens": case "max_completion_tokens": case "max_output_tokens":
                    if(chat==field.equals("max_output_tokens")) break;
                    if(upstream.has("max_output_tokens")) throw new Bad(400,"conflicting_token_limits");
                    upstream.put("max_output_tokens",value); continue;
                case "frequency_penalty": case "presence_penalty":
                    if(chat && value instanceof Number && ((Number)value).doubleValue()==0) continue;
                    break;
                case "n":
                    if(chat && value instanceof Number && ((Number)value).doubleValue()==1) continue;
                    break;
                case "stop": case "tools":
                    if(value instanceof JSONArray && ((JSONArray)value).length()==0) continue;
                    break;
                case "tool_choice":
                    if("none".equals(value) || ("auto".equals(value) && body.optJSONArray("tools")==null)) continue;
                    break;
                case "logprobs":
                    if(chat && Boolean.FALSE.equals(value)) continue;
                    break;
                case "stream_options":
                    if(!chat) break;
                    JSONObject options=body.getJSONObject(field);
                    Iterator<String> keys=options.keys();
                    while(keys.hasNext()){
                        String k=keys.next();
                        if(!k.equals("include_usage")) throw unsupported("stream_options."+k);
                    }
                    includeUsage=options.optBoolean("include_usage"); continue;
                case "response_format":
                    if(chat){
                        JSONObject format=body.getJSONObject(field);
                        if(format.length()==1 && "text".equals(format.optString("type"))) continue;
                        if("json_object".equals(format.optString("type"))){
                            upstream.put("text",new JSONObject().put("format",format)); continue;
                        }
                    }
                    break;
            }
            throw unsupported(field);
        }
        return includeUsage;
    }
    private static JSONObject prependInstruction(JSONArray messages,String text) throws JSONException {
        for(int i=messages.length();i>0;i--) messages.put(i,messages.get(i-1));
        return new JSONObject().put("role","developer").put("content",text);
    }
    private static JSONObject chunk(String id,String model,long created,JSONObject delta,String stop) throws JSONException {
        JSONObject choice=new JSONObject().put("index",0).put("delta",delta).put("finish_reason",stop==null?JSONObject.NULL:stop);
        return new JSONObject().put("id",id).put("object","chat.completion.chunk").put("created",created).put("model",model).put("choices",new JSONArray().put(choice));
    }
    private static final class Reply {
        final OutputStream out; boolean started;
        Reply(OutputStream out){this.out=out;}
        void write(String s) throws IOException {out.write(s.getBytes(StandardCharsets.UTF_8));out.flush();}
        void start(int status,String type) throws IOException{
            started=true; write("HTTP/1.1 "+status+(status==200?" OK":" Error")+"\r\nContent-Type: "+type+"; charset=utf-8\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n");
        }
        void json(int status,JSONObject body)throws IOException{start(status,"application/json");write(body.toString());}
        void event(String type,String data)throws IOException{write((type==null?"":"event: "+type+"\n")+"data: "+data+"\n\n");}
        void error(int status,String code)throws IOException{
            try{
                JSONObject body=new JSONObject().put("error",new JSONObject().put("message",code).put("code",code));
                if(started) event("error",body.toString());else json(status,body);
            }catch(JSONException impossible){throw new IOException(impossible);}
        }
    }
}
