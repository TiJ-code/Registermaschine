package tij.registermaschine.core.config.internal.migration;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import tij.registermaschine.core.config.internal.XmlConstants;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/**
 * Handles migration of instruction set XML files to the latest version.
 *
 * <p>This class ensures that older instruction set files are updated to
 * conform to the current XML schema expected by the system. If migration
 * is required, it creates a backup of the original file and writes the
 * updated version to disk.</p>
 *
 * <p>Current supported migration:</p>
 * <ul>
 *     <li>Version 1 -> Version 2: converts legacy instruction handler attributes
 *     to chained step elements with proper input/output mapping.</li>
 * </ul>
 *
 * <p>Usage is static; this class cannot be instantiated</p>
 *
 * @since 2.0.0
 * @author TiJ
 */
public final class InstructionSetMigrator {
    /**
     * Maps built-in instruction implementations from version 1 to their
     * version-2 step-handler implementations.
     */
    private static final Map<String, String> CORE_INSTRUCTION_HANDLER_MAPPING = Map.of(
            "dk.tij.registermaschine.instructions.AdditionInstruction", "dk.tij.registermaschine.instructions.AdditionStepHandler",
            "dk.tij.registermaschine.instructions.SubtractionInstruction", "dk.tij.registermaschine.instructions.SubtractionStepHandler",
            "dk.tij.registermaschine.instructions.MultiplicationInstruction", "dk.tij.registermaschine.instructions.MultiplicationStepHandler",
            "dk.tij.registermaschine.instructions.DivisionInstruction", "dk.tij.registermaschine.instructions.DivisionStepHandler",
            "dk.tij.registermaschine.instructions.HaltInstruction", "dk.tij.registermaschine.instructions.HaltStepHandler",
            "dk.tij.registermaschine.instructions.InputInstruction", "dk.tij.registermaschine.instructions.InputStepHandler",
            "dk.tij.registermaschine.instructions.OutputInstruction", "dk.tij.registermaschine.instructions.OutputStepHandler",
            "dk.tij.registermaschine.instructions.JumpInstruction", "dk.tij.registermaschine.instructions.JumpStepHandler",
            "dk.tij.registermaschine.instructions.MoveInstruction", "dk.tij.registermaschine.instructions.MoveStepHandler"
    );

    /**
     * Private constructor to prevent instantiation.
     */
    private InstructionSetMigrator() {}

    /**
     * Migrates an older instruction-set document to the current version when
     * necessary.
     *
     * @param doc the DOM document
     * @return {@code true} if the document was migrated; {@code false} if it
     *         already uses the current or a newer version
     * @throws NumberFormatException if the version attribute is not an integer
     */
    public static boolean migrateIfNeeded(Document doc) {
        Element root = doc.getDocumentElement();

        if (root.hasAttribute(XmlConstants.ATTRIBUTE_INSTRUCTION_SET_VERSION)) {
            int instrSetVersion = Integer.parseInt(root.getAttribute(XmlConstants.ATTRIBUTE_INSTRUCTION_SET_VERSION));
            if (instrSetVersion >= XmlConstants.VERSION_INSTRUCTION_SET)
                return false;
        }

        migrateV1toV2(doc, root);

        return true;
    }

    /**
     * Stores a successfully validated migrated document, keeping the original
     * file as a {@code .old} backup.
     *
     * @param doc the migrated instruction-set document
     * @param path the path of the original instruction-set file
     * @throws RuntimeException if the original file cannot be backed up or the
     *         migrated document cannot be written
     */
    public static void storeMigratedDocument(Document doc, Path path) {
        backupOldFile(path);
        writeDocument(doc, path);
    }

    /**
     * Creates a backup of the given file with the {@code .old} extension.
     *
     * @param path the path of the file to back up
     * @throws RuntimeException if the file cannot be copied
     */
    private static void backupOldFile(Path path) {
        try {
            Files.copy(path, Path.of(path + ".old"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Writes the DOM document to the specified file path using pretty printing.
     *
     * @param doc the DOM document to write
     * @param path the file path to write to
     * @throws RuntimeException if the document cannot be transformed or written
     */
    private static void writeDocument(Document doc, Path path) {
        try {
            TransformerFactory factory = TransformerFactory.newInstance();
            Transformer transformer = factory.newTransformer();

            transformer.setOutputProperty(OutputKeys.INDENT, "yes");
            transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4");

            try (OutputStream os = Files.newOutputStream(path)) {
                transformer.transform(
                        new DOMSource(doc),
                        new StreamResult(os)
                );
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to write migrated instruction set", e);
        }
    }

    /**
     * Migrates an instruction set from version 1 to version 2.
     *
     * <p>This migration replaces legacy instruction handler attributes with
     * chained step elements, generates operand names based on their concept,
     * and maps core instructions to their corresponding step handlers.</p>
     *
     * @param doc the DOM document
     * @param root the root element of the instruction set
     */
    private static void migrateV1toV2(Document doc, Element root) {
        NodeList instructions = root.getElementsByTagName(XmlConstants.TAG_INSTRUCTION);

        for (int i = 0; i < instructions.getLength(); i++) {
            Element instruction = (Element) instructions.item(i);

            String handler = instruction.getAttribute(XmlConstants.ATTRIBUTE_INSTRUCTION_HANDLER);

            if (CORE_INSTRUCTION_HANDLER_MAPPING.containsKey(handler)) {
                handler = CORE_INSTRUCTION_HANDLER_MAPPING.get(handler);
            }

            String condition = instruction.getAttribute(XmlConstants.ATTRIBUTE_INSTRUCTION_CONDITION);

            instruction.removeAttribute(XmlConstants.ATTRIBUTE_INSTRUCTION_HANDLER);

            Element chain = doc.createElement(XmlConstants.TAG_CHAIN);
            Element step = doc.createElement(XmlConstants.TAG_STEP);

            if (!handler.isEmpty())
                step.setAttribute(XmlConstants.ATTRIBUTE_STEP_HANDLER, handler);
            if (!condition.isEmpty())
                step.setAttribute(XmlConstants.ATTRIBUTE_STEP_CONDITION, condition);

            NodeList operands = instruction.getElementsByTagName(XmlConstants.TAG_OPERAND);

            int operandCounter = 1;
            String resultName = null;

            for (int j = 0; j < operands.getLength(); j++) {
                Node operandNode = operands.item(j);

                if (!(operandNode instanceof Element operand))
                    continue;

                if (!operand.getTagName().equals(XmlConstants.TAG_OPERAND))
                    continue;

                String concept = operand.getAttribute(XmlConstants.ATTRIBUTE_OPERAND_CONCEPT);

                String name;
                switch (concept) {
                    case XmlConstants.VALUE_CONCEPT_RESULT -> {
                        name = XmlConstants.VALUE_CONCEPT_RESULT;
                        resultName = name;
                    }
                    case XmlConstants.VALUE_CONCEPT_TARGET -> name = XmlConstants.VALUE_CONCEPT_TARGET;
                    case XmlConstants.VALUE_CONCEPT_OPERAND -> name = XmlConstants.VALUE_CONCEPT_OPERAND + operandCounter++;
                    default -> name = "arg" + operandCounter++;
                }

                operand.setAttribute(XmlConstants.ATTRIBUTE_OPERAND_NAME, name);
                System.out.println("generated name: " + name);

                if (concept.equals(XmlConstants.VALUE_CONCEPT_OPERAND) || concept.equals(XmlConstants.VALUE_CONCEPT_TARGET)) {
                    Element in = doc.createElement(XmlConstants.TAG_IN);
                    in.setAttribute(XmlConstants.ATTRIBUTE_IN_REF, name);
                    step.appendChild(in);
                }
            }

            Element out = doc.createElement(XmlConstants.TAG_OUT);

            if (resultName != null) {
                out.setAttribute(XmlConstants.ATTRIBUTE_OUT_TO, resultName);
            }

            step.appendChild(out);

            chain.appendChild(step);
            instruction.appendChild(chain);
        }

        root.setAttribute(
                XmlConstants.ATTRIBUTE_INSTRUCTION_SET_VERSION,
                "2"
        );
    }
}
