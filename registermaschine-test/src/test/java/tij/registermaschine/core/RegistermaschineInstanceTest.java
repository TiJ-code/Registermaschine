package tij.registermaschine.core;

import org.junit.jupiter.api.Test;
import tij.registermaschine.api.compilation.compiling.ICompiledInstruction;
import tij.registermaschine.api.compilation.compiling.ICompiledProgram;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.api.runtime.IExecutionContext;
import tij.registermaschine.core.config.CoreConfiguration;
import tij.registermaschine.core.registry.FactoryRegistry;
import tij.registermaschine.engine.instructions.ConcreteInstructionSet;
import tij.registermaschine.engine.memory.MemoryBus;
import tij.registermaschine.engine.runtime.ConcreteExecutionContext;

import java.nio.file.Path;
import java.util.AbstractList;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistermaschineInstanceTest {
    @Test
    void exposesItsConfiguredServicesAndDelegatesCompilation() {
        var configuration = configuration();
        var registries = registries();
        IInstructionSet instructionSet = new ConcreteInstructionSet();
        var program = new EmptyCompiledProgram();
        var compiledSource = new String[1];

        var instance = new RegistermaschineInstance(
                configuration,
                registries,
                instructionSet,
                source -> {
                    compiledSource[0] = source;
                    return program;
                },
                () -> new ConcreteExecutionContext(4, () -> 20, new MemoryBus()),
                () -> {}
        );

        assertSame(configuration, instance.configuration());
        assertSame(registries, instance.componentRegistries());
        assertSame(instructionSet, instance.instructionSet());
        assertSame(program, instance.compile("INC r0"));
        assertEquals("INC r0", compiledSource[0]);
        assertFalse(instance.isClosed());

        instance.close();
    }

    @Test
    void createsIndependentExecutionContextsForTheInstance() {
        var instance = new RegistermaschineInstance(
                configuration(),
                registries(),
                new ConcreteInstructionSet(),
                _ -> new EmptyCompiledProgram(),
                () -> new ConcreteExecutionContext(2, () -> 10, new MemoryBus()),
                () -> {}
        );

        IExecutionContext first = instance.createExecutionContext();
        IExecutionContext second = instance.createExecutionContext();

        assertNotSame(first, second);
        first.setRegister(0, 42);
        assertEquals(42, first.getRegister(0));
        assertEquals(0, second.getRegister(0));

        instance.close();
    }

    @Test
    void closesOwnedResourcesOnceAndRejectsRuntimeOperationsAfterClose() {
        var closeCount = new AtomicInteger();
        var instance = new RegistermaschineInstance(
                configuration(),
                registries(),
                new ConcreteInstructionSet(),
                _ -> new EmptyCompiledProgram(),
                () -> new ConcreteExecutionContext(2, () -> 10, new MemoryBus()),
                closeCount::incrementAndGet
        );

        instance.close();
        instance.close();

        assertTrue(instance.isClosed());
        assertEquals(1, closeCount.get());
        assertThrows(IllegalStateException.class, instance::componentRegistries);
        assertThrows(IllegalStateException.class, instance::instructionSet);
        assertThrows(IllegalStateException.class, instance::createExecutionContext);
        assertThrows(IllegalStateException.class, () -> instance.compile("INC r0"));
    }

    @Test
    void closeWaitsForAnInFlightCompilationBeforeClosingResources() throws Exception {
        var compileEntered = new CountDownLatch(1);
        var allowCompileToFinish = new CountDownLatch(1);
        var closeCount = new AtomicInteger();
        var instance = new RegistermaschineInstance(
                configuration(),
                registries(),
                new ConcreteInstructionSet(),
                _ -> {
                    compileEntered.countDown();
                    try {
                        if (!allowCompileToFinish.await(5, TimeUnit.SECONDS)) {
                            throw new AssertionError("Compilation was not released");
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError("Compilation was interrupted", e);
                    }
                    return new EmptyCompiledProgram();
                },
                () -> new ConcreteExecutionContext(2, () -> 10, new MemoryBus()),
                closeCount::incrementAndGet
        );

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ICompiledProgram> compile = executor.submit(
                    () -> instance.compile("INC r0"));
            assertTrue(compileEntered.await(2, TimeUnit.SECONDS));

            CountDownLatch closeStarted = new CountDownLatch(1);
            Future<?> close = executor.submit(() -> {
                closeStarted.countDown();
                instance.close();
            });

            assertTrue(closeStarted.await(2, TimeUnit.SECONDS));
            assertFalse(close.isDone());
            assertEquals(0, closeCount.get());

            allowCompileToFinish.countDown();
            assertTrue(compile.get(2, TimeUnit.SECONDS) instanceof EmptyCompiledProgram);
            close.get(2, TimeUnit.SECONDS);
            assertEquals(1, closeCount.get());
            assertTrue(instance.isClosed());
        } finally {
            allowCompileToFinish.countDown();
            executor.shutdownNow();
        }
    }

    private static CoreConfiguration configuration() {
        return new CoreConfiguration(
                Path.of("configuration.jxml"),
                8,
                255,
                Path.of("plugins"),
                Path.of("logs"),
                "core:default",
                "core:default",
                "core:default",
                "core:default",
                "core:default",
                Map.of()
        );
    }

    private static ComponentRegistries registries() {
        return new ComponentRegistries(
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>(),
                new FactoryRegistry<>()
        );
    }

    private static final class EmptyCompiledProgram
            extends AbstractList<ICompiledInstruction>
            implements ICompiledProgram {
        @Override
        public ICompiledInstruction get(int index) {
            throw new IndexOutOfBoundsException(index);
        }

        @Override
        public int size() {
            return 0;
        }
    }
}
