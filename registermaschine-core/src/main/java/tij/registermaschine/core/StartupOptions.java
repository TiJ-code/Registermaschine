package tij.registermaschine.core;

import tij.registermaschine.api.config.IConfigParser;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public final class StartupOptions {
    private final Path configFile;
    private final List<IConfigParser> postConfigParsers;

    private StartupOptions(Builder builder) {
        configFile = Objects.requireNonNull(builder.configFile, "configFile")
                .toAbsolutePath().normalize();
        postConfigParsers = List.copyOf(builder.postConfigParsers);
    }

    public static Builder builder() {
        return new Builder();
    }

    public Path configFile() {
        return configFile;
    }

    public List<IConfigParser> postConfigParsers() {
        return postConfigParsers;
    }

    public static final class Builder {
        private Path configFile = Path.of("configuration.jxml");
        private List<IConfigParser> postConfigParsers = List.of();

        public Builder configFile(Path value) {
            configFile = value;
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
