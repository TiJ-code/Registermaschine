package tij.registermaschine.core.config.internal.xml;

import org.w3c.dom.Document;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;
import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

public final class ConfigurationXml {
    private static final ILogger LOGGER = LoggerFactory.getLogger(ConfigurationXml.class);
    private static final String CONFIGURATION_SCHEMA = "/configuration.xsd";

    public static final String DTD_DIRECTORY = "dtd";
    public static final String DTD_INSTRUCTION_SET = DTD_DIRECTORY + "/instruction_file.dtd";

    private ConfigurationXml() {}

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

    public static Document parseWithoutValidation(InputStream input)
            throws IOException, ParserConfigurationException, SAXException {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setValidating(false);
        factory.setIgnoringElementContentWhitespace(true);
        factory.setNamespaceAware(false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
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

        return factory.newDocumentBuilder().parse(input);
    }

    public static void validateWithDtd(Document document) throws Exception {
        TransformerFactory transformerFactory = TransformerFactory.newInstance();
        Transformer transformer = transformerFactory.newTransformer();
        transformer.setOutputProperty(OutputKeys.DOCTYPE_SYSTEM, DTD_INSTRUCTION_SET);
        transformer.setOutputProperty(OutputKeys.METHOD, "xml");

        StringWriter writer = new StringWriter();
        transformer.transform(new DOMSource(document), new StreamResult(writer));

        byte[] xml = writer.toString().getBytes(StandardCharsets.UTF_8);
        parseWithDtd(new ByteArrayInputStream(xml));
    }

    public static Document parseWithDtd(InputStream input) throws Exception {
        LOGGER.trace("Parsing XML with DTD");

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setValidating(true);
        factory.setFeature(
                "http://apache.org/xml/features/validation/dynamic",
                true
        );
        factory.setIgnoringElementContentWhitespace(true);

        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new ErrorHandler() {
            @Override
            public void warning(SAXParseException exception) {}

            @Override
            public void error(SAXParseException exception) throws SAXException {
                throw exception;
            }

            @Override
            public void fatalError(SAXParseException exception) throws SAXException {
                throw exception;
            }
        });

        builder.setEntityResolver((publicId, systemId) -> {
            if (systemId == null) {
                return new InputSource(new StringReader(""));
            }

            String dtdFile = systemId.substring(systemId.lastIndexOf('/') + 1);
            String resource = "/%s/%s".formatted(DTD_DIRECTORY, dtdFile);
            InputStream dtdInput = ConfigurationXml.class.getResourceAsStream(resource);
            if (dtdInput == null) {
                throw new SAXException("Bundled DTD is missing: " + resource);
            }

            return new InputSource(dtdInput);
        });

        Document document = builder.parse(input);
        LOGGER.trace("XML parsing complete for DTD");
        return document;
    }

    public static InputStream getResourceStream(String name) {
        return ConfigurationXml.class.getClassLoader().getResourceAsStream(name);
    }
}
