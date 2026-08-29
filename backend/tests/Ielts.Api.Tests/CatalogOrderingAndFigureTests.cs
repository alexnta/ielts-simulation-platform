using Ielts.Catalog.Domain;
using Xunit;

namespace Ielts.Api.Tests;

public sealed class CatalogOrderingAndFigureTests
{
    private const string PassageContent =
        "{\"schemaVersion\":1,\"kind\":\"passage\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"A passage.\"}]}";

    private static QuestionGroup GroupWithQuestions(Guid id, Guid partId, params int[] questionNumbers)
    {
        var group = new QuestionGroup(id, partId, $"Questions {questionNumbers[0]}", "Choose one.", PassageContent);
        foreach (var number in questionNumbers)
        {
            group.Questions.Add(new Question(
                Guid.NewGuid(),
                id,
                number,
                QuestionType.TrueFalseNotGiven,
                $"{{\"schemaVersion\":1,\"prompt\":\"Statement {number}.\"}}",
                "{\"schemaVersion\":1,\"acceptedAnswers\":[\"True\"]}",
                number));
        }

        return group;
    }

    /// <summary>
    /// Regression for the defect that reached candidates: groups were ordered by Id, which is a
    /// deterministic hash, so a passage could present questions 18-22 before 14-17.
    /// </summary>
    [Fact]
    public void GroupsOrderByTheirFirstQuestionNotTheirId()
    {
        var partId = Guid.NewGuid();
        // Ids chosen so that sorting by Id reverses the exam order.
        var later = GroupWithQuestions(Guid.Parse("00000000-0000-0000-0000-00000000000a"), partId, 18, 19, 20);
        var earlier = GroupWithQuestions(Guid.Parse("ffffffff-ffff-ffff-ffff-ffffffffffff"), partId, 14, 15, 16);

        var byId = new[] { later, earlier }.OrderBy(group => group.Id).ToList();
        var byExamOrder = new[] { later, earlier }.OrderBy(CatalogOrdering.GroupOrder).ToList();

        Assert.Equal(later, byId[0]);              // what the old projection did
        Assert.Equal(earlier, byExamOrder[0]);     // what a candidate must see
        Assert.Equal(14, CatalogOrdering.GroupOrder(earlier));
        Assert.Equal(18, CatalogOrdering.GroupOrder(later));
    }

    [Fact]
    public void AnEmptyGroupSortsLastRatherThanThrowing()
    {
        var empty = new QuestionGroup(Guid.NewGuid(), Guid.NewGuid(), "Empty", "None.", PassageContent);

        Assert.Equal(int.MaxValue, CatalogOrdering.GroupOrder(empty));
    }

    [Theory]
    [InlineData("{\"url\":\"/media/map.png\",\"alt\":\"Site plan\"}", 0)]
    [InlineData("{\"url\":\"/media/map.png\"}", 1)]                       // no description
    [InlineData("{\"alt\":\"Site plan\"}", 1)]                            // no file
    [InlineData("\"/media/map.png\"", 1)]                                 // not an object
    public void PublicationChecksAFigureOnAQuestionGroup(string imageJson, int expectedErrors)
    {
        var content = "{\"schemaVersion\":1,\"kind\":\"passage\",\"blocks\":[{\"type\":\"paragraph\",\"text\":\"A.\"}]," +
                      $"\"image\":{imageJson}}}";
        var version = SingleQuestionVersion(content, "{\"schemaVersion\":1,\"prompt\":\"A statement.\"}");

        var errors = CatalogPublication.Validate(version);

        Assert.Equal(expectedErrors, errors.Count(error => error.Contains("image", StringComparison.Ordinal)));
    }

    [Fact]
    public void PublicationChecksAFigureOnASingleQuestion()
    {
        var version = SingleQuestionVersion(
            PassageContent,
            "{\"schemaVersion\":1,\"prompt\":\"Label it.\",\"image\":{\"url\":\"/media/d.png\"}}");

        var errors = CatalogPublication.Validate(version);

        Assert.Contains(errors, error => error.Contains("image alt is required", StringComparison.Ordinal));
    }

    [Fact]
    public void AVersionWithoutAnyFigurePublishesUnchanged()
    {
        var version = SingleQuestionVersion(PassageContent, "{\"schemaVersion\":1,\"prompt\":\"A statement.\"}");

        Assert.Empty(CatalogPublication.Validate(version));
    }

    private static ExamVersion SingleQuestionVersion(string groupContent, string definition)
    {
        var examId = Guid.NewGuid();
        var versionId = Guid.NewGuid();
        var sectionId = Guid.NewGuid();
        var partId = Guid.NewGuid();
        var groupId = Guid.NewGuid();
        var version = new ExamVersion(versionId, examId, 1, ExamVersionStatus.Draft, string.Empty, null);
        var section = new Section(sectionId, versionId, ExamSectionType.Reading, 3600, 1);
        var part = new Part(partId, sectionId, 1, "Reading Passage 1", 1);
        var group = new QuestionGroup(groupId, partId, "Questions 1", "Choose one.", groupContent);
        group.Questions.Add(new Question(
            Guid.NewGuid(),
            groupId,
            1,
            QuestionType.TrueFalseNotGiven,
            definition,
            "{\"schemaVersion\":1,\"acceptedAnswers\":[\"True\"]}",
            1));

        version.Sections.Add(section);
        section.Parts.Add(part);
        part.QuestionGroups.Add(group);
        return version;
    }
}
