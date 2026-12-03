package tij.registermaschine.core.config.internal.parsers;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import tij.registermaschine.api.config.IConfigParser;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.core.config.CoreConfig;
import tij.registermaschine.core.config.internal.XmlConstants;
import tij.registermaschine.core.config.internal.conditions.ConditionBuilder;

import java.util.Objects;

/**
 * Parses macro definitions for logical conditions from the configuration XML.
 *
 * <p>The parser looks for {@code <conditionMacro>} tags and populates its runtime's
 * {@link CoreConfig#conditionMacros()} map. These macros can later be referenced
 * in the {@link ConditionBuilder}
 * using the {@code @} symbol.</p>
 *
 * @since 1.0.0
 * @author TiJ
 */
public final class ConditionMacroParser implements IConfigParser {
    private static final ILogger log = LoggerFactory.getLogger(ConditionMacroParser.class);
    private final CoreConfig coreConfig;

    /** Creates a parser that writes macros into the supplied runtime state. */
    public ConditionMacroParser(CoreConfig coreConfig) {
        this.coreConfig = Objects.requireNonNull(coreConfig, "coreConfig");
    }

    /**
     * Extracts name-value pairs from macro elements in the XML document.
     *
     * @param xmlDocument the parsed DOM element of the configuration file.
     */
    @Override
    public void parseConfig(Document xmlDocument) {
        log.info("Started parsing condition macros");

        NodeList macroNodes = xmlDocument.getElementsByTagName("conditionMacro");

        for (int i = 0; i < macroNodes.getLength(); i++) {
            Element macroElem = (Element) macroNodes.item(i);

            String name = macroElem.getAttribute(XmlConstants.ATTRIBUTE_CONDITION_MACRO_NAME);
            String value = macroElem.getAttribute(XmlConstants.ATTRIBUTE_CONDITION_MACRO_VALUE);

            if (!name.isEmpty() && !value.isEmpty()) {
                log.info("Parsing macro @{} with value {}", name, value);
                coreConfig.conditionMacros().put(name, value);
            }
        }
    }
}
