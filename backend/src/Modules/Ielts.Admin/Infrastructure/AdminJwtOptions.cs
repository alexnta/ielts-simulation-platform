namespace Ielts.Admin.Infrastructure;

public sealed class AdminJwtOptions
{
    public const string SectionName = "Admin:Jwt";

    public string Issuer { get; set; } = "ielts-api";

    public string Audience { get; set; } = "ielts-admin";

    public string SecretKey { get; set; } = string.Empty;

    public int LifetimeMinutes { get; set; } = 60;
}
