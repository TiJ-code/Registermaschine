package tij.registermaschine.core.config.internal.conditions;

import tij.registermaschine.api.conditions.ICondition;
import tij.registermaschine.api.error.ClassInstantiationException;
import tij.registermaschine.api.error.ConditionParseException;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.core.config.CoreConfig;
import tij.registermaschine.core.config.internal.conditions.nodes.AndNode;
import tij.registermaschine.core.config.internal.conditions.nodes.ConditionToken;
import tij.registermaschine.core.config.internal.conditions.nodes.LeafNode;
import tij.registermaschine.core.config.internal.conditions.nodes.MacroNode;
import tij.registermaschine.core.config.internal.conditions.nodes.NotNode;
import tij.registermaschine.core.config.internal.conditions.nodes.OrNode;
import tij.registermaschine.core.config.internal.conditions.nodes.XorNode;
import tij.registermaschine.engine.conditions.AndCondition;
import tij.registermaschine.engine.conditions.NotCondition;
import tij.registermaschine.engine.conditions.OrCondition;
import tij.registermaschine.engine.conditions.XorCondition;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The high-level builder responsible for transforming condition
 * strings into executable {@link ICondition} objects.
 *
 * <p>This class coordinates the full compilation pipeline:</p>
 * <ol>
 *     <li><b>Lexing:</b> Breaking the string into tokens.</li>
 *     <li><b>Parsing:</b> Creating an Abstract Syntax Tree (AST).</li>
 *     <li><b>Assembly:</b> Recursively building real condition objects, resolving macros,
 *                          and instantiating classes via reflection.</li>
 * </ol>
 *
 * @author TiJ
 * @since 1.0.0
 */
public final class ConditionBuilder {
    private static final ILogger LOGGER = LoggerFactory.getLogger(ConditionBuilder.class);

    private final Map<String, String> conditionMacros;

    private ConditionBuilder(Map<String, String> conditionMacros) {
        this.conditionMacros = conditionMacros;
    }

    /**
     * Builds a condition using macros owned by one runtime configuration.
     *
     * @param conditionString condition expression, or {@code null} or empty for no condition
     * @param conditionMacros macro definitions available to this condition
     * @return the parsed condition, or {@code null} when the expression is empty
     * @throws ConditionParseException if the expression is malformed
     * @throws ClassInstantiationException if a condition implementation cannot be instantiated
     * @throws IllegalStateException if a referenced macro is unknown or circular
     */
    public static ICondition build(String conditionString, Map<String, String> conditionMacros)
            throws ConditionParseException, ClassInstantiationException {
        if (conditionString == null || conditionString.isEmpty())
            return null;

        LOGGER.debug("Running conditionString tokenization");
        List<ConditionToken> tokens = ConditionLexer.tokenize(conditionString);
        LOGGER.debug("Finished running conditionString tokenization");

        LOGGER.debug("Running token parsing");
        ConditionNode syntaxTree = ConditionParser.parse(tokens);
        LOGGER.debug("Finished token parsing");

        LOGGER.debug("Building actual condition tree");
        return new ConditionBuilder(conditionMacros).buildCondition(syntaxTree);
    }

    /**
     * Overload for initial recursive call
     *
     * @param node The root AST node
     * @return The built {@link ICondition}
     * @throws ConditionParseException     if the syntax is malformed
     * @throws ClassInstantiationException if a referenced condition class cannot be loaded or instantiated
     */
    private ICondition buildCondition(ConditionNode node)
            throws ConditionParseException, ClassInstantiationException {
        LOGGER.debug("Building condition tree with empty expansionChain");
        return buildCondition(node, new HashSet<>());
    }

    /**
     * Recursively transform AST nodes into functional Condition objects.
     *
     * @param node           The current AST node being processed
     * @param expansionChain A set used to track macro resolutions and prevent infinite loop
     * @return The built {@link ICondition}
     * @throws ConditionParseException     if the syntax is malformed
     * @throws ClassInstantiationException if a referenced condition class cannot be loaded or instantiated
     */
    private ICondition buildCondition(ConditionNode node, Set<String> expansionChain)
            throws ConditionParseException, ClassInstantiationException {
        if (node instanceof MacroNode(String macroName)) {
            LOGGER.debug("Building macro condition");
            String macroValue = conditionMacros.get(macroName);

            if (macroValue == null) {
                throw new IllegalStateException("Unknown condition macro: " + macroName);
            }
            if (expansionChain.contains(macroName)) {
                throw new IllegalStateException("Circular macro dependency detected: " + expansionChain + " -> " + macroName);
            }

            expansionChain.add(macroName);
            LOGGER.debug("Adding macro condition {} to expansion chain to prevent circular dependencies", node);

            LOGGER.debug("Running macroValue tokenization");
            List<ConditionToken> tokens = ConditionLexer.tokenize(macroValue);
            LOGGER.debug("Finished running macroValue tokenization");

            LOGGER.debug("Running macro token parsing");
            ConditionNode macroSyntaxTree = ConditionParser.parse(tokens);
            LOGGER.debug("Finished running macro token parsing");

            LOGGER.debug("Building actual macro condition tree");
            ICondition result = buildCondition(macroSyntaxTree, expansionChain);

            expansionChain.remove(macroName);
            LOGGER.debug("Removing macro condition {} from expansion chain", node);

            return result;
        }

        if (node instanceof LeafNode(String className)) {
            try {
                Class<?> clazz;
                String resolvedName = className.startsWith(CoreConfig.CORE_IMPLEMENTATION_PREFIX)
                        ? CoreConfig.CORE_CLASS_PATH_PREFIX + className : className;
                String legacyPrefix = resolvedName.startsWith("dk.tij.registermaschine.core.conditions.")
                        ? "dk.tij.registermaschine.core.conditions." : "tij.registermaschine.core.conditions.";
                if (resolvedName.startsWith(legacyPrefix)) {
                    String name = resolvedName.substring(legacyPrefix.length());
                    if (Set.of("AndCondition", "EqualsZeroCondition", "LessThanZeroCondition",
                            "NotCondition", "OrCondition", "XorCondition").contains(name))
                        resolvedName = "tij.registermaschine.engine.conditions." + name;
                }
                clazz = Class.forName(resolvedName);
                LOGGER.debug("Loading conditional class {}", clazz);
                return (ICondition) clazz.getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                throw new ClassInstantiationException("Could not instantiate condition: " + className, e);
            }
        }

        if (node instanceof NotNode(ConditionNode inner)) {
            LOGGER.debug("Building unary NOT condition tree");
            return new NotCondition(buildCondition(inner, expansionChain));
        }

        if (node instanceof OrNode(ConditionNode left, ConditionNode right)) {
            LOGGER.debug("Building binary OR condition tree");
            return new OrCondition(
                    buildCondition(left, expansionChain),
                    buildCondition(right, expansionChain)
            );
        }

        if (node instanceof XorNode(ConditionNode left, ConditionNode right)) {
            LOGGER.debug("Building binary XOR condition tree");
            return new XorCondition(
                    buildCondition(left, expansionChain),
                    buildCondition(right, expansionChain)
            );
        }

        if (node instanceof AndNode(ConditionNode left, ConditionNode right)) {
            LOGGER.debug("Building binary AND condition tree");
            return new AndCondition(
                    buildCondition(left, expansionChain),
                    buildCondition(right, expansionChain)
            );
        }

        throw new IllegalStateException("Unknown ConditionNode: " + node);
    }
}
