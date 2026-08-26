namespace Ielts.BuildingBlocks.Contracts;

public static class AdminPolicies
{
    public const string Admin = "Admin";
    public const string Editor = "Editor";

    /// <summary>Grants full admin access including user management and publishing.</summary>
    public const string AdminPolicy = "Admin";

    /// <summary>Grants catalog editing (import, answer keys) to Admin and Editor roles.</summary>
    public const string CatalogEditorPolicy = "CatalogEditor";
}
