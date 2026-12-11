package merak.fsm.scheme;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;
import parrot.lang.scheme.Value;

/**
 * Isolated execution runtime for Scheme FSM actions, conditions, and async FSM dispatch.
 *
 * <p>Child Scheme action/condition evaluations always run in a fresh {@link Engine} without {@code
 * (merak fsm)} write primitives so synchronous nested FSM mutations and {@code NativeLibrary}
 * reentrancy are impossible by construction.
 */
public final class SchemeFsmRuntime implements AutoCloseable {
  public static final long DEFAULT_INSTRUCTION_BUDGET = 10_000_000L;
  public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5);

  private static final AtomicInteger THREAD_SEQ = new AtomicInteger(1);

  private final ExecutorService executor;
  private final long instructionBudget;
  private final Duration timeout;
  private final ResourceLimits resourceLimits;
  private final List<NativeLibrary> allowedChildLibraries;

  public SchemeFsmRuntime() {
    this(DEFAULT_INSTRUCTION_BUDGET, DEFAULT_TIMEOUT, ResourceLimits.DEFAULT, List.of());
  }

  public SchemeFsmRuntime(
      long instructionBudget,
      Duration timeout,
      ResourceLimits resourceLimits,
      List<NativeLibrary> allowedChildLibraries) {
    if (instructionBudget < 1) throw new IllegalArgumentException("instructionBudget must be positive");
    this.instructionBudget = instructionBudget;
    this.timeout = Objects.requireNonNull(timeout, "timeout");
    this.resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
    this.allowedChildLibraries = List.copyOf(Objects.requireNonNull(allowedChildLibraries, "allowedChildLibraries"));
    this.executor = Executors.newCachedThreadPool(runnable -> {
      Thread t = new Thread(runnable, "merak-fsm-scheme-" + THREAD_SEQ.getAndIncrement());
      t.setDaemon(true);
      return t;
    });
  }

  public ExecutorService executor() {
    return executor;
  }

  public Value invokeFunction(
      SchemeScriptRegistry.ScriptEntry entry, String functionName, List<Value> arguments) {
    Objects.requireNonNull(entry, "entry");
    Objects.requireNonNull(functionName, "functionName");
    CompletableFuture<Value> future =
        CompletableFuture.supplyAsync(() -> evalOnWorker(entry, functionName, arguments), executor);
    try {
      return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (Exception error) {
      future.cancel(true);
      Throwable cause = error.getCause() != null ? error.getCause() : error;
      if (cause instanceof RuntimeException runtime) throw runtime;
      throw new IllegalStateException("Scheme FSM execution failed: " + cause.getMessage(), cause);
    }
  }

  private Value evalOnWorker(
      SchemeScriptRegistry.ScriptEntry entry, String functionName, List<Value> arguments) {
    try (Engine engine = new Engine(text -> {}, Map.of(), allowedChildLibraries, resourceLimits)) {
      Engine.Interaction interaction;
      if (entry.compiled() != null && allowedChildLibraries.isEmpty() && resourceLimits.equals(ResourceLimits.DEFAULT)) {
        interaction = engine.interaction(entry.compiled(), instructionBudget);
      } else {
        interaction = engine.interaction();
        interaction.budget(instructionBudget);
        interaction.evaluate(entry.id() + ".ss", entry.source());
      }
      Value fn = interaction.binding(functionName);
      if (!(fn instanceof Value.Procedure)) {
        throw new IllegalStateException("Scheme script '" + entry.id() + "' must define procedure: " + functionName);
      }
      return interaction.apply(entry.id() + "@" + functionName, fn, arguments).value;
    }
  }

  @Override
  public void close() {
    executor.shutdownNow();
  }
}
