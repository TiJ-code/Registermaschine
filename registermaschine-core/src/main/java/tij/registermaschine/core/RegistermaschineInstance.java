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

public class RegistermaschineInstance implements AutoCloseable {
    private final CoreConfiguration configuration;
    private ComponentRegistries componentRegistries;
    private IInstructionSet instructionSet;
    private SourceCompiler compiler;
    private Supplier<? extends IExecutionContext> executionContextFactory;
    private AutoCloseable ownedResources;

    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();
    private volatile boolean closed;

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

    public CoreConfiguration configuration() {
        return configuration;
    }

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

    public boolean isClosed() {
        return closed;
    }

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

    @FunctionalInterface
    interface SourceCompiler {
        ICompiledProgram compile(String source) throws SyntaxErrorException, DefectPipelineException;
    }
}
