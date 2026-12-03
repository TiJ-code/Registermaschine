package tij.registermaschine.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tij.registermaschine.api.instructions.IStepHandlerRegistry;
import tij.registermaschine.api.plugin.PluginContext;
import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.api.runtime.IExecutionContext;
import tij.registermaschine.api.runtime.IExecutionContextListener;
import tij.registermaschine.core.registry.FactoryRegistry;
import tij.registermaschine.engine.instructions.ConcreteStepHandlerRegistry;
import tij.registermaschine.engine.memory.MemoryBus;
import tij.registermaschine.engine.runtime.ConcreteExecutionContext;
import tij.registermaschine.engine.runtime.Executor;
import tij.registermaschine.pluginloader.InstancePluginManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreStartupInstanceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void startsIndependentRuntimesFromExplicitOptions() throws Exception {
        Path firstDirectory = createRuntimeDirectory("first");
        Path secondDirectory = createRuntimeDirectory("second");

        RegistermaschineInstance first = CoreStartup.start(options(firstDirectory));
        RegistermaschineInstance second = CoreStartup.start(options(secondDirectory));
        try {
            assertNotSame(first.componentRegistries(), second.componentRegistries());
            assertNotSame(first.instructionSet(), second.instructionSet());

            var firstProgram = first.compile("LOAD r0, #42");
            var firstContext = first.createExecutionContext();
            new Executor(firstContext, first.instructionSet(), firstProgram).run();
            assertEquals(42, firstContext.getRegister(0));

            var secondProgram = second.compile("LOAD r0, #7");
            var secondContext = second.createExecutionContext();
            new Executor(secondContext, second.instructionSet(), secondProgram).run();
            assertEquals(7, secondContext.getRegister(0));

            first.close();
            assertThrows(IllegalStateException.class, () -> first.compile("LOAD r0, #1"));
            assertTrue(second.compile("LOAD r0, #9").size() == 1);
        } finally {
            first.close();
            second.close();
        }
    }

    @Test
    void discoversPluginMetadataWithoutLoadingPluginClasses() throws Exception {
        Path pluginDirectory = Files.createDirectories(temporaryDirectory.resolve("plugins"));
        Path jarPath = pluginDirectory.resolve("descriptor-only.jar");
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(jarPath))) {
            jar.putNextEntry(new JarEntry("plugin.xml"));
            jar.write("""
                    <?xml version="1.0" encoding="UTF-8"?>
                    <plugin version="1">
                        <name>Descriptor Only</name>
                        <version>1.0</version>
                        <main>missing.plugin.EntryPoint</main>
                    </plugin>
                    """.getBytes(StandardCharsets.UTF_8));
            jar.closeEntry();
        }

        InstancePluginManager manager = new InstancePluginManager();
        try {
            var descriptors = manager.discover(pluginDirectory);
            assertEquals(1, descriptors.size());
            assertEquals("descriptor-only.jar", descriptors.getFirst().id());
            assertEquals("missing.plugin.EntryPoint", descriptors.getFirst().config().main());

            manager.loadSelected(pluginDirectory, Set.of(), pluginContext());
        } finally {
            manager.close();
        }
    }

    @Test
    void executionListenersBelongToTheirOwnContext() {
        IExecutionContext first = new ConcreteExecutionContext(1, () -> 1, new MemoryBus());
        IExecutionContext second = new ConcreteExecutionContext(1, () -> 1, new MemoryBus());
        AtomicInteger registerChanges = new AtomicInteger();
        first.addListener(new CountingListener(registerChanges));

        second.setRegister(0, 10);
        assertEquals(0, registerChanges.get());
        first.setRegister(0, 20);
        assertEquals(1, registerChanges.get());
    }

    private Path createRuntimeDirectory(String name) throws IOException {
        Path directory = Files.createDirectories(temporaryDirectory.resolve(name));
        copyFixture("/examples/configuration.jxml", directory.resolve("configuration.jxml"));
        copyFixture("/examples/instruction-set.jxml", directory.resolve("instruction-set.jxml"));
        Files.createDirectories(directory.resolve("plugins"));
        return directory;
    }

    private static StartupOptions options(Path directory) {
        return StartupOptions.builder()
                .configFile(directory.resolve("configuration.jxml"))
                .instructionSetFile(directory.resolve("instruction-set.jxml"))
                .enabledPluginIds(Set.of())
                .build();
    }

    private static PluginContext pluginContext() {
        IStepHandlerRegistry handlers = new ConcreteStepHandlerRegistry();
        ComponentRegistries registries = new ComponentRegistries(
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>()
        );
        return new PluginContext(handlers, registries);
    }

    private static void copyFixture(String resource, Path destination) throws IOException {
        try (var input = CoreStartupInstanceTest.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Missing test fixture: " + resource);
            }
            Files.copy(input, destination);
        }
    }

    private static final class CountingListener implements IExecutionContextListener {
        private final AtomicInteger registerChanges;

        private CountingListener(AtomicInteger registerChanges) {
            this.registerChanges = registerChanges;
        }

        @Override
        public void setContext(IExecutionContext context) {
        }

        @Override
        public void onExecutionStarted() {
        }

        @Override
        public void onExecutionStopped() {
        }

        @Override
        public void onRegisterChanged(int index, int newValue) {
            registerChanges.incrementAndGet();
        }

        @Override
        public void onFlagChanged(boolean negative, boolean zero, boolean overflow) {
        }

        @Override
        public void onExitCodeChanged(byte newValue) {
        }

        @Override
        public void onProgrammeCounterChanged(int newPc) {
        }

        @Override
        public void onMaxJumpsReached() {
        }

        @Override
        public void onOutput(int value) {
        }

        @Override
        public void onMemoryWrite(long address, byte value) {
        }
    }
}
