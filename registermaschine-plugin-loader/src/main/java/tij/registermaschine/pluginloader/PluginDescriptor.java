package tij.registermaschine.pluginloader;

import java.nio.file.Path;
import java.util.Objects;

/**
 * Metadata discovered from a plugin JAR without loading its plugin class.
 * The ID is the JAR filename, including its extension.
 *
 * @param id stable ID derived from the JAR filename
 * @param jarPath path to the plugin JAR
 * @param config descriptor metadata
 * @since 2.0.0
 */
public record PluginDescriptor(String id, Path jarPath, PluginConfig config) {
    public PluginDescriptor {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(jarPath, "jarPath");
        Objects.requireNonNull(config, "config");
    }
}
