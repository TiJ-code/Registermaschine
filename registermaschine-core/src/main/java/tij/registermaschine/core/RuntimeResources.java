package tij.registermaschine.core;

import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.core.config.CoreConfig;
import tij.registermaschine.core.registry.FactoryRegistry;
import tij.registermaschine.engine.memory.MemoryBus;
import tij.registermaschine.engine.runtime.ConcreteExecutionContext;
import tij.registermaschine.pluginloader.InstancePluginManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resources owned by one running Registermaschine instance.
 *
 * <p>Closing this object disables its plugins, clears its memory mappings, and
 * releases the runtime's component factories.</p>
 */
final class RuntimeResources implements AutoCloseable {
    private final ComponentRegistries registries;
    private final MemoryBus memoryBus = new MemoryBus();
    private final InstancePluginManager pluginManager = new InstancePluginManager();
    private boolean closed;

    /**
     * Creates a resource owner for the supplied runtime registries.
     *
     * @param registries component registries to clear when this resource owner closes
     */
    RuntimeResources(ComponentRegistries registries) {
        this.registries = Objects.requireNonNull(registries, "registries");
    }

    /** Returns this runtime's memory bus while the resources remain open. */
    MemoryBus memoryBus() {
        ensureOpen();
        return memoryBus;
    }

    /** Returns this runtime's plugin lifecycle manager while resources remain open. */
    InstancePluginManager pluginManager() {
        ensureOpen();
        return pluginManager;
    }

    /**
     * Creates an execution context bound to this runtime's memory bus.
     *
     * @param config runtime configuration that supplies machine limits
     * @return a fresh execution context
     */
    ConcreteExecutionContext createExecutionContext(CoreConfig config) {
        ensureOpen();
        return new ConcreteExecutionContext(
                config.registers(),
                config::maxJumps,
                memoryBus
        );
    }

    /**
     * Disables plugins and clears runtime-owned memory and factories.
     *
     * @throws Exception if a plugin or other owned resource fails to close
     */
    @Override
    public void close() throws Exception {
        if (closed) {
            return;
        }
        closed = true;

        List<Exception> failures = new ArrayList<>();
        try {
            pluginManager.close();
        } catch (Exception e) {
            failures.add(e);
        } finally {
            memoryBus.clear();
            clear(registries.lexers());
            clear(registries.parsers());
            clear(registries.compilers());
            clear(registries.instructionSets());
            clear(registries.tokens());
            clear(registries.compiledInstructions());
        }

        if (!failures.isEmpty()) {
            Exception failure = new Exception("Failed to close runtime resources");
            failures.forEach(failure::addSuppressed);
            throw failure;
        }
    }

    private static void clear(Object registry) {
        if (registry instanceof FactoryRegistry<?> factoryRegistry) {
            factoryRegistry.clear();
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Runtime resources are closed");
        }
    }
}
