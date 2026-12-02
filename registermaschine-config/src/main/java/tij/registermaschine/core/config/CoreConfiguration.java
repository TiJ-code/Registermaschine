package tij.registermaschine.core.config;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

public record CoreConfiguration(
        Path configurationFile,
        int registers,
        int maxJumps,
        Path pluginDirectory,
        Path loggerDirectory,
        String lexerFactory,
        String parserFactory,
        String compilerFactory,
        String tokenFactory,
        String compiledInstructionFactory,
        Map<String, String> customValues
) {
    public CoreConfiguration {
        Objects.requireNonNull(configurationFile, "configurationFile");
        Objects.requireNonNull(pluginDirectory, "pluginDirectory");
        Objects.requireNonNull(loggerDirectory, "loggerDirectory");
        Objects.requireNonNull(lexerFactory, "lexerFactory");
        Objects.requireNonNull(parserFactory, "parserFactory");
        Objects.requireNonNull(compilerFactory, "compilerFactory");
        Objects.requireNonNull(tokenFactory, "tokenFactory");
        Objects.requireNonNull(compiledInstructionFactory, "compiledInstructionFactory");
        customValues = Map.copyOf(customValues);
    }
}
