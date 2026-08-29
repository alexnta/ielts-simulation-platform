using Ielts.BuildingBlocks.Contracts;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;
using Microsoft.Extensions.Options;

namespace Ielts.BuildingBlocks.Outbox;

public sealed partial class OutboxDispatcherService(
    IServiceProvider serviceProvider,
    IOptions<OutboxDispatcherOptions> options,
    OutboxSignal signal,
    ILogger<OutboxDispatcherService> logger) : BackgroundService
{
    private readonly OutboxDispatcherOptions options = options.Value;

    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        LogStarted(logger, options.StoreKey);
        while (!stoppingToken.IsCancellationRequested)
        {
            var dispatched = 0;
            try
            {
                dispatched = await DispatchPendingAsync(stoppingToken);
            }
            catch (OperationCanceledException) when (stoppingToken.IsCancellationRequested)
            {
                break;
            }
            catch (Exception exception)
            {
                LogPollFailed(logger, exception, options.StoreKey);
            }

            if (dispatched > 0)
            {
                // More may already be due, so come straight back rather than idling.
                await Task.Delay(options.PollInterval, stoppingToken);
            }
            else
            {
                // Nothing pending: sleep until a module writes, or until the next idle poll.
                await signal.WaitAsync(options.StoreKey, options.IdlePollInterval, stoppingToken);
            }
        }
    }

    private async Task<int> DispatchPendingAsync(CancellationToken cancellationToken)
    {
        await using var scope = serviceProvider.CreateAsyncScope();
        var store = scope.ServiceProvider.GetRequiredKeyedService<IOutboxStore>(options.StoreKey);
        var consumers = scope.ServiceProvider.GetServices<IIntegrationEventConsumer>().ToList();
        var messages = await store.GetPendingAsync(options.BatchSize, cancellationToken);
        foreach (var message in messages)
        {
            await DispatchMessageAsync(store, consumers, message, cancellationToken);
        }

        return messages.Count;
    }

    private async Task DispatchMessageAsync(
        IOutboxStore store,
        IReadOnlyList<IIntegrationEventConsumer> consumers,
        PendingOutboxMessage message,
        CancellationToken cancellationToken)
    {
        var envelope = new IntegrationEventEnvelope(
            message.EventId,
            message.EventType,
            message.SchemaVersion,
            message.OccurredAtUtc,
            string.IsNullOrWhiteSpace(message.CorrelationId) ? message.EventId.ToString() : message.CorrelationId,
            string.IsNullOrWhiteSpace(message.CausationId) ? null : message.CausationId,
            message.AggregateId,
            message.PayloadJson);
        var handlers = consumers.Where(consumer => string.Equals(consumer.EventType, message.EventType, StringComparison.Ordinal)).ToList();
        if (handlers.Count == 0)
        {
            await FailAsync(
                store,
                message,
                $"No consumer is registered for event type {message.EventType}.",
                cancellationToken);
            return;
        }

        try
        {
            foreach (var handler in handlers)
            {
                var result = await handler.ConsumeAsync(envelope, cancellationToken);
                if (result != IntegrationEventConsumptionResult.Handled)
                {
                    await FailAsync(store, message, $"Consumer {handler.GetType().Name} requested retry.", cancellationToken);
                    return;
                }
            }

            await store.MarkProcessedAsync(message.EventId, cancellationToken);
            LogDispatched(logger, message.EventId, message.EventType, handlers.Count);
        }
        catch (Exception exception)
        {
            LogDispatchFailed(logger, exception, message.EventId, message.EventType);
            await FailAsync(store, message, exception.Message, cancellationToken);
        }
    }

    private async Task FailAsync(IOutboxStore store, PendingOutboxMessage message, string errorMessage, CancellationToken cancellationToken)
    {
        var deadLetter = message.Attempts + 1 >= options.MaxAttempts;
        var retryDelay = deadLetter
            ? TimeSpan.Zero
            : TimeSpan.FromTicks(Math.Min(
                options.BaseRetryDelay.Ticks * (long)Math.Pow(2, Math.Min(message.Attempts, 10)),
                TimeSpan.FromMinutes(5).Ticks));
        await store.MarkFailedAsync(message.EventId, TruncateError(errorMessage), retryDelay, deadLetter, cancellationToken);
        if (deadLetter)
        {
            LogDeadLettered(logger, message.EventId, message.EventType, options.MaxAttempts, errorMessage);
        }
    }

    private static string TruncateError(string errorMessage) =>
        errorMessage.Length <= 2000 ? errorMessage : errorMessage[^2000..];

    [LoggerMessage(Level = LogLevel.Information, Message = "Outbox dispatcher {StoreKey} started.")]
    private static partial void LogStarted(ILogger logger, string storeKey);

    [LoggerMessage(Level = LogLevel.Error, Message = "Outbox dispatcher {StoreKey} poll failed.")]
    private static partial void LogPollFailed(ILogger logger, Exception exception, string storeKey);

    [LoggerMessage(Level = LogLevel.Information, Message = "Outbox message {EventId} ({EventType}) dispatched to {Count} consumer(s).")]
    private static partial void LogDispatched(ILogger logger, Guid eventId, string eventType, int count);

    [LoggerMessage(Level = LogLevel.Error, Message = "Outbox message {EventId} ({EventType}) dispatch failed.")]
    private static partial void LogDispatchFailed(ILogger logger, Exception exception, Guid eventId, string eventType);

    [LoggerMessage(Level = LogLevel.Critical, Message = "Outbox message {EventId} ({EventType}) exceeded {MaxAttempts} attempts and is dead-lettered: {ErrorMessage}")]
    private static partial void LogDeadLettered(ILogger logger, Guid eventId, string eventType, int maxAttempts, string errorMessage);
}
