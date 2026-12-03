package tij.registermaschine.core.compilation;

import tij.registermaschine.api.compilation.ICompiler;
import tij.registermaschine.api.compilation.ILexer;
import tij.registermaschine.api.compilation.IParser;
import tij.registermaschine.api.compilation.compiling.ICompiledInstructionFactoryAware;
import tij.registermaschine.api.compilation.compiling.ICompiledProgram;
import tij.registermaschine.api.compilation.lexing.IToken;
import tij.registermaschine.api.compilation.lexing.ITokenFactoryAware;
import tij.registermaschine.api.compilation.parsing.ISyntaxTree;
import tij.registermaschine.api.error.DefectPipelineException;
import tij.registermaschine.api.error.SyntaxErrorException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.api.registry.IFactoryRegistry;
import tij.registermaschine.core.Components;

import java.util.List;
import java.util.Objects;

/**
 * Compiles source code through lexer, parser and compiler factories in component registries.
 * Each pipeline uses its own registries and instruction set.
 * Stage factories should create fresh instances, since factory-aware stages are configured
 * for each compilation and may otherwise be shared concurrently.
 *
 * @author TiJ
 * @since 2.0.0
 */
public final class Pipeline {
    /**
     * Logger for pipeline stage execution and component creation.
     */
    private static final ILogger LOGGER = LoggerFactory.getLogger(Pipeline.class);

    private final ComponentRegistries registries;
    private final Selection selection;
    private final IInstructionSet instructionSet;

    /**
     * Creates an isolated pipeline for one runtime instance.
     *
     * @param registries runtime-owned component registries
     * @param selection factory IDs selected for compilation
     * @param instructionSet parsed instruction set used by this pipeline
     * @throws NullPointerException if any argument is {@code null}
     */
    public Pipeline(
            ComponentRegistries registries,
            Selection selection,
            IInstructionSet instructionSet
    ) {
        this.registries = Objects.requireNonNull(registries, "registries");
        this.selection = Objects.requireNonNull(selection, "selection");
        this.instructionSet = Objects.requireNonNull(instructionSet, "instructionSet");
    }

    /**
     * Compiles source using this pipeline's instance-owned registries and instruction set.
     *
     * @param sourceCode source code to compile
     * @return the compiled program
     * @throws SyntaxErrorException if the source cannot be parsed
     * @throws DefectPipelineException if a selected component cannot be created
     */
    public ICompiledProgram compileConfigured(String sourceCode)
            throws SyntaxErrorException, DefectPipelineException {
        return tokenize(sourceCode).parse().compile();
    }

    /**
     * Tokenizes source code with this pipeline's selected components.
     *
     * @param sourceCode source code to tokenize
     * @return a token stage that retains this pipeline's runtime dependencies
     * @throws DefectPipelineException if a selected lexer or token factory cannot be created
     */
    public TokenStage tokenize(String sourceCode) {
        return tokenize(sourceCode, instructionSet, selection, registries);
    }

    private static TokenStage tokenize(
            String sourceCode,
            IInstructionSet set,
            Selection selection,
            ComponentRegistries registries
    ) {
        Objects.requireNonNull(set, "InstructionSet cannot be null");
        Objects.requireNonNull(selection, "Selection cannot be null");
        Objects.requireNonNull(registries, "registries");

        LOGGER.debug("Tokenizing source with lexer: {}", selection.lexer());
        ILexer lexer = create(registries.lexers(), selection.lexer());
        if (lexer instanceof ITokenFactoryAware aware) {
            aware.setTokenFactory(create(registries.tokens(), selection.tokenFactory()));
        } else if (!Components.DEFAULT.equals(selection.tokenFactory())) {
            throw new DefectPipelineException(
                    "Selected lexer does not support a custom token factory: " + selection.lexer(), null);
        }
        return new TokenStage(lexer.tokenize(sourceCode, set), set, selection, registries);
    }

    /**
     * Creates a pipeline component from its registry, wrapping factory failures.
     *
     * @param registry registry containing the component factory
     * @param id       factory ID
     * @param <T>      component type
     * @return the component created by the factory
     * @throws DefectPipelineException if the registry or factory fails to create the component
     */
    private static <T> T create(IFactoryRegistry<T> registry, String id) {
        try {
            LOGGER.trace("Creating pipeline component: {}", id);
            return registry.create(id);
        } catch (RuntimeException e) {
            LOGGER.error("Failed to create pipeline component: {}", id, e);
            throw new DefectPipelineException("Failed to create pipeline component: " + id, e);
        }
    }

    /**
     * Registry IDs for the stages of a compilation.
     *
     * @param lexer                      lexer factory ID
     * @param parser                     parser factory ID
     * @param compiler                   compiler factory ID
     * @param tokenFactory               token factory ID
     * @param compiledInstructionFactory compiled instruction factory ID
     * @author TiJ
     * @since 2.0.0
     */
    public record Selection(
            String lexer,
            String parser,
            String compiler,
            String tokenFactory,
            String compiledInstructionFactory
    ) {
        /**
         * @throws NullPointerException if any ID is null
         */
        public Selection {
            Objects.requireNonNull(lexer, "lexer");
            Objects.requireNonNull(parser, "parser");
            Objects.requireNonNull(compiler, "compiler");
            Objects.requireNonNull(tokenFactory, "tokenFactory");
            Objects.requireNonNull(compiledInstructionFactory, "compiledInstructionFactory");
        }

        /**
         * Uses the same ID for all stage and product factories.
         *
         * @param globalId ID to use for every registry
         */
        public Selection(String globalId) {
            this(globalId, globalId, globalId, globalId, globalId);
        }

        /**
         * Selects stage factories while using default product factories.
         *
         * @param lexer    lexer factory ID
         * @param parser   parser factory ID
         * @param compiler compiler factory ID
         */
        public Selection(String lexer, String parser, String compiler) {
            this(lexer, parser, compiler, Components.DEFAULT, Components.DEFAULT);
        }
    }

    /**
     * Tokenization result and context for parsing.
     *
     * @param tokens    tokens produced by the lexer
     * @param set       instruction set used for compilation
     * @param selection factory IDs for the stages
     */
    public record TokenStage(
            List<IToken> tokens,
            IInstructionSet set,
            Selection selection,
            ComponentRegistries registries
    ) {
        /**
         * Parses the tokens with the selected parser.
         *
         * @return the parse stage
         * @throws SyntaxErrorException    if parsing fails
         * @throws DefectPipelineException if the parser cannot be created
         */
        public ParseStage parse() throws SyntaxErrorException {
            LOGGER.debug("Parsing tokens with parser: {}", selection.parser());
            IParser parser = create(registries.parsers(), selection.parser());
            return new ParseStage(parser.parse(tokens), set, selection, registries);
        }
    }

    /**
     * Parsing result and context for compilation.
     *
     * @param syntaxTree syntax tree produced by the parser
     * @param set        instruction set used for compilation
     * @param selection  factory IDs for the stages
     */
    public record ParseStage(
            ISyntaxTree syntaxTree,
            IInstructionSet set,
            Selection selection,
            ComponentRegistries registries
    ) {
        /**
         * Compiles the syntax tree with the selected compiler.
         *
         * @return the compiled program
         * @throws DefectPipelineException if the compiler or instruction factory cannot be created,
         *                                 or the compiler does not support the selected instruction factory
         */
        public ICompiledProgram compile() {
            LOGGER.debug("Compiling syntax tree with compiler: {}", selection.compiler());
            ICompiler compiler = create(registries.compilers(), selection.compiler());
            if (compiler instanceof ICompiledInstructionFactoryAware aware) {
                aware.setCompiledInstructionFactory(
                        create(
                                registries.compiledInstructions(),
                                selection.compiledInstructionFactory()
                        )
                );
            } else if (!Components.DEFAULT.equals(selection.compiledInstructionFactory())) {
                throw new DefectPipelineException(
                        "Selected compiler does not support a custom instruction factory: " + selection.compiler(), null);
            }
            return compiler.compile(syntaxTree, set);
        }
    }
}
