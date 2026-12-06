package dev.localplan.notebook;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Secrets live in the desktop's Secret Service collection. The path is only an item identifier. */
final class Vault {
    private final String id;
    private final String label;

    Vault(Path path, boolean localKey) {
        id = path.toAbsolutePath().normalize().toString();
        label = "Local Plan GPT " + (localKey ? "Local API key" : "account session");
    }

    synchronized JSONObject read() throws IOException {
        String value = run("lookup", null);
        return value.isEmpty() ? new JSONObject() : new JSONObject(value);
    }

    synchronized void save(JSONObject value) throws IOException { run("store", value.toString()); }
    synchronized void clear() throws IOException { run("clear", null); }

    private String run(String operation, String input) throws IOException {
        var args = new ArrayList<>(List.of("secret-tool", operation));
        if (input != null) args.add("--label=" + label);
        args.addAll(List.of("application", "local-plan-gpt", "item", id));
        Process process;
        try {
            process = new ProcessBuilder(args).redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new IOException("Install secret-tool (libsecret-tools) to use the desktop keyring.", e);
        }
        try {
            try (var stdin = process.getOutputStream()) {
                if (input != null) stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            int status = process.waitFor();
            if (status == 0) return output;
            if (input == null && status == 1 && output.isEmpty()) return ""; // No matching item.
            throw new IOException("Desktop keyring " + operation + " failed. Check that Secret Service is running and unlocked.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Desktop keyring operation interrupted.", e);
        } finally {
            process.destroy();
        }
    }
}
