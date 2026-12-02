package tij.registermaschine.core.config;

import tij.registermaschine.api.config.IConfigEventListener;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.core.config.internal.parsers.InstructionParser;
import tij.registermaschine.core.config.internal.parsers.InstructionSetOptionParser;
import tij.registermaschine.core.config.internal.parsers.SettingsParser;

import java.nio.file.Path;

/**
 * Core configuration parser for the Registermaschine.
 *
 * <p>This class handles the initialisation and parsing of the core configuration XML files,
 * instruction sets, and default condition macros. It ensures thread-safe single initialisation
 * of the core configuration.</p>
 *
 * <p>It provides:</p>
 * <ul>
 *     <li>Loading of the main configuration file</li>
 *     <li>Parsing of instruction sets</li>
 *     <li>Loading and parsing of core condition macros</li>
 *     <li>Support for post-configuration parsers</li>
 *     <li>Optional custom root path for user-editable files</li>
 * </ul>
 *
 * <p>The main configuration is validated against the bundled XSD. Instruction sets and
 * condition macros continue to use their existing DTD validation. Missing default
 * configuration files are copied from resources before parsing.</p>
 *
 * @since 1.0.0
 * @author TiJ
 */
public final class CoreConfigParser {
    public static final String PARSER_INSTRUCTIONS = InstructionParser.class.getName();
    public static final String PARSER_CONFIGURATION = SettingsParser.class.getName();
    public static final String PARSER_INSTRUCTION_OPTION = InstructionSetOptionParser.class.getName();

    private static final CoreConfigurationLoader CONFIGURATION_LOADER = new CoreConfigurationLoader();
    private static final InstructionSetConfigurationParser INSTRUCTION_SET_PARSER = new InstructionSetConfigurationParser();
    private static final CoreConfigurationInitialiser INITIALISER = new CoreConfigurationInitialiser(CONFIGURATION_LOADER, INSTRUCTION_SET_PARSER);

    public static CoreConfiguration load(Path configurationFile) {
        return CONFIGURATION_LOADER.load(configurationFile);
    }

    public static void init(IConfigParser... postConfigParsers) {
        INITIALISER.init(postConfigParsers);
    }

    public static CoreConfiguration getInitializedConfiguration() {
        return INITIALISER.getInitializedConfiguration();
    }

    public static void parseInstructionSet(String fileName, IInstructionSet set) {
        INITIALISER.parseInstructionSet(fileName, set);
    }

    public static void addListenerToTarget(String target, IConfigEventListener listener) {
        INSTRUCTION_SET_PARSER.addListenerToTarget(target, listener);
    }

    public static void setCustomRootPath(Path path) {
        INITIALISER.setCustomRootPath(path);
    }

    private CoreConfigParser() {}
}
