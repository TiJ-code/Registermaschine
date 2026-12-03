package tij.registermaschine.core.config;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.core.config.internal.xml.ConfigurationXml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Loads and validates core configuration files.
 *
 * <p>The loader validates the XML against the bundled configuration XSD,
 * converts the document into a {@link CoreConfiguration}, and rejects missing,
 * duplicate, unsupported, or invalid settings. Relative directory paths
 * are resolved against the configuration file's directory.</p>
 *
 * @since 2.0.0
 * @author TiJ
 */
public final class CoreConfigurationLoader {
    private static final String DEFAULT_PLUGIN_DIRECTORY = "plugins";
    private static final String DEFAULT_LOG_DIRECTORY = "logs";

    private static final String PLUGIN_PATH_NAME = "core.plugins";
    private static final String LOG_PATH_NAME = "core.logs";

    private static final String DEFAULT_FACTORY = "core:default";

    private static final Set<String> MACHINE_SETTINGS = Set.of("registers", "maxJumps");

    /**
     * Loads a configuration file without applying it to the running core.
     *
     * @param configurationFile path to the XML configuration file
     * @return the parsed immutable configuration
     * @throws ConfigurationParseException if the file is missing, invalid, or cannot be parsed
     */
    public CoreConfiguration load(Path configurationFile) {
        return loadDetailed(configurationFile).configuration();
    }

    /**
     * Loads a configuration together with its parsed XML document and macro option.
     *
     * @param configurationFile path to the configuration file
     * @return the immutable configuration, parsed document, and macro setting
     * @throws NullPointerException if {@code configurationFile} is {@code null}
     * @throws ConfigurationParseException if the file is missing, malformed, or invalid
     */
    public LoadedConfiguration loadDetailed(Path configurationFile) {
        Objects.requireNonNull(configurationFile, "configurationFile");

        Path configPath = configurationFile.toAbsolutePath().normalize();
        if (!Files.isRegularFile(configPath)) {
            throw new ConfigurationParseException(
                    "Configuration file does not exist: " + configPath
            );
        }

        try {
            Document document = ConfigurationXml.parseConfiguration(configPath);
            Element root = document.getDocumentElement();

            Map<String, String> settings = parseMachineSettings(requireChild(root, "machine"));
            int registers = positiveInt(settings.get("registers"), "registers");
            int maxJumps = positiveInt(settings.get("maxJumps"), "maxJumps");

            ConfiguredPaths paths = parsePaths(root, configPath.getParent());
            Map<String, String> factories = parseFactories(root);
            Map<String, String> customValues = parseCustomValues(root);
            boolean loadMacros = parseOptions(root);

            CoreConfiguration configuration = new CoreConfiguration(
                    configPath,
                    registers,
                    maxJumps,
                    paths.pluginDirectory(),
                    paths.logDirectory(),
                    factories.get("lexer"),
                    factories.get("parser"),
                    factories.get("compiler"),
                    factories.get("tokenFactory"),
                    factories.get("compiledInstructionFactory"),
                    customValues,
                    loadMacros
            );

            return new LoadedConfiguration(configuration, document, loadMacros);
        } catch (ConfigurationParseException e) {
            throw e;
        } catch (Exception e) {
            throw new ConfigurationParseException(
                    "Failed to load configuration: " + configPath, e
            );
        }
    }

    private static Map<String, String> parseMachineSettings(Element machine) {
        Map<String, String> settings = new HashMap<>();

        for (Element setting : children(machine, "setting")) {
            String key = requiredAttribute(setting, "key");
            String value = requiredAttribute(setting, "value");

            if (!MACHINE_SETTINGS.contains(key)) {
                throw new ConfigurationParseException("Unknown machine setting: " + key);
            }
            if (settings.putIfAbsent(key, value) != null) {
                throw new ConfigurationParseException("Duplicate machine setting: " + key);
            }
        }

        if (!settings.keySet().equals(MACHINE_SETTINGS)) {
            throw new ConfigurationParseException(
                    "Machine settings must contain exactly: " + MACHINE_SETTINGS
            );
        }

        return settings;
    }

    private static ConfiguredPaths parsePaths(Element root, Path configDirectory) {
        Element paths = optionalChild(root, "paths");
        Path pluginDirectory = configDirectory.resolve(DEFAULT_PLUGIN_DIRECTORY);
        Path loggerDirectory = configDirectory.resolve(DEFAULT_LOG_DIRECTORY);

        if (paths == null) {
            return normalizedPaths(pluginDirectory, loggerDirectory);
        }

        Set<String> configuredNames = new HashSet<>();
        for (Element path : children(paths, "path")) {
            String name = requiredAttribute(path, "name");
            String directory = requiredAttribute(path, "directory");

            if (!PLUGIN_PATH_NAME.equals(name) && !LOG_PATH_NAME.equals(name)) {
                throw new ConfigurationParseException("Unknown configured path: " + name);
            }
            if (!configuredNames.add(name)) {
                throw new ConfigurationParseException("Duplicate configured path: " + name);
            }

            Path configuredPath = Path.of(directory);
            Path resolvedPath = configuredPath.isAbsolute()
                    ? configuredPath
                    : configDirectory.resolve(configuredPath);

            if (PLUGIN_PATH_NAME.equals(name)) {
                pluginDirectory = resolvedPath;
            } else {
                loggerDirectory = resolvedPath;
            }
        }

        return normalizedPaths(pluginDirectory, loggerDirectory);
    }

    private static ConfiguredPaths normalizedPaths(Path pluginDirectory, Path loggerDirectory) {
        return new ConfiguredPaths(
                pluginDirectory.normalize(),
                loggerDirectory.normalize()
        );
    }

    private static Map<String, String> parseFactories(Element root) {
        Map<String, String> factories = new HashMap<>();
        Element compilation = optionalChild(root, "compilation");

        for (String name : List.of(
                "lexer",
                "parser",
                "compiler",
                "tokenFactory",
                "compiledInstructionFactory"
        )) {
            String value = DEFAULT_FACTORY;

            if (compilation != null) {
                Element element = optionalChild(compilation, name);
                if (element != null) {
                    value = requiredAttribute(element, "value");
                }
            }

            factories.put(name, value);
        }

        return factories;
    }

    private static Map<String, String> parseCustomValues(Element root) {
        Map<String, String> customValues = new HashMap<>();
        Element customs = optionalChild(root, "customs");

        if (customs == null) {
            return customValues;
        }

        for (Element custom : children(customs, "custom")) {
            String key = requiredAttribute(custom, "key");
            String value = requiredAttribute(custom, "value");

            if (customValues.putIfAbsent(key, value) != null) {
                throw new ConfigurationParseException("Duplicate custom key: " + key);
            }
        }

        return customValues;
    }

    private static boolean parseOptions(Element root) {
        Element options = requireChild(root, "options");
        List<Element> optionElements = children(options, "option");

        if (optionElements.isEmpty()) {
            throw new ConfigurationParseException(
                    "At least one <option> is required in <options>"
            );
        }

        Map<String, String> seenOptions = new HashMap<>();
        boolean loadMacros = true;

        for (Element option : optionElements) {
            String key = requiredAttribute(option, "key");
            String value = requiredAttribute(option, "value");

            if (seenOptions.putIfAbsent(key, value) != null) {
                throw new ConfigurationParseException(
                        "Duplicate configuration option: " + key
                );
            }
            if (!"core.load.macros".equals(key)) {
                throw new ConfigurationParseException(
                        "Unknown configuration option: " + key
                );
            }

            loadMacros = switch (value.toLowerCase(Locale.ROOT)) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new ConfigurationParseException(
                        "Option 'core.load.macros' must be 'true' or 'false': " + value
                );
            };
        }

        return loadMacros;
    }

    private static int positiveInt(String value, String settingName) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 1) {
                throw new NumberFormatException("value must be at least 1");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new ConfigurationParseException(
                    "Invalid positive integer for machine setting '"
                            + settingName + "': " + value,
                    e
            );
        }
    }

    private static Element requireChild(Element parent, String name) {
        Element child = optionalChild(parent, name);
        if (child == null) {
            throw new ConfigurationParseException(
                    "Missing required <" + name + "> element"
            );
        }
        return child;
    }

    private static Element optionalChild(Element parent, String name) {
        List<Element> matches = children(parent, name);
        if (matches.size() > 1) {
            throw new ConfigurationParseException(
                    "Duplicate <" + name + "> element"
            );
        }
        return matches.isEmpty() ? null : matches.getFirst();
    }

    private static List<Element> children(Element parent, String name) {
        if (parent == null) {
            return List.of();
        }

        return IntStream.range(0, parent.getChildNodes().getLength())
                .mapToObj(parent.getChildNodes()::item)
                .filter(node -> node.getNodeType() == Node.ELEMENT_NODE)
                .map(Element.class::cast)
                .filter(element -> name.equals(element.getTagName()))
                .toList();
    }

    private static String requiredAttribute(Element element, String name) {
        String value = element.getAttribute(name).trim();
        if (value.isEmpty()) {
            throw new ConfigurationParseException(
                    "Missing or empty '" + name + "' attribute in <"
                            + element.getTagName() + ">"
            );
        }
        return value;
    }

    /**
     * Parsed configuration data retained for runtime initialization.
     *
     * @param configuration immutable settings parsed from the file
     * @param document validated configuration document
     * @param loadMacros whether built-in condition macros should be loaded
     */
    public record LoadedConfiguration(
            CoreConfiguration configuration,
            Document document,
            boolean loadMacros
    ) {}

    private record ConfiguredPaths(Path pluginDirectory, Path logDirectory) {}
}
