package tij.registermaschine.test;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tij.registermaschine.api.compilation.compiling.ICompiledOperand;
import tij.registermaschine.api.compilation.compiling.ICompiledProgram;
import tij.registermaschine.api.error.ConfigurationParseException;
import tij.registermaschine.api.error.SyntaxErrorException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.instructions.IStepHandler;
import tij.registermaschine.api.runtime.IExecutionContext;
import tij.registermaschine.core.CoreStartup;
import tij.registermaschine.core.compilation.Pipeline;
import tij.registermaschine.core.config.CoreConfig;
import tij.registermaschine.core.config.CoreConfigParser;
import tij.registermaschine.core.config.CoreConfiguration;
import tij.registermaschine.engine.instructions.ConcreteInstructionSet;
import tij.registermaschine.engine.runtime.Executor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreRuntimeRegressionTest {
    @TempDir
    Path runtimeDirectory;

    @Test
    void loadsExampleConfigurationCompilesAndExecutesExampleInstructionSet()
            throws IOException {
        Path configurationFile = copyExample(
                "/examples/configuration.jxml",
                runtimeDirectory.resolve("configuration.jxml")
        );
        Path instructionSetFile = copyExample(
                "/examples/instruction-set.jxml",
                runtimeDirectory.resolve("instruction-set.jxml")
        );

        CoreConfiguration configuration = CoreConfigParser.load(configurationFile);
        assertEquals(8, configuration.registers());
        assertEquals(255, configuration.maxJumps());
        assertEquals(
                runtimeDirectory.resolve("plugins").normalize(),
                configuration.pluginDirectory()
        );
        assertEquals(
                runtimeDirectory.resolve("logs").normalize(),
                configuration.loggerDirectory()
        );

        CoreConfigParser.setCustomRootPath(runtimeDirectory);
        CoreStartup.init();

        IInstructionSet instructionSet = new ConcreteInstructionSet();
        CoreConfigParser.parseInstructionSet(
                instructionSetFile.getFileName().toString(),
                instructionSet
        );

        assertTrue(instructionSet.contains("LOAD"));
        assertTrue(instructionSet.contains(0));

        ICompiledProgram program = Pipeline.compile("LOAD r0, #42", instructionSet);
        assertEquals(1, program.size());

        IExecutionContext context = CoreConfig.createExecutionContext();
        new Executor(context, instructionSet, program).run();

        assertEquals(42, context.getRegister(0));
        assertTrue(context.isHalted());
        assertNotNull(CoreConfigParser.getInitializedConfiguration());
        assertFalse(instructionSet.getInstructions().isEmpty());
        assertThrows(
                SyntaxErrorException.class,
                () -> Pipeline.compile("UNKNOWN r0, #42", instructionSet)
        );

        copyExample(
                "/examples/invalid-instruction-set.jxml",
                runtimeDirectory.resolve("invalid-instruction-set.jxml")
        );
        assertThrows(
                ConfigurationParseException.class,
                () -> CoreConfigParser.parseInstructionSet(
                        "invalid-instruction-set.jxml",
                        new ConcreteInstructionSet()
                )
        );
    }

    @Test
    void rejectsConfigurationWithInvalidMachineSettings() throws IOException {
        Path invalidConfiguration = copyExample(
                "/examples/invalid-configuration.jxml",
                runtimeDirectory.resolve("invalid-configuration.jxml")
        );

        assertThrows(
                ConfigurationParseException.class,
                () -> CoreConfigParser.load(invalidConfiguration)
        );
    }

    private static Path copyExample(String resourceName, Path destination)
            throws IOException {
        try (InputStream input = CoreRuntimeRegressionTest.class.getResourceAsStream(resourceName)) {
            if (input == null) {
                throw new IOException("Missing test fixture: " + resourceName);
            }
            Files.copy(input, destination);
            return destination;
        }
    }

    public static final class LoadImmediateHandler implements IStepHandler {
        @Override
        public void execute(
                IExecutionContext context,
                ICompiledOperand[] operands,
                int[] inputIndices,
                int outputIndex
        ) {
            int value = getValueFromOperand(context, operands[inputIndices[0]]);
            int destinationRegister = operands[outputIndex].value();
            context.setRegister(destinationRegister, value);
        }
    }
}
