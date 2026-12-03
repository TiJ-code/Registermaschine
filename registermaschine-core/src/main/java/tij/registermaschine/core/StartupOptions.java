package tij.registermaschine.core;

import tij.registermaschine.api.config.IConfigParser;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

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

    public static Builder builder() {
        return new Builder();
    }

    public Path configFile() {
        return configFile;
    }

    public Path instructionSetFile() {
        return instructionSetFile;
    }

    public Optional<Path> pluginDirectoryOverride() {
        return Optional.ofNullable(pluginDirectoryOverride);
    }

    public Set<String> enabledPluginIds() {
        return enabledPluginIds;
    }

    public List<IConfigParser> postConfigParsers() {
        return postConfigParsers;
    }

    public static final class Builder {
        private Path configFile = Path.of("configuration.jxml");
        private Path instructionSetFile = Path.of("instruction-set.jxml");
        private Path pluginDirectoryOverride;
        private Set<String> enabledPluginIds = Set.of();
        private List<IConfigParser> postConfigParsers = List.of();

        public Builder configFile(Path value) {
            configFile = value;
            return this;
        }

        public Builder instructionSetFile(Path value) {
            instructionSetFile = value;
            return this;
        }

        public Builder pluginDirectoryOverride(Path value) {
            pluginDirectoryOverride = value;
            return this;
        }

        public Builder enabledPluginIds(Set<String> value) {
            enabledPluginIds = Set.copyOf(value);
            return this;
        }

        public Builder postConfigParsers(List<IConfigParser> value) {
            postConfigParsers = List.copyOf(value);
            return this;
        }

        public StartupOptions build() {
            return new StartupOptions(this);
        }
    }
}
