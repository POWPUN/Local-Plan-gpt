package dev.localplan.notebook;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class DesktopPlatform {
    static final String NAME = "Linux", FONT = "Dialog", VAULT_SUFFIX = "";
    private final Path entry;
    private final String launcher;

    DesktopPlatform() {
        this(xdgDir("XDG_CONFIG_HOME", ".config").resolve("autostart/local-plan-gpt.desktop"),
            System.getProperty("localplan.launcher", ""));
    }

    DesktopPlatform(Path entry, String launcher) {
        this.entry = entry;
        this.launcher = launcher;
    }

    private static Path xdgDir(String variable, String fallback) {
        String value = System.getenv(variable);
        if (value != null && Path.of(value).isAbsolute()) return Path.of(value);
        return Path.of(System.getProperty("user.home"), fallback);
    }

    static Path dataDir() {
        return xdgDir("XDG_DATA_HOME", ".local/share").resolve("local-plan-gpt");
    }

    static boolean detectDark() {
        String theme = System.getenv("GTK_THEME");
        if (theme != null && !theme.isBlank()) return theme.toLowerCase(Locale.ROOT).contains("dark");
        Process process = null;
        try {
            process = new ProcessBuilder("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            return process.waitFor(1, TimeUnit.SECONDS) && process.exitValue() == 0
                && new String(process.getInputStream().readAllBytes()).contains("prefer-dark");
        } catch (IOException ignored) {
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (process != null && process.isAlive()) process.destroyForcibly();
        }
    }

    static void browse(URI uri) throws IOException {
        new ProcessBuilder("xdg-open", uri.toASCIIString()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start();
    }

    boolean available() {
        return !launcher.isBlank() && Files.isRegularFile(Path.of(launcher)) && Files.isExecutable(Path.of(launcher));
    }

    boolean enabled() { return Files.isRegularFile(entry); }

    void setEnabled(boolean enabled) throws IOException {
        if (!enabled) {
            Files.deleteIfExists(entry);
            return;
        }
        if (!available()) throw new IOException("Open the packaged Linux launcher first.");
        if (launcher.chars().anyMatch(Character::isISOControl)) throw new IOException("Unsupported control character in launcher path.");
        // Exec quoting is interpreted after the desktop entry string escapes.
        String quoted = launcher.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
            .replace("`", "\\`").replace("%", "%%").replace("\\", "\\\\");
        String contents = "[Desktop Entry]\nType=Application\nName=Local Plan GPT\nExec=\"" + quoted + "\"\nTerminal=false\n";
        Files.createDirectories(entry.getParent());
        Path temp = Files.createTempFile(entry.getParent(), ".local-plan-", ".desktop");
        try {
            Files.writeString(temp, contents);
            Files.move(temp, entry, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
