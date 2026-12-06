package dev.localplan.notebook;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class Remote {
    static final String ISSUER = "https://auth.openai.com";
    static final String API = "https://api.openai.com/v1";
    static final String PLAN_USAGE_URL = "https://chatgpt.com/settings/usage";
    static final String DIRECT = "chatgpt.tokens.use.direct";

    static String form(String... values) throws Exception {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i += 2) {
            if (out.length() > 0) out.append('&');
            out.append(URLEncoder.encode(values[i], "UTF-8")).append('=')
                .append(URLEncoder.encode(values[i+1], "UTF-8"));
        }
        return out.toString();
    }

    static final class HttpError extends IOException {
        final int status;
        HttpError(int status){ super("บริการตอบ HTTP " + status); this.status=status; }
    }

    static HttpsURLConnection open(String url, String token, String body, String type, String accept) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(90000);
            c.setRequestProperty("Accept", accept);
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", type);
                try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int status = c.getResponseCode();
            if (status / 100 != 2) throw new HttpError(status);
            return c;
        } catch (Exception e) { c.disconnect(); throw e; }
    }

    static JSONObject json(String url, String token, String form) throws Exception {
        for (int attempt=0; ; attempt++) {
            try { return readJson(url, token, form); }
            catch (UnknownHostException e) {
                if (attempt == 2) throw new IOException("มือถือค้นหาโดเมน " + new URL(url).getHost() + " ไม่สำเร็จ ตรวจอินเทอร์เน็ตแล้วลองอีกครั้ง", e);
                Thread.sleep(attempt == 0 ? 1000 : 5000);
            }
        }
    }

    private static JSONObject readJson(String url, String token, String form) throws Exception {
        HttpsURLConnection c = open(url, token, form, "application/x-www-form-urlencoded", "application/json");
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) >= 0) {
                if (out.size() + n > 2000000) throw new IOException("ข้อมูลตอบกลับใหญ่เกินไป");
                out.write(buf, 0, n);
            }
            return new JSONObject(out.toString("UTF-8"));
        } finally { c.disconnect(); }
    }

    static JSONObject discovery() throws Exception {
        JSONObject d = json(ISSUER + "/.well-known/openid-configuration", null, null);
        if (!ISSUER.equals(d.getString("issuer"))) throw new IOException("OAuth issuer ไม่ตรง");
        for (String k : new String[]{"authorization_endpoint","jwks_uri","token_endpoint","revocation_endpoint"}) {
            if (k.equals("revocation_endpoint") && !d.has(k)) continue;
            URI u = new URI(d.getString(k));
            if (!"https".equals(u.getScheme()) || !"auth.openai.com".equals(u.getRawAuthority()))
                throw new IOException("OAuth endpoint ไม่ตรง");
        }
        return d;
    }

    static String ask(String token, String model, String input, java.util.function.Consumer<String> delta) throws Exception {
        JSONObject request = new JSONObject().put("model", model).put("input", new JSONArray().put(
            new JSONObject().put("role","user").put("content",input)))
            .put("instructions","Give age-appropriate answers for a teenage user.").put("store",false).put("stream",true);
        StringBuilder text = new StringBuilder();
        events(token,request,event -> {
            if ("response.output_text.delta".equals(event.optString("type"))) {
                String part=event.getString("delta");
                text.append(part);
                if (text.length()>1000000) throw new IOException("คำตอบยาวเกินไป");
                delta.accept(part);
            }
        });
        return text.toString();
    }

    interface EventConsumer { void accept(JSONObject event) throws Exception; }
    static JSONObject events(String token, JSONObject request, EventConsumer consumer) throws Exception {
        HttpsURLConnection c = open(API+"/responses", token, request.toString(),"application/json","text/event-stream");
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
            String line; StringBuilder event = new StringBuilder();
            while ((line = r.readLine()) != null) {
                if (line.startsWith("data:")) event.append(line.substring(5).trim()).append('\n');
                if (event.length() > 4000000) throw new IOException("เหตุการณ์ใหญ่เกินไป");
                if (!line.isEmpty() || event.length() == 0) continue;
                String data = event.toString().trim(); event.setLength(0);
                if (data.equals("[DONE]")) break;
                JSONObject obj = new JSONObject(data);
                String type=obj.getString("type");
                if (type.equals("response.incomplete") || type.equals("response.failed") || type.equals("error"))
                    throw new IOException("บริการตอบกลับไม่สำเร็จ ("+type+")");
                consumer.accept(obj);
                if (type.equals("response.completed")) return obj;
            }
            throw new IOException("การเชื่อมต่อจบก่อนคำตอบสมบูรณ์");
        } finally { c.disconnect(); }
    }
}
