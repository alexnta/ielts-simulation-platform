using Ielts.Attempt.Domain;
using Microsoft.EntityFrameworkCore;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace Ielts.Attempt.Infrastructure;

/// <summary>
/// Drains the Redis write-behind buffer into PostgreSQL (ATT-005). Uses a short
/// per-attempt distributed lock, applies each client's batch only when its sequence is
/// newer than the persisted sequence, and clears the buffer only after a committed flush.
/// </summary>
public sealed class AttemptBufferFlusher(
    AttemptDbContext dbContext,
    AttemptRedisBuffer buffer,
    TimeProvider timeProvider)
{
    private static readonly TimeSpan FlushLagWarning = TimeSpan.FromMinutes(1);

    public async Task<bool> FlushAttemptAsync(Guid attemptId, CancellationToken cancellationToken)
    {
        if (!await buffer.IsAvailableAsync())
        {
            return false;
        }

        if (!await buffer.TryAcquireFlushLockAsync(attemptId))
        {
            return true;
        }

        try
        {
            var state = await buffer.GetLatestStateAsync(attemptId);
            if (state is null)
            {
                await buffer.ClearAsync(attemptId);
                return true;
            }

            if (state.BufferedAtUtc is { } bufferedAt)
            {
                var lag = timeProvider.GetUtcNow() - bufferedAt;
                if (lag > FlushLagWarning)
                {
                    FlushLagCounter.RecordLag(lag);
                }
            }

            await using var transaction = await dbContext.Database.BeginTransactionAsync(cancellationToken);
            var attempt = await dbContext.Attempts
                .FromSqlInterpolated($"SELECT * FROM attempt.attempts WHERE \"Id\" = {attemptId} FOR UPDATE")
                .SingleOrDefaultAsync(cancellationToken);
            if (attempt is not null)
            {
                attempt.ApplyBufferedState(state);
            }

            await dbContext.SaveChangesAsync(cancellationToken);
            await transaction.CommitAsync(cancellationToken);
            await buffer.ClearAsync(attemptId);
            return true;
        }
        finally
        {
            await buffer.ReleaseFlushLockAsync(attemptId);
        }
    }
}

/// <summary>Singleton holder for flush lag observations until metrics wiring lands.</summary>
public static class FlushLagCounter
{
    private static long worstLagMilliseconds;

    public static void RecordLag(TimeSpan lag)
    {
        var milliseconds = (long)lag.TotalMilliseconds;
        long initial, computed;
        do
        {
            initial = Volatile.Read(ref worstLagMilliseconds);
            computed = Math.Max(initial, milliseconds);
        }
        while (Interlocked.CompareExchange(ref worstLagMilliseconds, computed, initial) != initial);
    }

    public static TimeSpan WorstLag => TimeSpan.FromMilliseconds(Volatile.Read(ref worstLagMilliseconds));
}

public sealed partial class AttemptBufferFlushWorker(
    IServiceProvider serviceProvider,
    AttemptRedisBuffer buffer,
    ILogger<AttemptBufferFlushWorker> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        while (!stoppingToken.IsCancellationRequested)
        {
            var flushed = 0;
            try
            {
                if (await buffer.IsAvailableAsync())
                {
                    var attemptIds = await buffer.GetBufferedAttemptIdsAsync();
                    foreach (var attemptId in attemptIds)
                    {
                        await using var scope = serviceProvider.CreateAsyncScope();
                        var flusher = scope.ServiceProvider.GetRequiredService<AttemptBufferFlusher>();
                        if (await flusher.FlushAttemptAsync(attemptId, stoppingToken))
                        {
                            flushed++;
                            LogFlushed(logger, attemptId);
                        }
                    }
                }
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                break;
            }
            catch (Exception exception)
            {
                LogPollFailed(logger, exception);
            }

            await Task.Delay(flushed > 0 ? TimeSpan.FromMilliseconds(500) : TimeSpan.FromSeconds(2), stoppingToken);
        }
    }

    [LoggerMessage(Level = LogLevel.Error, Message = "Attempt buffer flush poll failed.")]
    private static partial void LogPollFailed(ILogger logger, Exception exception);

    [LoggerMessage(Level = LogLevel.Information, Message = "Attempt {AttemptId} buffer flushed to PostgreSQL.")]
    private static partial void LogFlushed(ILogger logger, Guid attemptId);
}
