package tij.registermaschine.core.config;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import tij.registermaschine.api.config.IConfigEventListener;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LogLevel;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.core.config.internal.parsers.CompilationSettingsParser;
import tij.registermaschine.core.config.internal.parsers.ConditionMacroParser;
import tij.registermaschine.core.config.internal.parsers.SettingsParser;
import tij.registermaschine.core.config.internal.xml.ConfigurationXml;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public final class CoreConfigurationInitialiser {
    private static final ILogger LOGGER = LoggerFactory.getLogger(CoreConfigurationInitialiser.class);

    private static final String CONFIGURATION_FILE = "configuration.jxml";
    private static final String DEFAULT_CONDITION_MACROS_FILE =
            "core_condition_macros.jxml";

    private final Object initLock = new Object();
    private final CoreConfigurationLoader configurationLoader;
    private final InstructionSetConfigurationParser instructionSetParser;
    private final SettingsParser settingsEventParser = new SettingsParser();
    private final List<IConfigParser> internalConfigParsers =
            List.of(new CompilationSettingsParser());
    private final IConfigParser macroParser = new ConditionMacroParser();

    private volatile Path rootPath = Paths.get(".");
    private volatile boolean initialized;
    private volatile CoreConfiguration initializedConfiguration;

    public CoreConfigurationInitialiser(
            CoreConfigurationLoader configurationLoader,
            InstructionSetConfigurationParser instructionSetParser
    ) {
        this.configurationLoader = Objects.requireNonNull(configurationLoader);
        this.instructionSetParser = Objects.requireNonNull(instructionSetParser);
    }

    public void init(IConfigParser... postConfigParsers)
            throws ConfigurationParseException {
        if (initialized) {
            LOGGER.trace("Core configuration already parsed. Skipping init");
            return;
        }

        synchronized (initLock) {
            if (initialized) {
                LOGGER.trace("Core configuration already parsed. Skipping init");
                return;
            }

            copyDefaultConfigurationIfMissing();

            Path configurationPath = rootPath == null
                    ? Path.of(CONFIGURATION_FILE)
                    : rootPath.resolve(CONFIGURATION_FILE);

            CoreConfigurationLoader.LoadedConfiguration loaded =
                    configurationLoader.loadDetailed(configurationPath);
            CoreConfiguration configuration = loaded.configuration();

            LOGGER.setPath(configuration.loggerDirectory());
            CoreConfig.LOG.setGlobalMinimumLevel(LogLevel.ERROR);
            LOGGER.flog("Setting up logger");
            LOGGER.info(
                    "Loaded core configuration from {}",
                    configuration.configurationFile()
            );

            applyConfiguration(configuration);
            fireCustomConfigurationEvents(loaded.document());

            internalConfigParsers.forEach(parser -> parser.parseConfig(loaded.document()));
            if (postConfigParsers != null) {
                Arrays.stream(postConfigParsers)
                        .filter(Objects::nonNull)
                        .forEach(parser -> parser.parseConfig(loaded.document()));
            }

            if (loaded.loadMacros()) {
                loadDefaultMacros();
            }

            initializedConfiguration = configuration;
            initialized = true;
        }
    }

    public CoreConfiguration getInitializedConfiguration() {
        CoreConfiguration configuration = initializedConfiguration;
        if (configuration == null) {
            throw new IllegalStateException(
                    "Core configuration has not been initialized"
            );
        }
        return configuration;
    }

    public void parseInstructionSet(String fileName, IInstructionSet instructionSet)
            throws ConfigurationParseException {
        if (!initialized) {
            String message =
                    "Core Configuration must be initialised via init() before parsing instruction sets.";
            LOGGER.error(message);
            throw new IllegalStateException(message);
        }

        instructionSetParser.parse(resolveInstructionPath(fileName), instructionSet);
    }

    public void addListenerToTarget(
            String target,
            IConfigEventListener listener
    ) {
        if (CoreConfigParser.PARSER_CONFIGURATION.equals(target)) {
            settingsEventParser.addListener(listener);
        } else {
            instructionSetParser.addListenerToTarget(target, listener);
        }
    }

    public void setCustomRootPath(Path customPath) {
        LOGGER.trace("Setting custom root path to {}", customPath);
        rootPath = customPath;
    }

    private static void applyConfiguration(CoreConfiguration configuration) {
        CoreConfig.REGISTERS = configuration.registers();
        CoreConfig.MAX_JUMPS = configuration.maxJumps();
        CoreConfig.LEXER_FACTORY = configuration.lexerFactory();
        CoreConfig.PARSER_FACTORY = configuration.parserFactory();
        CoreConfig.COMPILER_FACTORY = configuration.compilerFactory();
        CoreConfig.TOKEN_FACTORY = configuration.tokenFactory();
        CoreConfig.COMPILED_INSTRUCTION_FACTORY =
                configuration.compiledInstructionFactory();
    }

    private void fireCustomConfigurationEvents(Document document) {
        Element customs = (Element) document
                .getDocumentElement()
                .getElementsByTagName("customs")
                .item(0);

        if (customs == null) {
            return;
        }

        for (int i = 0; i < customs.getChildNodes().getLength(); i++) {
            if (!(customs.getChildNodes().item(i) instanceof Element custom)
                    || !"custom".equals(custom.getTagName())) {
                continue;
            }

            String value = custom.getAttribute("value").trim();
            if (value.isEmpty()) {
                throw new ConfigurationParseException(
                        "Missing or empty 'value' attribute in <custom>"
                );
            }

            settingsEventParser.fireEvent(custom, value);
        }
    }

    private void copyDefaultConfigurationIfMissing() {
        Path target = rootPath == null
                ? Path.of(CONFIGURATION_FILE)
                : rootPath.resolve(CONFIGURATION_FILE);

        if (Files.exists(target)) {
            return;
        }

        try (InputStream input = CoreConfigurationInitialiser.class
                .getClassLoader()
                .getResourceAsStream(CONFIGURATION_FILE)) {
            if (input == null) {
                throw new ConfigurationParseException(
                        "Default configuration resource is missing: "
                                + CONFIGURATION_FILE
                );
            }

            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }

            Files.copy(input, target);
            LOGGER.info("Copied default file {} to {}", CONFIGURATION_FILE, target);
        } catch (IOException e) {
            throw new ConfigurationParseException(
                    "Failed to copy default configuration to " + target, e
            );
        }
    }

    private Path resolveInstructionPath(String fileName) throws ConfigurationParseException {
        if (rootPath != null) {
            Path configuredPath = rootPath.resolve(fileName);
            if (Files.exists(configuredPath)) {
                return configuredPath;
            }
        }

        Path localPath = Path.of(fileName);
        if (Files.exists(localPath)) {
            return localPath;
        }

        throw new ConfigurationParseException(
                "Instruction file must exist on disk for migration: " + fileName,
                new FileNotFoundException(fileName)
        );
    }

    private void loadDefaultMacros() {
        LOGGER.debug(
                "Loading default condition macros from {}",
                DEFAULT_CONDITION_MACROS_FILE
        );

        try (InputStream input =
                     ConfigurationXml.getResourceStream(DEFAULT_CONDITION_MACROS_FILE)) {
            if (input == null) {
                throw new ConfigurationParseException(
                        DEFAULT_CONDITION_MACROS_FILE
                                + " is missing from internal resources!"
                );
            }

            Document document = ConfigurationXml.parseWithDtd(input);
            macroParser.parseConfig(document);
            LOGGER.info("Default condition macros loaded successfully");
        } catch (Exception e) {
            String message = "Failed to load default condition macros";
            LOGGER.error(message, e);
            throw new ConfigurationParseException(message, e);
        }
    }
}
