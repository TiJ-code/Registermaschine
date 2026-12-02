package tij.registermaschine.core.config;

import org.w3c.dom.Document;
import tij.registermaschine.api.config.IConfigEventListener;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.core.config.internal.migration.InstructionSetMigrator;
import tij.registermaschine.core.config.internal.parsers.ConditionMacroParser;
import tij.registermaschine.core.config.internal.parsers.ExternalDeviceParser;
import tij.registermaschine.core.config.internal.parsers.InstructionParser;
import tij.registermaschine.core.config.internal.parsers.InstructionSetOptionParser;
import tij.registermaschine.core.config.internal.xml.ConfigurationXml;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Parses instruction-set XML files and registers their instructions.
 *
 * <p>The parser reads the file, applies any required migration, validates
 * the resulting document against the bundled instruction-set DTD, and delegates
 * instruction, option, external-device, and macro parsing to the corresponding parsers.</p>
 *
 * @since 2.0.0
 * @author TiJ
 */
public final class InstructionSetConfigurationParser {
    private static final ILogger LOGGER = LoggerFactory.getLogger(InstructionSetConfigurationParser.class);

    private final IConfigParser instructionParser = new InstructionParser();
    private final IConfigParser instructionOptionParser = new InstructionSetOptionParser();
    private final IConfigParser externalDeviceParser = new ExternalDeviceParser();
    private final IConfigParser macroParser = new ConditionMacroParser();

    /**
     * Parses an instruction-set file and registers its instructions.
     *
     * @param filePath path to the instruction-set XML file
     * @param instructionSet target instruction set
     * @throws ConfigurationParseException if reading, migration, validation, or
     *                                     registration fails
     */
    public void parse(Path filePath, IInstructionSet instructionSet) {
        try (InputStream input = Files.newInputStream(filePath)) {
            Document document = ConfigurationXml.parseWithoutValidation(input);

            InstructionSetMigrator.migrateAndStoreIfNeeded(document, filePath);
            ConfigurationXml.validateWithDtd(document);

            CoreConfig.INSTRUCTIONS.clear();

            instructionOptionParser.parseConfig(document);
            instructionParser.parseConfig(document);
            externalDeviceParser.parseConfig(document);
            macroParser.parseConfig(document);

            CoreConfig.INSTRUCTIONS.forEach(configInstruction -> {
                instructionSet.register(
                        configInstruction,
                        CoreConfig.INSTRUCTION_PRECOMPILER.precompile(configInstruction)
                );
            });

            LOGGER.info("All instructions registered to {}", instructionSet);
        } catch (Exception e) {
            String message = "Failed to parse instruction set: " + filePath;
            LOGGER.error(message, e);
            throw new ConfigurationParseException(message, e);
        }
    }

    /**
     * Registers a listener for instruction or instruction-option parsing events.
     *
     * @param target a supported instruction parser target identifier
     * @param listener listener to register
     */
    public void addListenerToTarget(String target, IConfigEventListener listener) {
        LOGGER.trace("Registering listener {} to target {}", listener, target);

        if (CoreConfigParser.PARSER_INSTRUCTIONS.equals(target)) {
            instructionParser.addListener(listener);
        } else if (CoreConfigParser.PARSER_INSTRUCTION_OPTION.equals(target)) {
            instructionOptionParser.addListener(listener);
        }
    }
}
