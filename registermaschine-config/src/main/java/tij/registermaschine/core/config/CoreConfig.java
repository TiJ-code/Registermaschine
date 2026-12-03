package tij.registermaschine.core.config;

import tij.registermaschine.api.compilation.lexing.TokenType;
import tij.registermaschine.api.config.model.ConfigDevice;
import tij.registermaschine.api.config.model.ConfigInstruction;
import tij.registermaschine.api.instructions.IStepHandlerRegistry;
import tij.registermaschine.api.registry.ComponentRegistries;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Core configuration constants and per-runtime mutable settings.
 *
 * <p>This class contains default values for registers, jump limits, label,
 * instruction lists, and token parsing regex patterns.</p>
 *
 * @since 1.0.0
 * @author TiJ
 */
public final class CoreConfig {
    /**
     * Default component factory identifier used by the core configuration.
     */
    public static final String DEFAULT_COMPONENT_ID = "core:default";
    public static final String CORE_IMPLEMENTATION_PREFIX = "core.";
    public static final String CORE_CLASS_PATH_PREFIX = "tij.registermaschine.";

    private static final Map<TokenType, String> DEFAULT_TOKEN_REGEX = Map.of(
            TokenType.INSTRUCTION, "(?:[A-Z]+|[a-z]+)",
            TokenType.REGISTER, "r[0-9]+",
            TokenType.NUMBER, "#[0-9]+",
            TokenType.COMMENT, ";.*"
    );

    private final CoreConfiguration configuration;
    private final ComponentRegistries componentRegistries;
    private final IStepHandlerRegistry stepHandlerRegistry;

    private final Map<TokenType, String> tokenRegex = new EnumMap<>(DEFAULT_TOKEN_REGEX);
    private final Map<String, String> conditionMacros = new HashMap<>();
    private final List<ConfigInstruction> instructions = new ArrayList<>();
    private final List<ConfigDevice> externalDevices = new ArrayList<>();

    private volatile boolean allowLabels = true;

    public CoreConfig(
            CoreConfiguration configuration,
            ComponentRegistries componentRegistries,
            IStepHandlerRegistry stepHandlerRegistry
    ) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.componentRegistries = Objects.requireNonNull(componentRegistries, "componentRegistries");
        this.stepHandlerRegistry = Objects.requireNonNull(stepHandlerRegistry, "stepHandlerRegistry");
    }

    public CoreConfiguration configuration() {
        return configuration;
    }

    public ComponentRegistries componentRegistries() {
        return componentRegistries;
    }

    public IStepHandlerRegistry stepHandlerRegistry() {
        return stepHandlerRegistry;
    }

    public int registers() {
        return configuration.registers();
    }

    public int maxJumps() {
        return configuration.maxJumps();
    }

    public boolean allowLabels() {
        return allowLabels;
    }

    public void setAllowLabels(boolean allowLabels) {
        this.allowLabels = allowLabels;
    }

    public String tokenRegex(TokenType tokenType) {
        return tokenRegex.get(tokenType);
    }

    public void setTokenRegex(TokenType tokenType, String regex) {
        tokenRegex.put(
                Objects.requireNonNull(tokenType, "tokenType"),
                Objects.requireNonNull(regex, "regex")
        );
    }

    public Map<String, String> conditionMacros() {
        return conditionMacros;
    }

    public List<ConfigInstruction> instructions() {
        return instructions;
    }

    public List<ConfigDevice> externalDevices() {
        return externalDevices;
    }

    public String lexerFactory() {
        return configuration.lexerFactory();
    }

    public String parserFactory() {
        return configuration.parserFactory();
    }

    public String compilerFactory() {
        return configuration.compilerFactory();
    }

    public String tokenFactory() {
        return configuration.tokenFactory();
    }

    public String compiledInstructionFactory() {
        return configuration.compiledInstructionFactory();
    }

    public void clearInstructionSetState() {
        instructions.clear();
        externalDevices.clear();
        conditionMacros.clear();
    }
}
