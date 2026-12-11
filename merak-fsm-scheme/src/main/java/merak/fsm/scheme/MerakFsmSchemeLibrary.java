package merak.fsm.scheme;

import java.math.BigInteger;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import merak.fsm.core.StateMachineBuilder;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.TransitionResult;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.ConditionDefinition;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import parrot.lang.scheme.HostCallContext;
import parrot.lang.scheme.HostOutcome;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.PendingToken;
import parrot.lang.scheme.Source;
import parrot.lang.scheme.Value;

/**
 * Exposes Merak FSM as the standard Scheme library {@code (merak fsm)}.
 *
 * <p>State-mutating operations ({@code fsm-fire}, {@code fsm-handle-timeout}, {@code fsm-reopen})
 * use {@link NativeLibrary.Function#asynchronous} so the calling Scheme fiber suspends outside
 * {@code NativeLibrary.IN_CALL} while the FSM runs on a worker thread (even when triggering
 * {@link SchemeActionHandler} or {@link SchemeConditionEvaluator}).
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
    fns.put("fsm-define", new NativeLibrary.Function(1, 1, (args, span) ->
        List.of(defineMachine(args.get(0), registry, scripts, runtime))));
    fns.put("fsm-lookup", new NativeLibrary.Function(1, 1, (args, span) -> {
      String id = expectString(args.get(0), "machine-id");
      return List.of(registry.find(id).<Value>map(MACHINE_TYPE::wrap).orElse(Value.FALSE));
    }));
    fns.put("fsm-create", new NativeLibrary.Function(3, 3, (args, span) -> {
      FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
      String instanceId = expectString(args.get(1), "instance-id");
      Map<String, Object> ctx = FsmSchemeCodec.toMap(args.get(2));
      return List.of(createInstance(machine, instanceId, ctx));
    }));
    fns.put("fsm-get", new NativeLibrary.Function(2, 2, (args, span) -> {
      FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
      String instanceId = expectString(args.get(1), "instance-id");
      return List.of(getInstance(machine, instanceId));
    }));
    fns.put("fsm-fire", NativeLibrary.Function.asynchronous(4, 5, (ctx, args) -> {
      FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
      String instanceId = expectString(args.get(1), "instance-id");
      String eventId = args.get(2) == Value.FALSE ? null : expectString(args.get(2), "event-id");
      String event = expectString(args.get(3), "event");
      Map<String, Object> payload = args.size() >= 5 ? FsmSchemeCodec.toMap(args.get(4)) : Map.of();
      return runAsync(ctx, runtime, () -> fireInstance(machine, instanceId, eventId, event, payload));
    }));
    fns.put("fsm-handle-timeout", NativeLibrary.Function.asynchronous(2, 4, (ctx, args) -> {
      FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
      String instanceId = expectString(args.get(1), "instance-id");
      Long expectedVersion = args.size() >= 3 && args.get(2) != Value.FALSE ? expectLong(args.get(2)) : null;
      String expectedState = args.size() >= 4 && args.get(3) != Value.FALSE ? FsmSchemeCodec.asKey(args.get(3)) : null;
      return runAsync(ctx, runtime, () -> timeoutInstance(machine, instanceId, expectedVersion, expectedState));
    }));
    fns.put("fsm-reopen", NativeLibrary.Function.asynchronous(4, 4, (ctx, args) -> {
      FsmEngineRegistry.ManagedMachine<?> machine = unwrapMachine(args.get(0));
      String instanceId = expectString(args.get(1), "instance-id");
      String target = FsmSchemeCodec.asKey(args.get(2));
      String reason = expectString(args.get(3), "reason");
      return runAsync(ctx, runtime, () -> reopenInstance(machine, instanceId, target, reason));
    }));

    return new NativeLibrary(LIBRARY_NAME, List.of(BigInteger.ONE), fns);
  }

  private static HostOutcome runAsync(
      HostCallContext context, SchemeFsmRuntime runtime, java.util.function.Supplier<Value> task) {
    CompletableFuture<Value> future = CompletableFuture.supplyAsync(task, runtime.executor());
    PendingToken token = context.pending(Duration.ofSeconds(10), () -> future.cancel(true), () -> {});
    future.whenComplete((value, err) -> {
      if (err == null) {
        token.succeed(List.of(value));
      } else {
        Throwable cause = err.getCause() != null ? err.getCause() : err;
        Source.Error failure = new Source.Error("host", "Merak FSM error: " + cause.getMessage(), context.source);
        failure.initCause(cause);
        token.fail(failure);
      }
    });
    return HostOutcome.pending(token);
  }

  @SuppressWarnings("unchecked")
  private static Value defineMachine(
      Value specVal, FsmEngineRegistry registry, SchemeScriptRegistry scripts, SchemeFsmRuntime runtime) {
    Map<String, Object> spec = FsmSchemeCodec.toMap(specVal);
    String id = requireString(spec.get("id"), "spec.id");
    Object statesRaw = spec.get("states");
    if (!(statesRaw instanceof Map<?, ?> statesMap) || statesMap.isEmpty()) {
      throw new IllegalArgumentException("spec.states must be a non-empty alist of (STATE . initial|normal|final)");
    }
    if (statesMap.size() > DynamicState.MAX_STATES) {
      throw new IllegalArgumentException("At most " + DynamicState.MAX_STATES + " states are supported");
    }

    Map<String, DynamicState> nameToState = new LinkedHashMap<>();
    Map<DynamicState, String> stateToName = new LinkedHashMap<>();
    StateMachineBuilder<DynamicState, Map<String, Object>> builder =
        StateMachineBuilder.<DynamicState, Map<String, Object>>create(id, DynamicState.class)
            .actionHandler(new SchemeActionHandler(scripts, runtime))
            .conditionEvaluator(new SchemeConditionEvaluator(scripts, runtime));

    int idx = 0;
    for (Map.Entry<?, ?> entry : statesMap.entrySet()) {
      String stateName = String.valueOf(entry.getKey());
      DynamicState slot = DynamicState.values()[idx++];
      nameToState.put(stateName, slot);
      stateToName.put(slot, stateName);
      String kind = String.valueOf(entry.getValue()).toLowerCase();
      var sb = builder.state(slot);
      if ("initial".equals(kind)) sb.initial();
      else if ("final".equals(kind)) sb.finalState();
      sb.end();
    }

    Object transRaw = spec.get("transitions");
    if (transRaw instanceof List<?> transList) {
      int tIdx = 0;
      for (Object item : transList) {
        Map<String, Object> t = (Map<String, Object>) item;
        DynamicState from = lookupState(nameToState, requireString(t.get("from"), "transition.from"));
        DynamicState to = lookupState(nameToState, requireString(t.get("to"), "transition.to"));
        var tb = builder.transition(from, to).id("t_" + (++tIdx));
        if (t.get("event") != null) tb.event(String.valueOf(t.get("event")));
        if (t.get("condition") instanceof Map<?, ?> condMap) {
          String type = String.valueOf(condMap.get("type")).toLowerCase();
          if ("scheme".equals(type)) {
            String script = requireString(condMap.get("script"), "condition.script");
            tb.when(ConditionDefinition.builder()
                .conditionId("cond_" + tIdx)
                .type(ConditionType.COMPOSITE)
                .expression(script)
                .build());
          } else if ("rule".equals(type)) {
            tb.when(requireString(condMap.get("expression"), "condition.expression"));
          } else {
            tb.always();
          }
        } else {
          tb.always();
        }
        if (t.get("action") instanceof Map<?, ?> actMap) {
          tb.action(buildAction("act_" + tIdx, (Map<String, Object>) actMap));
        }
        tb.end();
      }
    }

    StateMachineEngine<DynamicState, Map<String, Object>> engine = builder.build();
    FsmEngineRegistry.ManagedMachine<DynamicState> managed =
        registry.register(new FsmEngineRegistry.ManagedMachine<>(id, engine, nameToState, stateToName));
    return MACHINE_TYPE.wrap(managed);
  }

  private static ActionDefinition buildAction(String actionId, Map<String, Object> actMap) {
    String script = requireString(actMap.get("script"), "action.script");
    Map<String, Object> params = new LinkedHashMap<>();
    if (actMap.get("params") instanceof Map<?, ?> p) {
      for (Map.Entry<?, ?> e : p.entrySet()) params.put(String.valueOf(e.getKey()), e.getValue());
    }
    params.put("script", script);
    return ActionDefinition.builder()
        .actionId(actionId)
        .type(ActionType.FIXED)
        .handlerRef(SchemeActionHandler.HANDLER_ID)
        .params(params)
        .build();
  }

  private static DynamicState lookupState(Map<String, DynamicState> map, String name) {
    DynamicState state = map.get(name);
    if (state == null) throw new IllegalArgumentException("Undefined state: " + name);
    return state;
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

  private static <S> Value timeoutInstance(
      FsmEngineRegistry.ManagedMachine<S> machine,
      String instanceId,
      Long expectedVersion,
      String expectedState) {
    TransitionResult<S> res = machine.handleTimeout(instanceId, expectedVersion, expectedState);
    StateMachineInstance<S, Map<String, Object>> latest = machine.getInstance(instanceId);
    return FsmSchemeCodec.transitionToScheme(res, latest, machine::formatState);
  }

  private static <S> Value reopenInstance(
      FsmEngineRegistry.ManagedMachine<S> machine, String instanceId, String target, String reason) {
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

  private static String requireString(Object obj, String label) {
    if (obj == null) throw new IllegalArgumentException("Missing required field: " + label);
    return String.valueOf(obj);
  }
}
