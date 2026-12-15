package merak.fsm.definition;

import java.util.*;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.spi.ConditionType;

/**
 * Central model validation before any engine is published or instance created.
 *
 * @author zshuo336@gmail.com
 */
public final class DefinitionValidator {
  private DefinitionValidator() {}

  public static <S> void validate(StateMachineDefinition<S> definition) {
    Objects.requireNonNull(definition, "definition");
    require(
        definition.getMachineId() != null && !definition.getMachineId().isBlank(),
        "machineId is required");
    require(definition.getStateClass() != null, "stateClass is required");
    require(
        definition.getStateClass().isEnum() || definition.getStateClass() == String.class,
        "State values must be enum constants or non-blank strings");
    require(
        definition.getStates() != null && !definition.getStates().isEmpty(),
        "At least one state is required");
    require(definition.getTransitions() != null, "transitions are required");
    Set<S> states = new HashSet<>();
    int initialCount = 0;
    for (var state : definition.getStates()) {
      require(state != null && state.getState() != null, "Null state");
      require(definition.getStateClass().isInstance(state.getState()), "State type mismatch");
      if (state.getState() instanceof String strState) {
        require(!strState.isBlank(), "String state name cannot be blank");
      }
      require(states.add(state.getState()), "Duplicate state: " + state.getState());
      require(state.getType() != null, "State type is required");
      if (state.getType() == StateType.INITIAL) {
        initialCount++;
        require(
            Objects.equals(state.getState(), definition.getInitialState()),
            "Initial state declarations disagree");
      }
      validateActions(state.getEntryActions());
      validateActions(state.getExitActions());
      validateActions(state.getDuringActions());
      require(
          state.getTimeout() == null
              || !state.getTimeout().isNegative() && !state.getTimeout().isZero(),
          "Timeout must be positive");
      require(
          (state.getTimeout() == null) == (state.getTimeoutTarget() == null),
          "Timeout and target must be configured together");
      require(
          state.getCompletionDelay() == null || !state.getCompletionDelay().isNegative(),
          "Completion delay cannot be negative");
      require(
          state.getCompletionDelay() == null || state.getType() == StateType.FINAL,
          "Completion delay requires a final state");
    }
    require(
        initialCount <= 1 && states.contains(definition.getInitialState()),
        "Exactly one effective initial state is required");
    for (var state : definition.getStates())
      require(
          state.getTimeoutTarget() == null || states.contains(state.getTimeoutTarget()),
          "Undefined timeout target");
    Set<String> ids = new HashSet<>();
    Map<S, List<S>> auto = new HashMap<>();
    Map<S, Integer> degree = new HashMap<>();
    states.forEach(s -> degree.put(s, 0));
    for (var transition : definition.getTransitions()) {
      require(transition != null, "Null transition");
      require(
          states.contains(transition.getSource()) && states.contains(transition.getTarget()),
          "Undefined transition endpoint");
      require(
          !definition.isFinalState(transition.getSource()),
          "Final states cannot have outgoing transitions");
      require(
          transition.getTransitionId() != null
              && !transition.getTransitionId().isBlank()
              && ids.add(transition.getTransitionId()),
          "Missing or duplicate transition ID");
      require(
          transition.getEvent() == null || !transition.getEvent().isBlank(),
          "Event cannot be blank");
      validateActions(transition.getActions());
      var condition = transition.getCondition();
      if (condition != null) {
        require(condition.getType() != null, "Condition type is required");
        if (condition.getType() == ConditionType.RULE)
          RuleConditionEvaluator.validate(condition.getExpression());
        if (condition.getType() == ConditionType.AUTO) {
          require(!transition.isEventTriggered(), "AUTO cannot also declare an event");
          auto.computeIfAbsent(transition.getSource(), s -> new ArrayList<>())
              .add(transition.getTarget());
          degree.compute(transition.getTarget(), (s, count) -> count + 1);
        }
      }
    }
    var queue = new ArrayDeque<S>();
    degree.forEach(
        (s, count) -> {
          if (count == 0) queue.add(s);
        });
    int visited = 0;
    while (!queue.isEmpty()) {
      S state = queue.remove();
      visited++;
      for (S target : auto.getOrDefault(state, List.of()))
        if (degree.compute(target, (s, count) -> count - 1) == 0) queue.add(target);
    }
    require(visited == states.size(), "AUTO cycle is not allowed");
  }

  private static void validateActions(List<ActionDefinition> actions) {
    require(actions != null, "Action list cannot be null");
    for (var action : actions)
      require(action != null && action.getType() != null, "Action and type are required");
  }

  private static void require(boolean valid, String message) {
    if (!valid) throw new IllegalArgumentException(message);
  }
}
