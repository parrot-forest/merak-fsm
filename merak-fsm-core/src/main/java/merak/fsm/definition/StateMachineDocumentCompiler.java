package merak.fsm.definition;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;

/**
 * Format-agnostic shared compiler from normalized IR documents ({@code Map<String, Object>}) into
 * validated {@link StateMachineDefinition} instances.
 *
 * <p>Both JSON ({@link JsonStateMachineCodec}) and Scheme ({@code SchemeFsmConfigLoader} / {@code
 * MerakFsmSchemeLibrary}) compile through this single shared core compiler with zero duplicated
 * state/transition/action/condition/timeout logic, achieving 100% feature parity across Java, JSON,
 * and Scheme definitions.
 *
 * @author zshuo336@gmail.com
 */
public final class StateMachineDocumentCompiler {

  @FunctionalInterface
  public interface ConditionExtension {
    /**
     * Compiles a custom condition type (e.g. {@code scheme} / {@code scheme-ast}). Return {@code
     * null} to fall back to core built-in condition types.
     */
    ConditionDefinition compile(
        String machineId, int transitionIndex, String type, Map<String, Object> rawCondition);
  }

  @FunctionalInterface
  public interface ActionExtension {
    /**
     * Compiles a custom action type (e.g. {@code scheme} / {@code scheme-ast}). Return {@code null}
     * to fall back to core built-in action types.
     */
    ActionDefinition compile(
        String machineId, String actionId, String type, Map<String, Object> rawAction);
  }

  public record CompileOptions(
      ConditionExtension conditionExtension, ActionExtension actionExtension) {
    public static CompileOptions coreOnly() {
      return new CompileOptions(null, null);
    }
  }

  private StateMachineDocumentCompiler() {}

  /**
   * Compiles a normalized IR document into a {@code StateMachineDefinition<String>} with stable
   * string state identities.
   */
  public static StateMachineDefinition<String> compileStringStates(
      Map<String, Object> doc, CompileOptions options) {
    return compile(doc, String.class, Function.identity(), options);
  }

  /** Compiles a normalized IR document into a typed enum {@code StateMachineDefinition<E>}. */
  public static <E extends Enum<E>> StateMachineDefinition<E> compileEnumStates(
      Map<String, Object> doc, Class<E> enumClass, CompileOptions options) {
    Objects.requireNonNull(enumClass, "enumClass");
    return compile(doc, enumClass, name -> Enum.valueOf(enumClass, name), options);
  }

  /**
   * Core format-agnostic compiler supporting 100% of {@link StateMachineDefinition}, {@link
   * StateDefinition}, and {@link TransitionDefinition} fields (both camelCase and kebab-case keys).
   */
  @SuppressWarnings("unchecked")
  public static <S> StateMachineDefinition<S> compile(
      Map<String, Object> doc,
      Class<S> stateClass,
      Function<String, S> stateResolver,
      CompileOptions options) {
    Objects.requireNonNull(doc, "doc");
    Objects.requireNonNull(stateClass, "stateClass");
    Objects.requireNonNull(stateResolver, "stateResolver");
    CompileOptions opts = options == null ? CompileOptions.coreOnly() : options;

    String machineId = requireString(firstOf(doc, "id", "machineId", "machine-id"), "machineId/id");
    String name = optionalString(doc.get("name"));
    String description = optionalString(doc.get("description"));

    Object statesRaw = doc.get("states");
    if (statesRaw == null) {
      throw new IllegalArgumentException("states is required");
    }

    Map<String, S> resolvedStates = new LinkedHashMap<>();
    List<StateDefinition<S>> stateDefs = new ArrayList<>();
    S initialState = null;

    // Two-pass state compilation so timeoutTarget can reference states declared later!
    record PendingState<T>(String stateName, T stateValue, Map<String, Object> raw) {}
    List<PendingState<S>> pendingStates = new ArrayList<>();

    if (statesRaw instanceof Map<?, ?> statesMap) {
      if (statesMap.isEmpty()) {
        throw new IllegalArgumentException("states must not be empty");
      }
      for (Map.Entry<?, ?> entry : statesMap.entrySet()) {
        String stateName = requireString(entry.getKey(), "state name");
        if (resolvedStates.containsKey(stateName)) {
          throw new IllegalArgumentException("Duplicate state: " + stateName);
        }
        S stateVal = stateResolver.apply(stateName);
        resolvedStates.put(stateName, stateVal);
        Object val = entry.getValue();
        Map<String, Object> stateSpec;
        if (val instanceof Map<?, ?> m) {
          stateSpec = asStringMap(m);
        } else {
          stateSpec = Map.of("type", requireString(val, "state.type"));
        }
        pendingStates.add(new PendingState<>(stateName, stateVal, stateSpec));
      }
    } else if (statesRaw instanceof List<?> statesList) {
      if (statesList.isEmpty()) {
        throw new IllegalArgumentException("states must not be empty");
      }
      for (Object item : statesList) {
        if (!(item instanceof Map<?, ?> m)) {
          throw new IllegalArgumentException("Each entry in states list must be an object/alist");
        }
        Map<String, Object> stateSpec = asStringMap(m);
        String stateName =
            requireString(firstOf(stateSpec, "state", "name", "id"), "state.state/name");
        if (resolvedStates.containsKey(stateName)) {
          throw new IllegalArgumentException("Duplicate state: " + stateName);
        }
        S stateVal = stateResolver.apply(stateName);
        resolvedStates.put(stateName, stateVal);
        pendingStates.add(new PendingState<>(stateName, stateVal, stateSpec));
      }
    } else {
      throw new IllegalArgumentException("states must be a map/alist or list of state definitions");
    }

    int stateActionSeq = 0;
    for (PendingState<S> ps : pendingStates) {
      Map<String, Object> spec = ps.raw();
      StateType type = parseStateType(optionalString(spec.get("type")));
      if (type == StateType.INITIAL) {
        if (initialState != null) {
          throw new IllegalArgumentException("Multiple initial states declared");
        }
        initialState = ps.stateValue();
      }
      Duration timeout =
          parseDuration(firstOf(spec, "timeout", "timeoutMs", "timeout-ms"), "state.timeout");
      String timeoutTargetName = optionalString(firstOf(spec, "timeoutTarget", "timeout-target"));
      S timeoutTarget =
          timeoutTargetName == null
              ? null
              : lookupState(resolvedStates, timeoutTargetName, "state.timeoutTarget");
      Duration completionDelay =
          parseDuration(
              firstOf(spec, "completionDelay", "completionDelayMs", "completion-delay-ms"),
              "state.completionDelay");

      List<ActionDefinition> entryActions =
          parseActionList(
              machineId,
              "entry_" + ps.stateName(),
              firstOf(spec, "entryActions", "entry-actions", "onEntry", "on-entry"),
              opts,
              stateActionSeq);
      stateActionSeq += entryActions.size();
      List<ActionDefinition> exitActions =
          parseActionList(
              machineId,
              "exit_" + ps.stateName(),
              firstOf(spec, "exitActions", "exit-actions", "onExit", "on-exit"),
              opts,
              stateActionSeq);
      stateActionSeq += exitActions.size();
      List<ActionDefinition> duringActions =
          parseActionList(
              machineId,
              "during_" + ps.stateName(),
              firstOf(spec, "duringActions", "during-actions", "during"),
              opts,
              stateActionSeq);
      stateActionSeq += duringActions.size();

      stateDefs.add(
          StateDefinition.<S>builder()
              .state(ps.stateValue())
              .type(type)
              .entryActions(entryActions)
              .exitActions(exitActions)
              .duringActions(duringActions)
              .timeout(timeout)
              .timeoutTarget(timeoutTarget)
              .completionDelay(completionDelay)
              .description(optionalString(spec.get("description")))
              .build());
    }

    String explicitInitial =
        optionalString(firstOf(doc, "initialState", "initial-state", "initial"));
    if (explicitInitial != null) {
      S explicit = lookupState(resolvedStates, explicitInitial, "initialState");
      if (initialState != null && !Objects.equals(initialState, explicit)) {
        throw new IllegalArgumentException("Initial state declarations disagree");
      }
      initialState = explicit;
    }

    List<TransitionDefinition<S>> transitionDefs = new ArrayList<>();
    Object transRaw = doc.get("transitions");
    if (transRaw != null) {
      if (!(transRaw instanceof List<?> transList)) {
        throw new IllegalArgumentException("transitions must be a list");
      }
      int tIdx = 0;
      for (Object item : transList) {
        if (!(item instanceof Map<?, ?> tm)) {
          throw new IllegalArgumentException("Each transition must be an object/alist");
        }
        tIdx++;
        Map<String, Object> t = asStringMap(tm);
        String fromName = requireString(firstOf(t, "from", "source"), "transition.from");
        String toName = requireString(firstOf(t, "to", "target"), "transition.to");
        S from = lookupState(resolvedStates, fromName, "transition.from");
        S to = lookupState(resolvedStates, toName, "transition.to");

        String transitionId = optionalString(firstOf(t, "id", "transitionId", "transition-id"));
        if (transitionId == null || transitionId.isBlank()) {
          transitionId = "t_" + tIdx;
        }
        String event = optionalString(t.get("event"));
        int priority = parseInt(t.get("priority"), 0, "transition.priority");
        String transDesc = optionalString(t.get("description"));

        ConditionDefinition cond;
        if (t.containsKey("condition") && t.get("condition") != null) {
          cond = parseCondition(machineId, tIdx, t.get("condition"), opts);
        } else {
          cond = ConditionDefinition.always();
        }

        List<ActionDefinition> actions = new ArrayList<>();
        if (t.containsKey("actions") && t.get("actions") != null) {
          actions.addAll(parseActionList(machineId, "act_" + tIdx, t.get("actions"), opts, 0));
        }
        if (t.containsKey("action") && t.get("action") != null) {
          if (!(t.get("action") instanceof Map<?, ?> actMap)) {
            throw new IllegalArgumentException("transition.action must be an object/alist");
          }
          actions.add(
              parseSingleAction(
                  machineId, "act_" + tIdx + "_" + actions.size(), asStringMap(actMap), opts));
        }

        transitionDefs.add(
            TransitionDefinition.<S>builder()
                .transitionId(transitionId)
                .source(from)
                .target(to)
                .event(event)
                .condition(cond)
                .actions(actions)
                .priority(priority)
                .description(transDesc)
                .build());
      }
    }

    StateMachineDefinition<S> definition =
        StateMachineDefinition.<S>builder()
            .machineId(machineId)
            .name(name != null ? name : machineId)
            .description(description)
            .stateClass(stateClass)
            .initialState(initialState)
            .states(stateDefs)
            .transitions(transitionDefs)
            .build();
    DefinitionValidator.validate(definition);
    return definition;
  }

  private static ConditionDefinition parseCondition(
      String machineId, int tIdx, Object rawCond, CompileOptions opts) {
    if (rawCond instanceof String str) {
      String lower = str.trim().toLowerCase(Locale.ROOT);
      if ("always".equals(lower)) return ConditionDefinition.always();
      if ("auto".equals(lower)) {
        return ConditionDefinition.builder()
            .conditionId("auto_" + tIdx)
            .type(ConditionType.AUTO)
            .build();
      }
      throw new IllegalArgumentException("Unsupported shorthand condition: " + str);
    }
    if (!(rawCond instanceof Map<?, ?> m)) {
      throw new IllegalArgumentException("condition must be an object/alist or shorthand string");
    }
    Map<String, Object> condMap = asStringMap(m);
    String type =
        requireString(condMap.get("type"), "condition.type").trim().toLowerCase(Locale.ROOT);
    if (opts.conditionExtension() != null) {
      ConditionDefinition custom =
          opts.conditionExtension().compile(machineId, tIdx, type, condMap);
      if (custom != null) return custom;
    }
    String condId = optionalString(firstOf(condMap, "id", "conditionId", "condition-id"));
    if (condId == null || condId.isBlank()) condId = "cond_" + tIdx;
    Map<String, Object> params = extractParams(condMap.get("params"));

    return switch (type) {
      case "always" -> ConditionDefinition.always();
      case "auto" ->
          ConditionDefinition.builder()
              .conditionId(condId)
              .type(ConditionType.AUTO)
              .params(params)
              .build();
      case "rule" ->
          ConditionDefinition.builder()
              .conditionId(condId)
              .type(ConditionType.RULE)
              .expression(requireString(condMap.get("expression"), "condition.expression"))
              .params(params)
              .build();
      case "llm" ->
          ConditionDefinition.builder()
              .conditionId(condId)
              .type(ConditionType.LLM)
              .expression(
                  requireString(
                      firstOf(condMap, "expression", "promptRef", "prompt-ref"),
                      "condition.expression"))
              .expectation(optionalString(condMap.get("expectation")))
              .params(params)
              .build();
      case "composite" ->
          ConditionDefinition.builder()
              .conditionId(condId)
              .type(ConditionType.COMPOSITE)
              .expression(optionalString(condMap.get("expression")))
              .expectation(optionalString(condMap.get("expectation")))
              .params(params)
              .build();
      default -> throw new IllegalArgumentException("Unsupported condition type: " + type);
    };
  }

  private static List<ActionDefinition> parseActionList(
      String machineId, String prefix, Object rawActions, CompileOptions opts, int baseIdx) {
    if (rawActions == null) return List.of();
    if (rawActions instanceof Map<?, ?> single) {
      return List.of(
          parseSingleAction(machineId, prefix + "_" + baseIdx, asStringMap(single), opts));
    }
    if (!(rawActions instanceof List<?> list)) {
      throw new IllegalArgumentException("Actions field must be a list of action objects");
    }
    List<ActionDefinition> out = new ArrayList<>(list.size());
    int idx = baseIdx;
    for (Object item : list) {
      if (!(item instanceof Map<?, ?> m)) {
        throw new IllegalArgumentException("Each action must be an object/alist");
      }
      out.add(parseSingleAction(machineId, prefix + "_" + (idx++), asStringMap(m), opts));
    }
    return out;
  }

  private static ActionDefinition parseSingleAction(
      String machineId, String defaultId, Map<String, Object> actMap, CompileOptions opts) {
    String actionId = optionalString(firstOf(actMap, "id", "actionId", "action-id"));
    if (actionId == null || actionId.isBlank()) actionId = defaultId;
    String type =
        requireString(actMap.getOrDefault("type", "fixed"), "action.type")
            .trim()
            .toLowerCase(Locale.ROOT);
    if (opts.actionExtension() != null) {
      ActionDefinition custom = opts.actionExtension().compile(machineId, actionId, type, actMap);
      if (custom != null) return custom;
    }
    ActionType actionType =
        switch (type) {
          case "fixed" -> ActionType.FIXED;
          case "llm" -> ActionType.LLM;
          case "agent" -> ActionType.AGENT;
          case "flow" -> ActionType.FLOW;
          case "noop" -> ActionType.NOOP;
          default -> throw new IllegalArgumentException("Unsupported action type: " + type);
        };
    String handlerRef =
        optionalString(firstOf(actMap, "handlerRef", "handler-ref", "ref", "handler"));
    if (actionType != ActionType.NOOP && (handlerRef == null || handlerRef.isBlank())) {
      throw new IllegalArgumentException("action.handlerRef is required for action type " + type);
    }
    return ActionDefinition.builder()
        .actionId(actionId)
        .type(actionType)
        .handlerRef(handlerRef)
        .params(extractParams(actMap.get("params")))
        .description(optionalString(actMap.get("description")))
        .build();
  }

  private static StateType parseStateType(String raw) {
    if (raw == null || raw.isBlank()) return StateType.NORMAL;
    return switch (raw.trim().toLowerCase(Locale.ROOT)) {
      case "initial" -> StateType.INITIAL;
      case "normal" -> StateType.NORMAL;
      case "final" -> StateType.FINAL;
      default -> throw new IllegalArgumentException("Unsupported state type: " + raw);
    };
  }

  private static Duration parseDuration(Object raw, String label) {
    if (raw == null) return null;
    if (raw instanceof Duration d) return d;
    if (raw instanceof Number n) {
      return Duration.ofMillis(n.longValue());
    }
    if (raw instanceof String s) {
      String trimmed = s.trim();
      if (trimmed.isEmpty()) return null;
      if (trimmed.startsWith("PT") || trimmed.startsWith("P")) {
        return Duration.parse(trimmed);
      }
      return Duration.ofMillis(Long.parseLong(trimmed));
    }
    throw new IllegalArgumentException("Invalid duration for " + label + ": " + raw);
  }

  private static int parseInt(Object raw, int defaultVal, String label) {
    if (raw == null) return defaultVal;
    if (raw instanceof Number n) return n.intValue();
    try {
      return Integer.parseInt(String.valueOf(raw).trim());
    } catch (NumberFormatException err) {
      throw new IllegalArgumentException("Invalid integer for " + label + ": " + raw, err);
    }
  }

  private static Map<String, Object> extractParams(Object raw) {
    if (raw == null) return new LinkedHashMap<>();
    if (!(raw instanceof Map<?, ?> m)) {
      throw new IllegalArgumentException("params must be an object/alist");
    }
    return asStringMap(m);
  }

  private static Map<String, Object> asStringMap(Map<?, ?> raw) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (Map.Entry<?, ?> e : raw.entrySet()) {
      out.put(String.valueOf(e.getKey()), e.getValue());
    }
    return out;
  }

  private static Object firstOf(Map<String, Object> map, String... keys) {
    for (String k : keys) {
      if (map.containsKey(k) && map.get(k) != null) return map.get(k);
    }
    return null;
  }

  private static <S> S lookupState(Map<String, S> states, String name, String label) {
    S s = states.get(name);
    if (s == null) {
      throw new IllegalArgumentException("Undefined state for " + label + ": " + name);
    }
    return s;
  }

  private static String requireString(Object obj, String label) {
    String s = optionalString(obj);
    if (s == null || s.isBlank()) {
      throw new IllegalArgumentException("Missing required field: " + label);
    }
    return s;
  }

  private static String optionalString(Object obj) {
    return obj == null ? null : String.valueOf(obj);
  }
}
