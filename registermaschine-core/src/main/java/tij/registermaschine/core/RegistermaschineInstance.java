package tij.registermaschine.core;

import tij.registermaschine.api.compilation.compiling.ICompiledProgram;
import tij.registermaschine.api.error.DefectPipelineException;
import tij.registermaschine.api.error.SyntaxErrorException;
import tij.registermaschine.api.instructions.IInstructionSet;
import tij.registermaschine.api.registry.ComponentRegistries;
import tij.registermaschine.api.runtime.IExecutionContext;
import tij.registermaschine.core.config.CoreConfiguration;

import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * A running, independently configured Registermaschine runtime.
 *
 * <p>The instance owns its configuration, component registries, instruction set,
 * compilation pipeline, execution-context factory, plugins, and memory bus. Close
 * it when finished to disable plugins and release those resources.</p>
 *
 * @since 2.0.0
 */
public class RegistermaschineInstance implements AutoCloseable {
    private final CoreConfiguration configuration;
    private ComponentRegistries componentRegistries;
    private IInstructionSet instructionSet;
    private SourceCompiler compiler;
    private Supplier<? extends IExecutionContext> executionContextFactory;
    private AutoCloseable ownedResources;

    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile boolean closed;

    /**
     * Creates a runtime wrapper around its initialized services and resources.
     *
     * @param configuration immutable settings loaded for this runtime
     * @param componentRegistries runtime-owned component registries
     * @param instructionSet parsed instruction set
     * @param compiler source compiler using this runtime's pipeline
     * @param executionContextFactory factory for runtime-bound contexts
     * @param ownedResources resources released when this instance closes
     */
    RegistermaschineInstance(
            CoreConfiguration configuration,
            ComponentRegistries componentRegistries,
            IInstructionSet instructionSet,
            SourceCompiler compiler,
            Supplier<? extends IExecutionContext> executionContextFactory,
            AutoCloseable ownedResources
    ) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.componentRegistries = Objects.requireNonNull(componentRegistries, "componentRegistries");
        this.instructionSet = Objects.requireNonNull(instructionSet, "instructionSet");
        this.compiler = Objects.requireNonNull(compiler, "compiler");
        this.executionContextFactory = Objects.requireNonNull(executionContextFactory, "executionContextFactory");
        this.ownedResources = Objects.requireNonNull(ownedResources, "ownedResources");
    }

    /** Returns the immutable configuration loaded for this runtime. */
    public CoreConfiguration configuration() {
        return configuration;
    }

    /**
     * Returns this runtime's component registries.
     *
     * @throws IllegalStateException if this instance is closed
     */
    public ComponentRegistries componentRegistries() {
        ReentrantReadWriteLock.ReadLock lock = lifecycleLock.readLock();
        lock.lock();
        try {
            ensureOpen();
            return componentRegistries;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Returns this runtime's parsed instruction set.
     *
     * @throws IllegalStateException if this instance is closed
     */
    public IInstructionSet instructionSet() {
        ReentrantReadWriteLock.ReadLock lock = lifecycleLock.readLock();
        lock.lock();
        try {
            ensureOpen();
            return instructionSet;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Compiles source using this runtime's configured pipeline.
     *
     * @param source source text to compile
     * @return the compiled program
     * @throws NullPointerException if {@code source} is {@code null}
     * @throws IllegalStateException if this instance is closed
     * @throws SyntaxErrorException if the source cannot be parsed
     * @throws DefectPipelineException if a compilation component cannot be created
     */
    public ICompiledProgram compile(String source) {
        Objects.requireNonNull(source, "source");

        ReentrantReadWriteLock.ReadLock lock = lifecycleLock.readLock();
        lock.lock();
        try {
            ensureOpen();
            return compiler.compile(source);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Creates a fresh execution context using this runtime's machine limits and memory bus.
     *
     * @return a new execution context
     * @throws IllegalStateException if this instance is closed
     */
    public IExecutionContext createExecutionContext() {
        ReentrantReadWriteLock.ReadLock lock = lifecycleLock.readLock();
        lock.lock();
        try {
            ensureOpen();
            return Objects.requireNonNull(
                    executionContextFactory.get(),
                    "executionContextFactory returned null"
            );
        } finally {
            lock.unlock();
        }
    }

    /** Returns whether this runtime has been closed. */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Closes this runtime and releases its owned resources. Repeated calls have no effect.
     *
     * @throws IllegalStateException if an owned resource fails to close
     */
    @Override
    public void close() {
        ReentrantReadWriteLock.WriteLock lock = lifecycleLock.writeLock();
        lock.lock();
        try {
            if (closed) {
                return;
            }

            closed = true;

            try {
                ownedResources.close();
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(
                        "Failed to close Registermaschine runtime resources", e
                );
            } finally {
                componentRegistries = null;
                instructionSet = null;
                compiler = null;
                executionContextFactory = null;
                ownedResources = null;
            }
        } finally {
            lock.unlock();
        }
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Registermaschine instance is closed");
        }
    }

    /** Compiler callback bound to this instance's pipeline. */
    @FunctionalInterface
    interface SourceCompiler {
        ICompiledProgram compile(String source) throws SyntaxErrorException, DefectPipelineException;
    }
}
