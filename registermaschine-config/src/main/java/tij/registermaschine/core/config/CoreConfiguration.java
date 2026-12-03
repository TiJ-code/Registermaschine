package tij.registermaschine.core.config;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable snapshot of the values loaded from a core configuration file.
 *
 * <p>The snapshot contains machine limits, configuration directories, compilation
 * factory identifiers, and custom configuration values. The custom-values map
 * is defensively copied and cannot be modified through this record.</p>
 *
 * @param configurationFile path of the configuration file that was loaded
 * @param registers number of registers configured for the machine
 * @param maxJumps maximum number of jumps allowed in a program
 * @param pluginDirectory path to the directory used to locate plugins
 * @param loggerDirectory path to the directory used for log output
 * @param lexerFactory identifier for the lexer factory to use
 * @param parserFactory identifier for the parser factory to use
 * @param compilerFactory identifier for the compiler factory to use
 * @param tokenFactory identifier for the token factory to use
 * @param compiledInstructionFactory identifier for the compiled instruction factory to use
 * @param customValues custom configuration values
 * @param loadDefaultMacros whether built-in condition macros should be loaded
 *
 * @since 2.0.0
 * @author TiJ
 */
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
        Map<String, String> customValues,
        boolean loadDefaultMacros
) {
    /**
     * Creates a configuration with default condition macros enabled.
     *
     * @param configurationFile path of the configuration file
     * @param registers number of machine registers
     * @param maxJumps maximum allowed jump count
     * @param pluginDirectory directory containing plugin JARs
     * @param loggerDirectory directory for logger output
     * @param lexerFactory lexer factory ID
     * @param parserFactory parser factory ID
     * @param compilerFactory compiler factory ID
     * @param tokenFactory token factory ID
     * @param compiledInstructionFactory compiled-instruction factory ID
     * @param customValues custom configuration values
     */
    public CoreConfiguration(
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
        this(
                configurationFile,
                registers,
                maxJumps,
                pluginDirectory,
                loggerDirectory,
                lexerFactory,
                parserFactory,
                compilerFactory,
                tokenFactory,
                compiledInstructionFactory,
                customValues,
                true
        );
    }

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
