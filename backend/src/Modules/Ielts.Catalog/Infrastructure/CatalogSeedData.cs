using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using Ielts.Catalog.Domain;
using Microsoft.Extensions.Configuration;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public static class CatalogSeedData
{
    private static readonly Guid ExamId = Guid.Parse("10000000-0000-0000-0000-000000000001");

    public static async Task SeedAsync(
        CatalogDbContext dbContext,
        IConfiguration? configuration = null,
        CancellationToken cancellationToken = default)
    {
        var exam = await dbContext.Exams
            .Include(item => item.Versions)
            .SingleOrDefaultAsync(item => item.Code == "ACADEMIC-PRACTICE-001", cancellationToken);
        var isNewExam = exam is null;
        exam ??= new Exam(ExamId, "ACADEMIC-PRACTICE-001", "Academic Practice Test 001", ExamType.Academic);
        var newVersions = new List<ExamVersion>();

        if (exam.Versions.All(version => version.VersionNumber != 2))
        {
            newVersions.Add(BuildLegacyVersion2());
        }

        if (exam.Versions.All(version => version.VersionNumber != 3))
        {
            newVersions.Add(BuildVersion3());
        }

        if (isNewExam)
        {
            foreach (var version in newVersions)
            {
                exam.Versions.Add(version);
            }

            dbContext.Exams.Add(exam);
        }
        else
        {
            dbContext.ExamVersions.AddRange(newVersions);
        }

        await dbContext.SaveChangesAsync(cancellationToken);

        if (configuration?.GetValue<string>("Catalog:DraftImportRoot") is { Length: > 0 } draftImportRoot)
        {
            await CatalogDraftImport.ImportAsync(dbContext, draftImportRoot, cancellationToken);
        }
    }

    private static ExamVersion BuildLegacyVersion2()
    {
        var versionId = Guid.Parse("20000000-0000-0000-0000-000000000002");
        var listeningSectionId = Guid.Parse("30000000-0000-0000-0000-000000000011");
        var readingSectionId = Guid.Parse("30000000-0000-0000-0000-000000000012");
        var writingSectionId = Guid.Parse("30000000-0000-0000-0000-000000000013");
        var listeningPartId = Guid.Parse("40000000-0000-0000-0000-000000000011");
        var readingPartId = Guid.Parse("40000000-0000-0000-0000-000000000012");
        var writingPartId = Guid.Parse("40000000-0000-0000-0000-000000000013");
        var listeningGroupId = Guid.Parse("50000000-0000-0000-0000-000000000011");
        var readingGroupId = Guid.Parse("50000000-0000-0000-0000-000000000012");
        var task1GroupId = Guid.Parse("50000000-0000-0000-0000-000000000013");
        var task2GroupId = Guid.Parse("50000000-0000-0000-0000-000000000014");
        var version = new ExamVersion(
            versionId,
            ExamId,
            2,
            ExamVersionStatus.Published,
            string.Empty,
            DateTimeOffset.UtcNow);
        var listening = new Section(listeningSectionId, versionId, ExamSectionType.Listening, 1800, 1);
        var reading = new Section(readingSectionId, versionId, ExamSectionType.Reading, 3600, 2);
        var writing = new Section(writingSectionId, versionId, ExamSectionType.Writing, 3600, 3);
        var listeningPart = new Part(listeningPartId, listeningSectionId, 1, "Listening Part 1", 1);
        var readingPart = new Part(readingPartId, readingSectionId, 1, "Reading Passage 1", 1);
        var writingPart = new Part(writingPartId, writingSectionId, 1, "Writing Tasks", 1);
        var listeningGroup = new QuestionGroup(
            listeningGroupId,
            listeningPartId,
            "Form completion",
            "Complete the form. Write no more than two words or a number.",
            JsonSerializer.Serialize(new { media = "listening-part-1.mp3" }));
        var readingGroup = new QuestionGroup(
            readingGroupId,
            readingPartId,
            "Practice passage",
            "Read the passage and answer the questions.",
            JsonSerializer.Serialize(new { passage = "This is placeholder practice content for the first backend vertical slice." }));
        var task1Group = new QuestionGroup(
            task1GroupId,
            writingPartId,
            "Writing Task 1",
            "Summarize the information in the task prompt.",
            JsonSerializer.Serialize(new { task = 1, minimumWords = 150 }));
        var task2Group = new QuestionGroup(
            task2GroupId,
            writingPartId,
            "Writing Task 2",
            "Write an essay in response to the task prompt.",
            JsonSerializer.Serialize(new { task = 2, minimumWords = 250 }));
        var questions = new[]
        {
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000011"), listeningGroupId, 1, QuestionType.GapFill, LegacyDefinition("Your first name is _____."), LegacyAnswer("Alex"), 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000012"), listeningGroupId, 2, QuestionType.MultipleChoice, LegacyDefinition("Choose the meeting day.", "Monday", "Tuesday", "Friday"), LegacyAnswer("Tuesday"), 2),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000013"), readingGroupId, 1, QuestionType.TrueFalseNotGiven, LegacyDefinition("The passage describes a local study program."), LegacyAnswer("True"), 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000014"), readingGroupId, 2, QuestionType.GapFill, LegacyDefinition("The program begins in _____."), LegacyAnswer("April"), 2),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000015"), task1GroupId, 1, QuestionType.Essay, LegacyWritingDefinition(1, 150, "The chart below shows the percentage of households in one country using different kinds of internet connection between 2010 and 2020. Summarise the information by selecting and reporting the main features, and make comparisons where relevant."), "{}", 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000016"), task2GroupId, 2, QuestionType.Essay, LegacyWritingDefinition(2, 250, "Some people believe that online learning will replace traditional classrooms in the future. To what extent do you agree or disagree? Give reasons for your answer and include any relevant examples from your own knowledge or experience."), "{}", 1)
        };

        version.Sections.Add(listening);
        version.Sections.Add(reading);
        version.Sections.Add(writing);
        listening.Parts.Add(listeningPart);
        reading.Parts.Add(readingPart);
        writing.Parts.Add(writingPart);
        listeningPart.QuestionGroups.Add(listeningGroup);
        readingPart.QuestionGroups.Add(readingGroup);
        writingPart.QuestionGroups.Add(task1Group);
        writingPart.QuestionGroups.Add(task2Group);
        AddQuestions(questions, listeningGroup, readingGroup, task1Group, task2Group);
        version.SetContentHash(ComputeLegacyHash(
            "ACADEMIC-PRACTICE-001",
            version.VersionNumber.ToString(CultureInfo.InvariantCulture),
            "Listening:1800:Part 1:Form completion",
            "Reading:3600:Part 1:Practice passage",
            "Writing:3600:Task 1:150;Task 2:250",
            string.Join('|', questions.Select(question => $"{question.Number}:{question.Type}:{question.DefinitionJson}"))));
        return version;
    }

    private static ExamVersion BuildVersion3()
    {
        var versionId = Guid.Parse("20000000-0000-0000-0000-000000000003");
        var listeningSection = new Section(Guid.Parse("30000000-0000-0000-0000-000000000021"), versionId, ExamSectionType.Listening, 1800, 1);
        var readingSection = new Section(Guid.Parse("30000000-0000-0000-0000-000000000022"), versionId, ExamSectionType.Reading, 3600, 2);
        var writingSection = new Section(Guid.Parse("30000000-0000-0000-0000-000000000023"), versionId, ExamSectionType.Writing, 3600, 3);
        var listeningPart = new Part(Guid.Parse("40000000-0000-0000-0000-000000000021"), listeningSection.Id, 1, "Listening Part 1", 1);
        var readingPart = new Part(Guid.Parse("40000000-0000-0000-0000-000000000022"), readingSection.Id, 1, "Reading Passage 1", 1);
        var writingPart = new Part(Guid.Parse("40000000-0000-0000-0000-000000000023"), writingSection.Id, 1, "Writing Tasks", 1);
        var listeningGroup = new QuestionGroup(
            Guid.Parse("50000000-0000-0000-0000-000000000021"),
            listeningPart.Id,
            "Community course enquiry",
            "Complete the notes. Write no more than two words for each answer.",
            Json(new
            {
                schemaVersion = 1,
                kind = "audio",
                media = new
                {
                    url = "/media/listening-practice-1.mp3",
                    mimeType = "audio/mpeg",
                    title = "Community course enquiry",
                    allowPause = true,
                    allowSeek = true,
                    allowReplay = true
                }
            }));
        var readingGroup = new QuestionGroup(
            Guid.Parse("50000000-0000-0000-0000-000000000022"),
            readingPart.Id,
            "Urban community gardens",
            "Read the passage and answer questions 1-4.",
            Json(new
            {
                schemaVersion = 1,
                kind = "passage",
                title = "Urban community gardens",
                blocks = new object[]
                {
                    new { id = "paragraph-a", type = "heading", text = "A new use for small city spaces" },
                    new { id = "paragraph-b", type = "paragraph", text = "Community gardens have expanded in many cities as residents look for practical ways to use vacant land. Local groups often manage the sites and share tools, water and training." },
                    new { id = "paragraph-c", type = "paragraph", text = "Researchers report that the projects can improve access to fresh food and create regular contact between neighbours. However, long-term success usually depends on secure access to land rather than short funding cycles." }
                }
            }));
        var task1Group = WritingGroup(
            Guid.Parse("50000000-0000-0000-0000-000000000023"),
            writingPart.Id,
            "Writing Task 1",
            1,
            150);
        var task2Group = WritingGroup(
            Guid.Parse("50000000-0000-0000-0000-000000000024"),
            writingPart.Id,
            "Writing Task 2",
            2,
            250);
        var questions = new[]
        {
            QuestionWithAnswer("60000000-0000-0000-0000-000000000021", listeningGroup.Id, 1, QuestionType.GapFill, new { schemaVersion = 1, prompt = "The course begins in _____.", blankId = "listening-1" }, "September", 1),
            QuestionWithAnswer("60000000-0000-0000-0000-000000000022", listeningGroup.Id, 2, QuestionType.MultipleChoice, new { schemaVersion = 1, prompt = "Which evening is the class held?", options = Options(("monday", "Monday"), ("wednesday", "Wednesday"), ("friday", "Friday")) }, "wednesday", 2),
            QuestionWithAnswer("60000000-0000-0000-0000-000000000023", readingGroup.Id, 1, QuestionType.TrueFalseNotGiven, new { schemaVersion = 1, prompt = "Community gardens are always managed by city governments." }, "False", 1),
            QuestionWithAnswer("60000000-0000-0000-0000-000000000024", readingGroup.Id, 2, QuestionType.MultipleChoice, new { schemaVersion = 1, prompt = "What do local groups commonly share?", options = Options(("produce", "Only harvested produce"), ("resources", "Tools, water and training"), ("rent", "The cost of nearby housing")) }, "resources", 2),
            QuestionWithAnswer("60000000-0000-0000-0000-000000000025", readingGroup.Id, 3, QuestionType.GapFill, new { schemaVersion = 1, prompt = "Projects may improve access to fresh _____.", blankId = "reading-3" }, "food", 3),
            QuestionWithAnswer("60000000-0000-0000-0000-000000000026", readingGroup.Id, 4, QuestionType.MatchingHeadings, new { schemaVersion = 1, prompt = "Choose the best heading for the final paragraph.", options = Options(("social", "Social and practical benefits"), ("funding", "Why all short grants succeed"), ("housing", "Changes in city housing costs")) }, "social", 4),
            WritingQuestion("60000000-0000-0000-0000-000000000027", task1Group.Id, 1, 1, 150, "The chart below shows changes in the use of three forms of public transport between 2010 and 2025. Summarise the information by selecting and reporting the main features, and make comparisons where relevant."),
            WritingQuestion("60000000-0000-0000-0000-000000000028", task2Group.Id, 2, 2, 250, "Some people think local governments should prioritise public green spaces over new commercial development. To what extent do you agree or disagree?")
        };
        var version = new ExamVersion(versionId, ExamId, 3, ExamVersionStatus.Draft, string.Empty, null);

        version.Sections.Add(listeningSection);
        version.Sections.Add(readingSection);
        version.Sections.Add(writingSection);
        listeningSection.Parts.Add(listeningPart);
        readingSection.Parts.Add(readingPart);
        writingSection.Parts.Add(writingPart);
        listeningPart.QuestionGroups.Add(listeningGroup);
        readingPart.QuestionGroups.Add(readingGroup);
        writingPart.QuestionGroups.Add(task1Group);
        writingPart.QuestionGroups.Add(task2Group);
        AddQuestions(questions, listeningGroup, readingGroup, task1Group, task2Group);
        CatalogPublication.Publish(version, DateTimeOffset.UtcNow);
        return version;
    }

    private static QuestionGroup WritingGroup(Guid id, Guid partId, string title, int task, int minimumWords) =>
        new(id, partId, title, $"Complete {title}.", Json(new
        {
            schemaVersion = 1,
            kind = "writing",
            taskLabel = title,
            task,
            minimumWords
        }));

    private static Question WritingQuestion(
        string id,
        Guid groupId,
        int number,
        int task,
        int minimumWords,
        string prompt) =>
        new(
            Guid.Parse(id),
            groupId,
            number,
            QuestionType.Essay,
            Json(new { schemaVersion = 1, prompt, task, minimumWords }),
            Json(new { schemaVersion = 1, evaluation = "manual" }),
            1);

    private static Question QuestionWithAnswer(
        string id,
        Guid groupId,
        int number,
        QuestionType type,
        object definition,
        string answer,
        int displayOrder) =>
        new(
            Guid.Parse(id),
            groupId,
            number,
            type,
            Json(definition),
            Json(new { schemaVersion = 1, acceptedAnswers = new[] { answer } }),
            displayOrder);

    private static object[] Options(params (string Id, string Label)[] options) =>
        options.Select(option => (object)new { id = option.Id, label = option.Label }).ToArray();

    private static void AddQuestions(
        IEnumerable<Question> questions,
        QuestionGroup listeningGroup,
        QuestionGroup readingGroup,
        QuestionGroup task1Group,
        QuestionGroup task2Group)
    {
        foreach (var question in questions)
        {
            var group = question.QuestionGroupId == listeningGroup.Id
                ? listeningGroup
                : question.QuestionGroupId == readingGroup.Id
                    ? readingGroup
                    : question.QuestionGroupId == task1Group.Id ? task1Group : task2Group;
            group.Questions.Add(question);
        }
    }

    private static string Json(object value) => JsonSerializer.Serialize(value);

    private static string LegacyDefinition(string prompt, params string[] options) =>
        JsonSerializer.Serialize(new { prompt, options });

    private static string LegacyWritingDefinition(int task, int minimumWords, string prompt) =>
        JsonSerializer.Serialize(new { task, minimumWords, prompt });

    private static string LegacyAnswer(string value) => JsonSerializer.Serialize(new { value });

    private static string ComputeLegacyHash(params string[] content) =>
        Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(string.Join('|', content))));
}
