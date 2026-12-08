package edu.stedwards.matt.services;

import java.io.BufferedReader;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.LongBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import edu.stedwards.matt.dao.JobDAO;
import edu.stedwards.matt.dao.MyInfoDAO;
import edu.stedwards.matt.dao.SettingsDAO;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.models.entity.JobPosting;

/** Reads saved application scores and calculates spam and profile-to-job match scores. */
public class ApplicationScoreService {

    private static final String OLLAMA_GENERATE_URL = "http://localhost:11434/api/generate";
    private static final String DEFAULT_OLLAMA_MODEL = "llama3.2:3b";
    private static final Duration OLLAMA_TIMEOUT = Duration.ofSeconds(45);

    private static final int MAX_SEQ_LEN = 128;
    private static final int CHUNK_STRIDE = 96;
    private static final int FAKE_JOB_CLASS_INDEX = 1;

    private static final Pattern WORD_PATTERN = Pattern.compile("[a-z0-9+#.]{2,}");
    private static final Pattern RESPONSE_FIELD_PATTERN =
            Pattern.compile("\"response\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    private static final Pattern MATCH_SCORE_JSON_PATTERN =
            Pattern.compile("\"match_score\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANY_NUMBER_PATTERN =
            Pattern.compile("(-?\\d+(?:\\.\\d+)?)");

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "for", "with", "that", "this", "from", "your", "you", "are",
            "will", "have", "has", "had", "our", "out", "all", "can", "but", "not",
            "job", "role", "work", "team", "years", "year", "experience", "required",
            "preferred", "ability", "strong", "knowledge", "using", "based", "including"
    );

    private static final List<Path> MODEL_CANDIDATES = List.of(
            Path.of("src", "main", "java", "edu", "stedwards", "matt", "models", "AI", "scam-bert", "model.onnx"),
            Path.of("src", "main", "java", "edu", "stedwards", "matt", "models", "AI", "scam-bert", "model_quantized.onnx"),
            Path.of("models", "scam-bert", "model.onnx"),
            Path.of("models", "scam-bert", "model_quantized.onnx"),
            Path.of("src", "main", "resources", "models", "scam-bert", "model.onnx")
    );
    private static final List<Path> VOCAB_CANDIDATES = List.of(
            Path.of("src", "main", "java", "edu", "stedwards", "matt", "models", "AI", "scam-bert", "vocab.txt"),
            Path.of("models", "scam-bert", "vocab.txt"),
            Path.of("src", "main", "resources", "models", "scam-bert", "vocab.txt")
    );

    private static volatile BertScamClassifier cachedClassifier;
    private static volatile boolean classifierInitFailed;

    private final JobDAO jobDAO = new JobDAO();
    private final MyInfoDAO myInfoDAO = new MyInfoDAO();
    private final SettingsDAO settingsDAO = new SettingsDAO();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    /**
     * Returns the stored 0.0–1.0 spam confidence when available; otherwise invokes the
     * classifier calculation entry point. Called by ApplicationGenerateMaterials.
     */
    public Double getSpamScore(JobPosting job) {
        if (job == null) return null;
        Double savedScore = job.getSpamScore();
        if (isNormalizedScore(savedScore)) return savedScore;
        return calculateSpamScore(job);
    }

    /**
     * Classifier entry point for spam confidence, where 0.0 means least likely spam
     * and 1.0 means most likely spam. Called by getSpamScore when no saved score exists.
     */
    private Double calculateSpamScore(JobPosting job) {
        String text = buildJobText(job);
        if (text.isBlank()) {
            return null;
        }

        BertScamClassifier classifier = getOrLoadClassifier();
        if (classifier == null) {
            return null;
        }

        try {
            double score = classifier.predictFakeJobProbability(text);
            double rounded = Math.round(score * 10000.0) / 10000.0;
            job.setSpamScore(rounded);
            System.out.println("[ApplicationScoreService] Spam score for job ID " + job.getJobpostId() + ": " + rounded);
            if (job.getJobpostId() > 0) {
                jobDAO.updateJob(job);
            }
            return rounded;
        } catch (Exception e) {
            System.err.println("[ApplicationScoreService] ONNX inference failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Returns the stored 0.0–1.0 job match score when available; otherwise invokes the
     * custom match calculation entry point. Called by ApplicationGenerateMaterials.
     */
    public Double getMatchScore(JobPosting job) {
        if (job == null) {
            System.out.println("[MatchDebug] getMatchScore called with null job");
            return null;
        }
        Double savedScore = job.getMatchScore();
        System.out.println("[MatchDebug] getMatchScore for jobId=" + job.getJobpostId() + ", savedScore=" + savedScore);
        if (isNormalizedScore(savedScore)) {
            System.out.println("[MatchDebug] Returning cached savedScore=" + savedScore);
            return savedScore;
        }
        System.out.println("[MatchDebug] No saved score; invoking calculateMatchScore...");
        return calculateMatchScore(job);
    }

    /**
     * Custom profile-to-job evaluation entry point. Called by getMatchScore when no
     * saved score exists; uses local Ollama JSON scoring with a heuristic fallback.
     */
    private Double calculateMatchScore(JobPosting job) {
        if (job == null) {
            System.out.println("[MatchDebug] calculateMatchScore: job is null");
            return null;
        }

        String jobCorpus = buildJobMatchCorpus(job);
        System.out.println("[MatchDebug] jobCorpus length=" + jobCorpus.length());
        System.out.println("[MatchDebug] jobCorpus preview:\n" + truncate(jobCorpus, 500));
        if (jobCorpus.isBlank()) {
            System.out.println("[MatchDebug] jobCorpus is blank -> returning null");
            return null;
        }

        OnboardingSession session = OnboardingSession.getInstance();
        Object userProfile = invokeZeroArg(session, "getUserProfile");
        int userId = resolveUserId(session, userProfile);
        System.out.println("[MatchDebug] resolved userId=" + userId + ", userProfilePresent=" + (userProfile != null));

        List<String> userSkills = extractStringsFromList(
                invokeZeroArg(session, "getSkillsList"),
                "getSkillName", "getName", "getTitle"
        );
        List<String> experienceItems = extractStringsFromList(
                invokeZeroArg(session, "getExperienceList"),
                "getJobTitle", "getCompanyName", "getDescription"
        );
        List<String> projectItems = extractStringsFromList(
                invokeZeroArg(session, "getProjectsList"),
                "getTitle", "getDescription"
        );
        List<String> educationItems = extractStringsFromList(
                invokeZeroArg(session, "getEducationList"),
                "getDegree", "getInstitution", "getEndDate"
        );
        List<String> awardItems = extractStringsFromList(
                invokeZeroArg(session, "getAwardsList"),
                "getTitle", "getIssuer", "getDescription"
        );

        if (userId > 0) {
            if (userSkills.isEmpty()) {
                userSkills = extractStringsFromList(
                        myInfoDAO.getSkillsForUser(userId),
                        "getSkillName", "getProficiencyLevel"
                );
            }
            if (experienceItems.isEmpty()) {
                experienceItems = extractStringsFromList(
                        myInfoDAO.getExperienceForUser(userId),
                        "getJobTitle", "getCompanyName", "getDescription"
                );
            }
            if (projectItems.isEmpty()) {
                projectItems = extractStringsFromList(
                        myInfoDAO.getProjectsForUser(userId),
                        "getTitle", "getDescription"
                );
            }
            if (educationItems.isEmpty()) {
                educationItems = extractStringsFromList(
                        myInfoDAO.getEducationForUser(userId),
                        "getDegree", "getInstitution", "getEndDate"
                );
            }
            if (awardItems.isEmpty()) {
                awardItems = extractStringsFromList(
                        myInfoDAO.getAwardsForUser(userId),
                        "getTitle", "getIssuer", "getDescription"
                );
            }
        }

        System.out.println("[MatchDebug] userSkills count=" + userSkills.size() + " -> " + userSkills);

        StringBuilder profileContext = new StringBuilder();
        if (userProfile != null) {
            String firstName = invokeStringGetter(userProfile, "getFirstName");
            String lastName = invokeStringGetter(userProfile, "getLastName");
            String fullName = ((firstName != null ? firstName.trim() : "") + " "
                    + (lastName != null ? lastName.trim() : "")).trim();
            if (!fullName.isBlank()) {
                appendPart(profileContext, "Candidate: " + fullName);
            }
            appendPart(profileContext, invokeStringGetter(userProfile, "getSummary"));
        }
        if (!userSkills.isEmpty()) {
            appendPart(profileContext, "Skills: " + String.join(", ", userSkills));
        }
        for (String exp : experienceItems) {
            appendPart(profileContext, "Experience: " + exp);
        }
        for (String proj : projectItems) {
            appendPart(profileContext, "Project: " + proj);
        }
        for (String edu : educationItems) {
            appendPart(profileContext, "Education: " + edu);
        }
        for (String award : awardItems) {
            appendPart(profileContext, "Award/Cert: " + award);
        }

        String profileText = profileContext.toString().trim();
        System.out.println("[MatchDebug] profileText length=" + profileText.length());
        System.out.println("[MatchDebug] profileText preview:\n" + truncate(profileText, 500));
        if (profileText.isBlank()) {
            System.out.println("[MatchDebug] profileText is blank -> returning null");
            return null;
        }

        System.out.println("[MatchDebug] Sending profile + job forward to scoreWithOllama...");
        Double score = scoreWithOllama(profileText, jobCorpus);
        System.out.println("[MatchDebug] scoreWithOllama returned=" + score);
        if (!isNormalizedScore(score)) {
            System.out.println("[MatchDebug] Ollama score invalid/null -> sending forward to scoreWithHeuristic...");
            score = scoreWithHeuristic(userProfile, experienceItems, job, jobCorpus, profileText, userSkills);
            System.out.println("[MatchDebug] scoreWithHeuristic returned=" + score);
        }
        if (!isNormalizedScore(score)) {
            System.out.println("[MatchDebug] Final score invalid/null -> returning null");
            return null;
        }

        double rounded = Math.round(score * 10000.0) / 10000.0;
        job.setMatchScore(rounded);
        System.out.println("[MatchDebug] Final rounded matchScore=" + rounded + " for jobId=" + job.getJobpostId());
        if (job.getJobpostId() > 0) {
            jobDAO.updateJob(job);
        }
        return rounded;
    }

    private int resolveUserId(OnboardingSession session, Object userProfile) {
        Object idObj = invokeZeroArg(userProfile, "getUserID");
        if (idObj == null) {
            idObj = invokeZeroArg(userProfile, "getUserId");
        }
        if (idObj == null) {
            idObj = invokeZeroArg(session, "getUserId");
        }
        if (idObj == null) {
            idObj = invokeZeroArg(session, "getUserID");
        }
        if (idObj instanceof Number num) {
            return num.intValue();
        }
        return -1;
    }

    private Double scoreWithOllama(String profileText, String jobCorpus) {
        try {
            String modelName = resolveOllamaModelName();
            String boundedProfile = truncate(profileText, 2500);
            String boundedJob = truncate(jobCorpus, 3000);
            System.out.println("[MatchDebug] Ollama model=" + modelName
                    + ", boundedProfileChars=" + boundedProfile.length()
                    + ", boundedJobChars=" + boundedJob.length());

            String prompt = "Evaluate how well the candidate profile fits the job posting.\n"
                    + "Return ONLY a single JSON object with key \"match_score\" as a number from 0.0 (weak fit) to 1.0 (strong fit).\n"
                    + "Example: {\"match_score\": 0.72}\n\n"
                    + "Candidate Profile:\n" + boundedProfile + "\n\n"
                    + "Job Posting:\n" + boundedJob;

            String payload = "{"
                    + "\"model\":\"" + escapeJson(modelName) + "\","
                    + "\"prompt\":\"" + escapeJson(prompt) + "\","
                    + "\"format\":\"json\","
                    + "\"stream\":false,"
                    + "\"options\":{\"temperature\":0}"
                    + "}";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_GENERATE_URL))
                    .timeout(OLLAMA_TIMEOUT)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            System.out.println("[MatchDebug] Ollama HTTP status=" + response.statusCode());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return null;
            }

            String innerResponse = extractResponseField(response.body());
            String candidateText = (innerResponse != null && !innerResponse.isBlank())
                    ? innerResponse
                    : response.body();
            System.out.println("[MatchDebug] Ollama candidateText=" + candidateText);

            Double parsed = parseMatchScoreFromJsonText(candidateText);
            System.out.println("[MatchDebug] Ollama parsed score=" + parsed);
            if (parsed == null) {
                return null;
            }
            if (parsed > 1.0 && parsed <= 100.0) {
                parsed = parsed / 100.0;
            }
            return isNormalizedScore(parsed) ? parsed : null;
        } catch (Exception e) {
            System.err.println("[ApplicationScoreService] Ollama match scoring unavailable, using heuristic fallback: " + e.getMessage());
            return null;
        }
    }

    private String resolveOllamaModelName() {
        try {
            OnboardingSession session = OnboardingSession.getInstance();
            Object userProfile = invokeZeroArg(session, "getUserProfile");
            Object userIdObj = invokeZeroArg(userProfile, "getUserID");
            if (userIdObj == null) {
                userIdObj = invokeZeroArg(userProfile, "getUserId");
            }
            if (userIdObj instanceof Number num && num.intValue() > 0) {
                String saved = invokeStringWithIntArg(settingsDAO, "getOllamaModelName", num.intValue());
                if (saved != null && !saved.isBlank()) {
                    return saved.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return DEFAULT_OLLAMA_MODEL;
    }

    private static Double parseMatchScoreFromJsonText(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher keyMatcher = MATCH_SCORE_JSON_PATTERN.matcher(text);
        if (keyMatcher.find()) {
            return parseDoubleSafe(keyMatcher.group(1));
        }
        Matcher numMatcher = ANY_NUMBER_PATTERN.matcher(text);
        if (numMatcher.find()) {
            return parseDoubleSafe(numMatcher.group(1));
        }
        return null;
    }

    private static Double parseDoubleSafe(String raw) {
        try {
            double val = Double.parseDouble(raw);
            return Double.isFinite(val) ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractResponseField(String json) {
        if (json == null) return null;
        Matcher m = RESPONSE_FIELD_PATTERN.matcher(json);
        if (!m.find()) return null;
        return unescapeJson(m.group(1));
    }

    private static String escapeJson(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static String unescapeJson(String encoded) {
        StringBuilder out = new StringBuilder(encoded.length());
        boolean escaped = false;
        for (int i = 0; i < encoded.length(); i++) {
            char ch = encoded.charAt(i);
            if (escaped) {
                switch (ch) {
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'b' -> out.append('\b');
                    case 'f' -> out.append('\f');
                    case '"', '\\', '/' -> out.append(ch);
                    case 'u' -> {
                        if (i + 4 < encoded.length()) {
                            try {
                                int code = Integer.parseInt(encoded.substring(i + 1, i + 5), 16);
                                out.append((char) code);
                                i += 4;
                            } catch (NumberFormatException e) {
                                out.append("\\u");
                            }
                        } else {
                            out.append("\\u");
                        }
                    }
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

    private static String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) return text;
        return text.substring(0, maxChars);
    }

    private static Double scoreWithHeuristic(
            Object userProfile,
            List<String> experienceItems,
            JobPosting job,
            String jobCorpus,
            String profileText,
            List<String> userSkills
    ) {
        String lowerJob = jobCorpus.toLowerCase(Locale.ROOT);
        Set<String> jobTokens = extractKeywords(lowerJob);

        double skillScore = 0.0;
        if (!userSkills.isEmpty()) {
            int matchedSkills = 0;
            for (String skill : userSkills) {
                String cleanSkill = skill.toLowerCase(Locale.ROOT).trim();
                if (cleanSkill.length() >= 2 && (lowerJob.contains(cleanSkill)
                        || hasTokenOverlap(extractKeywords(cleanSkill), jobTokens))) {
                    matchedSkills++;
                }
            }
            skillScore = (double) matchedSkills / userSkills.size();
        }

        Set<String> profileTokens = extractKeywords(profileText.toLowerCase(Locale.ROOT));
        double keywordScore = computeJaccardLikeOverlap(profileTokens, jobTokens);
        double alignmentScore = computeTitleAndLocationScore(userProfile, experienceItems, job, lowerJob);

        double rawScore = !userSkills.isEmpty()
                ? (0.50 * skillScore) + (0.35 * keywordScore) + (0.15 * alignmentScore)
                : (0.75 * keywordScore) + (0.25 * alignmentScore);

        System.out.println("[MatchDebug] Heuristic breakdown -> skillScore=" + skillScore
                + ", keywordScore=" + keywordScore
                + ", alignmentScore=" + alignmentScore
                + ", rawScore=" + rawScore);

        return Math.max(0.05, Math.min(0.99, rawScore));
    }

    private static double computeTitleAndLocationScore(
            Object userProfile,
            List<String> experienceItems,
            JobPosting job,
            String lowerJob
    ) {
        double score = 0.0;
        String jobTitle = job.getJobTitle() != null ? job.getJobTitle().toLowerCase(Locale.ROOT) : "";
        Set<String> titleTokens = extractKeywords(jobTitle);

        if (!titleTokens.isEmpty() && experienceItems != null && !experienceItems.isEmpty()) {
            Set<String> expTokens = new HashSet<>();
            for (String item : experienceItems) {
                expTokens.addAll(extractKeywords(item.toLowerCase(Locale.ROOT)));
            }
            score += 0.70 * computeJaccardLikeOverlap(expTokens, titleTokens);
        }

        String jobLocation = job.getLocation() != null ? job.getLocation().toLowerCase(Locale.ROOT) : "";
        if (jobLocation.contains("remote") || lowerJob.contains("remote")) {
            score += 0.30;
        } else if (!jobLocation.isBlank() && userProfile != null) {
            String summary = invokeStringGetter(userProfile, "getSummary");
            if (summary != null && !summary.isBlank()) {
                for (String locToken : extractKeywords(jobLocation.toLowerCase(Locale.ROOT))) {
                    if (summary.toLowerCase(Locale.ROOT).contains(locToken)) {
                        score += 0.30;
                        break;
                    }
                }
            }
        }
        return Math.min(1.0, score);
    }

    private static String buildJobMatchCorpus(JobPosting job) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, job.getJobTitle());
        appendPart(sb, job.getCompanyName());
        appendPart(sb, job.getLocation());
        appendPart(sb, job.getResponsibilities());
        appendPart(sb, job.getRequirements());
        appendPart(sb, job.getNiceToHave());
        appendPart(sb, job.getBenefits());
        appendPart(sb, invokeStringGetter(job, "getJobDescription"));
        if (sb.length() == 0) {
            appendPart(sb, job.getRawText());
        }
        return sb.toString().trim();
    }

    private static Set<String> extractKeywords(String text) {
        Set<String> tokens = new HashSet<>();
        if (text == null || text.isBlank()) {
            return tokens;
        }
        Matcher matcher = WORD_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String word = matcher.group();
            if (!STOP_WORDS.contains(word)) {
                tokens.add(word);
            }
        }
        return tokens;
    }

    private static boolean hasTokenOverlap(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        for (String item : a) {
            if (b.contains(item)) return true;
        }
        return false;
    }

    private static double computeJaccardLikeOverlap(Set<String> profileTokens, Set<String> jobTokens) {
        if (profileTokens.isEmpty() || jobTokens.isEmpty()) {
            return 0.0;
        }
        int hits = 0;
        for (String token : profileTokens) {
            if (jobTokens.contains(token)) {
                hits++;
            }
        }
        double denom = Math.min(profileTokens.size(), Math.max(8, jobTokens.size() / 2.0));
        return Math.min(1.0, hits / denom);
    }

    private static List<String> extractStringsFromList(Object listObj, String... getters) {
        List<String> results = new ArrayList<>();
        if (!(listObj instanceof Iterable<?> iterable)) {
            return results;
        }
        for (Object item : iterable) {
            if (item == null) continue;
            if (item instanceof String str) {
                if (!str.isBlank()) results.add(str.trim());
                continue;
            }
            StringBuilder itemSb = new StringBuilder();
            for (String getter : getters) {
                String val = invokeStringGetter(item, getter);
                if (val != null && !val.isBlank()) {
                    if (itemSb.length() > 0) itemSb.append(" ");
                    itemSb.append(val.trim());
                }
            }
            if (itemSb.length() > 0) {
                results.add(itemSb.toString());
            }
        }
        return results;
    }

    private static Object invokeZeroArg(Object target, String methodName) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName);
            return m.invoke(target);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String invokeStringGetter(Object target, String methodName) {
        Object val = invokeZeroArg(target, methodName);
        return val != null ? val.toString() : null;
    }

    private static String invokeStringWithIntArg(Object target, String methodName, int arg) {
        if (target == null) return null;
        try {
            Method m = target.getClass().getMethod(methodName, int.class);
            Object val = m.invoke(target, arg);
            return val != null ? val.toString() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean isNormalizedScore(Double score) {
        return score != null && Double.isFinite(score) && score >= 0.0 && score <= 1.0;
    }

    private static BertScamClassifier getOrLoadClassifier() {
        if (cachedClassifier != null) {
            return cachedClassifier;
        }
        if (classifierInitFailed) {
            return null;
        }
        synchronized (ApplicationScoreService.class) {
            if (cachedClassifier != null) {
                return cachedClassifier;
            }
            Path modelPath = firstExisting(MODEL_CANDIDATES);
            Path vocabPath = firstExisting(VOCAB_CANDIDATES);
            if (modelPath == null || vocabPath == null) {
                System.err.println("[ApplicationScoreService] Missing scam-bert model.onnx or vocab.txt under models/scam-bert/.");
                classifierInitFailed = true;
                return null;
            }
            try {
                cachedClassifier = new BertScamClassifier(modelPath, vocabPath);
                return cachedClassifier;
            } catch (Exception e) {
                System.err.println("[ApplicationScoreService] Failed to initialize BERT ONNX classifier: " + e.getMessage());
                classifierInitFailed = true;
                return null;
            }
        }
    }

    private static Path firstExisting(List<Path> candidates) {
        for (Path path : candidates) {
            if (path != null && Files.isRegularFile(path)) {
                return path;
            }
        }
        return null;
    }

    private static String buildJobText(JobPosting job) {
        StringBuilder sb = new StringBuilder();
        appendPart(sb, job.getJobTitle());
        appendPart(sb, job.getCompanyName());
        appendPart(sb, job.getLocation());
        appendPart(sb, job.getResponsibilities());
        appendPart(sb, job.getRequirements());
        appendPart(sb, job.getNiceToHave());
        appendPart(sb, job.getBenefits());
        if (sb.length() == 0) {
            appendPart(sb, job.getRawText());
        }
        return sb.toString().trim();
    }

    private static void appendPart(StringBuilder sb, String value) {
        if (value != null && !value.isBlank()) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(value.trim());
        }
    }

    private static final class BertScamClassifier {
        private final Object env;
        private final Object session;
        private final WordPieceTokenizer tokenizer;
        private final Set<String> inputNames;

        private final Method createTensorMethod;
        private final Method runSessionMethod;
        private final Method closeTensorMethod;
        private final Method resultGetIndexMethod;
        private final Method valueGetMethod;
        private final Method closeResultMethod;

        @SuppressWarnings("unchecked")
        private BertScamClassifier(Path modelPath, Path vocabPath) throws Exception {
            this.tokenizer = new WordPieceTokenizer(vocabPath);

            Class<?> envClass = Class.forName("ai.onnxruntime.OrtEnvironment");
            Class<?> sessionClass = Class.forName("ai.onnxruntime.OrtSession");
            Class<?> optionsClass = Class.forName("ai.onnxruntime.OrtSession$SessionOptions");
            Class<?> tensorClass = Class.forName("ai.onnxruntime.OnnxTensor");
            Class<?> resultClass = Class.forName("ai.onnxruntime.OrtSession$Result");
            Class<?> valueClass = Class.forName("ai.onnxruntime.OnnxValue");

            this.env = envClass.getMethod("getEnvironment").invoke(null);
            Object options = optionsClass.getConstructor().newInstance();
            Method createSession = envClass.getMethod("createSession", String.class, optionsClass);
            this.session = createSession.invoke(env, modelPath.toString(), options);

            Method getInputNames = sessionClass.getMethod("getInputNames");
            this.inputNames = (Set<String>) getInputNames.invoke(session);

            this.createTensorMethod = tensorClass.getMethod(
                    "createTensor", envClass, LongBuffer.class, long[].class);
            this.runSessionMethod = sessionClass.getMethod("run", Map.class);
            this.closeTensorMethod = tensorClass.getMethod("close");
            this.resultGetIndexMethod = resultClass.getMethod("get", int.class);
            this.valueGetMethod = valueClass.getMethod("getValue");
            this.closeResultMethod = resultClass.getMethod("close");
        }

        private double predictFakeJobProbability(String text) throws Exception {
            List<Integer> allTokenIds = tokenizer.tokenizeToIds(text);
            List<List<Integer>> windows = buildWindows(allTokenIds);

            double maxFakeProb = 0.0;
            double weightedSum = 0.0;
            double totalWeight = 0.0;

            for (int i = 0; i < windows.size(); i++) {
                double fakeProb = scoreWindow(windows.get(i));
                double weight = (i == 0) ? 1.5 : 1.0;
                weightedSum += fakeProb * weight;
                totalWeight += weight;
                if (fakeProb > maxFakeProb) {
                    maxFakeProb = fakeProb;
                }
            }

            double avgFakeProb = totalWeight > 0 ? weightedSum / totalWeight : 0.0;
            double blended = (0.70 * maxFakeProb) + (0.30 * avgFakeProb);
            return Math.max(0.0, Math.min(1.0, blended));
        }

        private List<List<Integer>> buildWindows(List<Integer> tokenIds) {
            int maxBodyTokens = MAX_SEQ_LEN - 2; // Reserve slots for [CLS] and [SEP]
            if (tokenIds.size() <= maxBodyTokens) {
                return List.of(tokenIds);
            }
            List<List<Integer>> windows = new ArrayList<>();
            for (int start = 0; start < tokenIds.size(); start += CHUNK_STRIDE) {
                int end = Math.min(tokenIds.size(), start + maxBodyTokens);
                windows.add(tokenIds.subList(start, end));
                if (end == tokenIds.size()) {
                    break;
                }
            }
            return windows;
        }

        private double scoreWindow(List<Integer> bodyTokenIds) throws Exception {
            long[] inputIds = new long[MAX_SEQ_LEN];
            long[] attentionMask = new long[MAX_SEQ_LEN];
            long[] tokenTypeIds = new long[MAX_SEQ_LEN];

            int pos = 0;
            inputIds[pos] = tokenizer.clsId;
            attentionMask[pos] = 1L;
            pos++;

            for (int id : bodyTokenIds) {
                if (pos >= MAX_SEQ_LEN - 1) break;
                inputIds[pos] = id;
                attentionMask[pos] = 1L;
                pos++;
            }

            inputIds[pos] = tokenizer.sepId;
            attentionMask[pos] = 1L;

            long[] shape = new long[] { 1L, MAX_SEQ_LEN };
            Map<String, Object> feeds = new HashMap<>();
            Object idsTensor = createTensorMethod.invoke(null, env, LongBuffer.wrap(inputIds), shape);
            Object maskTensor = createTensorMethod.invoke(null, env, LongBuffer.wrap(attentionMask), shape);
            Object typeTensor = createTensorMethod.invoke(null, env, LongBuffer.wrap(tokenTypeIds), shape);

            try {
                if (inputNames.contains("input_ids")) feeds.put("input_ids", idsTensor);
                if (inputNames.contains("attention_mask")) feeds.put("attention_mask", maskTensor);
                if (inputNames.contains("token_type_ids")) feeds.put("token_type_ids", typeTensor);

                Object result = runSessionMethod.invoke(session, feeds);
                try {
                    Object onnxValue = resultGetIndexMethod.invoke(result, 0);
                    float[][] logits = (float[][]) valueGetMethod.invoke(onnxValue);
                    double[] probs = softmax(logits[0]);
                    int idx = Math.min(FAKE_JOB_CLASS_INDEX, probs.length - 1);
                    return probs[idx];
                } finally {
                    closeResultMethod.invoke(result);
                }
            } finally {
                closeQuietly(idsTensor);
                closeQuietly(maskTensor);
                closeQuietly(typeTensor);
            }
        }

        private void closeQuietly(Object tensor) {
            if (tensor != null) {
                try {
                    closeTensorMethod.invoke(tensor);
                } catch (Exception ignored) {
                }
            }
        }

        private static double[] softmax(float[] logits) {
            double max = Double.NEGATIVE_INFINITY;
            for (float v : logits) {
                if (v > max) max = v;
            }
            double sum = 0.0;
            double[] exp = new double[logits.length];
            for (int i = 0; i < logits.length; i++) {
                exp[i] = Math.exp(logits[i] - max);
                sum += exp[i];
            }
            for (int i = 0; i < exp.length; i++) {
                exp[i] /= sum;
            }
            return exp;
        }
    }

    private static final class WordPieceTokenizer {
        private static final int MAX_WORD_CHARS = 100;

        private final Map<String, Integer> vocab;
        private final int unkId;
        private final int clsId;
        private final int sepId;

        private WordPieceTokenizer(Path vocabPath) throws IOException {
            Map<String, Integer> map = new HashMap<>();
            try (BufferedReader reader = Files.newBufferedReader(vocabPath, StandardCharsets.UTF_8)) {
                String line;
                int index = 0;
                while ((line = reader.readLine()) != null) {
                    map.put(line, index++);
                }
            }
            this.vocab = Collections.unmodifiableMap(map);
            this.unkId = vocab.getOrDefault("[UNK]", 100);
            this.clsId = vocab.getOrDefault("[CLS]", 101);
            this.sepId = vocab.getOrDefault("[SEP]", 102);
        }

        private List<Integer> tokenizeToIds(String text) {
            List<Integer> ids = new ArrayList<>();
            if (text == null || text.isBlank()) {
                return ids;
            }
            String lower = text.toLowerCase(Locale.ROOT);
            for (String token : basicTokenize(lower)) {
                if (token.length() > MAX_WORD_CHARS) {
                    ids.add(unkId);
                    continue;
                }
                int start = 0;
                boolean badSubword = false;
                List<Integer> subIds = new ArrayList<>();

                while (start < token.length()) {
                    int end = token.length();
                    Integer matchId = null;
                    while (start < end) {
                        String piece = (start > 0 ? "##" : "") + token.substring(start, end);
                        Integer found = vocab.get(piece);
                        if (found != null) {
                            matchId = found;
                            break;
                        }
                        end--;
                    }
                    if (matchId == null) {
                        badSubword = true;
                        break;
                    }
                    subIds.add(matchId);
                    start = end;
                }

                if (badSubword) {
                    ids.add(unkId);
                } else {
                    ids.addAll(subIds);
                }
            }
            return ids;
        }

        private static List<String> basicTokenize(String text) {
            List<String> tokens = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isWhitespace(c)) {
                    flush(current, tokens);
                } else if (isPunctuation(c)) {
                    flush(current, tokens);
                    tokens.add(String.valueOf(c));
                } else {
                    current.append(c);
                }
            }
            flush(current, tokens);
            return tokens;
        }

        private static void flush(StringBuilder current, List<String> tokens) {
            if (current.length() > 0) {
                tokens.add(current.toString());
                current.setLength(0);
            }
        }

        private static boolean isPunctuation(char c) {
            int type = Character.getType(c);
            return type == Character.CONNECTOR_PUNCTUATION
                    || type == Character.DASH_PUNCTUATION
                    || type == Character.START_PUNCTUATION
                    || type == Character.END_PUNCTUATION
                    || type == Character.OTHER_PUNCTUATION
                    || type == Character.INITIAL_QUOTE_PUNCTUATION
                    || type == Character.FINAL_QUOTE_PUNCTUATION;
        }
    }
}