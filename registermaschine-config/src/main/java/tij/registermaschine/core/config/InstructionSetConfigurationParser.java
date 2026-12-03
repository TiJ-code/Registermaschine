package tij.registermaschine.core.config;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import tij.registermaschine.api.config.IConfigEventListener;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.config.model.ConfigInstruction;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.core.config.internal.compilation.InstructionPrecompilerStage;
import tij.registermaschine.core.config.internal.migration.InstructionSetMigrator;
import tij.registermaschine.core.config.internal.parsers.ConditionMacroParser;
import tij.registermaschine.core.config.internal.parsers.ExternalDeviceParser;
import tij.registermaschine.core.config.internal.parsers.InstructionParser;
import tij.registermaschine.core.config.internal.parsers.InstructionSetOptionParser;
import tij.registermaschine.core.config.internal.xml.ConfigurationXml;
import tij.registermaschine.engine.memory.MemoryBus;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Parses instruction-set XML files and registers their instructions.
 *
 * <p>The parser reads the file, applies any required migration, validates
 * the resulting document against the bundled instruction-set XSD, and delegates
 * instruction, option, external-device, and macro parsing to the corresponding parsers.</p>
 *
 * @author TiJ
 * @since 2.0.0
 */
public final class InstructionSetConfigurationParser {
    /** Listener target identifier for instruction parsing events. */
    public static final String PARSER_INSTRUCTIONS = InstructionParser.class.getName();

    /** Listener target identifier for instruction-option parsing events. */
    public static final String PARSER_INSTRUCTION_OPTION = InstructionSetOptionParser.class.getName();

    /**
     * Logger used for instruction-set parsing diagnostics.
     */
    private static final ILogger LOGGER = LoggerFactory.getLogger(InstructionSetConfigurationParser.class);

    private final CoreConfig coreConfig;
    private final MemoryBus memoryBus;
    private final IConfigParser instructionParser;
    private final IConfigParser instructionOptionParser;
    private final IConfigParser externalDeviceParser;
    private final IConfigParser macroParser;

    /**
     * Creates a parser bound to one runtime's configuration and memory bus.
     *
     * @param coreConfig runtime-local configuration state
     * @param memoryBus memory bus owned by the runtime
     */
    public InstructionSetConfigurationParser(CoreConfig coreConfig, MemoryBus memoryBus) {
        this.coreConfig = Objects.requireNonNull(coreConfig, "coreConfig");
        this.memoryBus = Objects.requireNonNull(memoryBus, "memoryBus");
        this.instructionParser = new InstructionParser(coreConfig);
        this.instructionOptionParser = new InstructionSetOptionParser(coreConfig);
        this.externalDeviceParser = new ExternalDeviceParser(coreConfig, memoryBus);
        this.macroParser = new ConditionMacroParser(coreConfig);
    }

    /**
     * Parses an instruction-set file and registers its instructions.
     *
     * @param filePath       path to the instruction-set XML file
     * @param instructionSet target instruction set
     * @throws ConfigurationParseException if reading, migration, validation, or
     *                                     registration fails
     */
    public void parse(Path filePath, IInstructionSet instructionSet) {
        try (InputStream input = Files.newInputStream(filePath)) {
            Document document = ConfigurationXml.parseWithoutValidation(input);

            boolean migrated = InstructionSetMigrator.migrateIfNeeded(document);
            applyInstructionSetDefaults(document);
            ConfigurationXml.validateInstructionSet(document);

            if (migrated) {
                InstructionSetMigrator.storeMigratedDocument(document, filePath);
            }

            coreConfig.clearInstructionSetState();
            memoryBus.clear();
            if (coreConfig.configuration().loadDefaultMacros()) {
                loadDefaultMacros();
            }

            macroParser.parseConfig(document);
            instructionOptionParser.parseConfig(document);
            instructionParser.parseConfig(document);
            externalDeviceParser.parseConfig(document);

            List<ConfigInstruction> instructions = coreConfig.instructions();
            instructions.forEach(configInstruction -> {
                instructionSet.register(
                        configInstruction,
                        InstructionPrecompilerStage.instance().precompile(configInstruction)
                );
            });

            LOGGER.info("All instructions registered to {}", instructionSet);
        } catch (Exception e) {
            String message = "Failed to parse instruction set: " + filePath;
            LOGGER.error(message, e);
            throw new ConfigurationParseException(message, e);
        }
    }

    private void loadDefaultMacros() throws Exception {
        try (InputStream input = ConfigurationXml.getResourceStream("core_condition_macros.jxml")) {
            if (input == null) {
                throw new ConfigurationParseException(
                        "core_condition_macros.jxml is missing from internal resources"
                );
            }
            Document document = ConfigurationXml.parseWithoutValidation(input);
            ConfigurationXml.validateInstructionSet(document);
            macroParser.parseConfig(document);
        }
    }

    /**
     * Registers a listener for instruction or instruction-option parsing events.
     *
     * @param target   a supported instruction parser target identifier
     * @param listener listener to register
     */
    public void addListenerToTarget(String target, IConfigEventListener listener) {
        LOGGER.trace("Registering listener {} to target {}", listener, target);

        if (PARSER_INSTRUCTIONS.equals(target)) {
            instructionParser.addListener(listener);
        } else if (PARSER_INSTRUCTION_OPTION.equals(target)) {
            instructionOptionParser.addListener(listener);
        }
    }

    /**
     * Applies attribute defaults that were formerly supplied by the DTD.
     *
     * <p>Validating a DOM source against an XSD does not add schema defaults to
     * the DOM used by the parsers, so the defaults are applied explicitly.</p>
     *
     * @param document the instruction-set document to update
     */
    private static void applyInstructionSetDefaults(Document document) {
        NodeList options = document.getElementsByTagName("option");
        for (int i = 0; i < options.getLength(); i++) {
            Element option = (Element) options.item(i);
            if (!option.hasAttribute("value")) {
                option.setAttribute("value", "true");
            }
        }

        NodeList macroGroups = document.getElementsByTagName("conditionMacros");
        for (int i = 0; i < macroGroups.getLength(); i++) {
            Element macroGroup = (Element) macroGroups.item(i);
            if (!macroGroup.hasAttribute("internal")) {
                macroGroup.setAttribute("internal", "false");
            }
        }
    }
}
