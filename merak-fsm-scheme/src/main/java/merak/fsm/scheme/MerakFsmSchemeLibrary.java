package merak.fsm.scheme;

import java.math.BigInteger;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.TransitionResult;
import parrot.lang.scheme.HostCallContext;
import parrot.lang.scheme.HostOutcome;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.PendingToken;
import parrot.lang.scheme.Source;
import parrot.lang.scheme.Value;

/**
 * Exposes Merak FSM as the standard Scheme library {@code (merak fsm)}.
 *
 * <p>Delegates definition compilation to the shared {@link SchemeFsmConfigLoader} -> {@code
 * StateMachineDocumentCompiler} pipeline (100% parity with JSON and Java) and executes ALL
 * state-mutating operations asynchronously ({@code fsm-create}, {@code fsm-fire}, {@code
 * fsm-evaluate}, {@code fsm-handle-timeout}, {@code fsm-pause}, {@code fsm-restore}, {@code
 * fsm-cancel}, {@code fsm-jump-to}, {@code fsm-reopen}, {@code fsm-delete}) so entry, exit, during,
 * and transition Scheme scripts never deadlock the calling fiber.
 */
public final class MerakFsmSchemeLibrary {
  public static final String LIBRARY_NAME = "merak fsm";

  @SuppressWarnings("rawtypes")
  public static final Value.HostType<FsmEngineRegistry.ManagedMachine> MACHINE_TYPE =
      new Value.HostType<>("merak-fsm-machine", FsmEngineRegistry.ManagedMachine.class);

  private MerakFsmSchemeLibrary() {}

  public static NativeLibrary create(
      FsmEngineRegistry registry, SchemeScriptRegistry scripts, SchemeFsmRuntime runtime) {
    Objects.requireNonNull(registry, "registry");
    Objects.requireNonNull(scripts, "scripts");
    Objects.requireNonNull(runtime, "runtime");

    Map<String, NativeLibrary.Function> fns = new LinkedHashMap<>();
    fns.put(
        "fsm-define",
        new NativeLibrary.Function(
            1,
            1,
            (args, span) ->
                List.of(
                    MACHINE_TYPE.wrap(
                        SchemeFsmConfigLoader.buildFromSpecValue(
                            args.get(0), registry, scripts, runtime, true)))));
    fns.put(
        "fsm-define-string-states",
        new NativeLibrary.Function(
            1,
            1,
            (args, span) ->
                List.of(
                    MACHINE_TYPE.wrap(
                        SchemeFsmConfigLoader.buildStringStateMachine(
                            args.get(0), registry, scripts, runtime, true)))));
    fns.put(
        "fsm-lookup",
        new NativeLibrary.Function(
            1,
            1,
            (args, span) -> {
              String id = expectString(args.get(0), "machine-id");
              return List.of(registry.find(id).<Value>map(MACHINE_TYPE::wrap).orElse(Value.FALSE));
            }));
    fns.put(
        "fsm-create",
        NativeLibrary.Function.asynchronous(
            3,
            3,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              Map<String, Object> initCtx = FsmSchemeCodec.toMap(args.get(2));
              return runAsync(ctx, runtime, () -> createInstance(machine, instanceId, initCtx));
            }));
    fns.put(
        "fsm-get",
        new NativeLibrary.Function(
            2,
            2,
            (args, span) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              return List.of(getInstance(machine, instanceId));
            }));
    fns.put(
        "fsm-fire",
        NativeLibrary.Function.asynchronous(
            4,
            5,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              String eventId =
                  args.get(2) == Value.FALSE ? null : expectString(args.get(2), "event-id");
              String event = expectString(args.get(3), "event");
              Map<String, Object> payload =
                  args.size() >= 5 ? FsmSchemeCodec.toMap(args.get(4)) : Map.of();
              return runAsync(
                  ctx, runtime, () -> fireInstance(machine, instanceId, eventId, event, payload));
            }));
    fns.put(
        "fsm-evaluate",
        NativeLibrary.Function.asynchronous(
            2,
            4,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              String eventId =
                  args.size() >= 3 && args.get(2) != Value.FALSE
                      ? expectString(args.get(2), "event-id")
                      : null;
              Map<String, Object> payload =
                  args.size() >= 4 ? FsmSchemeCodec.toMap(args.get(3)) : Map.of();
              return runAsync(
                  ctx, runtime, () -> evaluateInstance(machine, instanceId, eventId, payload));
            }));
    fns.put(
        "fsm-handle-timeout",
        NativeLibrary.Function.asynchronous(
            2,
            4,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              Long expectedVersion =
                  args.size() >= 3 && args.get(2) != Value.FALSE ? expectLong(args.get(2)) : null;
              String expectedState =
                  args.size() >= 4 && args.get(3) != Value.FALSE
                      ? FsmSchemeCodec.asKey(args.get(3))
                      : null;
              return runAsync(
                  ctx,
                  runtime,
                  () -> timeoutInstance(machine, instanceId, expectedVersion, expectedState));
            }));
    fns.put(
        "fsm-pause",
        NativeLibrary.Function.asynchronous(
            2,
            2,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              return runAsync(
                  ctx,
                  runtime,
                  () -> {
                    machine.pause(instanceId);
                    return Value.TRUE;
                  });
            }));
    fns.put(
        "fsm-restore",
        NativeLibrary.Function.asynchronous(
            2,
            2,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              return runAsync(ctx, runtime, () -> restoreInstance(machine, instanceId));
            }));
    fns.put(
        "fsm-cancel",
        NativeLibrary.Function.asynchronous(
            2,
            2,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              return runAsync(
                  ctx,
                  runtime,
                  () -> {
                    machine.cancel(instanceId);
                    return Value.TRUE;
                  });
            }));
    fns.put(
        "fsm-jump-to",
        NativeLibrary.Function.asynchronous(
            4,
            4,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              String target = FsmSchemeCodec.asKey(args.get(2));
              String reason = expectString(args.get(3), "reason");
              return runAsync(
                  ctx, runtime, () -> jumpInstance(machine, instanceId, target, reason));
            }));
    fns.put(
        "fsm-reopen",
        NativeLibrary.Function.asynchronous(
            4,
            4,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              String target = FsmSchemeCodec.asKey(args.get(2));
              String reason = expectString(args.get(3), "reason");
              return runAsync(
                  ctx, runtime, () -> reopenInstance(machine, instanceId, target, reason));
            }));
    fns.put(
        "fsm-delete",
        NativeLibrary.Function.asynchronous(
            2,
            2,
            (ctx, args) -> {
              FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
              String instanceId = expectString(args.get(1), "instance-id");
              return runAsync(ctx, runtime, () -> Value.bool(machine.delete(instanceId)));
            }));

    return new NativeLibrary(LIBRARY_NAME, List.of(BigInteger.ONE), fns);
  }

  private static HostOutcome runAsync(
      HostCallContext context, SchemeFsmRuntime runtime, java.util.function.Supplier<Value> task) {
    CompletableFuture<Value> future = CompletableFuture.supplyAsync(task, runtime.executor());
    PendingToken token =
        context.pending(Duration.ofSeconds(10), () -> future.cancel(true), () -> {});
    future.whenComplete(
        (value, err) -> {
          if (err == null) {
            token.succeed(List.of(value));
          } else {
            Throwable cause = err.getCause() != null ? err.getCause() : err;
            Source.Error failure =
                new Source.Error("host", "Merak FSM error: " + cause.getMessage(), context.source);
            failure.initCause(cause);
            token.fail(failure);
          }
        });
    return HostOutcome.pending(token);
  }

  private static <S> Value createInstance(
      FsmEngineRegistry.ManagedMachine<S> machine, String instanceId, Map<String, Object> ctx) {
    StateMachineInstance<S, Map<String, Object>> created = machine.create(instanceId, ctx);
    return FsmSchemeCodec.snapshotToScheme(created, machine::formatState);
  }

  private static <S> Value getInstance(
      FsmEngineRegistry.ManagedMachine<S> machine, String instanceId) {
    StateMachineInstance<S, Map<String, Object>> inst = machine.getInstance(instanceId);
    return inst == null ? Value.FALSE : FsmSchemeCodec.snapshotToScheme(inst, machine::formatState);
  }

  private static <S> Value fireInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      String eventId,
      String event,
      Map<String, Object> payload) {
    TransitionResult<S> res = machine.fire(instanceId, eventId, event, payload);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return FsmSchemeCodec.transitionToScheme(res, latest, machine::formatState);
  }

  private static <S> Value evaluateInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      String eventId,
      Map<String, Object> payload) {
    TransitionResult<S> res = machine.evaluate(instanceId, eventId, payload);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return FsmSchemeCodec.transitionToScheme(res, latest, machine::formatState);
  }

  private static <S> Value timeoutInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      Long expectedVersion,
      String expectedState) {
    TransitionResult<S> res = machine.handleTimeout(instanceId, expectedVersion, expectedState);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return FsmSchemeCodec.transitionToScheme(res, latest, machine::formatState);
  }

  private static <S> Value restoreInstance(
      FsmEngineRegistry.ManagedMachine<S> machine, String instanceId) {
    StateMachineInstance<S, Map<String, Object>> inst = machine.restore(instanceId);
    return inst == null ? Value.FALSE : FsmSchemeCodec.snapshotToScheme(inst, machine::formatState);
  }

  private static <S> Value jumpInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      String target,
      String reason) {
    StateMachineInstance<S, Map<String, Object>> inst = machine.jumpTo(instanceId, target, reason);
    return FsmSchemeCodec.snapshotToScheme(inst, machine::formatState);
  }

  private static <S> Value reopenInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      String target,
      String reason) {
    StateMachineInstance<S, Map<String, Object>> inst = machine.reopen(instanceId, target, reason);
    return FsmSchemeCodec.snapshotToScheme(inst, machine::formatState);
  }

  private static FsmEngineRegistry.ManagedMachine<?> unwrapMachine(Value value) {
    if (!MACHINE_TYPE.accepts(value)) {
      throw new IllegalArgumentException("Expected merak-fsm machine handle");
    }
    return MACHINE_TYPE.unwrap(value);
  }

  private static String expectString(Value value, String label) {
    if (value instanceof Value.Str s) return s.text();
    throw new IllegalArgumentException(label + " must be a string");
  }

  private static long expectLong(Value value) {
    if (value instanceof Value.Int n) {
      return n.value.longValueExact();
    }
    throw new IllegalArgumentException("Expected exact integer");
  }
}
