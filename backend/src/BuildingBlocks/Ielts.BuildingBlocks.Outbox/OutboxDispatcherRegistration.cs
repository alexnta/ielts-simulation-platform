using Ielts.BuildingBlocks.Outbox;
using Microsoft.Extensions.Configuration;
using Microsoft.Extensions.DependencyInjection;
using Microsoft.Extensions.DependencyInjection.Extensions;
using Microsoft.Extensions.Hosting;
using Microsoft.Extensions.Logging;

namespace Microsoft.Extensions.DependencyInjection;

public static class OutboxDispatcherRegistration
{
    /// <summary>
    /// Registers a polling outbox dispatcher for a module-owned store. The module must also
    /// register its keyed IOutboxStore implementation: services.AddKeyedScoped&lt;IOutboxStore, TStore&gt;(storeKey).
    /// </summary>
    public static IServiceCollection AddOutboxDispatcher(
        this IServiceCollection services,
        string storeKey,
        Action<OutboxDispatcherOptions>? configure = null)
    {
        services.TryAddSingleton<OutboxSignal>();
        services.AddOptions<OutboxDispatcherOptions>(storeKey)
            .Configure(options =>
            {
                options.StoreKey = storeKey;
                configure?.Invoke(options);
            })
            .PostConfigure(options =>
            {
                if (string.IsNullOrWhiteSpace(options.StoreKey))
                {
                    throw new InvalidOperationException("Outbox dispatcher store key is required.");
                }
            });
        // Explicit descriptor: AddHostedService deduplicates by implementation type, which
        // would silently drop the second module's dispatcher.
        services.Add(ServiceDescriptor.Singleton<IHostedService>(provider =>
        {
            var options = provider.GetRequiredService<Microsoft.Extensions.Options.IOptionsMonitor<OutboxDispatcherOptions>>().Get(storeKey);
            var logger = provider.GetRequiredService<ILogger<OutboxDispatcherService>>();
            var signal = provider.GetRequiredService<OutboxSignal>();
            return new OutboxDispatcherService(provider, Microsoft.Extensions.Options.Options.Create(options), signal, logger);
        }));
        return services;
    }

    public static IServiceCollection AddOutboxDispatcher(
        this IServiceCollection services,
        IConfiguration configuration,
        string storeKey,
        Action<OutboxDispatcherOptions>? configure = null)
    {
        return services.AddOutboxDispatcher(storeKey, options =>
        {
            configuration.GetSection("Outbox").Bind(options);
            configure?.Invoke(options);
        });
    }
}
