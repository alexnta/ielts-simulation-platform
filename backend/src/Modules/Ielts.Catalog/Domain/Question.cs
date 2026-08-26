namespace Ielts.Catalog.Domain;

public sealed class Question
{
    private Question()
    {
    }

    public Question(Guid id, Guid questionGroupId, int number, QuestionType type, string definitionJson, string answerKeyJson, int displayOrder)
    {
        Id = id;
        QuestionGroupId = questionGroupId;
        Number = number;
        Type = type;
        DefinitionJson = definitionJson;
        AnswerKeyJson = answerKeyJson;
        DisplayOrder = displayOrder;
    }

    public Guid Id { get; private set; }

    public Guid QuestionGroupId { get; private set; }

    public int Number { get; private set; }

    public QuestionType Type { get; private set; }

    public string DefinitionJson { get; private set; } = "{}";

    public string AnswerKeyJson { get; private set; } = "{}";

    public int DisplayOrder { get; private set; }

    public QuestionGroup QuestionGroup { get; private set; } = null!;

    internal void UpdateAnswerKey(string answerKeyJson)
    {
        AnswerKeyJson = answerKeyJson;
    }

    internal void UpdateDefinition(string definitionJson)
    {
        DefinitionJson = definitionJson;
    }
}
