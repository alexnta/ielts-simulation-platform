namespace Ielts.Catalog.Domain;

public enum ExamType
{
    Academic = 1
}

public enum ExamVersionStatus
{
    Draft = 1,
    Published = 2
}

public enum ExamSectionType
{
    Listening = 1,
    Reading = 2,
    Writing = 3
}

public enum QuestionType
{
    MultipleChoice = 1,
    TrueFalseNotGiven = 2,
    Matching = 3,
    GapFill = 4,
    Essay = 5
}
