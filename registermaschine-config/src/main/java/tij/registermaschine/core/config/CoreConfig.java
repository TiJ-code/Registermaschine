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
 * Configuration state owned by one running Registermaschine instance.
 *
 * <p>Mutable instruction-set parsing state, registries, and token patterns are
 * isolated from other runtime instances.</p>
 *
 * @since 2.0.0
 * @author TiJ
 */
public final class CoreConfig {
    /**
     * Default component factory identifier used by the core configuration.
     */
    public static final String DEFAULT_COMPONENT_ID = "core:default";

    /** Prefix used for short names of built-in condition implementations. */
    public static final String CORE_IMPLEMENTATION_PREFIX = "core.";

    /** Package prefix used to resolve built-in condition implementation names. */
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

    /**
     * Creates runtime-local configuration state.
     *
     * @param configuration immutable settings loaded for this runtime
     * @param componentRegistries registries owned by this runtime
     * @param stepHandlerRegistry instruction handler registry owned by this runtime
     */
    public CoreConfig(
            CoreConfiguration configuration,
            ComponentRegistries componentRegistries,
            IStepHandlerRegistry stepHandlerRegistry
    ) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.componentRegistries = Objects.requireNonNull(componentRegistries, "componentRegistries");
        this.stepHandlerRegistry = Objects.requireNonNull(stepHandlerRegistry, "stepHandlerRegistry");
    }

    /** Returns the immutable settings loaded for this runtime. */
    public CoreConfiguration configuration() {
        return configuration;
    }

    /** Returns the component registries owned by this runtime. */
    public ComponentRegistries componentRegistries() {
        return componentRegistries;
    }

    /** Returns this runtime's instruction handler registry. */
    public IStepHandlerRegistry stepHandlerRegistry() {
        return stepHandlerRegistry;
    }

    /** Returns the configured number of machine registers. */
    public int registers() {
        return configuration.registers();
    }

    /** Returns the configured maximum jump count. */
    public int maxJumps() {
        return configuration.maxJumps();
    }

    /** Returns whether labels are enabled for this runtime's instruction set. */
    public boolean allowLabels() {
        return allowLabels;
    }

    /**
     * Sets whether labels are enabled for this runtime's instruction set.
     *
     * @param allowLabels {@code true} to enable labels
     */
    public void setAllowLabels(boolean allowLabels) {
        this.allowLabels = allowLabels;
    }

    /**
     * Returns the token pattern configured for the specified token type.
     *
     * @param tokenType token type to look up
     * @return the configured regular expression, or {@code null} if none exists
     */
    public String tokenRegex(TokenType tokenType) {
        return tokenRegex.get(tokenType);
    }

    /**
     * Overrides a token pattern for this runtime.
     *
     * @param tokenType token type to configure
     * @param regex regular expression used to recognize the token
     */
    public void setTokenRegex(TokenType tokenType, String regex) {
        tokenRegex.put(
                Objects.requireNonNull(tokenType, "tokenType"),
                Objects.requireNonNull(regex, "regex")
        );
    }

    /** Returns this runtime's condition macro definitions. */
    public Map<String, String> conditionMacros() {
        return conditionMacros;
    }

    /** Returns the instructions parsed from this runtime's instruction set. */
    public List<ConfigInstruction> instructions() {
        return instructions;
    }

    /** Returns the external devices parsed for this runtime. */
    public List<ConfigDevice> externalDevices() {
        return externalDevices;
    }

    /** Returns the configured lexer factory ID. */
    public String lexerFactory() {
        return configuration.lexerFactory();
    }

    /** Returns the configured parser factory ID. */
    public String parserFactory() {
        return configuration.parserFactory();
    }

    /** Returns the configured compiler factory ID. */
    public String compilerFactory() {
        return configuration.compilerFactory();
    }

    /** Returns the configured token factory ID. */
    public String tokenFactory() {
        return configuration.tokenFactory();
    }

    /** Returns the configured compiled-instruction factory ID. */
    public String compiledInstructionFactory() {
        return configuration.compiledInstructionFactory();
    }

    /** Clears parsed instructions, devices, and macros before a new parse. */
    public void clearInstructionSetState() {
        instructions.clear();
        externalDevices.clear();
        conditionMacros.clear();
    }
}
