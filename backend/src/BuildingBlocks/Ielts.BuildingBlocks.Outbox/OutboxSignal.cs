using System.Collections.Concurrent;

namespace Ielts.BuildingBlocks.Outbox;

/// <summary>
/// Wakes a dispatcher the moment its module writes to the outbox, instead of leaving the event
/// to wait out the idle poll. Polling remains the guarantee — a missed signal only means the
/// event waits for the next poll — so this is a latency optimisation, never a correctness one.
/// </summary>
public sealed class OutboxSignal
{
    private readonly ConcurrentDictionary<string, SemaphoreSlim> gates = new(StringComparer.Ordinal);

    /// <summary>Called after a transaction that wrote outbox rows has committed.</summary>
    public void Notify(string storeKey)
    {
        ArgumentException.ThrowIfNullOrWhiteSpace(storeKey);
        var gate = Gate(storeKey);
        if (gate.CurrentCount > 0)
        {
            // A wake-up is already pending; one poll drains everything that is due.
            return;
        }

        try
        {
            gate.Release();
        }
        catch (SemaphoreFullException)
        {
            // Raced with another writer that just signalled. Nothing to do.
        }
    }

    /// <summary>Waits for a write or for the idle interval, whichever comes first.</summary>
    public Task WaitAsync(string storeKey, TimeSpan timeout, CancellationToken cancellationToken) =>
        Gate(storeKey).WaitAsync(timeout, cancellationToken);

    private SemaphoreSlim Gate(string storeKey) =>
        gates.GetOrAdd(storeKey, _ => new SemaphoreSlim(0, 1));
}
