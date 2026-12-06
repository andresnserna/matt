package edu.stedwards.matt.services;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

import edu.stedwards.matt.dao.SettingsDAO;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.models.entity.JobPosting;
import edu.stedwards.matt.models.entity.User;

public class ParserService {

    private static final String OLLAMA_URL = "http://localhost:11434/api/generate";
    private static final String DEFAULT_MODEL_NAME = "llama3.2:3b";
    private static final int MAX_MULTI_CARD_ITEMS = 6;

    private final OllamaService ollamaService = new OllamaService();
    private final SettingsDAO settingsDAO = new SettingsDAO();

    /**
     * Ensures Ollama is running on the current machine before parsing.
     * If not reachable, shows an error popup and returns false.
     */
    private boolean ensureOllamaRunning() {
        try {
            if (ollamaService.isRunning()) {
                return true;
            }
            showOllamaErrorPopup(
                    "Ollama is not running on this machine.\nPlease start Ollama and try again.");
            return false;
        } catch (Exception e) {
            System.err.println("Ollama health check failed: " + e.getMessage());
            showOllamaErrorPopup(
                    "Could not connect to Ollama: " + e.getMessage());
            return false;
        }
    }

    /** Displays a non-blocking Swing error popup safely from any thread. */
    private void showOllamaErrorPopup(String message) {
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                null,
                message,
                "Ollama Connection Error",
                JOptionPane.ERROR_MESSAGE));
    }

    /** Loads the signed-in user's selected Ollama model from Settings, or falls back to default. */
    private String resolveModelName() {
        try {
            User user = OnboardingSession.getInstance().getUserProfile();
            if (user != null && user.getUserID() > 0) {
                String savedModel = settingsDAO.getOllamaModelName(user.getUserID());
                if (savedModel != null && !savedModel.isBlank()) {
                    return savedModel.trim();
                }
            }
        } catch (Exception e) {
            System.err.println("Could not load saved Ollama model, using default: " + e.getMessage());
        }
        return DEFAULT_MODEL_NAME;
    }

    private String normalizeResumeText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String normalized = rawText.trim()
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replace("Æ", "'")
                .replace("╖", "- ");
    
        StringBuilder out = new StringBuilder(normalized.length());
        for (String line : normalized.split("\n", -1)) {
            // 1. Collapse runs of spaced-out single letters (e.g., "J A V I E R" -> "JAVIER")
            String collapsed = line.replaceAll("(?<!\\p{L})(\\p{L})\\s+(?=\\p{L}(?:\\s+\\p{L})+)", "$1");
            // 2. Collapse a single trailing letter separated by a space at word end (e.g., "ZAVAL A" -> "ZAVALA", "EDUCATIO N" -> "EDUCATION")
            collapsed = collapsed.replaceAll("(\\p{L}{2,})\\s+(\\p{L})(?=\\s|$|[:;,)])", "$1$2");
            // 3. Normalize multiple horizontal spaces into one space
            collapsed = collapsed.replaceAll("[ \\t]{2,}", " ").trim();
            out.append(collapsed).append("\n");
        }
        if (out.length() > 0) {
            out.setLength(out.length() - 1);
        }
        return out.toString().trim();
    }

    private String normalizeJobText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        return normalizeResumeText(rawText)
                .replace("\"", "'")
                .replace("\n", " ")
                .trim();
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\t", "\\t")
                .replace("\n", "\\n")
                .replace("\r", "");
    }

    private String unescapeJsonString(String encoded) {
        StringBuilder out = new StringBuilder();
        boolean escaped = false;
        for (int i = 0; i < encoded.length(); i++) {
            char ch = encoded.charAt(i);
            if (escaped) {
                switch (ch) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case '"', '\\', '/' -> out.append(ch);
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    default -> out.append('\\').append(ch);
                }
                escaped = false;
            } else if (ch == '\\') {
                escaped = true;
            } else {
                out.append(ch);
            }
        }
        if (escaped) out.append('\\');
        return out.toString();
    }

    private String extractResponseText(String json) {
        Matcher responseMatcher = Pattern.compile("\"response\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
                .matcher(json);
        if (!responseMatcher.find()) return "";
        return unescapeJsonString(responseMatcher.group(1));
    }

    private boolean hasResponseField(String json) {
        return Pattern.compile("\"response\"\\s*:").matcher(json).find();
    }

    private void putIfPresent(Map<String, String> target, String mapKey, String json, String jsonKey) {
        Pattern pattern = Pattern.compile(
                "\"" + Pattern.quote(jsonKey) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"",
                Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(json);
        if (!matcher.find()) {
            return;
        }
        String value = unescapeJsonString(matcher.group(1)).trim();
        if (value.isEmpty()
                || value.equalsIgnoreCase("null")
                || value.equalsIgnoreCase("n/a")
                || value.equalsIgnoreCase("none")
                || value.equalsIgnoreCase("unknown")
                || value.equalsIgnoreCase("[val]")) {
            return;
        }
        target.put(mapKey, value);
    }

    private void applyFallbackExtraction(Map<String, String> resumeData, String rawText) {
        if (rawText == null || rawText.isBlank()) return;

        // 1. Name fallback from the first non-empty line (handles "Javier Zavala" or "JAVIER ZAVALA")
        if (!resumeData.containsKey("FirstName") || !resumeData.containsKey("LastName")) {
            for (String line : rawText.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (trimmed.isEmpty() || trimmed.contains("@") || trimmed.matches(".*\\d.*")) continue;
                String[] parts = trimmed.split("\\s+");
                if (parts.length >= 2 && parts.length <= 4) {
                    resumeData.putIfAbsent("FirstName", toTitleCase(parts[0]));
                    resumeData.putIfAbsent("LastName", toTitleCase(parts[parts.length - 1]));
                }
                break;
            }
        }

        // Strip REFERENCES section before scanning for candidate email/phone
        String withoutRefs = rawText.replaceAll(
                "(?is)\\bREFERENCES\\b:?.*?(?=\\b(WORK EXPERIENCE|CONTACT|EDUCATION|SKILLS|VOLUNTEER|CLUBS)\\b|$)", "");

        // 2. Email fallback
        if (!resumeData.containsKey("Email")) {
            Matcher emailMatcher = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}").matcher(withoutRefs);
            if (emailMatcher.find()) {
                resumeData.put("Email", emailMatcher.group());
            }
        }

        // 3. Phone fallback
        if (!resumeData.containsKey("Phone")) {
            Matcher phoneMatcher = Pattern.compile("(?:\\+?1[-.\\s]?)?\\(?\\d{3}\\)?[-.\\s]?\\d{3}[-.\\s]?\\d{4}").matcher(withoutRefs);
            if (phoneMatcher.find()) {
                resumeData.put("Phone", phoneMatcher.group().trim());
            }
        }

        // 4. Website fallback (prefers GitHub/LinkedIn if present, otherwise first URL)
        if (!resumeData.containsKey("Website_Url")) {
            Matcher urlMatcher = Pattern.compile("https?://[^\\s,;)\\]]+").matcher(rawText);
            String bestUrl = null;
            while (urlMatcher.find()) {
                String url = urlMatcher.group();
                String lower = url.toLowerCase();
                if (lower.contains("github.com") || lower.contains("linkedin.com")) {
                    bestUrl = url;
                    break;
                }
                if (bestUrl == null) {
                    bestUrl = url;
                }
            }
            if (bestUrl != null) {
                resumeData.put("Website_Url", bestUrl);
            }
        }

        // Infer platform if a URL is present without a platform label
        String websiteUrl = resumeData.get("Website_Url");
        if (websiteUrl != null && !websiteUrl.isBlank() && !resumeData.containsKey("Website_Platform")) {
            String lower = websiteUrl.toLowerCase();
            if (lower.contains("github.com")) resumeData.put("Website_Platform", "GitHub");
            else if (lower.contains("linkedin.com")) resumeData.put("Website_Platform", "LinkedIn");
            else resumeData.put("Website_Platform", "Website");
        }
    }

    private String toTitleCase(String word) {
        if (word == null || word.isBlank()) return "";
        if (!word.equals(word.toUpperCase())) return word;
        return Character.toUpperCase(word.charAt(0)) + word.substring(1).toLowerCase();
    }

    // --- JOB POSTING PARSING ---

    private void mapAiResponseToEntity(String aiText, JobPosting job) {
        try {
            String fieldLabels = "Title|Company|Location|PayMin|PayMax|PayPeriod|Responsibilities|Requirements|NiceToHave|Benefits";
            Pattern fields = Pattern.compile("(?i)(?:^|[|\\n])\\s*(" + fieldLabels + ")\\s*:\\s*(.*?)(?=\\s*(?:[|\\n])\\s*(?:" + fieldLabels + ")\\s*:|$)");
            Matcher matcher = fields.matcher(aiText);
            while (matcher.find()) {
                String value = matcher.group(2).trim();
                switch (matcher.group(1).toLowerCase()) {
                    case "title" -> job.setJobTitle(value);
                    case "company" -> job.setCompanyName(value);
                    case "location" -> job.setLocation(value);
                    case "paymin" -> { try { job.setPayMin(Double.parseDouble(value.replaceAll("[^\\d.]", ""))); } catch (Exception ignored) { } }
                    case "paymax" -> { try { job.setPayMax(Double.parseDouble(value.replaceAll("[^\\d.]", ""))); } catch (Exception ignored) { } }
                    case "payperiod" -> job.setPayPeriod(value);
                    case "responsibilities" -> job.setResponsibilities(value);
                    case "requirements" -> job.setRequirements(value);
                    case "nicetohave" -> job.setNiceToHave(value);
                    case "benefits" -> job.setBenefits(value);
                }
            }
        } catch (Exception e) {
            System.out.println("Failed to parse AI format structure.");
        }
    }

    private boolean verifyNoHallucinations(JobPosting job) {
        String originalText = job.getRawText() == null ? "" : job.getRawText().toLowerCase();
        boolean valid = true;

        if (job.getCompanyName() != null && !originalText.contains(job.getCompanyName().toLowerCase())) {
            job.setCompanyName("Validation Failed");
            // Legacy heuristic is not the normalized 0.0–1.0 classifier score.
            valid = false;
        }

        return valid;
    }

    public JobPosting parseJobDescription(String rawText) {
        JobPosting job = new JobPosting();
        job.setRawText(rawText);

        if (!ensureOllamaRunning()) {
            job.setStatus("Needs Review");
            return job;
        }

        String modelName = resolveModelName();
        String cleanText = normalizeJobText(rawText);
        String prompt = "Extract the following from the job description: Title, Company, Location, PayMin (number only), PayMax (number only), PayPeriod, Responsibilities, Requirements, NiceToHave, Benefits. "
                      + "Format EXACTLY as: Title: [val] | Company: [val] | Location: [val] | PayMin: [val] | PayMax: [val] | PayPeriod: [val] | Responsibilities: [val] | Requirements: [val] | NiceToHave: [val] | Benefits: [val]. "
                      + "Do not add any other conversational text. Text: " + cleanText;

        String jsonPayload = "{"
                + "\"model\": \"" + escapeJson(modelName) + "\","
                + "\"prompt\": \"" + escapeJson(prompt) + "\","
                + "\"stream\": false"
                + "}";

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        int maxAttempts = 3;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(OLLAMA_URL))
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(90))
                        .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                        .build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    System.err.println("Ollama job parse returned HTTP " + response.statusCode());
                    showOllamaErrorPopup("Ollama returned an error (HTTP " + response.statusCode()
                            + ") while using model \"" + modelName + "\".");
                    job.setStatus("Needs Review");
                    return job;
                }
                String aiResponse = extractResponseText(response.body());
                if (aiResponse.isBlank()) {
                    System.err.println("Ollama response was empty or had no response field (HTTP "
                            + response.statusCode() + ", body length " + response.body().length()
                            + ", response field present: " + hasResponseField(response.body()) + ").");
                    job.setStatus("Needs Review");
                    return job;
                }
                job.setNormalizedText(aiResponse);

                mapAiResponseToEntity(aiResponse, job);

                if (job.getJobTitle() == null && job.getCompanyName() == null && job.getLocation() == null
                        && job.getResponsibilities() == null && job.getRequirements() == null) {
                    System.err.println("Ollama returned text, but no job fields could be mapped. Check job.normalizedText.");
                    job.setStatus("Needs Review");
                    return job;
                }

                if (verifyNoHallucinations(job)) {
                    job.setStatus("Parsed");
                    return job;
                } else {
                    System.out.println("Hallucination detected on attempt " + attempt + ". Retrying...");
                }
            } catch (Exception e) {
                System.out.println("Error communicating with Ollama: " + e.getMessage());
                showOllamaErrorPopup("Error communicating with Ollama: " + e.getMessage());
                break;
            }
        }

        System.out.println("Max retries reached. Flagging job for manual review.");
        job.setStatus("Needs Review");
        return job;
    }

    // --- RESUME / USER PROFILE PARSING ---

    private boolean verifyResumeNoHallucinations(Map<String, String> resumeData, String rawText) {
        String originalText = rawText == null ? "" : rawText.toLowerCase();
        boolean valid = true;

        String email = resumeData.get("Email");
        if (email != null && !email.isBlank() && !originalText.contains(email.toLowerCase())) {
            resumeData.put("Email", "Validation Failed");
            valid = false;
        }

        return valid;
    }

    public Map<String, String> parseResume(String rawText) {
        Map<String, String> resumeData = new LinkedHashMap<>();

        if (!ensureOllamaRunning()) {
            return resumeData;
        }

        String modelName = resolveModelName();
        String cleanText = normalizeResumeText(rawText); // TODO: maybe add volunteer exercise, certifications, and other fields to the prompt and parsing logic below
        System.out.println("[ParserService] Extracted PDF text length: " + cleanText.length());
        System.out.println("[ParserService] First 200 chars:\n"
                + cleanText.substring(0, Math.min(200, cleanText.length())));

        String prompt = "You are a resume parser. Extract the candidate's information from the resume below and return ONLY a single flat JSON object.\n"
                + "Include numbered keys (_1, _2, _3, ...) for every job, school, project, and award found so each becomes its own card:\n"
                + "{\"FirstName\":\"\",\"LastName\":\"\",\"Email\":\"\",\"Phone\":\"\",\"Address1\":\"\",\"Address2\":\"\",\"City\":\"\",\"State\":\"\",\"Zip\":\"\",\"Summary\":\"\",\"Skills\":\"\","
                + "\"EducationInstitution_1\":\"\",\"EducationDegree_1\":\"\",\"EducationGradDate_1\":\"\",\"EducationGpa_1\":\"\","
                + "\"EducationInstitution_2\":\"\",\"EducationDegree_2\":\"\",\"EducationGradDate_2\":\"\",\"EducationGpa_2\":\"\","
                + "\"JobCompany_1\":\"\",\"JobTitle_1\":\"\",\"JobStartDate_1\":\"\",\"JobEndDate_1\":\"\","
                + "\"JobCompany_2\":\"\",\"JobTitle_2\":\"\",\"JobStartDate_2\":\"\",\"JobEndDate_2\":\"\","
                + "\"JobCompany_3\":\"\",\"JobTitle_3\":\"\",\"JobStartDate_3\":\"\",\"JobEndDate_3\":\"\","
                + "\"ProjectTitle_1\":\"\",\"ProjectUrl_1\":\"\",\"ProjectTitle_2\":\"\",\"ProjectUrl_2\":\"\","
                + "\"AwardTitle_1\":\"\",\"AwardIssuer_1\":\"\",\"AwardDate_1\":\"\","
                + "\"AwardTitle_2\":\"\",\"AwardIssuer_2\":\"\",\"AwardDate_2\":\"\","
                + "\"WebsitePlatform\":\"\",\"WebsiteUrl\":\"\"}\n"
                + "Rules:\n"
                + "- The candidate's full name is at the very top of the resume (even if ALL CAPS). Split it into FirstName and LastName.\n"
                + "- Ignore anyone listed under REFERENCES when extracting FirstName, LastName, Email, or Phone.\n"
                + "- For Skills, return a flat comma-separated list of individual skill names only (no colons, categories, or proficiency notes).\n"
                + "- Extract dates (such as graduation dates, job start/end dates, and award dates) and numeric values (such as GPA or graduation year) when present in the text.\n"
                + "- For WebsitePlatform and WebsiteUrl, prefer GitHub, LinkedIn, or portfolio URLs anywhere in the resume.\n"
                + "- Use \"\" for any field not present (do not invent an address or ZIP). Return ONLY valid JSON.\n\n"
                + "Resume:\n" + cleanText;

        String jsonPayload = "{"
                + "\"model\": \"" + escapeJson(modelName) + "\","
                + "\"prompt\": \"" + escapeJson(prompt) + "\","
                + "\"format\": \"json\","
                + "\"stream\": false,"
                + "\"options\": {\"temperature\": 0, \"num_ctx\": 8192}"
                + "}";

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        int maxAttempts = 3;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            resumeData.clear();
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(OLLAMA_URL))
                        .header("Content-Type", "application/json")
                        .timeout(Duration.ofSeconds(180))
                        .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                        .build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    System.err.println("Ollama resume parse returned HTTP " + response.statusCode());
                    showOllamaErrorPopup("Ollama returned an error (HTTP " + response.statusCode()
                            + ") while using model \"" + modelName + "\".");
                    return resumeData;
                }

                String aiResponse = extractResponseText(response.body());
                System.out.println("[ParserService] Raw Ollama JSON (attempt " + attempt + "):\n" + aiResponse);
                if (aiResponse.isBlank()) {
                    System.err.println("Ollama resume parse returned empty response on attempt " + attempt);
                    continue;
                }

                putIfPresent(resumeData, "FirstName", aiResponse, "FirstName");
                putIfPresent(resumeData, "LastName", aiResponse, "LastName");
                putIfPresent(resumeData, "Email", aiResponse, "Email");
                putIfPresent(resumeData, "Phone", aiResponse, "Phone");
                putIfPresent(resumeData, "Address1", aiResponse, "Address1");
                putIfPresent(resumeData, "Address2", aiResponse, "Address2");
                putIfPresent(resumeData, "City", aiResponse, "City");
                putIfPresent(resumeData, "State", aiResponse, "State");
                putIfPresent(resumeData, "Zip", aiResponse, "Zip");
                putIfPresent(resumeData, "Summary", aiResponse, "Summary");
                putIfPresent(resumeData, "Skills", aiResponse, "Skills");

                for (int i = 1; i <= MAX_MULTI_CARD_ITEMS; i++) {
                    putIfPresent(resumeData, "Education_Institution_" + i, aiResponse, "EducationInstitution_" + i);
                    putIfPresent(resumeData, "Education_Degree_" + i, aiResponse, "EducationDegree_" + i);
                    putIfPresent(resumeData, "Education_EndDate_" + i, aiResponse, "EducationGradDate_" + i);
                    putIfPresent(resumeData, "Education_Gpa_" + i, aiResponse, "EducationGpa_" + i);
                    putIfPresent(resumeData, "Experience_Company_" + i, aiResponse, "JobCompany_" + i);
                    putIfPresent(resumeData, "Experience_Title_" + i, aiResponse, "JobTitle_" + i);
                    putIfPresent(resumeData, "Experience_StartDate_" + i, aiResponse, "JobStartDate_" + i);
                    putIfPresent(resumeData, "Experience_EndDate_" + i, aiResponse, "JobEndDate_" + i);
                    putIfPresent(resumeData, "Project_Title_" + i, aiResponse, "ProjectTitle_" + i);
                    putIfPresent(resumeData, "Project_Url_" + i, aiResponse, "ProjectUrl_" + i);
                    putIfPresent(resumeData, "Award_Title_" + i, aiResponse, "AwardTitle_" + i);
                    putIfPresent(resumeData, "Award_Issuer_" + i, aiResponse, "AwardIssuer_" + i);
                    putIfPresent(resumeData, "Award_Date_" + i, aiResponse, "AwardDate_" + i);
                }

                // Backwards-compatible single keys if the model omits _1
                putIfPresent(resumeData, "Education_Institution", aiResponse, "EducationInstitution");
                putIfPresent(resumeData, "Education_Degree", aiResponse, "EducationDegree");
                putIfPresent(resumeData, "Education_EndDate", aiResponse, "EducationGradDate");
                putIfPresent(resumeData, "Education_Gpa", aiResponse, "EducationGpa");
                putIfPresent(resumeData, "Experience_Company", aiResponse, "JobCompany");
                putIfPresent(resumeData, "Experience_Title", aiResponse, "JobTitle");
                putIfPresent(resumeData, "Experience_StartDate", aiResponse, "JobStartDate");
                putIfPresent(resumeData, "Experience_EndDate", aiResponse, "JobEndDate");
                putIfPresent(resumeData, "Project_Title", aiResponse, "ProjectTitle");
                putIfPresent(resumeData, "Project_Url", aiResponse, "ProjectUrl");
                putIfPresent(resumeData, "Award_Title", aiResponse, "AwardTitle");
                putIfPresent(resumeData, "Award_Issuer", aiResponse, "AwardIssuer");
                putIfPresent(resumeData, "Award_Date", aiResponse, "AwardDate");
                putIfPresent(resumeData, "Website_Platform", aiResponse, "WebsitePlatform");
                putIfPresent(resumeData, "Website_Url", aiResponse, "WebsiteUrl");

                applyFallbackExtraction(resumeData, rawText);
                System.out.println("[ParserService] Final parsed map: " + resumeData);

                if (verifyResumeNoHallucinations(resumeData, rawText)) {
                    return resumeData;
                } else {
                    System.out.println("Resume hallucination detected on attempt " + attempt + ". Retrying...");
                }

            } catch (Exception e) {
                System.err.println("[ParserService] Error communicating with Ollama ("
                        + e.getClass().getSimpleName() + "): " + e.getMessage());
                e.printStackTrace();
                showOllamaErrorPopup("Error communicating with Ollama while parsing résumé: "
                        + e.getClass().getSimpleName() + (e.getMessage() != null ? " - " + e.getMessage() : ""));
                break;
            }
        }

        System.out.println("Max retries reached for resume. Flagging for manual review.");
        return resumeData;
    }
}
