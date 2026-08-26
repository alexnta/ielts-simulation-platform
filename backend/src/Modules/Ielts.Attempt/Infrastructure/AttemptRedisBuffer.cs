using System.Text.Json;
using Ielts.Attempt.Domain;
using StackExchange.Redis;

namespace Ielts.Attempt.Infrastructure;

/// <summary>
/// Redis write-behind buffer for answer mutations (ATT-004). Redis is a durable buffer
/// only: PostgreSQL remains the source of truth and the flush worker drains this state.
/// Hash fields are namespaced per client instance so a flush can apply each client's
/// latest batch atomically and skip clients whose buffered sequence is not newer than
/// what PostgreSQL already accepted.
/// </summary>
public sealed class AttemptRedisBuffer : IAsyncDisposable
{
    private const string LatestKeyPrefix = "attempt:latest:";
    private const string StreamKeyPrefix = "attempt:mutations:";
    private const string FlushLockKeyPrefix = "attempt:flushlock:";
    private const string IndexKey = "attempt:buffered";
    private const string SequenceField = "seq";
    private const string AnswerFieldPrefix = "a:";
    private const string ReviewFieldPrefix = "r:";
    private const string BufferedAtField = "bufferedAtUtc";

    private readonly ConnectionMultiplexer? redis;
    private readonly TimeSpan bufferTtl = TimeSpan.FromHours(24);

    private AttemptRedisBuffer(ConnectionMultiplexer? redis)
    {
        this.redis = redis;
    }

    /// <summary>Returns a buffer bound to Redis, or an unavailable instance when no
    /// connection string is configured; never returns null so DI registration stays clean.</summary>
    public static async Task<AttemptRedisBuffer> CreateAsync(string? connectionString)
    {
        if (string.IsNullOrWhiteSpace(connectionString))
        {
            return new AttemptRedisBuffer(null);
        }

        var options = ConfigurationOptions.Parse(connectionString);
        options.AbortOnConnectFail = false;
        options.ConnectTimeout = 1500;
        var multiplexer = await ConnectionMultiplexer.ConnectAsync(options);
        return new AttemptRedisBuffer(multiplexer);
    }

    public async Task<bool> IsAvailableAsync()
    {
        if (redis is null)
        {
            return false;
        }

        try
        {
            return await redis.GetDatabase().PingAsync() != default;
        }
        catch (RedisException)
        {
            return false;
        }
        catch (RedisTimeoutException)
        {
            return false;
        }
    }

    public async Task<long> GetClientSequenceAsync(Guid attemptId, string clientInstanceId)
    {
        if (redis is null)
        {
            return 0;
        }

        var value = await redis.GetDatabase().HashGetAsync(LatestKey(attemptId), Field(clientInstanceId, SequenceField));
        return value.HasValue ? (long)value : 0;
    }

    public async Task BufferMutationsAsync(
        Guid attemptId,
        string clientInstanceId,
        long sequence,
        IReadOnlyDictionary<string, JsonElement> answers,
        IReadOnlyDictionary<string, bool> reviewFlags)
    {
        var database = EnsureRedis().GetDatabase();
        var latestKey = LatestKey(attemptId);
        var entries = new List<HashEntry>(answers.Count + reviewFlags.Count + 2)
        {
            new(Field(clientInstanceId, SequenceField), sequence),
            new(BufferedAtField, DateTimeOffset.UtcNow.UtcTicks)
        };
        foreach (var (questionId, value) in answers)
        {
            entries.Add(new HashEntry(Field(clientInstanceId, $"{AnswerFieldPrefix}{questionId}"), value.GetRawText()));
        }

        foreach (var (questionId, flagged) in reviewFlags)
        {
            entries.Add(new HashEntry(Field(clientInstanceId, $"{ReviewFieldPrefix}{questionId}"), flagged ? "1" : "0"));
        }

        await database.HashSetAsync(latestKey, entries.ToArray());
        await database.KeyExpireAsync(latestKey, bufferTtl);
        await database.StreamAddAsync(
            StreamKey(attemptId),
            [new NameValueEntry("payload", JsonSerializer.Serialize(new { clientInstanceId, sequence, answers, reviewFlags }))],
            maxLength: 200);
        await database.KeyExpireAsync(StreamKey(attemptId), bufferTtl);
        await database.SetAddAsync(IndexKey, attemptId.ToString());
        await database.KeyExpireAsync(IndexKey, bufferTtl);
    }

    public async Task<BufferedAttemptState?> GetLatestStateAsync(Guid attemptId)
    {
        var entries = await EnsureRedis().GetDatabase().HashGetAllAsync(LatestKey(attemptId));
        if (entries.Length == 0)
        {
            return null;
        }

        var clients = new Dictionary<string, long>();
        var answers = new Dictionary<string, Dictionary<string, JsonElement>>();
        var reviewFlags = new Dictionary<string, Dictionary<string, bool>>();
        DateTimeOffset? bufferedAt = null;
        foreach (var entry in entries)
        {
            var name = entry.Name.ToString();
            if (name == BufferedAtField)
            {
                bufferedAt = new DateTimeOffset((long)entry.Value, TimeSpan.Zero);
                continue;
            }

            var separator = name.IndexOf(':');
            if (separator <= 0 || separator == name.Length - 1)
            {
                continue;
            }

            var clientInstanceId = name[..separator];
            var field = name[(separator + 1)..];
            if (field == SequenceField)
            {
                clients[clientInstanceId] = (long)entry.Value;
            }
            else if (field.StartsWith(AnswerFieldPrefix, StringComparison.Ordinal))
            {
                var store = GetClientStore(answers, clientInstanceId);
                store[field[AnswerFieldPrefix.Length..]] = JsonSerializer.Deserialize<JsonElement>(entry.Value.ToString());
            }
            else if (field.StartsWith(ReviewFieldPrefix, StringComparison.Ordinal))
            {
                var store = GetClientStore(reviewFlags, clientInstanceId);
                store[field[ReviewFieldPrefix.Length..]] = entry.Value == "1";
            }
        }

        if (clients.Count == 0)
        {
            return null;
        }

        var readOnlyAnswers = answers.ToDictionary(
            pair => pair.Key,
            pair => (IReadOnlyDictionary<string, JsonElement>)pair.Value);
        var readOnlyReviews = reviewFlags.ToDictionary(
            pair => pair.Key,
            pair => (IReadOnlyDictionary<string, bool>)pair.Value);
        return new BufferedAttemptState(clients, readOnlyAnswers, readOnlyReviews, bufferedAt);
    }

    private static Dictionary<string, TValue> GetClientStore<TValue>(Dictionary<string, Dictionary<string, TValue>> stores, string clientInstanceId)
    {
        if (!stores.TryGetValue(clientInstanceId, out var store))
        {
            store = [];
            stores[clientInstanceId] = store;
        }

        return store;
    }

    public async Task<bool> TryAcquireFlushLockAsync(Guid attemptId) =>
        await EnsureRedis().GetDatabase().StringSetAsync(FlushLockKey(attemptId), DateTimeOffset.UtcNow.UtcTicks, TimeSpan.FromSeconds(30), When.NotExists);

    public async Task ReleaseFlushLockAsync(Guid attemptId) =>
        await EnsureRedis().GetDatabase().KeyDeleteAsync(FlushLockKey(attemptId));

    public async Task ClearAsync(Guid attemptId)
    {
        var database = EnsureRedis().GetDatabase();
        await database.KeyDeleteAsync(LatestKey(attemptId));
        await database.KeyDeleteAsync(StreamKey(attemptId));
        await database.SetRemoveAsync(IndexKey, attemptId.ToString());
    }

    public async Task<IReadOnlyList<Guid>> GetBufferedAttemptIdsAsync()
    {
        var members = await EnsureRedis().GetDatabase().SetMembersAsync(IndexKey);
        return members.Select(member => Guid.TryParse((string?)member, out var id) ? id : Guid.Empty)
            .Where(id => id != Guid.Empty)
            .ToList();
    }

    public async ValueTask DisposeAsync()
    {
        if (redis is not null)
        {
            await redis.DisposeAsync();
        }
    }

    private ConnectionMultiplexer EnsureRedis() =>
        redis ?? throw new InvalidOperationException("The Redis buffer is not configured.");

    private static string Field(string clientInstanceId, string suffix) => $"{clientInstanceId}:{suffix}";

    private static string LatestKey(Guid attemptId) => $"{LatestKeyPrefix}{attemptId}";

    private static string StreamKey(Guid attemptId) => $"{StreamKeyPrefix}{attemptId}";

    private static string FlushLockKey(Guid attemptId) => $"{FlushLockKeyPrefix}{attemptId}";
}
