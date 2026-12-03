package tij.registermaschine.pluginloader;

import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.api.plugin.IPlugin;
import tij.registermaschine.api.plugin.PluginContext;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.JarFile;

/**
 * Discovers and manages plugin lifecycles for one runtime instance.
 *
 * <p>Discovery reads descriptor metadata only. Plugin classes are loaded only
 * when their IDs are selected for the runtime.</p>
 *
 * @since 2.0.0
 */
public final class InstancePluginManager implements AutoCloseable {
    private static final ILogger LOGGER = LoggerFactory.getLogger(InstancePluginManager.class);

    private final Map<String, LoadedPlugin> loadedPlugins = new LinkedHashMap<>();
    private boolean closed;

    /**
     * Reads plugin descriptors without loading plugin classes.
     *
     * @param pluginDirectory directory to scan for plugin JARs
     * @return discovered plugin descriptors in filename order
     * @throws NullPointerException if {@code pluginDirectory} is {@code null}
     * @throws IOException if the directory cannot be read or a descriptor is invalid
     */
    public List<PluginDescriptor> discover(Path pluginDirectory) throws IOException {
        Objects.requireNonNull(pluginDirectory, "pluginDirectory");
        if (!Files.isDirectory(pluginDirectory)) {
            throw new IOException("Plugin directory does not exist: " + pluginDirectory);
        }

        try (var jars = Files.list(pluginDirectory)) {
            List<Path> paths = jars
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".jar"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();

            List<PluginDescriptor> descriptors = new ArrayList<>();
            for (Path jarPath : paths) {
                try (JarFile jar = new JarFile(jarPath.toFile())) {
                    var entry = jar.getJarEntry(PluginConstants.PLUGIN_FILENAME);
                    if (entry == null) {
                        continue;
                    }
                    try (InputStream input = jar.getInputStream(entry)) {
                        String id = jarPath.getFileName().toString();
                        descriptors.add(new PluginDescriptor(
                                id,
                                jarPath.toAbsolutePath().normalize(),
                                PluginConfigParser.instance().parse(input)
                        ));
                    }
                } catch (Exception e) {
                    throw new IOException("Failed to read plugin descriptor from " + jarPath, e);
                }
            }
            return List.copyOf(descriptors);
        }
    }

    /**
     * Loads and enables only plugins whose descriptor IDs are selected.
     * Successfully loaded plugins are disabled in reverse load order when this manager closes.
     *
     * @param pluginDirectory directory containing plugin JARs
     * @param selectedIds plugin IDs to load
     * @param context runtime context supplied to each plugin
     * @throws IOException if plugin discovery fails
     * @throws IllegalArgumentException if a selected ID is unknown
     * @throws IllegalStateException if this manager is closed, plugins were already loaded,
     *         or a selected plugin cannot be started
     */
    public void loadSelected(
            Path pluginDirectory,
            Set<String> selectedIds,
            PluginContext context
    ) throws IOException {
        ensureOpen();
        Objects.requireNonNull(selectedIds, "selectedIds");
        Objects.requireNonNull(context, "context");
        if (!loadedPlugins.isEmpty()) {
            throw new IllegalStateException("Plugins have already been loaded for this runtime");
        }

        List<PluginDescriptor> descriptors = discover(pluginDirectory);
        Set<String> discoveredIds = new HashSet<>();
        for (PluginDescriptor descriptor : descriptors) {
            discoveredIds.add(descriptor.id());
        }
        Set<String> unknownIds = new HashSet<>(selectedIds);
        unknownIds.removeAll(discoveredIds);
        if (!unknownIds.isEmpty()) {
            throw new IllegalArgumentException("Unknown plugin IDs: " + unknownIds);
        }

        try {
            for (PluginDescriptor descriptor : descriptors) {
                if (selectedIds.contains(descriptor.id())) {
                    load(descriptor, context);
                }
            }
        } catch (RuntimeException e) {
            try {
                close();
            } catch (Exception closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
    }

    private void load(PluginDescriptor descriptor, PluginContext context) {
        URLClassLoader classLoader = null;
        IPlugin plugin = null;
        boolean loaded = false;
        try {
            classLoader = new URLClassLoader(
                    new java.net.URL[]{descriptor.jarPath().toUri().toURL()},
                    getClass().getClassLoader()
            );
            Class<?> pluginClass = Class.forName(
                    descriptor.config().main(),
                    true,
                    classLoader
            );
            plugin = pluginClass.asSubclass(IPlugin.class)
                    .getDeclaredConstructor()
                    .newInstance();
            plugin.onLoad();
            loaded = true;
            plugin.onEnable(context);
            loadedPlugins.put(
                    descriptor.id(),
                    new LoadedPlugin(plugin, classLoader)
            );
            LOGGER.info("Enabled plugin {} ({})", descriptor.config().name(), descriptor.id());
        } catch (Exception e) {
            if (loaded && plugin != null) {
                try {
                    plugin.onDisable();
                } catch (Exception disableFailure) {
                    e.addSuppressed(disableFailure);
                }
            }
            if (classLoader != null) {
                try {
                    classLoader.close();
                } catch (IOException closeFailure) {
                    e.addSuppressed(closeFailure);
                }
            }
            throw new IllegalStateException(
                    "Failed to load plugin " + descriptor.id(),
                    e
            );
        }
    }

    /** Disables loaded plugins and closes their classloaders in reverse order. */
    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;

        Exception failure = null;
        List<LoadedPlugin> plugins = new ArrayList<>(loadedPlugins.values());
        for (int i = plugins.size() - 1; i >= 0; i--) {
            LoadedPlugin loaded = plugins.get(i);
            try {
                loaded.plugin().onDisable();
            } catch (Exception e) {
                if (failure == null) {
                    failure = new IOException("One or more plugins failed to disable");
                }
                failure.addSuppressed(e);
            }
            try {
                loaded.classLoader().close();
            } catch (IOException e) {
                if (failure == null) {
                    failure = new IOException("Failed to close plugin classloaders");
                }
                failure.addSuppressed(e);
            }
        }
        loadedPlugins.clear();
        if (failure != null) {
            throw (IOException) failure;
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Plugin manager is closed");
        }
    }

    private record LoadedPlugin(IPlugin plugin, URLClassLoader classLoader) {
    }
}
