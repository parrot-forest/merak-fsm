package merak.fsm.router;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import merak.fsm.definition.*;
import merak.fsm.spi.*;

/**
 * Indexed and preordered routing over an isolated model snapshot.
 *
 * @author zshuo336@gmail.com
 */
public class TransitionRouter<S, C> {
  private final String modelFingerprint;
  private final Map<S, List<TransitionDefinition<S>>> outgoing = new HashMap<>();
  private final Map<S, StateDefinition<S>> states = new HashMap<>();
  private final Map<ConditionType, ConditionEvaluator<C>> evaluators = new ConcurrentHashMap<>();

  public TransitionRouter(StateMachineDefinition<S> definition) {
    var snapshot = DefinitionSnapshots.copy(definition);
    modelFingerprint =
        snapshot.getStateClass() == null ? null : DefinitionSnapshots.fingerprint(snapshot);
    snapshot.getStates().forEach(s -> states.put(s.getState(), s));
    for (var transition : snapshot.getTransitions())
      outgoing.computeIfAbsent(transition.getSource(), s -> new ArrayList<>()).add(transition);
    outgoing
        .values()
        .forEach(
            list ->
                list.sort(
                    Comparator.<TransitionDefinition<S>>comparingInt(
                            TransitionDefinition::getPriority)
                        .reversed()
                        .thenComparing(TransitionDefinition::getTransitionId)));
  }

  private boolean frozen;

  public synchronized void freeze() {
    frozen = true;
  }

  public synchronized void registerEvaluator(ConditionEvaluator<C> evaluator) {
    if (frozen) throw new IllegalStateException("Condition bindings are frozen");
    Objects.requireNonNull(evaluator);
    if (evaluators.putIfAbsent(evaluator.supportedType(), evaluator) != null)
      throw new IllegalArgumentException("Duplicate evaluator for " + evaluator.supportedType());
  }

  public boolean matchesDefinition(StateMachineDefinition<S> candidate) {
    return modelFingerprint != null
        && modelFingerprint.equals(DefinitionSnapshots.fingerprint(candidate));
  }

  public void validateConditions(StateMachineDefinition<S> definition) {
    for (var t : definition.getTransitions()) {
      var c = t.getCondition();
      if (c != null
          && c.getType() != ConditionType.ALWAYS
          && c.getType() != ConditionType.AUTO
          && !evaluators.containsKey(c.getType()))
        throw new IllegalArgumentException("Missing evaluator: " + c.getType());
    }
  }

  public RouteResult<S> route(S state, String event, C context) {
    for (var t : outgoing.getOrDefault(state, List.of())) {
      if (!t.isEventTriggered() || !t.getEvent().equals(event)) continue;
      var result = evaluate(t.getCondition(), context);
      if (result.isSatisfied()) return matched(t, result);
    }
    return RouteResult.notMatched();
  }

  public RouteResult<S> autoRoute(S state, C context) {
    for (var t : outgoing.getOrDefault(state, List.of())) {
      if (t.isEventTriggered()
          || t.getCondition() != null && t.getCondition().getType() == ConditionType.AUTO) continue;
      var result = evaluate(t.getCondition(), context);
      if (result.isSatisfied()) return matched(t, result);
    }
    return RouteResult.notMatched();
  }

  public RouteResult<S> timeoutRoute(S state) {
    var definition = states.get(state);
    if (definition == null || definition.getTimeoutTarget() == null)
      return RouteResult.notMatched();
    return RouteResult.matched(
        TransitionDefinition.<S>builder()
            .transitionId("timeout_" + state)
            .source(state)
            .target(definition.getTimeoutTarget())
            .build(),
        ConditionResult.satisfied());
  }

  public RouteResult<S> findAutoTransition(S state) {
    for (var t : outgoing.getOrDefault(state, List.of()))
      if (!t.isEventTriggered()
          && t.getCondition() != null
          && t.getCondition().getType() == ConditionType.AUTO)
        return matched(t, ConditionResult.satisfied());
    return RouteResult.notMatched();
  }

  private RouteResult<S> matched(TransitionDefinition<S> transition, ConditionResult condition) {
    return RouteResult.matched(DefinitionSnapshots.transition(transition), condition);
  }

  private ConditionResult evaluate(ConditionDefinition condition, C context) {
    if (condition == null) return ConditionResult.satisfied();
    var evaluator = evaluators.get(condition.getType());
    if (evaluator == null && condition.getType() == ConditionType.ALWAYS)
      return ConditionResult.satisfied();
    if (evaluator == null)
      throw new IllegalStateException("No evaluator for " + condition.getType());
    return Objects.requireNonNull(
        evaluator.evaluate(DefinitionSnapshots.condition(condition), context),
        "Evaluator returned null");
  }
}
