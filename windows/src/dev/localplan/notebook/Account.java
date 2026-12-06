package dev.localplan.notebook;

import java.net.URI;
import org.json.JSONObject;

final class Account extends SessionAccount {
    Account(Vault vault) { super(vault); }
    @Override void rememberProfile(JSONObject saved,JSONObject profile){
        String email=profile.optString("email","").trim();
        if(!email.isBlank())saved.put("email",email);
        JSONObject auth=profile.optJSONObject("https://api.openai.com/auth");
        String plan=auth==null?"":auth.optString("chatgpt_plan_type","").trim();
        if(!plan.isBlank())saved.put("plan",plan);
    }
    @Override void openBrowser(String url) throws Exception { DesktopPlatform.browse(URI.create(url)); }
    @Override String callbackPage(boolean ok) {
        return ok ? "<!doctype html><meta charset=utf-8><title>Local Plan gpt</title><h2>Local Plan gpt</h2><p>Return to Local Plan gpt to continue.</p><p>กลับไปยังแอป Local Plan gpt เพื่อดำเนินการต่อ</p>" : "Invalid request.";
    }
}
