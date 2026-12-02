package tij.registermaschine.core.config.internal.xml;

import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import javax.xml.validation.Validator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * XML parsing and validation utilities for core configuration resources.
 *
 * <p>Core configuration documents are validated against the bundled XSD.
 * Instruction-set documents, including the bundled condition macros, are
 * validated against the bundled instruction-set XSD. Documents parsed before
 * validation do not load external DTDs or entities.</p>
 *
 * @since 2.0.0
 * @author TiJ
 */
public final class ConfigurationXml {
    /**
     * Classpath location of the core configuration schema.
     */
    private static final String CONFIGURATION_SCHEMA = "/configuration.xsd";

    /**
     * Classpath location of the instruction-set schema.
     */
    private static final String INSTRUCTION_SET_SCHEMA = "/instruction_file.xsd";

    private ConfigurationXml() {}

    /**
     * Parses and validates a core configuration file against the bundled XSD.
     *
     * @param configurationFile path to the configuration file
     * @return parsed XML document
     * @throws Exception if the schema is missing, parsing fails, or validation fails
     */
    public static Document parseConfiguration(Path configurationFile) throws Exception {
        Schema schema;
        try (InputStream schemaInput = ConfigurationXml.class.getResourceAsStream(CONFIGURATION_SCHEMA)) {
            if (schemaInput == null) {
                throw new IOException(
                        "Bundled configuration schema is missing: " + CONFIGURATION_SCHEMA
                );
            }

            SchemaFactory schemaFactory =
                    SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            schemaFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            schema = schemaFactory.newSchema(new StreamSource(schemaInput));
        }

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setSchema(schema);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature(
                "http://apache.org/xml/features/disallow-doctype-decl",
                true
        );
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new DefaultHandler() {
            @Override
            public void error(SAXParseException exception) throws SAXException {
                throw exception;
            }

            @Override
            public void fatalError(SAXParseException exception) throws SAXException {
                throw exception;
            }
        });

        return builder.parse(configurationFile.toFile());
    }

    /**
     * Parses XML from a stream without schema or DTD validation.
     *
     * @param input XML input stream
     * @return parsed XML document
     * @throws IOException if reading fails
     * @throws ParserConfigurationException if a secure parser cannot be configured
     * @throws SAXException if the XML is malformed
     */
    public static Document parseWithoutValidation(InputStream input)
            throws IOException, ParserConfigurationException, SAXException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setValidating(false);
        factory.setIgnoringElementContentWhitespace(true);
        factory.setNamespaceAware(false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature(
                "http://apache.org/xml/features/nonvalidating/load-external-dtd",
                false
        );
        factory.setFeature(
                "http://xml.org/sax/features/external-general-entities",
                false
        );
        factory.setFeature(
                "http://xml.org/sax/features/external-parameter-entities",
                false
        );
        factory.setFeature(
                "http://apache.org/xml/features/validation/dynamic",
                false
        );
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        return factory.newDocumentBuilder().parse(input);
    }

    /**
     * Validates an instruction-set document against the bundled XSD.
     *
     * <p>The document must already have been migrated to the current
     * instruction-set version. Any DOCTYPE in the document is not used for
     * validation, and external DTD and schema access are disabled.</p>
     *
     * @param document the instruction-set document to validate
     * @throws IOException if the bundled schema is missing
     * @throws SAXException if the schema cannot be loaded or the document is invalid
     */
    public static void validateInstructionSet(Document document) throws IOException, SAXException {
        Schema schema;

        try (InputStream schemaInput =
                     ConfigurationXml.class.getResourceAsStream(INSTRUCTION_SET_SCHEMA)) {
            if (schemaInput == null) {
                throw new IOException("Bundled instruction-set schema is missing: " + INSTRUCTION_SET_SCHEMA);
            }

            SchemaFactory schemaFactory = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI);
            schemaFactory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            schemaFactory.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

            schema = schemaFactory.newSchema(new StreamSource(schemaInput));
        }

        Validator validator = schema.newValidator();
        validator.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        validator.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        validator.setErrorHandler(new ErrorHandler() {
            @Override
            public void warning(SAXParseException e) throws SAXException {}

            @Override
            public void error(SAXParseException e) throws SAXException {
                throw e;
            }

            @Override
            public void fatalError(SAXParseException e) throws SAXException {
                throw e;
            }
        });

        validator.validate(new DOMSource(document));
    }

    /**
     * Opens a bundled configuration resource.
     *
     * @param name resource name relative to the classpath root
     * @return resource stream, or {@code null} if the resource is missing
     */
    public static InputStream getResourceStream(String name) {
        return ConfigurationXml.class.getClassLoader().getResourceAsStream(name);
    }
}
