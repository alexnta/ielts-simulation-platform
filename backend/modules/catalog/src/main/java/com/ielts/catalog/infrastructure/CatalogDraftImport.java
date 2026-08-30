package com.ielts.catalog.infrastructure;

import static com.ielts.catalog.infrastructure.CatalogSourceJson.array;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.isBlank;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.optionalBool;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.optionalInt;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.optionalString;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.requiredArray;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.requiredInt;
import static com.ielts.catalog.infrastructure.CatalogSourceJson.requiredString;

import com.ielts.catalog.domain.CatalogPublication;
import com.ielts.catalog.domain.DeterministicId;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns a reviewed source file into an unpublished draft.
 *
 * <p>What reaches the candidate is built here, and every source answer field is
 * deliberately left behind: answers travel only into the server-only answer key.
 * Table-completion rows are split into one question per answer-bearing blank, and
 * a summary-completion template with its word bank becomes candidate-safe
 * definition metadata.
 */
public final class CatalogDraftImport {

    private static final int DEFAULT_READING_SECONDS = 3600;
    private static final int DEFAULT_WRITING_SECONDS = 3600;
    private static final int DEFAULT_LISTENING_SECONDS = 1800;
    /** 11 to 14 minutes in the real interview; the practice screen paces itself. */
    private static final int DEFAULT_SPEAKING_SECONDS = 900;

    private static final Pattern WORD_BANK_PREFIX =
            Pattern.compile("^[ \t]*([ivxlcdmIVXLCDM]+|\\d+)[.)][ \t]*(.+)$");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record DraftSource(String relativePath, String code, String name) {
    }

    /**
     * Scopes the derived ids to one version of an exam.
     *
     * <p>Ids come from the source, so importing the same file twice would derive
     * the same part, group and question ids and collide. Version 1 keeps the
     * unscoped names it has always used — its ids and content hash must not move
     * — and every later version suffixes them.
     */
    private record IdScope(int versionNumber) {

        UUID of(String name) {
            return DeterministicId.forName(versionNumber <= 1 ? name : name + ":v" + versionNumber);
        }
    }

    private CatalogDraftImport() {
    }

    public static Exam buildDraft(DraftSource source, String sourceJson) {
        return buildDraft(source, sourceJson, 1, null);
    }

    /**
     * Builds one version of an exam. Pass the exam when adding a version to one
     * that already exists, so the new version hangs off it rather than off a
     * second exam row.
     */
    public static Exam buildDraft(DraftSource source, String sourceJson, int versionNumber, Exam existing) {
        return buildDraft(source, MAPPER.readTree(sourceJson), versionNumber, existing);
    }

    private static Exam buildDraft(DraftSource source, JsonNode root, int versionNumber, Exam existing) {
        String sourceId = requiredString(root, "id");
        IdScope scope = new IdScope(versionNumber);
        // The exam id is never scoped: every version belongs to the same exam.
        Exam exam = existing != null ? existing : new Exam(
                DeterministicId.forName("exam:" + sourceId), source.code(), source.name(), ExamType.ACADEMIC);
        ExamVersion version = new ExamVersion(
                scope.of("version:" + sourceId), exam, versionNumber, ExamVersionStatus.DRAFT, "", null);
        exam.getVersions().add(version);

        JsonNode sourceSections = root.get("sections");
        if (sourceSections != null && sourceSections.isArray()) {
            int displayOrder = 1;
            for (JsonNode sourceSection : sourceSections) {
                buildSection(version, sourceId, sourceSection, displayOrder, scope);
                displayOrder++;
            }

            if (version.getSections().isEmpty()) {
                throw new IllegalStateException("Source property 'sections' must contain at least one section.");
            }

            return exam;
        }

        // Legacy single-skill source: the root itself carries 'passages', and is always Reading.
        Section reading = new Section(
                scope.of("section:" + sourceId),
                version,
                ExamSectionType.READING,
                DEFAULT_READING_SECONDS,
                1);
        version.getSections().add(reading);
        buildReadingParts(reading, root, scope);
        return exam;
    }

    private static void buildSection(
            ExamVersion version, String sourceId, JsonNode sourceSection, int displayOrder, IdScope scope) {
        String type = requiredString(sourceSection, "type").trim().toLowerCase(Locale.ROOT);
        Integer duration = optionalInt(sourceSection, "duration_seconds");

        switch (type) {
            case "reading" -> {
                Section section = new Section(
                        scope.of("section:" + sourceId + ":reading"),
                        version,
                        ExamSectionType.READING,
                        duration != null ? duration : DEFAULT_READING_SECONDS,
                        displayOrder);
                version.getSections().add(section);
                buildReadingParts(section, sourceSection, scope);
            }
            case "writing" -> {
                Section section = new Section(
                        scope.of("section:" + sourceId + ":writing"),
                        version,
                        ExamSectionType.WRITING,
                        duration != null ? duration : DEFAULT_WRITING_SECONDS,
                        displayOrder);
                version.getSections().add(section);
                buildWritingParts(section, sourceSection, sourceId, scope);
            }
            case "listening" -> {
                Section section = new Section(
                        scope.of("section:" + sourceId + ":listening"),
                        version,
                        ExamSectionType.LISTENING,
                        duration != null ? duration : DEFAULT_LISTENING_SECONDS,
                        displayOrder);
                version.getSections().add(section);
                buildListeningParts(section, sourceSection, scope);
            }
            case "speaking" -> {
                Section section = new Section(
                        scope.of("section:" + sourceId + ":speaking"),
                        version,
                        ExamSectionType.SPEAKING,
                        duration != null ? duration : DEFAULT_SPEAKING_SECONDS,
                        displayOrder);
                version.getSections().add(section);
                buildSpeakingParts(section, sourceSection, scope);
            }
            default -> throw new IllegalStateException(
                    "Unsupported section type '" + type + "'. Use Reading, Writing, Listening or Speaking.");
        }
    }

    private static void buildReadingParts(Section section, JsonNode container, IdScope scope) {
        List<JsonNode> passages = new ArrayList<>(requiredArray(container, "passages"));
        passages.sort(Comparator.comparingInt(item -> requiredInt(item, "passage_number")));

        for (JsonNode sourcePassage : passages) {
            String passageId = requiredString(sourcePassage, "id");
            int passageNumber = requiredInt(sourcePassage, "passage_number");
            Part part = new Part(
                    scope.of("part:" + passageId),
                    section,
                    passageNumber,
                    requiredString(sourcePassage, "title"),
                    passageNumber);
            section.getParts().add(part);

            String content = passageContent(sourcePassage);
            for (JsonNode sourceGroup : orderedGroups(sourcePassage)) {
                addQuestionGroup(part, content, sourceGroup, scope);
            }
        }
    }

    private static void buildListeningParts(Section section, JsonNode sourceSection, IdScope scope) {
        List<JsonNode> parts = new ArrayList<>(requiredArray(sourceSection, "parts"));
        parts.sort(Comparator.comparingInt(item -> requiredInt(item, "part_number")));

        for (JsonNode sourcePart : parts) {
            String partId = requiredString(sourcePart, "id");
            int partNumber = requiredInt(sourcePart, "part_number");
            Part part = new Part(
                    scope.of("part:" + partId),
                    section,
                    partNumber,
                    requiredString(sourcePart, "title"),
                    partNumber);
            section.getParts().add(part);

            String content = audioContent(sourcePart);
            for (JsonNode sourceGroup : orderedGroups(sourcePart)) {
                addQuestionGroup(part, content, sourceGroup, scope);
            }
        }
    }

    /**
     * A Writing section carries one part holding one group per task. Essays are
     * always marked by a person, so they get an evaluation marker instead of an
     * accepted-answer list.
     */
    private static void buildWritingParts(Section section, JsonNode sourceSection, String sourceId, IdScope scope) {
        String title = optionalString(sourceSection, "title");
        Part part = new Part(
                scope.of("part:" + sourceId + ":writing"),
                section,
                1,
                title != null ? title : "Writing Tasks",
                1);
        section.getParts().add(part);

        int ordinal = 1;
        for (JsonNode sourceTask : requiredArray(sourceSection, "tasks")) {
            Integer declaredTask = optionalInt(sourceTask, "task");
            int taskNumber = declaredTask != null ? declaredTask : ordinal;
            String declaredId = optionalString(sourceTask, "id");
            String taskId = declaredId != null ? declaredId : sourceId + ":writing:" + taskNumber;
            Integer declaredWords = optionalInt(sourceTask, "minimum_words");
            int minimumWords = declaredWords != null ? declaredWords : (taskNumber == 1 ? 150 : 250);
            String declaredLabel = optionalString(sourceTask, "title");
            String label = declaredLabel != null ? declaredLabel : "Writing Task " + taskNumber;

            ObjectNode groupContent = MAPPER.createObjectNode();
            groupContent.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
            groupContent.put("kind", "writing");
            groupContent.put("taskLabel", label);
            groupContent.put("task", taskNumber);
            groupContent.put("minimumWords", minimumWords);
            ObjectNode taskImage = optionalImage(sourceTask);
            if (taskImage != null) {
                groupContent.set("image", taskImage);
            }

            String instructions = optionalString(sourceTask, "instructions");
            QuestionGroup group = new QuestionGroup(
                    scope.of("group:" + taskId),
                    part,
                    label,
                    instructions != null ? instructions : "Complete " + label + ".",
                    groupContent.toString());
            part.getQuestionGroups().add(group);

            ObjectNode definition = MAPPER.createObjectNode();
            definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
            definition.put("prompt", requiredString(sourceTask, "prompt"));
            definition.put("task", taskNumber);
            definition.put("minimumWords", minimumWords);

            ObjectNode answerKey = MAPPER.createObjectNode();
            answerKey.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
            answerKey.put("evaluation", "manual");

            group.getQuestions().add(new Question(
                    scope.of("question:" + taskId),
                    group,
                    taskNumber,
                    QuestionType.ESSAY,
                    definition.toString(),
                    answerKey.toString(),
                    taskNumber));
            ordinal++;
        }
    }

    /**
     * A Speaking section: one part per stage of the interview, each holding the
     * prompts an examiner would put.
     *
     * <p>The prompts are questions with no accepted answers, which is what makes
     * the rest of the system leave them alone: the grader already treats a
     * key-less question as pending-manual and keeps it out of the objective
     * count, and only an Essay is ever queued for marking. Nothing is recorded
     * and nothing is scored — this is a rehearsal against the real prompts and
     * the real clock.
     */
    private static void buildSpeakingParts(Section section, JsonNode sourceSection, IdScope scope) {
        List<JsonNode> parts = new ArrayList<>(requiredArray(sourceSection, "parts"));
        parts.sort(Comparator.comparingInt(item -> requiredInt(item, "part_number")));

        int number = 1;
        for (JsonNode sourcePart : parts) {
            String partId = requiredString(sourcePart, "id");
            int partNumber = requiredInt(sourcePart, "part_number");
            Part part = new Part(
                    scope.of("part:" + partId),
                    section,
                    partNumber,
                    requiredString(sourcePart, "title"),
                    partNumber);
            section.getParts().add(part);

            ObjectNode content = MAPPER.createObjectNode();
            content.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
            content.put("kind", "speaking");
            content.put("stage", partNumber);
            String guidance = optionalString(sourcePart, "guidance");
            if (guidance != null) {
                content.put("guidance", guidance);
            }

            QuestionGroup group = new QuestionGroup(
                    scope.of("group:" + partId),
                    part,
                    requiredString(sourcePart, "title"),
                    guidance != null ? guidance : "Answer aloud, as you would to an examiner.",
                    content.toString());
            part.getQuestionGroups().add(group);

            JsonNode cueCard = sourcePart.get("cue_card");
            if (cueCard != null && cueCard.isObject()) {
                group.getQuestions().add(speakingQuestion(
                        scope.of("question:" + partId + ":cue"), group, number, cueCardDefinition(cueCard, number)));
                number++;
                continue;
            }

            for (JsonNode prompt : requiredArray(sourcePart, "prompts")) {
                ObjectNode definition = MAPPER.createObjectNode();
                definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
                definition.put("prompt", prompt.isString() ? prompt.stringValue() : prompt.toString());
                group.getQuestions().add(speakingQuestion(
                        scope.of("question:" + partId + ":" + number), group, number, definition.toString()));
                number++;
            }
        }
    }

    private static Question speakingQuestion(UUID id, QuestionGroup group, int number, String definitionJson) {
        // No acceptedAnswers, deliberately: that absence is what keeps a prompt
        // out of the score rather than a special case somewhere downstream.
        ObjectNode answerKey = MAPPER.createObjectNode();
        answerKey.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        answerKey.put("evaluation", "practice");
        return new Question(
                id, group, number, QuestionType.SPEAKING_PROMPT, definitionJson, answerKey.toString(), number);
    }

    /** The Part 2 card, with the two timings a candidate rehearses against. */
    private static String cueCardDefinition(JsonNode cueCard, int number) {
        ObjectNode definition = MAPPER.createObjectNode();
        definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        definition.put("prompt", requiredString(cueCard, "topic"));

        ObjectNode card = definition.putObject("cueCard");
        card.put("topic", requiredString(cueCard, "topic"));
        ArrayNode bullets = card.putArray("bullets");
        for (JsonNode bullet : array(cueCard, "bullets")) {
            bullets.add(bullet.isString() ? bullet.stringValue() : bullet.toString());
        }
        Integer preparation = optionalInt(cueCard, "preparation_seconds");
        Integer talk = optionalInt(cueCard, "talk_seconds");
        card.put("preparationSeconds", preparation != null ? preparation : 60);
        card.put("talkSeconds", talk != null ? talk : 120);
        card.put("number", number);
        return definition.toString();
    }

    private static List<JsonNode> orderedGroups(JsonNode container) {
        List<JsonNode> groups = new ArrayList<>(requiredArray(container, "question_groups"));
        groups.sort(Comparator.comparingInt(item -> requiredInt(item, "group_order")));
        return groups;
    }

    private static void addQuestionGroup(Part part, String contentJson, JsonNode sourceGroup, IdScope scope) {
        String groupId = requiredString(sourceGroup, "id");
        String sourceType = requiredString(sourceGroup, "question_type");
        QuestionGroup group = new QuestionGroup(
                scope.of("group:" + groupId),
                part,
                questionTypeTitle(sourceType),
                requiredString(sourceGroup, "instructions"),
                withGroupImage(contentJson, sourceGroup));
        part.getQuestionGroups().add(group);

        switch (sourceType) {
            case "table-completion" -> buildTableCompletionGroup(sourceGroup, group, scope);
            case "summary-completion" -> buildSummaryCompletionGroup(sourceGroup, group, scope);
            default -> buildStandardQuestions(sourceGroup, group, mapQuestionType(sourceType), scope);
        }
    }

    /** Copies an optional candidate-safe image reference from a source group or question. */
    private static ObjectNode optionalImage(JsonNode element) {
        JsonNode image = element == null ? null : element.get("image");
        if (image == null || !image.isObject()) {
            return null;
        }

        String url = optionalString(image, "url");
        if (isBlank(url)) {
            return null;
        }

        // Alt text is deliberately not defaulted: an accessible description is the
        // author's job, and publication rejects a figure that arrives without one.
        ObjectNode figure = MAPPER.createObjectNode();
        figure.put("url", url);
        String alt = optionalString(image, "alt");
        if (!isBlank(alt)) {
            figure.put("alt", alt);
        }
        return figure;
    }

    /**
     * A figure declared on the group wins over one inherited from the part, so a
     * map belonging to one set of questions does not repeat above every group
     * that shares the audio.
     */
    private static String withGroupImage(String contentJson, JsonNode sourceGroup) {
        ObjectNode image = optionalImage(sourceGroup);
        if (image == null) {
            return contentJson;
        }

        ObjectNode merged = (ObjectNode) MAPPER.readTree(contentJson);
        merged.set("image", image);
        return merged.toString();
    }

    private static String audioContent(JsonNode sourcePart) {
        JsonNode audio = sourcePart.get("audio");
        if (audio == null || !audio.isObject()) {
            throw new IllegalStateException(
                    "Listening part '" + requiredString(sourcePart, "id") + "' requires an 'audio' object.");
        }

        String mimeType = optionalString(audio, "mimeType");
        String title = optionalString(audio, "title");
        Boolean allowPause = optionalBool(audio, "allowPause");
        Boolean allowSeek = optionalBool(audio, "allowSeek");
        Boolean allowReplay = optionalBool(audio, "allowReplay");

        ObjectNode media = MAPPER.createObjectNode();
        media.put("url", requiredString(audio, "url"));
        media.put("mimeType", mimeType != null ? mimeType : "audio/mpeg");
        media.put("title", title != null ? title : requiredString(sourcePart, "title"));
        media.put("allowPause", allowPause == null || allowPause);
        media.put("allowSeek", allowSeek == null || allowSeek);
        media.put("allowReplay", allowReplay == null || allowReplay);

        ObjectNode content = MAPPER.createObjectNode();
        content.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        content.put("kind", "audio");
        content.set("media", media);
        ObjectNode image = optionalImage(sourcePart);
        if (image != null) {
            content.set("image", image);
        }
        return content.toString();
    }

    private static String passageContent(JsonNode passage) {
        ObjectNode content = MAPPER.createObjectNode();
        content.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        content.put("kind", "passage");
        content.put("title", requiredString(passage, "title"));

        ArrayNode blocks = content.putArray("blocks");
        String[] paragraphs = requiredString(passage, "content").split("\n\n");
        int index = 0;
        for (String paragraph : paragraphs) {
            String text = paragraph.trim();
            if (text.isEmpty()) {
                continue;
            }
            index++;
            ObjectNode block = blocks.addObject();
            block.put("id", "paragraph-" + index);
            block.put("type", "paragraph");
            block.put("text", text);
        }

        ObjectNode image = optionalImage(passage);
        if (image != null) {
            content.set("image", image);
        }
        return content.toString();
    }

    private static void buildStandardQuestions(
            JsonNode sourceGroup, QuestionGroup group, QuestionType type, IdScope scope) {
        List<WordBankOption> wordBankOptions = parseWordBankOptions(sourceGroup);
        List<JsonNode> questions = new ArrayList<>(requiredArray(sourceGroup, "questions"));
        questions.sort(Comparator.comparingInt(item -> requiredInt(item, "question_order")));

        for (JsonNode sourceQuestion : questions) {
            String sourceQuestionId = requiredString(sourceQuestion, "id");
            int questionNumber = requiredInt(sourceQuestion, "question_order");
            group.getQuestions().add(new Question(
                    scope.of("question:" + sourceQuestionId),
                    group,
                    questionNumber,
                    type,
                    standardDefinition(sourceQuestion, sourceGroup, type, questionNumber, wordBankOptions),
                    type == QuestionType.MULTIPLE_SELECT
                            ? multipleSelectAnswerKey(sourceQuestion)
                            : answerKey(sourceQuestion),
                    questionNumber));
        }
    }

    private static void buildTableCompletionGroup(JsonNode sourceGroup, QuestionGroup group, IdScope scope) {
        List<JsonNode> rows = new ArrayList<>(requiredArray(sourceGroup, "questions"));
        rows.sort(Comparator.comparingInt(item -> requiredInt(item, "question_order")));

        int nextNumber = rows.isEmpty() ? 1 : requiredInt(rows.get(0), "question_order");
        ArrayNode skeletonRows = MAPPER.createArrayNode();
        List<Question> created = new ArrayList<>();

        for (JsonNode row : rows) {
            ArrayNode cells = MAPPER.createArrayNode();
            int rowIndex = skeletonRows.size();
            for (JsonNode gap : array(row, "completion_gaps")) {
                String text = optionalString(gap, "gap_text");
                String answer = optionalString(gap, "answer");
                ObjectNode cell = MAPPER.createObjectNode();
                cell.put("text", text != null ? text : "");

                if (!isBlank(answer)) {
                    String declaredGapId = optionalString(gap, "id");
                    String gapId = declaredGapId != null ? declaredGapId : "gap-" + rowIndex + "-" + cells.size();
                    UUID questionId = scope.of("question:" + requiredString(row, "id") + ":" + gapId);
                    cell.put("questionNumber", nextNumber);
                    cell.put("questionId", questionId.toString());
                    cell.put("blankId", gapId);

                    ObjectNode answerKey = MAPPER.createObjectNode();
                    answerKey.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
                    answerKey.putArray("acceptedAnswers").add(answer);

                    created.add(new Question(
                            questionId,
                            group,
                            nextNumber,
                            QuestionType.TABLE_COMPLETION,
                            tableBlankDefinition(nextNumber),
                            answerKey.toString(),
                            nextNumber));
                    nextNumber++;
                }

                cells.add(cell);
            }

            skeletonRows.add(cells);
        }

        ObjectNode skeleton = MAPPER.createObjectNode();
        skeleton.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        skeleton.set("rows", skeletonRows);

        // Every blank carries the whole table, so a candidate answering question 7
        // still sees the row it sits in.
        for (Question question : created) {
            question.updateDefinition(withTableSkeleton(question.getDefinitionJson(), skeleton));
            group.getQuestions().add(question);
        }
    }

    private static String withTableSkeleton(String definitionJson, ObjectNode skeleton) {
        ObjectNode merged = MAPPER.createObjectNode();
        merged.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        merged.setAll((ObjectNode) MAPPER.readTree(definitionJson));
        merged.set("table", skeleton);
        return merged.toString();
    }

    private static void buildSummaryCompletionGroup(JsonNode sourceGroup, QuestionGroup group, IdScope scope) {
        List<JsonNode> questions = new ArrayList<>(requiredArray(sourceGroup, "questions"));

        String templateText = "";
        for (JsonNode item : questions) {
            String text = optionalString(item, "text");
            if (text != null && text.contains("{{gap")) {
                templateText = text;
                break;
            }
        }

        List<String> wordBank = parseWordBank(sourceGroup);
        int nextNumber = questions.stream()
                .mapToInt(item -> requiredInt(item, "question_order"))
                .min()
                .orElse(1);

        questions.sort(Comparator.comparingInt(item -> requiredInt(item, "question_order")));

        int blankIndex = 0;
        for (JsonNode sourceQuestion : questions) {
            String answer = optionalString(sourceQuestion, "answer");
            if (isBlank(answer)) {
                continue;
            }

            ObjectNode answerKey = MAPPER.createObjectNode();
            answerKey.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
            answerKey.putArray("acceptedAnswers").add(answer);

            group.getQuestions().add(new Question(
                    scope.of("question:" + requiredString(sourceQuestion, "id")),
                    group,
                    nextNumber,
                    QuestionType.GAP_FILL,
                    summaryBlankDefinition(nextNumber, blankIndex, wordBank, templateText),
                    answerKey.toString(),
                    nextNumber));
            nextNumber++;
            blankIndex++;
        }
    }

    private static String standardDefinition(
            JsonNode question,
            JsonNode group,
            QuestionType type,
            int number,
            List<WordBankOption> wordBankOptions) {
        String prompt = optionalString(question, "text");
        if (isBlank(prompt)) {
            prompt = "Question " + number + ". " + requiredString(group, "instructions");
        }

        ObjectNode definition = MAPPER.createObjectNode();
        definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        definition.put("prompt", prompt);

        ObjectNode questionImage = optionalImage(question);
        if (questionImage != null) {
            definition.set("image", questionImage);
        }

        if (type == QuestionType.GAP_FILL || type == QuestionType.TABLE_COMPLETION) {
            definition.put("blankId", "blank-" + number);
            definition.set("blanks", completionBlanks(question, number));
        }

        if (type == QuestionType.MULTIPLE_SELECT) {
            int combinationSize = combinationAnswers(question).size();
            definition.put("maxSelections", combinationSize > 0 ? combinationSize : 2);
        }

        if (type == QuestionType.MULTIPLE_CHOICE || type == QuestionType.MULTIPLE_SELECT
                || type == QuestionType.MATCHING || type == QuestionType.MATCHING_HEADINGS) {
            ArrayNode options = candidateOptions(question);
            if (options.isEmpty() && !wordBankOptions.isEmpty()) {
                options = MAPPER.createArrayNode();
                for (WordBankOption option : wordBankOptions) {
                    ObjectNode node = options.addObject();
                    node.put("id", option.id());
                    node.put("label", option.label());
                }
            }
            definition.set("options", options);
        }

        return definition.toString();
    }

    private static String tableBlankDefinition(int number) {
        ObjectNode definition = MAPPER.createObjectNode();
        definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        definition.put("prompt", "Question " + number + ". Complete the table.");
        definition.put("blankId", "blank-" + number);
        return definition.toString();
    }

    private static String summaryBlankDefinition(
            int number, int blankIndex, List<String> wordBank, String templateText) {
        ObjectNode definition = MAPPER.createObjectNode();
        definition.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        definition.put("prompt", "Blank " + number + ". Choose one word from the box.");
        definition.put("blankId", "blank-" + number);
        definition.put("blankIndex", blankIndex);
        ArrayNode bank = definition.putArray("wordBank");
        wordBank.forEach(bank::add);
        definition.put("summaryTemplate", templateText);
        return definition.toString();
    }

    record WordBankOption(String id, String label) {
    }

    private static List<WordBankOption> parseWordBankOptions(JsonNode group) {
        return parseWordBank(group).stream().map(CatalogDraftImport::parseWordBankEntry).toList();
    }

    private static List<String> parseWordBank(JsonNode group) {
        List<String> bank = new ArrayList<>();
        for (JsonNode entry : array(group, "word_bank")) {
            String value = entry.isString() ? entry.stringValue() : "";
            if (!value.isEmpty()) {
                bank.add(value);
            }
        }
        return bank;
    }

    /** "iii. Coastal erosion" becomes the option id "iii" with that label. */
    static WordBankOption parseWordBankEntry(String entry) {
        Matcher match = WORD_BANK_PREFIX.matcher(entry);
        return match.matches()
                ? new WordBankOption(match.group(1).toLowerCase(Locale.ROOT), match.group(2).trim())
                : new WordBankOption(entry.trim(), entry.trim());
    }

    private static ArrayNode candidateOptions(JsonNode question) {
        ArrayNode options = MAPPER.createArrayNode();

        List<JsonNode> declared = array(question, "options");
        for (int index = 0; index < declared.size(); index++) {
            JsonNode option = declared.get(index);
            String id = optionalString(option, "id");
            if (id == null) {
                id = "option-" + (index + 1);
            }
            String label = optionalString(option, "label");
            if (label == null) {
                label = optionalString(option, "text");
            }
            if (label == null) {
                label = optionalString(option, "gap_text");
            }
            if (label == null) {
                label = id;
            }

            ObjectNode node = options.addObject();
            node.put("id", id);
            node.put("label", label);
        }

        for (JsonNode pair : array(question, "matching_pairs")) {
            String right = optionalString(pair, "right");
            if (isBlank(right)) {
                continue;
            }
            ObjectNode node = options.addObject();
            node.put("id", right);
            node.put("label", right);
        }

        return options;
    }

    private static ArrayNode completionBlanks(JsonNode question, int number) {
        ArrayNode blanks = MAPPER.createArrayNode();
        List<JsonNode> gaps = array(question, "completion_gaps");
        if (gaps.isEmpty()) {
            ObjectNode only = blanks.addObject();
            only.put("id", "blank-" + number);
            only.put("label", "Answer");
            return blanks;
        }

        for (int index = 0; index < gaps.size(); index++) {
            JsonNode gap = gaps.get(index);
            String id = optionalString(gap, "id");
            String label = optionalString(gap, "gap_text");
            ObjectNode node = blanks.addObject();
            node.put("id", id != null ? id : "blank-" + number + "-" + (index + 1));
            node.put("label", label != null ? label : "Answer");
        }

        return blanks;
    }

    /**
     * For a MultipleSelect question the source's accepted_answers list is the one
     * correct combination, so it is wrapped into the array-of-arrays shape the
     * grader compares against.
     */
    private static String multipleSelectAnswerKey(JsonNode question) {
        List<String> combination = combinationAnswers(question);
        ObjectNode key = MAPPER.createObjectNode();
        key.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        ArrayNode accepted = key.putArray("acceptedAnswers");
        if (!combination.isEmpty()) {
            ArrayNode inner = accepted.addArray();
            combination.forEach(inner::add);
        }
        return key.toString();
    }

    private static List<String> combinationAnswers(JsonNode question) {
        List<String> answers = new ArrayList<>();
        for (JsonNode item : array(question, "accepted_answers")) {
            if (item.isString() && !isBlank(item.stringValue())) {
                answers.add(item.stringValue());
            }
        }
        return answers;
    }

    private static String answerKey(JsonNode question) {
        List<String> answers = new ArrayList<>();
        for (JsonNode item : array(question, "accepted_answers")) {
            String value = item.isString() ? item.stringValue() : optionalString(item, "text");
            if (!isBlank(value)) {
                answers.add(value);
            }
        }

        String answer = optionalString(question, "answer");
        if (!isBlank(answer)) {
            answers.add(answer);
        }

        ObjectNode key = MAPPER.createObjectNode();
        key.put("schemaVersion", CatalogPublication.CONTENT_SCHEMA_VERSION);
        ArrayNode accepted = key.putArray("acceptedAnswers");
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (String value : answers) {
            if (seen.add(value.toLowerCase(Locale.ROOT))) {
                accepted.add(value);
            }
        }
        return key.toString();
    }

    private static QuestionType mapQuestionType(String sourceType) {
        return switch (sourceType) {
            case "true-false-not-given" -> QuestionType.TRUE_FALSE_NOT_GIVEN;
            case "yes-no-not-given" -> QuestionType.YES_NO_NOT_GIVEN;
            case "multiple-choice" -> QuestionType.MULTIPLE_CHOICE;
            case "multiple-select" -> QuestionType.MULTIPLE_SELECT;
            case "short-answer", "summary-completion" -> QuestionType.GAP_FILL;
            case "table-completion" -> QuestionType.TABLE_COMPLETION;
            case "matching-headings" -> QuestionType.MATCHING_HEADINGS;
            case "matching-information", "matching-sentence-endings" -> QuestionType.MATCHING;
            default -> throw new IllegalStateException("Unsupported source question type '" + sourceType + "'.");
        };
    }

    private static String questionTypeTitle(String sourceType) {
        return sourceType.replace('-', ' ');
    }
}
