package tij.registermaschine.core;

import tij.registermaschine.api.compilation.lexing.TokenType;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.instructions.IStepHandlerRegistry;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.api.plugin.PluginContext;
import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.compiler.CompilerOptions;
import tij.registermaschine.compiler.ConcreteCompiler;
import tij.registermaschine.compiler.ConcreteLexer;
import tij.registermaschine.compiler.ConcreteParser;
import tij.registermaschine.core.compilation.Pipeline;
import tij.registermaschine.core.config.CoreConfig;
import tij.registermaschine.core.config.CoreConfiguration;
import tij.registermaschine.core.config.CoreConfigurationLoader;
import tij.registermaschine.core.config.InstructionSetConfigurationParser;
import tij.registermaschine.core.registry.FactoryRegistry;
import tij.registermaschine.engine.instructions.ConcreteInstructionSet;
import tij.registermaschine.engine.instructions.ConcreteStepHandlerRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Starts an isolated core runtime from configuration and selected plugins.
 */
public final class CoreStartup {
    private static final ILogger LOGGER = LoggerFactory.getLogger(CoreStartup.class);

    private CoreStartup() {
    }

    public static RegistermaschineInstance start(StartupOptions options) {
        Objects.requireNonNull(options, "options");

        CoreConfigurationLoader.LoadedConfiguration loaded =
                new CoreConfigurationLoader().loadDetailed(options.configFile());
        CoreConfiguration configuration = loaded.configuration();

        options.postConfigParsers().forEach(parser -> parser.parseConfig(loaded.document()));

        Path pluginDirectory = options.pluginDirectoryOverride().orElse(configuration.pluginDirectory());

        try {
            Files.createDirectories(pluginDirectory);
        } catch (java.io.IOException e) {
            throw new ConfigurationParseException(
                    "Cannot create plugin directory: " + pluginDirectory,
                    e
            );
        }

        ComponentRegistries registries = new ComponentRegistries(
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>()
        );

        IStepHandlerRegistry stepHandlers = new ConcreteStepHandlerRegistry();

        CoreConfig coreConfig = new CoreConfig(
                configuration,
                registries,
                stepHandlers
        );

        RuntimeResources resources = new RuntimeResources(registries);

        try {
            registerBuildIns(coreConfig);

            resources.pluginManager().loadSelected(
                    pluginDirectory,
                    options.enabledPluginIds(),
                    new PluginContext(stepHandlers, registries)
            );

            IInstructionSet instructionSet = new ConcreteInstructionSet();

            new InstructionSetConfigurationParser(coreConfig, resources.memoryBus())
                    .parse(options.instructionSetFile(), instructionSet);

            Pipeline pipeline = new Pipeline(
                    registries,
                    new Pipeline.Selection(
                            coreConfig.lexerFactory(),
                            coreConfig.parserFactory(),
                            coreConfig.compilerFactory(),
                            coreConfig.tokenFactory(),
                            coreConfig.compiledInstructionFactory()
                    ),
                    instructionSet
            );

            return new RegistermaschineInstance(
                    configuration,
                    registries,
                    instructionSet,
                    pipeline::compileConfigured,
                    () -> resources.createExecutionContext(coreConfig),
                    resources
            );
        } catch (RuntimeException e) {
            try {
                resources.close();
            } catch (Exception closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        } catch (Exception e) {
            try {
                resources.close();
            } catch (Exception closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw new IllegalStateException("Registermaschine startup failed", e);
        }
    }

    private static void registerBuildIns(CoreConfig config) {
        ComponentRegistries registries = config.componentRegistries();

        registries.lexers().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                () -> new ConcreteLexer(compilerOptions(config))
        );

        registries.parsers().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                ConcreteParser::new
        );

        registries.compilers().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                () -> new ConcreteCompiler(compilerOptions(config))
        );

        registries.instructionSets().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                ConcreteInstructionSet::new
        );

        registries.tokens().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                ConcreteLexer::defaultTokenFactory
        );

        registries.compiledInstructions().register(
                CoreConfig.DEFAULT_COMPONENT_ID,
                ConcreteCompiler::defaultInstructionFactory
        );

        LOGGER.info(
                "Registered built-in components for configuration {}",
                config.configuration().configurationFile()
        );
    }

    private static CompilerOptions compilerOptions(CoreConfig config) {
        return new CompilerOptions(
                config.registers(),
                config.allowLabels(),
                config.tokenRegex(TokenType.REGISTER)
        );
    }
}