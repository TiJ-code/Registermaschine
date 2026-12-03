package tij.registermaschine.core;

import tij.registermaschine.api.config.IConfigParser;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Immutable paths and plugin selections used to start one runtime instance.
 * The default configuration and instruction-set paths are relative to the working directory.
 *
 * @since 2.0.0
 */
public final class StartupOptions {
    private final Path configFile;
    private final Path instructionSetFile;
    private final Path pluginDirectoryOverride;
    private final Set<String> enabledPluginIds;
    private final List<IConfigParser> postConfigParsers;

    private StartupOptions(Builder builder) {
        configFile = Objects.requireNonNull(builder.configFile, "configFile")
                .toAbsolutePath().normalize();
        instructionSetFile = Objects.requireNonNull(builder.instructionSetFile, "instructionSetFile")
                .toAbsolutePath().normalize();
        pluginDirectoryOverride = builder.pluginDirectoryOverride == null
                ? null
                : builder.pluginDirectoryOverride.toAbsolutePath().normalize();
        enabledPluginIds = Set.copyOf(builder.enabledPluginIds);
        postConfigParsers = List.copyOf(builder.postConfigParsers);
    }

    /** Creates a builder with default paths relative to the working directory. */
    public static Builder builder() {
        return new Builder();
    }

    /** Returns the configuration file to load. */
    public Path configFile() {
        return configFile;
    }

    /** Returns the instruction-set file to load. */
    public Path instructionSetFile() {
        return instructionSetFile;
    }

    /** Returns an optional override for the configured plugin directory. */
    public Optional<Path> pluginDirectoryOverride() {
        return Optional.ofNullable(pluginDirectoryOverride);
    }

    /** Returns the plugin JAR IDs enabled for this runtime. */
    public Set<String> enabledPluginIds() {
        return enabledPluginIds;
    }

    /** Returns custom parsers invoked with the loaded configuration document. */
    public List<IConfigParser> postConfigParsers() {
        return postConfigParsers;
    }

    /** Builder for immutable {@link StartupOptions}. */
    public static final class Builder {
        private Path configFile = Path.of("configuration.jxml");
        private Path instructionSetFile = Path.of("instruction-set.jxml");
        private Path pluginDirectoryOverride;
        private Set<String> enabledPluginIds = Set.of();
        private List<IConfigParser> postConfigParsers = List.of();

        /**
         * Sets the configuration file path.
         *
         * @param value path to the configuration XML
         * @return this builder
         */
        public Builder configFile(Path value) {
            configFile = value;
            return this;
        }

        /**
         * Sets the instruction-set file path.
         *
         * @param value path to the instruction-set XML
         * @return this builder
         */
        public Builder instructionSetFile(Path value) {
            instructionSetFile = value;
            return this;
        }

        /**
         * Sets an optional plugin-directory override.
         *
         * @param value plugin directory, or {@code null} to use the configured path
         * @return this builder
         */
        public Builder pluginDirectoryOverride(Path value) {
            pluginDirectoryOverride = value;
            return this;
        }

        /**
         * Sets the IDs of plugins to enable for the new runtime.
         * IDs are plugin JAR filenames, including the {@code .jar} extension.
         *
         * @param value selected plugin IDs
         * @return this builder
         */
        public Builder enabledPluginIds(Set<String> value) {
            enabledPluginIds = Set.copyOf(value);
            return this;
        }

        /**
         * Sets custom parsers invoked after loading the configuration document.
         *
         * @param value parsers to invoke after loading
         * @return this builder
         */
        public Builder postConfigParsers(List<IConfigParser> value) {
            postConfigParsers = List.copyOf(value);
            return this;
        }

        /**
         * Builds an immutable options value, normalizing all configured paths.
         *
         * @return the startup options
         * @throws NullPointerException if either required file path is {@code null}
         */
        public StartupOptions build() {
            return new StartupOptions(this);
        }
    }
}
