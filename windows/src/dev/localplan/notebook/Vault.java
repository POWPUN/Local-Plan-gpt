package dev.localplan.notebook;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Base64;
import org.json.JSONObject;

/** The key file is compatible with the existing Windows launcher. Session data belongs to this OAuth client. */
final class Vault {
    private final Path path;
    private final boolean localKey;
    Vault(Path path, boolean localKey) { this.path=path; this.localKey=localKey; }

    private byte[] transform(byte[] data, boolean encrypt) throws Exception {
        Path ps=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe");
        String command="$ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Security; "
            +"$bytes=[Convert]::FromBase64String([Console]::In.ReadToEnd()); "
            +"$out=[Security.Cryptography.ProtectedData]::"+(encrypt?"Protect":"Unprotect")
            +"($bytes,$null,'CurrentUser'); [Console]::Write([Convert]::ToBase64String($out))";
        Process p=new ProcessBuilder(ps.toString(),"-NoProfile","-NonInteractive","-Command",command)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            try(OutputStream stdin=p.getOutputStream()){stdin.write(Base64.getEncoder().encode(data));}
            byte[] result=p.getInputStream().readAllBytes();
            if(p.waitFor()!=0) throw new IOException("Windows DPAPI failed");
            return Base64.getDecoder().decode(result);
        } finally {p.destroy();}
    }

    synchronized JSONObject read() throws Exception {
        if(Files.notExists(path)) return new JSONObject();
        String plain=new String(transform(Files.readAllBytes(path),false),StandardCharsets.UTF_8);
        return localKey ? new JSONObject().put("key",plain) : new JSONObject(plain);
    }
    synchronized void save(JSONObject value) throws Exception {
        byte[] bytes=(localKey?value.getString("key"):value.toString()).getBytes(StandardCharsets.UTF_8);
        Files.createDirectories(path.getParent());
        Path tmp=Files.createTempFile(path.getParent(),".vault-", ".tmp");
        try {
            Files.write(tmp,transform(bytes,true));
            Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally {Files.deleteIfExists(tmp);}
    }
    synchronized void clear() throws IOException { Files.deleteIfExists(path); }
}
