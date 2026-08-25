using Ielts.Catalog.Domain;
using Ielts.Catalog.Infrastructure;
using System.Text.Json;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class CatalogPublicationTests
{
    [Fact]
    public void PublishValidatesContentAndSetsCanonicalHash()
    {
        var version = CreateReadingVersion(
            "{\"schemaVersion\":1,\"kind\":\"passage\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"A passage.\"}]}",
            "{\"prompt\":\"A statement.\",\"schemaVersion\":1}");

        CatalogPublication.Publish(version, new DateTimeOffset(2026, 8, 25, 12, 0, 0, TimeSpan.Zero));

        Assert.Equal(ExamVersionStatus.Published, version.Status);
        Assert.Equal(64, version.ContentHash.Length);
        Assert.NotNull(version.PublishedAt);
    }

    [Fact]
    public void CanonicalHashIgnoresJsonPropertyOrder()
    {
        var first = CreateReadingVersion(
            "{\"schemaVersion\":1,\"kind\":\"passage\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"A passage.\"}]}",
            "{\"schemaVersion\":1,\"prompt\":\"A statement.\"}");
        var second = CreateReadingVersion(
            "{\"blocks\":[{\"text\":\"A passage.\",\"type\":\"paragraph\"}],\"kind\":\"passage\",\"schemaVersion\":1}",
            "{\"prompt\":\"A statement.\",\"schemaVersion\":1}");

        Assert.Equal(
            CatalogPublication.ComputeContentHash(first),
            CatalogPublication.ComputeContentHash(second));
    }

    [Fact]
    public void PublishRejectsCandidateContentWithoutSchemaVersion()
    {
        var version = CreateReadingVersion(
            "{\"kind\":\"passage\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"A passage.\"}]}",
            "{\"schemaVersion\":1,\"prompt\":\"A statement.\"}");

        var exception = Assert.Throws<CatalogValidationException>(() =>
            CatalogPublication.Publish(version, DateTimeOffset.UtcNow));

        Assert.Contains(exception.Errors, error => error.Contains("schemaVersion must be 1", StringComparison.Ordinal));
        Assert.Equal(ExamVersionStatus.Draft, version.Status);
        Assert.Empty(version.ContentHash);
    }

    [Fact]
    public void CandidateListingKeepsOnlyLatestPublishedVersionPerExam()
    {
        var firstExamId = Guid.NewGuid();
        var secondExamId = Guid.NewGuid();
        var versions = new[]
        {
            Summary(firstExamId, "ACADEMIC-001", 2),
            Summary(secondExamId, "ACADEMIC-002", 1),
            Summary(firstExamId, "ACADEMIC-001", 3),
            Summary(firstExamId, "ACADEMIC-001", 1)
        };

        var result = CatalogReadService.SelectLatestPublishedVersions(versions);

        Assert.Collection(
            result,
            exam => Assert.Equal(3, exam.VersionNumber),
            exam => Assert.Equal(secondExamId, exam.ExamId));
    }

    [Fact]
    public void DraftImportSeparatesSourceAnswersFromCandidateContent()
    {
        const string sourceJson = """
            {"id":"00000000-0000-0000-0000-000000000001","passages":[{"id":"00000000-0000-0000-0000-000000000002","passage_number":1,"title":"Passage","content":"A source passage.","question_groups":[{"id":"00000000-0000-0000-0000-000000000003","group_order":1,"question_type":"multiple-choice","instructions":"Choose one.","questions":[{"id":"00000000-0000-0000-0000-000000000004","question_order":1,"text":"Which option?","answer":"b","options":[{"id":"a","text":"A","is_correct":false},{"id":"b","text":"B","is_correct":true}]}]}]}]}
            """;

        var exam = CatalogDraftImport.BuildDraft(
            new CatalogDraftImport.DraftSource("unused.json", "ACADEMIC-READING-TEST-001", "Draft import test"),
            sourceJson);
        var question = Assert.Single(Assert.Single(Assert.Single(exam.Versions).Sections).Parts.Single().QuestionGroups.Single().Questions);

        Assert.Equal(ExamVersionStatus.Draft, exam.Versions.Single().Status);
        Assert.Empty(CatalogPublication.Validate(exam.Versions.Single()));
        Assert.DoesNotContain("is_correct", question.DefinitionJson, StringComparison.Ordinal);
        Assert.DoesNotContain("answer", question.DefinitionJson, StringComparison.Ordinal);
        using var answerKey = JsonDocument.Parse(question.AnswerKeyJson);
        Assert.Equal("b", answerKey.RootElement.GetProperty("acceptedAnswers")[0].GetString());
    }

    private static ExamVersion CreateReadingVersion(string groupContent, string definition)
    {
        var examId = Guid.Parse("10000000-0000-0000-0000-000000000010");
        var versionId = Guid.Parse("20000000-0000-0000-0000-000000000010");
        var sectionId = Guid.Parse("30000000-0000-0000-0000-000000000010");
        var partId = Guid.Parse("40000000-0000-0000-0000-000000000010");
        var groupId = Guid.Parse("50000000-0000-0000-0000-000000000010");
        var version = new ExamVersion(versionId, examId, 1, ExamVersionStatus.Draft, string.Empty, null);
        var section = new Section(sectionId, versionId, ExamSectionType.Reading, 3600, 1);
        var part = new Part(partId, sectionId, 1, "Reading Passage 1", 1);
        var group = new QuestionGroup(groupId, partId, "Questions 1", "Choose the correct answer.", groupContent);
        var question = new Question(
            Guid.Parse("60000000-0000-0000-0000-000000000010"),
            groupId,
            1,
            QuestionType.TrueFalseNotGiven,
            definition,
            "{\"schemaVersion\":1,\"acceptedAnswers\":[\"True\"]}",
            1);

        version.Sections.Add(section);
        section.Parts.Add(part);
        part.QuestionGroups.Add(group);
        group.Questions.Add(question);
        return version;
    }

    private static ExamSummary Summary(Guid examId, string code, int version) =>
        new(
            examId,
            code,
            $"Exam {code}",
            Guid.NewGuid(),
            version,
            DateTimeOffset.UtcNow,
            [new ExamSectionSummary("Reading", 3600, 3, 40)]);
}
