using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Globalization;
using Ielts.Catalog.Domain;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Catalog.Infrastructure;

public static class CatalogSeedData
{
    public static async Task SeedAsync(CatalogDbContext dbContext, CancellationToken cancellationToken = default)
    {
        var examId = Guid.Parse("10000000-0000-0000-0000-000000000001");
        var versionId = Guid.Parse("20000000-0000-0000-0000-000000000002");
        var exam = await dbContext.Exams
            .Include(item => item.Versions)
            .SingleOrDefaultAsync(item => item.Code == "ACADEMIC-PRACTICE-001", cancellationToken);
        if (exam?.Versions.Any(version => version.Id == versionId || version.VersionNumber == 2) == true)
        {
            return;
        }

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

        var isNewExam = exam is null;
        exam ??= new Exam(examId, "ACADEMIC-PRACTICE-001", "Academic Practice Test 001", ExamType.Academic);
        var version = new ExamVersion(
            versionId,
            examId,
            versionNumber: 2,
            ExamVersionStatus.Published,
            contentHash: string.Empty,
            publishedAt: DateTimeOffset.UtcNow);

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
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000011"), listeningGroupId, 1, QuestionType.GapFill, Definition("Your first name is _____."), Answer("Alex"), 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000012"), listeningGroupId, 2, QuestionType.MultipleChoice, Definition("Choose the meeting day.", "Monday", "Tuesday", "Friday"), Answer("Tuesday"), 2),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000013"), readingGroupId, 1, QuestionType.TrueFalseNotGiven, Definition("The passage describes a local study program."), Answer("True"), 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000014"), readingGroupId, 2, QuestionType.GapFill, Definition("The program begins in _____."), Answer("April"), 2),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000015"), task1GroupId, 1, QuestionType.Essay, WritingDefinition(1, 150, "The chart below shows the percentage of households in one country using different kinds of internet connection between 2010 and 2020. Summarise the information by selecting and reporting the main features, and make comparisons where relevant."), "{}", 1),
            new Question(Guid.Parse("60000000-0000-0000-0000-000000000016"), task2GroupId, 2, QuestionType.Essay, WritingDefinition(2, 250, "Some people believe that online learning will replace traditional classrooms in the future. To what extent do you agree or disagree? Give reasons for your answer and include any relevant examples from your own knowledge or experience."), "{}", 1)
        };

        exam.Versions.Add(version);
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
        foreach (var question in questions)
        {
            var group = question.QuestionGroupId == listeningGroupId
                ? listeningGroup
                : question.QuestionGroupId == readingGroupId
                    ? readingGroup
                    : question.QuestionGroupId == task1GroupId ? task1Group : task2Group;
            group.Questions.Add(question);
        }

        var contentHash = ComputeContentHash(
            exam.Code,
            version.VersionNumber.ToString(CultureInfo.InvariantCulture),
            "Listening:1800:Part 1:Form completion",
            "Reading:3600:Part 1:Practice passage",
            "Writing:3600:Task 1:150;Task 2:250",
            string.Join('|', questions.Select(question => $"{question.Number}:{question.Type}:{question.DefinitionJson}")));
        version.SetContentHash(contentHash);

        if (isNewExam)
        {
            dbContext.Exams.Add(exam);
        }
        else
        {
            dbContext.ExamVersions.Add(version);
        }

        await dbContext.SaveChangesAsync(cancellationToken);
    }

    private static string Definition(string prompt, params string[] options) =>
        JsonSerializer.Serialize(new { prompt, options });

    private static string WritingDefinition(int task, int minimumWords, string prompt) =>
        JsonSerializer.Serialize(new { task, minimumWords, prompt });

    private static string Answer(string value) => JsonSerializer.Serialize(new { value });

    private static string ComputeContentHash(params string[] content)
    {
        return Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(string.Join('|', content))));
    }
}
