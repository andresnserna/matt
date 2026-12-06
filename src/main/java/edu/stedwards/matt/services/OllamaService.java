package edu.stedwards.matt.services;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OllamaService {
    private static final String OLLAMA_TAGS_URL = "http://localhost:11434/api/tags";
    private static final String OLLAMA_GENERATE_URL = "http://localhost:11434/api/generate";
    private static final Pattern TAG_NAME_PATTERN = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern RESPONSE_MODEL_PATTERN = Pattern.compile("\"model\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern RESPONSE_TEXT_PATTERN = Pattern.compile("\"response\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    /** Run the Ollama model-list operation and return installed model names. */
    public List<String> listInstalledModels() {
        Set<String> models = new LinkedHashSet<>();

        String cliOutput = runOllamaCommand(5, "list");
        if (cliOutput != null && !cliOutput.isBlank()) {
            String[] lines = cliOutput.split("\\r?\\n");
            boolean passedHeader = false;
            for (String line : lines) {
                if (line == null || line.isBlank()) {
                    continue;
                }
                String trimmed = line.trim();
                if (!passedHeader) {
                    if (trimmed.toUpperCase(Locale.ROOT).startsWith("NAME")) {
                        passedHeader = true;
                    }
                    continue;
                }
                String[] cols = trimmed.split("\\s+");
                if (cols.length > 0 && !cols[0].isBlank()) {
                    models.add(cols[0].trim());
                }
            }
        }

        if (models.isEmpty()) {
            models.addAll(fetchModelsFromApi());
        }

        return new ArrayList<>(models);
    }

    /** Run the Ollama model-inspection operation and return its raw detail output. */
    public String getModelDetails(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return "";
        }
        String output = runOllamaCommand(8, "show", modelName.trim());
        return output != null ? output : "";
    }

    /** Inspect the local Ollama process state and report Running, Idle, or Disconnected. */
    public String getOllamaStatus() {
        String psOutput = runOllamaCommand(5, "ps");
        String parsed = OllamaUtils.parseStatus(psOutput);
        if (parsed != null && !"Disconnected".equals(parsed)) {
            return parsed;
        }
        boolean running = isRunning();
        System.out.println("[OllamaService] getOllamaStatus -> ps status=" + parsed + ", isRunning=" + running);
        return running ? "Idle" : "Disconnected";
    }

    /** Start or select the requested model as the active local runner. */
    public void refreshModelSelection(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            return;
        }
        if (!ensureRunning()) {
            System.err.println("[OllamaService] Cannot load model '" + modelName + "': Ollama server is not reachable.");
            return;
        }

        String escapedModel = modelName.trim().replace("\\", "\\\\").replace("\"", "\\\"");
        String payload = "{\"model\":\"" + escapedModel + "\",\"prompt\":\"\",\"stream\":false,\"keep_alive\":\"10m\"}";

        try {
            System.out.println("[OllamaService] Preloading model '" + modelName + "' via " + OLLAMA_GENERATE_URL);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_GENERATE_URL))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            System.out.println("[OllamaService] Preload response status=" + response.statusCode() + " for model '" + modelName + "'");
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                System.err.println("[OllamaService] Ollama preload returned HTTP " + response.statusCode() + " for model " + modelName);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[OllamaService] Model preload interrupted: " + e.getMessage());
            e.printStackTrace();
        } catch (IOException e) {
            System.err.println("[OllamaService] Could not preload Ollama model '" + modelName + "': " + e.getMessage());
            e.printStackTrace();
        }
    }

    /** Parse the current Ollama process output and return the active runner name. */
    public String getCurrentRunner() {
        String psOutput = runOllamaCommand(5, "ps");
        return OllamaUtils.parseCurrentRunner(psOutput);
    }

    /** Checks if the local Ollama server is currently running and reachable. */
    public boolean isRunning() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_TAGS_URL))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            boolean ok = response.statusCode() == 200;
            if (!ok) {
                System.err.println("[OllamaService] isRunning check got HTTP " + response.statusCode() + " from " + OLLAMA_TAGS_URL);
            }
            return ok;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[OllamaService] isRunning interrupted: " + e.getMessage());
            return false;
        } catch (IOException e) {
            System.err.println("[OllamaService] isRunning failed (" + e.getClass().getSimpleName() + "): " + e.getMessage());
            return false;
        }
    }

    /**
     * Checks from the onboarding setup Next action whether Ollama is running and reachable.
     * Returns false when the check fails so the setup screen can show an error popup and
     * remain on the current screen instead of navigating to résumé upload.
     */
    public boolean checkSetupCanContinue() {
        return isRunning();
    }

    /**
     * Sends a simple "hello" prompt to the selected model and verifies that Ollama
     * returns a non-empty response whose sender "model" field matches the requested model.
     */
    public boolean testModelConnection(String modelName) {
        if (modelName == null || modelName.isBlank()) {
            System.err.println("[OllamaService] testModelConnection: modelName is blank");
            return false;
        }
        if (!isRunning()) {
            System.err.println("[OllamaService] testModelConnection: Ollama is not running");
            return false;
        }

        String trimmedModel = modelName.trim();
        String escapedModel = trimmedModel.replace("\\", "\\\\").replace("\"", "\\\"");
        String payload = "{\"model\":\"" + escapedModel + "\",\"prompt\":\"hello\",\"stream\":false}";

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_GENERATE_URL))
                    .timeout(Duration.ofSeconds(45))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) {
                System.err.println("[OllamaService] testModelConnection failed: HTTP " + response.statusCode());
                return false;
            }

            String body = response.body();
            Matcher modelMatcher = RESPONSE_MODEL_PATTERN.matcher(body);
            if (!modelMatcher.find()) {
                System.err.println("[OllamaService] testModelConnection: missing model field in response");
                return false;
            }
            String returnedModel = modelMatcher.group(1).trim();

            Matcher textMatcher = RESPONSE_TEXT_PATTERN.matcher(body);
            boolean hasResponseText = textMatcher.find() && !textMatcher.group(1).isBlank();

            boolean modelMatches = returnedModel.equalsIgnoreCase(trimmedModel)
                    || returnedModel.equalsIgnoreCase(trimmedModel + ":latest")
                    || (trimmedModel.endsWith(":latest")
                        && returnedModel.equalsIgnoreCase(trimmedModel.substring(0, trimmedModel.length() - 7)));

            if (!modelMatches || !hasResponseText) {
                System.err.println("[OllamaService] testModelConnection mismatch: requested=" + trimmedModel
                        + ", returned=" + returnedModel + ", hasResponseText=" + hasResponseText);
            }
            return modelMatches && hasResponseText;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[OllamaService] testModelConnection interrupted: " + e.getMessage());
            return false;
        } catch (IOException e) {
            System.err.println("[OllamaService] Model verification failed for '" + trimmedModel + "': " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    /** Starts the Ollama server process if it is not already running. */
    public boolean ensureRunning() {
        if (isRunning()) {
            return true;
        }

        try {
            System.out.println("[OllamaService] Ollama not reachable; attempting auto-start...");
            String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("win")) {
                pb = new ProcessBuilder("cmd.exe", "/c", "ollama serve");
            } else if (os.contains("mac")) {
                pb = new ProcessBuilder("/bin/sh", "-c", "ollama serve");
            } else {
                pb = new ProcessBuilder("ollama", "serve");
            }
            pb.redirectErrorStream(true);
            pb.start();

            for (int i = 0; i < 5; i++) {
                Thread.sleep(1000);
                if (isRunning()) {
                    System.out.println("[OllamaService] Ollama service started automatically.");
                    return true;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("[OllamaService] Auto-start interrupted: " + e.getMessage());
        } catch (Exception e) {
            System.err.println("[OllamaService] Could not auto-start Ollama: " + e.getMessage());
            e.printStackTrace();
        }
        boolean runningNow = isRunning();
        System.err.println("[OllamaService] ensureRunning finished; isRunning=" + runningNow);
        return runningNow;
    }

    /** Validates the API key format and verifies that the Ollama service is reachable. */
    public boolean validateApiKey(String apiKey) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return ensureRunning();
        }
        return apiKey.trim().length() >= 5 && ensureRunning();
    }

    private String runOllamaCommand(int timeoutSeconds, String... args) {
        List<String> command = new ArrayList<>();
        command.add("ollama");
        for (String arg : args) {
            command.add(arg);
        }

        Process process = null;
        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            process = pb.start();

            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                System.err.println("[OllamaService] Command timed out after " + timeoutSeconds + "s: " + String.join(" ", command));
                process.destroyForcibly();
                return null;
            }
            return new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            return null;
        } catch (IOException e) {
            System.err.println("[OllamaService] Failed running command '" + String.join(" ", command) + "': " + e.getMessage());
            return null;
        }
    }

    private List<String> fetchModelsFromApi() {
        List<String> models = new ArrayList<>();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_TAGS_URL))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                Matcher matcher = TAG_NAME_PATTERN.matcher(response.body());
                while (matcher.find()) {
                    String name = matcher.group(1).trim();
                    if (!name.isEmpty()) {
                        models.add(name);
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            System.err.println("[OllamaService] fetchModelsFromApi failed: " + e.getMessage());
        }
        return models;
    }
}
