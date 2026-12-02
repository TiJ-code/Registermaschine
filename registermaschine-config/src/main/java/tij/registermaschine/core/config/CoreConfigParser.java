package tij.registermaschine.core.config;

import tij.registermaschine.api.config.IConfigEventListener;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.core.config.internal.parsers.InstructionParser;
import tij.registermaschine.core.config.internal.parsers.InstructionSetOptionParser;
import tij.registermaschine.core.config.internal.parsers.SettingsParser;

import java.nio.file.Path;

/**
 * Public entry point for loading and initialising the Registermaschine core
 * configuration and parsing instruction-set files.
 *
 * <p>This class delegates configuration loading, initialisation, and
 * instruction-set parsing to dedicated components. It retains the static API
 * and parser target identifiers used by existing clients.</p>
 *
 * @since 1.0.0
 * @author TiJ
 */
public final class CoreConfigParser {
    /** Target identifier for listeners observing instruction parsing events. */
    public static final String PARSER_INSTRUCTIONS = InstructionParser.class.getName();

    /** Target identifier for listeners observing core configuration events. */
    public static final String PARSER_CONFIGURATION = SettingsParser.class.getName();

    /** Target identifier for listeners observing instruction-option events. */
    public static final String PARSER_INSTRUCTION_OPTION = InstructionSetOptionParser.class.getName();

    private static final CoreConfigurationLoader CONFIGURATION_LOADER = new CoreConfigurationLoader();
    private static final InstructionSetConfigurationParser INSTRUCTION_SET_PARSER = new InstructionSetConfigurationParser();
    private static final CoreConfigurationInitialiser INITIALISER = new CoreConfigurationInitialiser(CONFIGURATION_LOADER, INSTRUCTION_SET_PARSER);

    /**
     * Loads and validate a configuration file without applying it to the core.
     *
     * @param configurationFile path to the configuration file
     * @return the parsed configuration values
     * @throws ConfigurationParseException if the file is missing or invalid
     */
    public static CoreConfiguration load(Path configurationFile) {
        return CONFIGURATION_LOADER.load(configurationFile);
    }

    /**
     * Initialises the core once from the configured root directory.
     *
     * @param postConfigParsers additional parsers to run after built-in parsers
     */
    public static void init(IConfigParser... postConfigParsers) {
        INITIALISER.init(postConfigParsers);
    }

    /**
     * Returns the configuration applied during initialisation.
     *
     * @return initialised configuration
     * @throws IllegalStateException if {@link #init(IConfigParser...)} has not run
     */
    public static CoreConfiguration getInitializedConfiguration() {
        return INITIALISER.getInitializedConfiguration();
    }

    /**
     * Parses  an instruction-set file and registers its instructions.
     *
     * @param fileName instruction-set file name or path
     * @param set target instruction set
     * @throws ConfigurationParseException if parsing or migration fails
     */
    public static void parseInstructionSet(String fileName, IInstructionSet set) {
        INITIALISER.parseInstructionSet(fileName, set);
    }

    /**
     * Registers a listener for one of the supported parser target identifiers.
     *
     * @param target target one of the {@code PARSER_} constants
     * @param listener listener to register
     */
    public static void addListenerToTarget(String target, IConfigEventListener listener) {
        INSTRUCTION_SET_PARSER.addListenerToTarget(target, listener);
    }

    /**
     * Sets the root directory for user-editable configuration files.
     *
     * @param path custom root directory. Using {@code null} uses path relative to the
     *             working directory.
     */
    public static void setCustomRootPath(Path path) {
        INITIALISER.setCustomRootPath(path);
    }

    private CoreConfigParser() {}
}
