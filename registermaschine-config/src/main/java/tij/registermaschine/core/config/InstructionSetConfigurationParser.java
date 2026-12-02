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

public final class InstructionSetConfigurationParser {
    private static final ILogger LOGGER = LoggerFactory.getLogger(InstructionSetConfigurationParser.class);

    private final IConfigParser instructionParser = new InstructionParser();
    private final IConfigParser instructionOptionParser = new InstructionSetOptionParser();
    private final IConfigParser externalDeviceParser = new ExternalDeviceParser();
    private final IConfigParser macroParser = new ConditionMacroParser();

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

    public void addListenerToTarget(String target, IConfigEventListener listener) {
        LOGGER.trace("Registering listener {} to target {}", listener, target);

        if (CoreConfigParser.PARSER_INSTRUCTIONS.equals(target)) {
            instructionParser.addListener(listener);
        } else if (CoreConfigParser.PARSER_INSTRUCTION_OPTION.equals(target)) {
            instructionOptionParser.addListener(listener);
        }
    }
}
