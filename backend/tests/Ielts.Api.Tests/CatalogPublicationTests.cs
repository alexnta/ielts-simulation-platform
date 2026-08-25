using Ielts.Catalog.Domain;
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
}
