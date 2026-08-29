namespace Ielts.BuildingBlocks.Outbox;

public sealed class OutboxDispatcherOptions
{
    /// <summary>DI service key that resolves this dispatcher's module-owned IOutboxStore.</summary>
    public string StoreKey { get; set; } = string.Empty;

    /// <summary>Delay after a poll that found work; more may already be due.</summary>
    public TimeSpan PollInterval { get; set; } = TimeSpan.FromMilliseconds(250);

    /// <summary>Backstop when nothing is pending; a write signals the dispatcher sooner.</summary>
    public TimeSpan IdlePollInterval { get; set; } = TimeSpan.FromSeconds(5);

    public int BatchSize { get; set; } = 20;

    public int MaxAttempts { get; set; } = 5;

    public TimeSpan BaseRetryDelay { get; set; } = TimeSpan.FromSeconds(5);
}
