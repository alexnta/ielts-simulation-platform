namespace Ielts.Admin.Domain;

public enum AdminRole
{
    Admin = 1,
    Editor = 2,
}

public static class AdminRoleNames
{
    public const string Admin = "Admin";
    public const string Editor = "Editor";

    public static bool TryParse(string? value, out AdminRole role)
    {
        switch (value?.Trim().ToLowerInvariant())
        {
            case "admin":
                role = AdminRole.Admin;
                return true;
            case "editor":
                role = AdminRole.Editor;
                return true;
            default:
                role = AdminRole.Admin;
                return false;
        }
    }

    public static string ToName(this AdminRole role) => role switch
    {
        AdminRole.Admin => Admin,
        AdminRole.Editor => Editor,
        _ => Admin,
    };
}
