package dev.localplan.notebook;

import android.content.*;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Account {
    private static final String SCOPES = "openid profile email offline_access resource.invoke " + Remote.DIRECT;
    final Vault vault;
    private final Context context;
    volatile ServerSocket listener;
    Account(Context c) { context = c.getApplicationContext(); vault = new Vault(c); }
    static Context languageContext(Context context){
        android.content.res.Configuration cfg=new android.content.res.Configuration(context.getResources().getConfiguration());
        cfg.setLocale(Locale.forLanguageTag(context.getSharedPreferences("appearance",0).getString("language","th")));
        return context.createConfigurationContext(cfg);
    }
    private static String encode(byte[] data) { return Base64.encodeToString(data,11); }
    private static byte[] decode(String s) { return Base64.decode(s,11); }
    private static String random() { byte[] b = new byte[32]; new SecureRandom().nextBytes(b); return encode(b); }
    void cancel() { try { if (listener != null) listener.close(); } catch(IOException ignored) {} }

    private Uri callback(ServerSocket server, String redirect, String state) throws Exception {
        long limit = SystemClock.elapsedRealtime() + 240000;
        while (SystemClock.elapsedRealtime() < limit) {
            server.setSoTimeout((int)Math.max(1,limit-SystemClock.elapsedRealtime()));
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(2000);
                InputStream in = socket.getInputStream();
                StringBuilder header = new StringBuilder();
                while (header.length() < 8192) {
                    int b = in.read();
                    if (b < 0) break;
                    header.append((char)b);
                    int n = header.length();
                    if (n >= 4 && header.substring(n-4).equals("\r\n\r\n")) break;
                }
                String[] lines = header.toString().split("\r\n");
                String[] first = lines[0].split(" ");
                boolean host = Arrays.stream(lines).filter(l -> l.regionMatches(true,0,"Host:",0,5))
                    .map(l -> l.substring(5).trim()).collect(java.util.stream.Collectors.toList())
                    .equals(Collections.singletonList("127.0.0.1:"+server.getLocalPort()));
                Uri u = first.length == 3 && first[0].equals("GET") && first[1].startsWith("/auth/callback?")
                    ? Uri.parse(redirect + first[1].substring("/auth/callback".length())) : null;
                boolean ok = host && u != null && u.getQueryParameters("state").equals(Collections.singletonList(state));
                Context strings=languageContext(context);
                String body = ok
                    ? "<!doctype html><html><meta charset='utf-8'><meta name='color-scheme' content='light dark'><meta name='viewport' content='width=device-width,initial-scale=1'>"
                      + "<title>"+strings.getString(R.string.browser_title)+"</title><main style='font:20px system-ui;padding:24px'><h2>"+strings.getString(R.string.browser_done)+"</h2>"
                      + "<p><a href='intent://resume#Intent;scheme=localplannotebook;package=dev.localplan.notebook;end'>"+strings.getString(R.string.browser_return)+"</a></p>"
                      + "<p>"+strings.getString(R.string.browser_hint)+"</p></main></html>"
                    : "Invalid request.";
                String headers = "HTTP/1.1 " + (ok ? "200 OK" : "400 Bad Request")
                    + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close"
                    + "\r\nContent-Type: text/html; charset=UTF-8\r\n\r\n";
                socket.getOutputStream().write((headers + body).getBytes(StandardCharsets.UTF_8));
                if (ok) return u;
            } catch (SocketTimeoutException ignored) {}
        }
        throw new IOException("หมดเวลาเข้าสู่ระบบ");
    }

    interface Foreground { void await() throws Exception; }

    void login(Foreground foreground) throws Exception {
        JSONObject d = Remote.discovery(), saved = vault.read();
        String host = saved.optString("host","urn:uuid:"+UUID.randomUUID());
        String previous = saved.optString("client","");
        String verifier = random(), nonce = random(), state = random();
        String redirect, code, client;
        try (ServerSocket server = new ServerSocket(0,4,InetAddress.getByName("127.0.0.1"))) {
            listener = server;
            redirect = "http://127.0.0.1:"+server.getLocalPort()+"/auth/callback";
            String query = Remote.form("client_id",previous.isEmpty()?"dynamic_agent_client":previous,
                "response_type","code","redirect_uri",redirect,"scope",SCOPES,"resource",Remote.API,
                "state",state,"nonce",nonce,"code_challenge_method","S256","code_challenge",
                encode(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))),
                "ext_agent_host_id",host,"prompt","consent");
            if (previous.isEmpty()) query += "&"+Remote.form("agent_name_hint","Local Plan gpt");
            context.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(d.getString("authorization_endpoint")+"?"+query)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Uri result = callback(server,redirect,state);
            if (result.getQueryParameter("error") != null) throw new IOException("การเข้าสู่ระบบถูกยกเลิกหรือปฏิเสธ");
            client = result.getQueryParameter("client_id");
            if (client == null) client = previous;
            if (!client.matches("[A-Za-z0-9_-]{1,200}") || client.equals("dynamic_agent_client") ||
                (!previous.isEmpty() && !client.equals(previous)) || result.getQueryParameters("client_id").size()>1 ||
                result.getQueryParameters("code").size()!=1) throw new IOException("OAuth callback ไม่สมบูรณ์");
            code = result.getQueryParameter("code");
        } finally { listener = null; }
        saved.put("client",client).put("host",host); vault.save(saved);
        foreground.await();
        JSONObject tokens = Remote.json(d.getString("token_endpoint"),null,Remote.form("grant_type","authorization_code",
            "client_id",client,"code",code,"code_verifier",verifier,"redirect_uri",redirect,"resource",Remote.API));
        String subject = verify(d,tokens.getString("id_token"),client,nonce,System.currentTimeMillis());
        if (saved.has("subject") && !subject.equals(saved.getString("subject"))) throw new IOException("บัญชีไม่ตรงกับเซสชันเดิม");
        storeTokens(saved,tokens,subject,System.currentTimeMillis());
    }

    private String verify(JSONObject discovery, String jwt, String client, String nonce, long received) throws Exception {
        String[] parts = jwt.split("\\.");
        if (parts.length != 3) throw new IOException("ID token ไม่สมบูรณ์");
        JSONObject header = new JSONObject(new String(decode(parts[0]),"UTF-8"));
        if (!"RS256".equals(header.getString("alg")) || header.has("crit")) throw new IOException("ลายเซ็นไม่รองรับ");
        JSONArray keys = Remote.json(discovery.getString("jwks_uri"),null,null).getJSONArray("keys");
        boolean valid = false;
        for (int i=0;i<keys.length();i++) {
            JSONObject k = keys.getJSONObject(i);
            if (!header.getString("kid").equals(k.optString("kid")) || !"RSA".equals(k.optString("kty")) ||
                !"sig".equals(k.optString("use","sig")) || !"RS256".equals(k.optString("alg","RS256"))) continue;
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(
                new BigInteger(1,decode(k.getString("n"))),new BigInteger(1,decode(k.getString("e")))));
            Signature sig = Signature.getInstance("SHA256withRSA"); sig.initVerify(key);
            sig.update((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII));
            valid = sig.verify(decode(parts[2])); if(valid) break;
        }
        if (!valid) throw new IOException("ตรวจลายเซ็นบัญชีไม่ผ่าน");
        JSONObject p = new JSONObject(new String(decode(parts[1]),"UTF-8"));
        JSONArray audience = p.optJSONArray("aud");
        boolean match = client.equals(p.optString("aud"));
        if (audience != null) {
            for (int i=0;i<audience.length();i++) match |= client.equals(audience.getString(i));
            if (audience.length()>1 && !p.has("azp")) match=false;
        }
        long now = received/1000;
        if (!match || !client.equals(p.optString("azp",client)) || !Remote.ISSUER.equals(p.getString("iss")) ||
            p.getLong("exp")<now-5 || p.getLong("iat")>now+5 || p.optLong("nbf",0)>now+5 ||
            (nonce!=null && !nonce.equals(p.getString("nonce"))) || p.getString("sub").isEmpty())
            throw new IOException("ตรวจข้อมูลยืนยันบัญชีไม่ผ่าน");
        return p.getString("sub");
    }

    private void storeTokens(JSONObject saved, JSONObject t, String sub, long received) throws Exception {
        String scopes=t.getString("scope");
        if (!Arrays.asList(scopes.split("\\s+")).contains(Remote.DIRECT)) throw new IOException("บัญชียังไม่ได้อนุญาตให้ใช้แผน");
        if (!"bearer".equalsIgnoreCase(t.getString("token_type")) || t.getLong("expires_in")<=0 ||
            t.getString("access_token").isEmpty() || t.getString("refresh_token").isEmpty()) throw new IOException("ข้อมูลเซสชันไม่ครบ");
        if(t.has("id_token")){
            // Both callers verify this ID token and its subject before storing credentials.
            JSONObject claims=new JSONObject(new String(decode(t.getString("id_token").split("\\.")[1]),"UTF-8"));
            String name=claims.optString("name","").trim();
            if(name.isEmpty()) name=claims.optString("email","").trim();
            if(!name.isEmpty()) saved.put("displayName",name);
        }
        saved.put("scope",scopes).put("subject",sub).put("access",t.getString("access_token"))
            .put("refresh",t.getString("refresh_token")).put("expires",received+t.getLong("expires_in")*1000);
        saved.remove("pending"); vault.save(saved);
    }

    synchronized String displayName() throws Exception {
        JSONObject saved=vault.read();
        String cached=saved.optString("displayName");
        if(!cached.isEmpty()) return cached;
        // Older versions saved only the verified subject. Fetch profile data for that same subject.
        String subject=saved.optString("subject");
        if(subject.isEmpty()) return "";
        try {
            String endpoint=Remote.discovery().optString("userinfo_endpoint");
            URI uri=new URI(endpoint);
            if("https".equals(uri.getScheme()) && "auth.openai.com".equals(uri.getRawAuthority())){
                JSONObject profile=Remote.json(endpoint,token(),null);
                if(subject.equals(profile.optString("sub"))){
                    String name=profile.optString("name","").trim();
                    if(name.isEmpty()) name=profile.optString("email","").trim();
                    if(!name.isEmpty()){
                        JSONObject current=vault.read();
                        if(subject.equals(current.optString("subject"))) vault.save(current.put("displayName",name));
                        return name;
                    }
                }
            }
        } catch(Exception unavailable){ /* The verified account ID remains available offline. */ }
        // Upgrade a pre-profile session once through the normal verified refresh flow.
        JSONObject current=vault.read();
        if(!current.optBoolean("profileRefreshAttempted") && subject.equals(current.optString("subject"))){
            current.put("profileRefreshAttempted",true);
            vault.save(current);
            try { token(true); } catch(Exception unavailable){ return subject; }
            return vault.read().optString("displayName",subject);
        }
        return subject;
    }

    synchronized String token() throws Exception { return token(false); }
    private String token(boolean renew) throws Exception {
        JSONObject s=vault.read();
        if (!s.has("access")) throw new IOException("กรุณาเข้าสู่ระบบ");
        if (!renew && !s.has("pending") && s.getLong("expires")>System.currentTimeMillis()+60000) return s.getString("access");
        JSONObject d=Remote.discovery(), t=s.optJSONObject("pending");
        if (t==null) {
            t=Remote.json(d.getString("token_endpoint"),null,Remote.form("grant_type","refresh_token","client_id",s.getString("client"),
                "refresh_token",s.getString("refresh"),"resource",Remote.API));
            if(!t.has("scope")) t.put("scope",s.getString("scope"));
            if(!t.has("refresh_token")) t.put("refresh_token",s.getString("refresh"));
            s.put("pending",t).put("received",System.currentTimeMillis()); vault.save(s);
        }
        String sub=s.getString("subject");
        if(t.has("id_token") && !sub.equals(verify(d,t.getString("id_token"),s.getString("client"),null,s.getLong("received"))))
            throw new IOException("บัญชีไม่ตรงกับเซสชันเดิม");
        storeTokens(s,t,sub,s.getLong("received")); return s.getString("access");
    }

    void logout() throws Exception {
        JSONObject s;
        try { s=vault.read(); } finally { vault.clear(); }
        if (!s.has("refresh")) return;
        try {
            String refresh = s.optJSONObject("pending")==null ? s.getString("refresh") : s.getJSONObject("pending").getString("refresh_token");
            HttpsURLConnection c=Remote.open(Remote.discovery().getString("revocation_endpoint"),null,
                Remote.form("token",refresh,"token_type_hint","refresh_token","client_id",s.getString("client")),
                "application/x-www-form-urlencoded","application/json"); c.disconnect();
        } catch(Exception e) { throw new IOException("ลบเซสชันบนมือถือแล้ว แต่ยืนยันการเพิกถอนกับบริการไม่ได้"); }
    }
}
