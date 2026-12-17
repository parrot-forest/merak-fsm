package merak.fsm.scheme;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.EngineSecurityPolicy;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.Value;

/**
 * Isolated, bounded, security-enforced execution runtime for Scheme FSM actions, conditions, and
 * async FSM dispatch.
 *
 * <p>Child Scheme action/condition evaluations always run in a fresh {@link Engine} under an
 * explicit {@link EngineSecurityPolicy} (defaulting to {@link
 * EngineSecurityPolicy#safeWorkerSandbox(Set)} — zero host/file/port/program/eval I/O and zero
 * {@code (merak fsm)} write primitives) with real VM cooperative cancellation via {@link
 * AtomicBoolean}.
 */
public final class SchemeFsmRuntime implements AutoCloseable {
  public static final long DEFAULT_INSTRUCTION_BUDGET = 10_000_000L;
  public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);
  public static final int DEFAULT_MAX_WORKERS =
      Math.max(4, Math.min(32, Runtime.getRuntime().availableProcessors() * 2));
  public static final int DEFAULT_QUEUE_CAPACITY = 256;

  private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);

  private final ThreadPoolExecutor dispatchExecutor;
  private final ThreadPoolExecutor evalExecutor;
  private final long instructionBudget;
  private final Duration timeout;
  private final ResourceLimits resourceLimits;
  private final List<NativeLibrary> allowedChildLibraries;
  private final EngineSecurityPolicy securityPolicy;

  public SchemeFsmRuntime() {
    this(DEFAULT_INSTRUCTION_BUDGET, DEFAULT_TIMEOUT, ResourceLimits.DEFAULT, List.of());
  }

  public SchemeFsmRuntime(
      long instructionBudget,
      Duration timeout,
      ResourceLimits resourceLimits,
      List<NativeLibrary> allowedChildLibraries) {
    this(
        instructionBudget,
        timeout,
        resourceLimits,
        allowedChildLibraries,
        defaultSandboxPolicy(instructionBudget, timeout, resourceLimits, allowedChildLibraries),
        DEFAULT_MAX_WORKERS,
        DEFAULT_QUEUE_CAPACITY);
  }

  public SchemeFsmRuntime(
      long instructionBudget,
      Duration timeout,
      ResourceLimits resourceLimits,
      List<NativeLibrary> allowedChildLibraries,
      EngineSecurityPolicy securityPolicy) {
    this(
        instructionBudget,
        timeout,
        resourceLimits,
        allowedChildLibraries,
        securityPolicy,
        DEFAULT_MAX_WORKERS,
        DEFAULT_QUEUE_CAPACITY);
  }

  public SchemeFsmRuntime(
      long instructionBudget,
      Duration timeout,
      ResourceLimits resourceLimits,
      List<NativeLibrary> allowedChildLibraries,
      EngineSecurityPolicy securityPolicy,
      int maxWorkers,
      int queueCapacity) {
    if (instructionBudget < 1)
      throw new IllegalArgumentException("instructionBudget must be positive");
    if (maxWorkers < 1) throw new IllegalArgumentException("maxWorkers must be positive");
    if (queueCapacity < 1) throw new IllegalArgumentException("queueCapacity must be positive");
    this.instructionBudget = instructionBudget;
    this.timeout = Objects.requireNonNull(timeout, "timeout");
    if (timeout.isNegative() || timeout.isZero()) {
      throw new IllegalArgumentException("timeout must be positive");
    }
    this.resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
    this.allowedChildLibraries =
        List.copyOf(Objects.requireNonNull(allowedChildLibraries, "allowedChildLibraries"));
    this.securityPolicy = Objects.requireNonNull(securityPolicy, "securityPolicy");
    this.dispatchExecutor =
        new ThreadPoolExecutor(
            maxWorkers,
            maxWorkers,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(queueCapacity),
            runnable -> {
              Thread t = new Thread(runnable, "merak-fsm-dispatch-" + THREAD_SEQ.getAndIncrement());
              t.setDaemon(true);
              return t;
            },
            new ThreadPoolExecutor.AbortPolicy());
    this.dispatchExecutor.allowCoreThreadTimeOut(true);
    this.evalExecutor =
        new ThreadPoolExecutor(
            maxWorkers,
            maxWorkers,
            60L,
            TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(queueCapacity),
            runnable -> {
              Thread t = new Thread(runnable, "merak-fsm-scheme-" + THREAD_SEQ.getAndIncrement());
              t.setDaemon(true);
              return t;
            },
            new ThreadPoolExecutor.AbortPolicy());
    this.evalExecutor.allowCoreThreadTimeOut(true);
  }

  static EngineSecurityPolicy defaultSandboxPolicy(
      long instructionBudget,
      Duration timeout,
      ResourceLimits resourceLimits,
      List<NativeLibrary> allowedChildLibraries) {
    Objects.requireNonNull(resourceLimits, "resourceLimits");
    Objects.requireNonNull(allowedChildLibraries, "allowedChildLibraries");
    Set<List<String>> extraLibs = new LinkedHashSet<>();
    for (NativeLibrary lib : allowedChildLibraries) {
      extraLibs.add(List.of(lib.name.split(" ")));
    }
    long boundedBudget = Math.max(1L, Math.min(1_000_000_000L, instructionBudget));
    Duration boundedWall =
        timeout == null || timeout.isZero() || timeout.isNegative() ? DEFAULT_TIMEOUT : timeout;
    return EngineSecurityPolicy.safeWorkerSandbox(extraLibs).toBuilder()
        .resourceLimits(resourceLimits)
        .maxInstructionBudget(boundedBudget)
        .maxWallTime(boundedWall)
        .build();
  }

  public ExecutorService executor() {
    return dispatchExecutor;
  }

  public EngineSecurityPolicy securityPolicy() {
    return securityPolicy;
  }

  public Value invokeFunction(
      SchemeScriptRegistry.ScriptEntry entry, String functionName, List<Value> arguments) {
    return invokeFunction(entry, functionName, arguments, new AtomicBoolean(false));
  }

  public Value invokeFunction(
      SchemeScriptRegistry.ScriptEntry entry,
      String functionName,
      List<Value> arguments,
      AtomicBoolean cancelled) {
    Objects.requireNonNull(entry, "entry");
    Objects.requireNonNull(functionName, "functionName");
    Objects.requireNonNull(cancelled, "cancelled");
    if (cancelled.get()) {
      throw new IllegalStateException("Scheme FSM execution cancelled");
    }
    CompletableFuture<Value> future =
        CompletableFuture.supplyAsync(
            () -> evalOnWorker(entry, functionName, arguments, cancelled), evalExecutor);
    try {
      return future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
    } catch (InterruptedException interrupted) {
      cancelled.set(true);
      future.cancel(true);
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Scheme FSM execution interrupted", interrupted);
    } catch (TimeoutException timedOut) {
      cancelled.set(true);
      future.cancel(true);
      throw new IllegalStateException("Scheme FSM execution timed out after " + timeout, timedOut);
    } catch (Exception error) {
      cancelled.set(true);
      future.cancel(true);
      Throwable cause = error.getCause() != null ? error.getCause() : error;
      if (cause instanceof RuntimeException runtime) throw runtime;
      throw new IllegalStateException("Scheme FSM execution failed: " + cause.getMessage(), cause);
    }
  }

  private Value evalOnWorker(
      SchemeScriptRegistry.ScriptEntry entry,
      String functionName,
      List<Value> arguments,
      AtomicBoolean cancelled) {
    long effectiveBudget =
        securityPolicy.isUnrestricted()
            ? instructionBudget
            : Math.min(instructionBudget, securityPolicy.maxInstructionBudget());
    EngineSecurityPolicy effectivePolicy =
        resourceLimits.equals(securityPolicy.resourceLimits())
            ? securityPolicy
            : securityPolicy.toBuilder().resourceLimits(resourceLimits).build();
    try (Engine engine = new Engine(effectivePolicy, allowedChildLibraries)) {
      Engine.Interaction interaction;
      boolean canUseCompiled =
          entry.compiled() != null
              && allowedChildLibraries.isEmpty()
              && Objects.equals(entry.compiledPolicy(), securityPolicy)
              && (resourceLimits.equals(ResourceLimits.DEFAULT)
                  || resourceLimits.equals(securityPolicy.resourceLimits()));
      if (canUseCompiled) {
        interaction = engine.interaction(entry.compiled(), effectiveBudget, cancelled);
      } else {
        interaction = engine.interaction(cancelled);
        interaction.budget(effectiveBudget);
        interaction.evaluate(entry.id() + ".ss", entry.source());
      }
      Value fn = interaction.binding(functionName);
      if (!(fn instanceof Value.Procedure)) {
        throw new IllegalStateException(
            "Scheme script '" + entry.id() + "' must define procedure: " + functionName);
      }
      return interaction.apply(entry.id() + "@" + functionName, fn, arguments).value;
    }
  }

  @Override
  public void close() {
    dispatchExecutor.shutdownNow();
    evalExecutor.shutdownNow();
  }
}
