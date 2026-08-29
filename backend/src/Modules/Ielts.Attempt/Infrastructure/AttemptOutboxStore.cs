using Ielts.Attempt.Domain;
using Ielts.BuildingBlocks.Outbox;
using Microsoft.EntityFrameworkCore;

namespace Ielts.Attempt.Infrastructure;

public sealed class AttemptOutboxStore(AttemptDbContext dbContext, TimeProvider timeProvider) : IOutboxStore
{
    /// <summary>DI key for this module's outbox store and dispatcher.</summary>
    public const string StoreKey = "attempt";

    public async Task<IReadOnlyList<PendingOutboxMessage>> GetPendingAsync(int batchSize, CancellationToken cancellationToken)
    {
        var now = timeProvider.GetUtcNow();
        var messages = await dbContext.OutboxMessages
            .AsNoTracking()
            .Where(message => message.ProcessedAtUtc == null && (message.NextAttemptAtUtc == null || message.NextAttemptAtUtc <= now))
            .OrderBy(message => message.OccurredAtUtc)
            .Take(batchSize)
            .ToListAsync(cancellationToken);
        return messages.Select(ToPending).ToList();
    }

    public async Task MarkProcessedAsync(Guid eventId, CancellationToken cancellationToken)
    {
        var message = await dbContext.OutboxMessages.SingleAsync(item => item.Id == eventId, cancellationToken);
        message.MarkProcessed(timeProvider.GetUtcNow());
        await dbContext.SaveChangesAsync(cancellationToken);
    }

    public async Task MarkFailedAsync(Guid eventId, string errorMessage, TimeSpan retryDelay, bool deadLetter, CancellationToken cancellationToken)
    {
        var message = await dbContext.OutboxMessages.SingleAsync(item => item.Id == eventId, cancellationToken);
        message.MarkFailed(timeProvider.GetUtcNow(), errorMessage, retryDelay, deadLetter);
        await dbContext.SaveChangesAsync(cancellationToken);
    }

    private static PendingOutboxMessage ToPending(AttemptOutboxMessage message) => new(
        message.Id,
        message.EventType,
        message.SchemaVersion,
        message.AggregateId,
        message.OccurredAtUtc,
        message.CorrelationId,
        message.CausationId,
        message.Attempts,
        message.PayloadJson);
}
