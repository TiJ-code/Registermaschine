package tij.registermaschine.engine.runtime;

import tij.registermaschine.api.log.ILogger;
import tij.registermaschine.api.log.LoggerFactory;
import tij.registermaschine.api.runtime.ExecutionSnapshot;
import tij.registermaschine.api.runtime.IExecutionContext;
import tij.registermaschine.api.runtime.IExecutionContextListener;
import tij.registermaschine.engine.memory.MemoryBus;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.IntSupplier;

/**
 * Default implementation of {@link IExecutionContext} used by the runtime
 * system of the Registermaschine.
 *
 * <p>This class maintains a complete mutable execution state of the virtual
 * machine including:</p>
 *
 * <ul>
 *     <li>Register values</li>
 *     <li>The programme counter</li>
 *     <li>Status flags (negative, zero, overflow, running)</li>
 *     <li>Exit code</li>
 *     <li>Input/output handling</li>
 * </ul>
 *
 * <p>The context also tracks <em>dirty state</em> for registers, flags,
 * programme counter and output values. This allows external systems such as
 * user interfaces to obtain incremental state updates using
 * {@link #snapshotAndClearDirty()} instead of re-reading the entire machine
 * state.</p>
 *
 * <p>Input operations are handled through a {@link BlockingQueue} so that
 * execution can safely block while waiting for user input. When input is
 * requested, registered {@link IExecutionContextListener}s are notified.</p>
 *
 * <p>This implementation is designed to be used together with {@link Executor},
 * which drives the instruction execution loop.</p>
 *
 * @author TiJ
 * @since 1.0.0
 */
public final class ConcreteExecutionContext implements IExecutionContext {
    private static final ILogger LOGGER = LoggerFactory.getLogger(ConcreteExecutionContext.class);

    private static final byte FLAG_RUNNING = 0b0001,
            FLAG_ZERO = 0b0010,
            FLAG_NEGATIVE = 0b0100,
            FLAG_OVERFLOW = 0b1000;

    private static final byte FIRST_BYTE_BITMASK = (byte) 0x000000FF,
            TOP_THREE_BYTE_BITMASK = (byte) 0xFFFFFF00;

    private final BlockingQueue<Integer> inputQueue = new LinkedBlockingQueue<>();
    private final Set<IExecutionContextListener> listeners = ConcurrentHashMap.newKeySet();
    private Runnable inputRequestCallback;

    private final MemoryBus memoryBus;

    private final int[] registers;
    private final IntSupplier maxJumps;
    private int programmeCounter;

    private int jumpCounter;
    private byte exitCode;
    private byte flags;

    private final boolean[] dirtyRegisters;
    private volatile boolean dirtyFlags, dirtyPc, dirtyOutput;
    private volatile Integer lastOutput;

    /**
     * Creates a context bound to the memory bus owned by its runtime instance.
     *
     * @param registers number of registers to allocate
     * @param maxJumps supplies the current maximum jump count
     * @param memoryBus memory bus used for memory operations
     */
    public ConcreteExecutionContext(int registers, IntSupplier maxJumps, MemoryBus memoryBus) {
        this.registers = new int[registers];
        this.dirtyRegisters = new boolean[registers];
        this.maxJumps = Objects.requireNonNull(maxJumps, "maxJumps");
        this.memoryBus = Objects.requireNonNull(memoryBus, "memoryBus");
        this.programmeCounter = 0;
        this.exitCode = 0;
        this.flags = 0;

        LOGGER.trace("{} initialized with {} registers", getClass().getSimpleName(), registers);
    }

    @Override
    public void addListener(IExecutionContextListener listener) {
        Objects.requireNonNull(listener, "listener");
        if (listeners.add(listener)) {
            listener.setContext(this);
        }
    }

    @Override
    public void removeListener(IExecutionContextListener listener) {
        if (listeners.remove(listener)) {
            listener.setContext(null);
        }
    }

    /**
     * Returns the value stored in the specified register.
     *
     * @param index the register index
     * @return the current value of the register
     */
    @Override
    public int getRegister(int index) {
        return registers[index];
    }

    @Override
    public byte getRegisterByte(int index) {
        return (byte) (getRegister(index) & 0xFF);
    }

    /**
     * Updates the value of a register.
     *
     * <p>The register is marked as dirty and all registered
     * {@link IExecutionContextListener}s are notified.</p>
     *
     * @param index the register index
     * @param value the value to store in the register
     */
    @Override
    public void setRegister(int index, int value) {
        LOGGER.debug("Register[{}] updated to {}", index, value);

        registers[index] = value;
        dirtyRegisters[index] = true;
        listeners.forEach(l -> l.onRegisterChanged(index, value));
    }

    @Override
    public void setRegisterByte(int index, byte value) {
        int reg = getRegister(index);
        reg = (reg & 0xFFFFFF00) | (value & 0xFF);
        setRegister(index, reg);
    }

    /**
     * Returns the current programme counter.
     *
     * @return the index of the next instruction to execute
     */
    @Override
    public int getProgrammeCounter() {
        return programmeCounter;
    }

    /**
     * Resets the programme counter to {@code 0}
     *
     * <p>The programme counter is marked as dirty.</p>
     */
    @Override
    public void resetProgrammeCounter() {
        programmeCounter = 0;
        dirtyPc = true;
    }

    /**
     * Advances the programme counter by one instruction.
     *
     * <p>This method is typically invoked by the executor before
     * executing the current instruction.</p>
     */
    @Override
    public void step() {
        programmeCounter++;
        LOGGER.trace("PC incremented to {}", programmeCounter);

        dirtyPc = true;
        listeners.forEach(l -> l.onProgrammeCounterChanged(programmeCounter));
    }

    /**
     * Sets the programme counter to a new value.
     *
     * <p>This operation counts as a jump. If the number of jumps exceeds
     * {@link #maxJumpCounter()}, execution is stopped and listeners are
     * notified via {@link IExecutionContextListener#onMaxJumpsReached()}.</p>
     *
     * @param pc the new programme counter value
     */
    @Override
    public void setProgrammeCounter(int pc) {
        LOGGER.debug("Jumping to PC {}", pc);

        incJumpCounter();
        if (jumpCounter >= maxJumpCounter()) {
            LOGGER.warn("Maximum jump count ({}) reached. Halting execution.", maxJumpCounter());

            listeners.forEach(IExecutionContextListener::onMaxJumpsReached);
            stopExecution();
            return;
        }
        programmeCounter = pc;
        dirtyPc = true;
        listeners.forEach(l -> l.onProgrammeCounterChanged(pc));
    }

    /**
     * Marks the execution context as running and notifies listeners that
     * execution has started.
     */
    @Override
    public void startExecution() {
        LOGGER.info("Execution started");

        flags |= FLAG_RUNNING;
        listeners.forEach(IExecutionContextListener::onExecutionStarted);
    }

    /**
     * Stops execution and notifies all listeners.
     */
    @Override
    public void stopExecution() {
        LOGGER.info("Execution stopped");

        flags &= ~FLAG_RUNNING;
        listeners.forEach(IExecutionContextListener::onExecutionStopped);
    }

    /**
     * Returns whether the machine is currently halted.
     *
     * @return {@code true} if execution is not running.
     */
    @Override
    public boolean isHalted() {
        return (flags & FLAG_RUNNING) == 0;
    }

    @Override
    public boolean getNegativeFlag() {
        return (flags & FLAG_NEGATIVE) > 0;
    }

    @Override
    public boolean getZeroFlag() {
        return (flags & FLAG_ZERO) > 0;
    }

    @Override
    public boolean getOverflowFlag() {
        return (flags & FLAG_OVERFLOW) > 0;
    }

    @Override
    public byte getExitCode() {
        return exitCode;
    }

    /**
     * Updates the machine status flags.
     *
     * <p>The running flag is preserved while the arithmetic flags
     * (negative, zero, overflow) are updated</p>
     *
     * @param negative whether the negative flag should be set
     * @param zero     whether the zero flag should be set
     * @param overflow whether the overflow flag should be set
     */
    @Override
    public void setFlags(boolean negative, boolean zero, boolean overflow) {
        LOGGER.debug("Flags updated -> N: {}, Z: {}, V: {}", negative, zero, overflow);

        flags &= FLAG_RUNNING;
        flags |= negative ? FLAG_NEGATIVE : 0;
        flags |= zero ? FLAG_ZERO : 0;
        flags |= overflow ? FLAG_OVERFLOW : 0;
        dirtyFlags = true;
        listeners.forEach(l -> l.onFlagChanged(negative, zero, overflow));
    }

    /**
     * Sets the exit code of the program and notifies listeners.
     *
     * @param code the exit code
     */
    @Override
    public void setExitCode(byte code) {
        LOGGER.info("Exist code set to {}", code);

        this.exitCode = code;
        listeners.forEach(l -> l.onExitCodeChanged(code));
    }

    @Override
    public void incJumpCounter() {
        jumpCounter++;
    }

    @Override
    public int maxJumpCounter() {
        return maxJumps.getAsInt();
    }

    /**
     * Emits an output value from the program.
     *
     * <p>The value is stored for the next snapshot and listeners are
     * notified immediately.</p>
     *
     * @param value the value to output
     */
    @Override
    public void output(int value) {
        LOGGER.debug("Output produced: {}", value);

        lastOutput = value;
        dirtyOutput = true;
        listeners.forEach(l -> l.onOutput(value));
    }

    /**
     * Requests an input value for the executing program.
     *
     * <p>Listeners are notified that input is required. The execution thread
     * blocks until a value is supplied via {@link #provideInput(int)}.</p>
     *
     * @return the provided input value
     */
    @Override
    public int input() {
        LOGGER.debug("Input requested");

        listeners.forEach(IExecutionContextListener::onInputRequested);
        notifyInputRequested();

        try {
            var value = inputQueue.take();
            LOGGER.debug("Input received: {}", value);
            return value;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            final String errorMsg = "Execution interrupted while waiting for input";
            LOGGER.error(errorMsg, e);
            throw new RuntimeException(errorMsg);
        }
    }

    /**
     * Supplies an input value to the execution context.
     *
     * <p>If a thread is currently waiting in {@link #input()}, it will be
     * unblocked and receive this value.</p>
     *
     * @param value the input value
     */
    @Override
    public void provideInput(int value) {
        inputQueue.offer(value);
    }

    /**
     * Notifies the registered input request callback that the executing
     * program is waiting for input.
     *
     * <p>If a callback has been registered via
     * {@link #setInputRequestCallback(Runnable)}, it will be invoked to
     * allow external systems (such as a user interface) to react to the
     * input request.</p>
     *
     * <p>If no callback is registered, this method performs no action.</p>
     */
    private void notifyInputRequested() {
        if (inputRequestCallback != null)
            inputRequestCallback.run();
    }

    /**
     * Sets a callback that will be executed whenever input is requested.
     *
     * <p>This can be used by user interfaces to trigger input prompts.</p>
     *
     * @param callback the callback to execute when input is requested
     */
    public void setInputRequestCallback(Runnable callback) {
        this.inputRequestCallback = callback;
    }

    /**
     * Creates an {@link ExecutionSnapshot} containing the current execution
     * state and all registers that have changed since previous snapshot.
     *
     * <p>After the snapshot is created, all dirty markers are cleared.</p>
     *
     * @return a snapshot representing the latest observable execution state.
     */
    @Override
    public ExecutionSnapshot snapshotAndClearDirty() {
        LOGGER.trace("Creating execution snapshot");

        Integer out = dirtyOutput ? lastOutput : null;

        Map<Integer, Integer> dirtyRegs = new HashMap<>();
        for (int i = 0; i < registers.length; i++) {
            if (dirtyRegisters[i]) {
                dirtyRegs.put(i, getRegister(i));
            }
        }

        ExecutionSnapshot snapshot = new ExecutionSnapshot(
                programmeCounter,
                dirtyRegs,
                getNegativeFlag(),
                getZeroFlag(),
                getOverflowFlag(),
                getExitCode(),
                out
        );

        LOGGER.trace("Snapshot created: pc={}, dirtyRegs={}, flags=[N={}, Z={}, V={}], exit={}, out={}",
                programmeCounter,
                dirtyRegs.keySet(),
                getNegativeFlag(),
                getZeroFlag(),
                getOverflowFlag(),
                getExitCode(),
                out
        );

        Arrays.fill(dirtyRegisters, false);
        dirtyFlags = false;
        dirtyPc = false;
        dirtyOutput = false;

        return snapshot;
    }

    /**
     * Reads a single byte from the specified memory address via the memory bus.
     *
     * @param address the memory address to read from
     * @return the byte value stored at the given address
     */
    @Override
    public byte readByte(long address) {
        return memoryBus.getByte(address);
    }

    /**
     * Reads a 32-bit integer (4 bytes) starting at the specified memory address.
     *
     * <p>The integer is assembled from 4 consecutive bytes in little-endian order.</p>
     *
     * @param address the starting memory address
     * @return the reconstructed 32-bit integer value
     */
    @Override
    public int readInt(long address) {
        return memoryBus.getInt(address);
    }

    /**
     * Writes a single byte to the specified memory address.
     *
     * <p>This operation is forwarded to the memory bus and may trigger
     * memory-mapped device notifications.</p>
     *
     * @param address the memory address to write to
     * @param value   the byte value to store
     */
    @Override
    public void writeByte(long address, byte value) {
        memoryBus.setByte(address, value);
        listeners.forEach(l -> l.onMemoryWrite(address, value));
    }

    /**
     * Writes a 32-bit integer (4 bytes) starting at the specified memory address.
     *
     * <p>The value is stored in little-endian byte order and each byte write
     * will trigger {@code onAddressUpdated} events for registered listeners.</p>
     *
     * @param address the starting memory address
     * @param value   the integer value to store
     */
    @Override
    public void writeInt(long address, int value) {
        memoryBus.setInt(address, value);
        listeners.forEach(l -> {
            l.onMemoryWrite(address, (byte) ((value) & 0xFF));
            l.onMemoryWrite(address + 1, (byte) ((value >> 8) & 0xFF));
            l.onMemoryWrite(address + 2, (byte) ((value >> 16) & 0xFF));
            l.onMemoryWrite(address + 3, (byte) ((value >> 24) & 0xFF));
        });
    }
}
