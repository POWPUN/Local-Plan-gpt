package dev.localplan.notebook;

import java.io.IOException;
import java.nio.file.*;

/** A per-user Startup shortcut targeting the portable jpackage launcher. */
final class DesktopPlatform {
    static final String NAME="Windows", VAULT_SUFFIX=".dpapi", FONT="Leelawadee UI";
    static Path dataDir(){return Path.of(System.getenv("LOCALAPPDATA"),"LocalPlanNotebook");}
    static void browse(java.net.URI uri) throws IOException {java.awt.Desktop.getDesktop().browse(uri);}
    static boolean detectDark(){
        try {
            Process p=new ProcessBuilder("reg.exe","query","HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize","/v","AppsUseLightTheme").start();
            return new String(p.getInputStream().readAllBytes()).trim().endsWith("0x0");
        }catch(IOException ignored){return false;}
    }
    private final Path shortcut;
    private final String launcher;

    DesktopPlatform(){
        this(Path.of(System.getenv("APPDATA"),"Microsoft","Windows","Start Menu","Programs","Startup","Local Plan GPT.lnk"),
            System.getProperty("jpackage.app-path",""));
    }
    DesktopPlatform(Path shortcut,String launcher){this.shortcut=shortcut;this.launcher=launcher;}
    boolean available(){return !launcher.isBlank() && Files.isRegularFile(Path.of(launcher));}
    boolean enabled(){return Files.isRegularFile(shortcut);}
    void setEnabled(boolean enabled) throws Exception {
        if(!enabled){Files.deleteIfExists(shortcut);return;}
        if(!available())throw new IOException("Open the packaged Windows app to enable startup.");
        Files.createDirectories(shortcut.getParent());
        Path temp=Files.createTempFile(shortcut.getParent(),".localplan-",".lnk");
        try{
            String script="$ErrorActionPreference='Stop'; $shell=New-Object -ComObject WScript.Shell; "
                +"$link=$shell.CreateShortcut($env:LOCALPLAN_SHORTCUT); $link.TargetPath=$env:LOCALPLAN_LAUNCHER; "
                +"$link.WorkingDirectory=[IO.Path]::GetDirectoryName($env:LOCALPLAN_LAUNCHER); $link.Save()";
            Path powershell=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe");
            ProcessBuilder builder=new ProcessBuilder(powershell.toString(),"-NoProfile","-NonInteractive","-Command",script);
            builder.environment().put("LOCALPLAN_SHORTCUT",temp.toString());
            builder.environment().put("LOCALPLAN_LAUNCHER",launcher);
            Process process=builder.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            try{
                if(process.waitFor()!=0 || Files.size(temp)==0)throw new IOException("Could not create the Windows Startup shortcut.");
            }finally{process.destroy();}
            Files.move(temp,shortcut,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{Files.deleteIfExists(temp);}
    }
}
