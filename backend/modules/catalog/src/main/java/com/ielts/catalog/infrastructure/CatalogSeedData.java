package com.ielts.catalog.infrastructure;

import com.ielts.catalog.domain.CatalogPublication;
import com.ielts.catalog.domain.Exam;
import com.ielts.catalog.domain.ExamSectionType;
import com.ielts.catalog.domain.ExamType;
import com.ielts.catalog.domain.ExamVersion;
import com.ielts.catalog.domain.ExamVersionStatus;
import com.ielts.catalog.domain.Part;
import com.ielts.catalog.domain.Question;
import com.ielts.catalog.domain.QuestionGroup;
import com.ielts.catalog.domain.QuestionType;
import com.ielts.catalog.domain.Section;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The practice exam a fresh database starts with, so a developer has something to
 * sit without importing content first.
 *
 * <p>Two versions on purpose: version 2 is the original slice, kept published so
 * that anything already pointing at it keeps working, and version 3 is the one
 * built against the current content schema.
 */
public final class CatalogSeedData {

    static final UUID EXAM_ID = UUID.fromString("10000000-0000-0000-0000-000000000001");
    static final String EXAM_CODE = "ACADEMIC-PRACTICE-001";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CatalogSeedData() {
    }

    /** Adds whichever seed versions are missing; never touches one that exists. */
    public static void seed(ExamRepository exams, ExamVersionRepository examVersions) {
        // By id, not by code. The id is this exam's identity and never moves;
        // the code is a label an administrator may change, and looking it up by
        // the label meant a renamed seed exam was not found - so every restart
        // tried to insert a second row under the same primary key and threw.
        // The code lookup stays as a fallback for a database seeded before the
        // ids were fixed.
        Optional<Exam> found = exams.findById(EXAM_ID).or(() -> exams.findByCode(EXAM_CODE));
        Exam exam = found.orElseGet(() ->
                new Exam(EXAM_ID, EXAM_CODE, "Academic Practice Test 001", ExamType.ACADEMIC));

        boolean hasVersion2 = exam.getVersions().stream().anyMatch(version -> version.getVersionNumber() == 2);
        boolean hasVersion3 = exam.getVersions().stream().anyMatch(version -> version.getVersionNumber() == 3);
        if (found.isPresent() && hasVersion2 && hasVersion3) {
            return;
        }

        if (!hasVersion2) {
            exam.getVersions().add(buildLegacyVersion2(exam));
        }
        if (!hasVersion3) {
            exam.getVersions().add(buildVersion3(exam));
        }

        exams.save(exam);
    }

    private static ExamVersion buildLegacyVersion2(Exam exam) {
        ExamVersion version = new ExamVersion(
                UUID.fromString("20000000-0000-0000-0000-000000000002"),
                exam,
                2,
                ExamVersionStatus.PUBLISHED,
                "",
                OffsetDateTime.now(ZoneOffset.UTC));

        Section listening = section(version, "30000000-0000-0000-0000-000000000011", ExamSectionType.LISTENING, 1800, 1);
        Section reading = section(version, "30000000-0000-0000-0000-000000000012", ExamSectionType.READING, 3600, 2);
        Section writing = section(version, "30000000-0000-0000-0000-000000000013", ExamSectionType.WRITING, 3600, 3);

        Part listeningPart = part(listening, "40000000-0000-0000-0000-000000000011", 1, "Listening Part 1");
        Part readingPart = part(reading, "40000000-0000-0000-0000-000000000012", 1, "Reading Passage 1");
        Part writingPart = part(writing, "40000000-0000-0000-0000-000000000013", 1, "Writing Tasks");

        QuestionGroup listeningGroup = group(listeningPart, "50000000-0000-0000-0000-000000000011",
                "Form completion", "Complete the form. Write no more than two words or a number.",
                object("media", "listening-part-1.mp3"));
        QuestionGroup readingGroup = group(readingPart, "50000000-0000-0000-0000-000000000012",
                "Practice passage", "Read the passage and answer the questions.",
                object("passage", "This is placeholder practice content for the first backend vertical slice."));
        QuestionGroup task1Group = group(writingPart, "50000000-0000-0000-0000-000000000013",
                "Writing Task 1", "Summarize the information in the task prompt.",
                legacyWritingGroupContent(1, 150));
        QuestionGroup task2Group = group(writingPart, "50000000-0000-0000-0000-000000000014",
                "Writing Task 2", "Write an essay in response to the task prompt.",
                legacyWritingGroupContent(2, 250));

        List<Question> questions = List.of(
                question(listeningGroup, "60000000-0000-0000-0000-000000000011", 1, QuestionType.GAP_FILL,
                        legacyDefinition("Your first name is _____."), legacyAnswer("Alex"), 1),
                question(listeningGroup, "60000000-0000-0000-0000-000000000012", 2, QuestionType.MULTIPLE_CHOICE,
                        legacyDefinition("Choose the meeting day.", "Monday", "Tuesday", "Friday"),
                        legacyAnswer("Tuesday"), 2),
                question(readingGroup, "60000000-0000-0000-0000-000000000013", 1, QuestionType.TRUE_FALSE_NOT_GIVEN,
                        legacyDefinition("The passage describes a local study program."), legacyAnswer("True"), 1),
                question(readingGroup, "60000000-0000-0000-0000-000000000014", 2, QuestionType.GAP_FILL,
                        legacyDefinition("The program begins in _____."), legacyAnswer("April"), 2),
                question(task1Group, "60000000-0000-0000-0000-000000000015", 1, QuestionType.ESSAY,
                        legacyWritingDefinition(1, 150, "The chart below shows the percentage of households in one"
                                + " country using different kinds of internet connection between 2010 and 2020."
                                + " Summarise the information by selecting and reporting the main features, and make"
                                + " comparisons where relevant."), "{}", 1),
                question(task2Group, "60000000-0000-0000-0000-000000000016", 2, QuestionType.ESSAY,
                        legacyWritingDefinition(2, 250, "Some people believe that online learning will replace"
                                + " traditional classrooms in the future. To what extent do you agree or disagree?"
                                + " Give reasons for your answer and include any relevant examples from your own"
                                + " knowledge or experience."), "{}", 1));

        StringBuilder questionPart = new StringBuilder();
        for (Question question : questions) {
            if (questionPart.length() > 0) {
                questionPart.append('|');
            }
            questionPart.append(question.getNumber()).append(':')
                    .append(question.getType().displayName()).append(':')
                    .append(question.getDefinitionJson());
        }

        // This version predates the publication hash and keeps its own simpler one,
        // so that its stored hash — which attempts already reference — never moves.
        version.setContentHash(computeLegacyHash(
                EXAM_CODE,
                Integer.toString(version.getVersionNumber()),
                "Listening:1800:Part 1:Form completion",
                "Reading:3600:Part 1:Practice passage",
                "Writing:3600:Task 1:150;Task 2:250",
                questionPart.toString()));
        return version;
    }

    private static ExamVersion buildVersion3(Exam exam) {
        ExamVersion version = new ExamVersion(
                UUID.fromString("20000000-0000-0000-0000-000000000003"), exam, 3, ExamVersionStatus.DRAFT, "", null);

        Section listening = section(version, "30000000-0000-0000-0000-000000000021", ExamSectionType.LISTENING, 1800, 1);
        Section reading = section(version, "30000000-0000-0000-0000-000000000022", ExamSectionType.READING, 3600, 2);
        Section writing = section(version, "30000000-0000-0000-0000-000000000023", ExamSectionType.WRITING, 3600, 3);

        Part listeningPart = part(listening, "40000000-0000-0000-0000-000000000021", 1, "Listening Part 1");
        Part readingPart = part(reading, "40000000-0000-0000-0000-000000000022", 1, "Reading Passage 1");
        Part writingPart = part(writing, "40000000-0000-0000-0000-000000000023", 1, "Writing Tasks");

        ObjectNode audio = MAPPER.createObjectNode();
        audio.put("schemaVersion", 1);
        audio.put("kind", "audio");
        ObjectNode media = audio.putObject("media");
        media.put("url", "/media/listening-practice-1.mp3");
        media.put("mimeType", "audio/mpeg");
        media.put("title", "Community course enquiry");
        media.put("allowPause", true);
        media.put("allowSeek", true);
        media.put("allowReplay", true);
        QuestionGroup listeningGroup = group(listeningPart, "50000000-0000-0000-0000-000000000021",
                "Community course enquiry",
                "Complete the notes. Write no more than two words for each answer.",
                audio.toString());

        ObjectNode passage = MAPPER.createObjectNode();
        passage.put("schemaVersion", 1);
        passage.put("kind", "passage");
        passage.put("title", "Urban community gardens");
        ArrayNode blocks = passage.putArray("blocks");
        block(blocks, "paragraph-a", "heading", "A new use for small city spaces");
        block(blocks, "paragraph-b", "paragraph", "Community gardens have expanded in many cities as residents look"
                + " for practical ways to use vacant land. Local groups often manage the sites and share tools, water"
                + " and training.");
        block(blocks, "paragraph-c", "paragraph", "Researchers report that the projects can improve access to fresh"
                + " food and create regular contact between neighbours. However, long-term success usually depends on"
                + " secure access to land rather than short funding cycles.");
        QuestionGroup readingGroup = group(readingPart, "50000000-0000-0000-0000-000000000022",
                "Urban community gardens", "Read the passage and answer questions 1-4.", passage.toString());

        QuestionGroup task1Group = writingGroup(writingPart, "50000000-0000-0000-0000-000000000023", "Writing Task 1", 1, 150);
        QuestionGroup task2Group = writingGroup(writingPart, "50000000-0000-0000-0000-000000000024", "Writing Task 2", 2, 250);

        question(listeningGroup, "60000000-0000-0000-0000-000000000021", 1, QuestionType.GAP_FILL,
                gapFill("The course begins in _____.", "listening-1"), answerKey("September"), 1);
        question(listeningGroup, "60000000-0000-0000-0000-000000000022", 2, QuestionType.MULTIPLE_CHOICE,
                choice("Which evening is the class held?",
                        new String[][] {{"monday", "Monday"}, {"wednesday", "Wednesday"}, {"friday", "Friday"}}),
                answerKey("wednesday"), 2);
        question(readingGroup, "60000000-0000-0000-0000-000000000023", 1, QuestionType.TRUE_FALSE_NOT_GIVEN,
                prompt("Community gardens are always managed by city governments."), answerKey("False"), 1);
        question(readingGroup, "60000000-0000-0000-0000-000000000024", 2, QuestionType.MULTIPLE_CHOICE,
                choice("What do local groups commonly share?",
                        new String[][] {{"produce", "Only harvested produce"}, {"resources", "Tools, water and training"},
                                {"rent", "The cost of nearby housing"}}),
                answerKey("resources"), 2);
        question(readingGroup, "60000000-0000-0000-0000-000000000025", 3, QuestionType.GAP_FILL,
                gapFill("Projects may improve access to fresh _____.", "reading-3"), answerKey("food"), 3);
        question(readingGroup, "60000000-0000-0000-0000-000000000026", 4, QuestionType.MATCHING_HEADINGS,
                choice("Choose the best heading for the final paragraph.",
                        new String[][] {{"social", "Social and practical benefits"}, {"funding", "Why all short grants succeed"},
                                {"housing", "Changes in city housing costs"}}),
                answerKey("social"), 4);
        question(task1Group, "60000000-0000-0000-0000-000000000027", 1, QuestionType.ESSAY,
                writingDefinition(1, 150, "The chart below shows changes in the use of three forms of public transport"
                        + " between 2010 and 2025. Summarise the information by selecting and reporting the main"
                        + " features, and make comparisons where relevant."),
                manualEvaluation(), 1);
        question(task2Group, "60000000-0000-0000-0000-000000000028", 2, QuestionType.ESSAY,
                writingDefinition(2, 250, "Some people think local governments should prioritise public green spaces"
                        + " over new commercial development. To what extent do you agree or disagree?"),
                manualEvaluation(), 1);

        CatalogPublication.publish(version, OffsetDateTime.now(ZoneOffset.UTC));
        return version;
    }

    private static Section section(ExamVersion version, String id, ExamSectionType type, int duration, int order) {
        Section section = new Section(UUID.fromString(id), version, type, duration, order);
        version.getSections().add(section);
        return section;
    }

    private static Part part(Section section, String id, int number, String title) {
        Part part = new Part(UUID.fromString(id), section, number, title, number);
        section.getParts().add(part);
        return part;
    }

    private static QuestionGroup group(Part part, String id, String title, String instructions, String contentJson) {
        QuestionGroup group = new QuestionGroup(UUID.fromString(id), part, title, instructions, contentJson);
        part.getQuestionGroups().add(group);
        return group;
    }

    private static Question question(
            QuestionGroup group, String id, int number, QuestionType type,
            String definitionJson, String answerKeyJson, int displayOrder) {
        Question question = new Question(
                UUID.fromString(id), group, number, type, definitionJson, answerKeyJson, displayOrder);
        group.getQuestions().add(question);
        return question;
    }

    private static QuestionGroup writingGroup(Part part, String id, String title, int task, int minimumWords) {
        ObjectNode content = MAPPER.createObjectNode();
        content.put("schemaVersion", 1);
        content.put("kind", "writing");
        content.put("taskLabel", title);
        content.put("task", task);
        content.put("minimumWords", minimumWords);
        return group(part, id, title, "Complete " + title + ".", content.toString());
    }

    private static void block(ArrayNode blocks, String id, String type, String text) {
        ObjectNode node = blocks.addObject();
        node.put("id", id);
        node.put("type", type);
        node.put("text", text);
    }

    private static String prompt(String text) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.put("prompt", text);
        return node.toString();
    }

    private static String gapFill(String text, String blankId) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.put("prompt", text);
        node.put("blankId", blankId);
        return node.toString();
    }

    private static String choice(String text, String[][] options) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.put("prompt", text);
        ArrayNode array = node.putArray("options");
        for (String[] option : options) {
            ObjectNode item = array.addObject();
            item.put("id", option[0]);
            item.put("label", option[1]);
        }
        return node.toString();
    }

    private static String writingDefinition(int task, int minimumWords, String text) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.put("prompt", text);
        node.put("task", task);
        node.put("minimumWords", minimumWords);
        return node.toString();
    }

    private static String answerKey(String answer) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.putArray("acceptedAnswers").add(answer);
        return node.toString();
    }

    private static String manualEvaluation() {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("schemaVersion", 1);
        node.put("evaluation", "manual");
        return node.toString();
    }

    private static String object(String key, String value) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put(key, value);
        return node.toString();
    }

    private static String legacyWritingGroupContent(int task, int minimumWords) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("task", task);
        node.put("minimumWords", minimumWords);
        return node.toString();
    }

    private static String legacyDefinition(String prompt, String... options) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("prompt", prompt);
        ArrayNode array = node.putArray("options");
        for (String option : options) {
            array.add(option);
        }
        return node.toString();
    }

    private static String legacyWritingDefinition(int task, int minimumWords, String prompt) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("task", task);
        node.put("minimumWords", minimumWords);
        node.put("prompt", prompt);
        return node.toString();
    }

    private static String legacyAnswer(String value) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("value", value);
        return node.toString();
    }

    static String computeLegacyHash(String... content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("|", content).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
