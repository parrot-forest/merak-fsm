package merak.fsm.definition;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import merak.fsm.core.ContextValues;

/**
 * Isolated definitions and a deterministic fingerprint independent of generated action IDs.
 *
 * @author zshuo336@gmail.com
 */
public final class DefinitionSnapshots {
  private DefinitionSnapshots() {}

  @SuppressWarnings("unchecked")
  public static ActionDefinition action(ActionDefinition a) {
    return new ActionDefinition(
        a.getActionId(),
        a.getType(),
        a.getHandlerRef(),
        (Map<String, Object>) ContextValues.copy(a.getParams()),
        a.getDescription());
  }

  @SuppressWarnings("unchecked")
  public static ConditionDefinition condition(ConditionDefinition c) {
    return c == null
        ? null
        : new ConditionDefinition(
            c.getConditionId(),
            c.getType(),
            c.getExpression(),
            c.getExpectation(),
            (Map<String, Object>) ContextValues.copy(c.getParams()));
  }

  public static <S> TransitionDefinition<S> transition(TransitionDefinition<S> t) {
    return new TransitionDefinition<>(
        t.getTransitionId(),
        t.getSource(),
        t.getTarget(),
        t.getEvent(),
        condition(t.getCondition()),
        t.getActions().stream().map(DefinitionSnapshots::action).toList(),
        t.getPriority(),
        t.getDescription());
  }

  public static <S> StateMachineDefinition<S> copy(StateMachineDefinition<S> d) {
    return StateMachineDefinition.<S>builder()
        .machineId(d.getMachineId())
        .name(d.getName())
        .description(d.getDescription())
        .stateClass(d.getStateClass())
        .initialState(d.getInitialState())
        .states(
            d.getStates().stream()
                .map(
                    s ->
                        StateDefinition.<S>builder()
                            .state(s.getState())
                            .type(s.getType())
                            .entryActions(
                                s.getEntryActions().stream()
                                    .map(DefinitionSnapshots::action)
                                    .toList())
                            .exitActions(
                                s.getExitActions().stream()
                                    .map(DefinitionSnapshots::action)
                                    .toList())
                            .duringActions(
                                s.getDuringActions().stream()
                                    .map(DefinitionSnapshots::action)
                                    .toList())
                            .timeout(s.getTimeout())
                            .timeoutTarget(s.getTimeoutTarget())
                            .completionDelay(s.getCompletionDelay())
                            .description(s.getDescription())
                            .build())
                .toList())
        .transitions(d.getTransitions().stream().map(DefinitionSnapshots::transition).toList())
        .build();
  }

  public static String fingerprint(StateMachineDefinition<?> d) {
    var values = new ArrayList<Object>();
    values.add(d.getMachineId());
    values.add(d.getStateClass().getName());
    values.add(d.getInitialState());
    var states = new ArrayList<Object>();
    for (var s : d.getStates())
      states.add(
          Arrays.asList(
              s.getState(),
              s.getType(),
              s.getTimeout(),
              s.getTimeoutTarget(),
              s.getCompletionDelay(),
              actions(s.getEntryActions()),
              actions(s.getDuringActions()),
              actions(s.getExitActions())));
    states.sort(Comparator.comparing(DefinitionSnapshots::canonical));
    values.add(states);
    var transitions = new ArrayList<Object>();
    for (var t : d.getTransitions()) {
      var c = t.getCondition();
      transitions.add(
          Arrays.asList(
              t.getTransitionId(),
              t.getSource(),
              t.getTarget(),
              t.getEvent(),
              t.getPriority(),
              c == null
                  ? null
                  : Arrays.asList(
                      c.getType(), c.getExpression(), c.getExpectation(), c.getParams()),
              actions(t.getActions())));
    }
    transitions.sort(Comparator.comparing(DefinitionSnapshots::canonical));
    values.add(transitions);
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256")
                  .digest(canonical(values).getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException ex) {
      throw new IllegalStateException(ex);
    }
  }

  /** Stable, unambiguous identities independent of reflection/annotation rendering order. */
  public static String identity(Object... fields) {
    return UUID.nameUUIDFromBytes(canonical(Arrays.asList(fields)).getBytes(StandardCharsets.UTF_8))
        .toString();
  }

  public static String transitionIdentity(
      String event, ConditionDefinition condition, int priority, List<ActionDefinition> actions) {
    Object guard =
        condition == null
            ? null
            : Arrays.asList(
                condition.getType(),
                condition.getExpression(),
                condition.getExpectation(),
                condition.getParams());
    return identity(event, guard, priority, actions(actions));
  }

  private static String actions(List<ActionDefinition> actions) {
    return canonical(
        actions.stream()
            .map(
                a ->
                    List.of(
                        String.valueOf(a.getType()),
                        String.valueOf(a.getHandlerRef()),
                        canonical(a.getParams())))
            .toList());
  }

  private static String canonical(Object value) {
    if (value == null) return "null";
    if (value instanceof Enum<?> item)
      return item.getDeclaringClass().getName() + ":" + item.name();
    if (value instanceof Set<?> items)
      return "set"
          + canonical(items.stream().map(DefinitionSnapshots::canonical).sorted().toList());
    if (value instanceof Map<?, ?> map) {
      var entries =
          map.entrySet().stream()
              .map(e -> canonical(Arrays.asList(e.getKey(), e.getValue())))
              .sorted()
              .toList();
      return "map" + canonical(entries);
    }
    if (value instanceof Collection<?> collection) {
      StringBuilder result = new StringBuilder("list[");
      for (Object item : collection) {
        var text = canonical(item);
        result.append(text.length()).append(':').append(text);
      }
      return result.append(']').toString();
    }
    return value.getClass().getName() + ":" + value;
  }
}
