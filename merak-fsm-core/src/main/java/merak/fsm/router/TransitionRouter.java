package merak.fsm.router;

import merak.fsm.definition.ConditionDefinition;
import merak.fsm.definition.StateMachineDefinition;
import merak.fsm.definition.TransitionDefinition;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.ConditionResult;
import merak.fsm.spi.ConditionType;
import lombok.extern.slf4j.Slf4j;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * Transition Router - Decides which transition to take
 *
 * @param <S> State enum type
 * @param <C> Context type
 */
@Slf4j
public class TransitionRouter<S, C> {

    private final StateMachineDefinition<S> definition;
    private final Map<ConditionType, ConditionEvaluator<C>> evaluatorMap = new HashMap<>();

    public TransitionRouter(StateMachineDefinition<S> definition) {
        this.definition = definition;
    }

    /**
     * Register a condition evaluator
     *
     * @param evaluator evaluator to register
     */
    public void registerEvaluator(ConditionEvaluator<C> evaluator) {
        evaluatorMap.put(evaluator.supportedType(), evaluator);
        log.info("Registered ConditionEvaluator: type={}, evaluator={}",
                evaluator.supportedType(), evaluator.getClass().getName());
    }

    /**
     * Route based on event
     *
     * @param currentState current state
     * @param event        event name
     * @param context      current context
     * @return matching transition or null
     */
    public RouteResult<S> route(S currentState, String event, C context) {
        List<TransitionDefinition<S>> transitions = definition.getTransitionsFrom(currentState);

        // Filter by event and sort by priority
        List<TransitionDefinition<S>> eventTransitions = transitions.stream()
                .filter(t -> t.isEventTriggered() && t.getEvent().equals(event))
                .sorted(Comparator.comparingInt(TransitionDefinition<S>::getPriority).reversed())
                .toList();

        for (TransitionDefinition<S> transition : eventTransitions) {
            ConditionResult condResult = evaluateCondition(transition.getCondition(), context);

            if (condResult.isSatisfied()) {
                log.info("Route matched: event={}, transition={}, from={}, to={}",
                        event, transition.getTransitionId(), currentState, transition.getTarget());
                return RouteResult.matched(transition, condResult);
            }
        }

        log.debug("No route matched for event: event={}, currentState={}", event, currentState);
        return RouteResult.notMatched();
    }

    /**
     * Auto-route based on conditions (no event required)
     *
     * @param currentState current state
     * @param context      current context
     * @return matching transition or null
     */
    public RouteResult<S> autoRoute(S currentState, C context) {
        List<TransitionDefinition<S>> transitions = definition.getTransitionsFrom(currentState);

        // Filter condition-based transitions and sort by priority
        List<TransitionDefinition<S>> conditionTransitions = transitions.stream()
                .filter(t -> !t.isEventTriggered() && t.isConditionBased())
                .sorted(Comparator.comparingInt(TransitionDefinition<S>::getPriority).reversed())
                .toList();

        for (TransitionDefinition<S> transition : conditionTransitions) {
            ConditionResult condResult = evaluateCondition(transition.getCondition(), context);

            if (condResult.isSatisfied()) {
                log.info("Auto-route matched: transition={}, from={}, to={}, branch={}",
                        transition.getTransitionId(), currentState, transition.getTarget(),
                        condResult.getMatchedBranch());
                return RouteResult.matched(transition, condResult);
            }
        }

        log.debug("No auto-route matched for state: currentState={}", currentState);
        return RouteResult.notMatched();
    }

    /**
     * Route for timeout
     *
     * @param currentState current state
     * @return timeout transition or null
     */
    public RouteResult<S> timeoutRoute(S currentState) {
        var stateDef = definition.getStateDefinition(currentState);
        if (stateDef == null || stateDef.getTimeoutTarget() == null) {
            return RouteResult.notMatched();
        }

        // Create a virtual timeout transition
        TransitionDefinition<S> timeoutTransition = TransitionDefinition.<S>builder()
                .transitionId("timeout_" + currentState)
                .source(currentState)
                .target(stateDef.getTimeoutTarget())
                .description("Timeout transition")
                .build();

        log.info("Timeout route: from={}, to={}", currentState, stateDef.getTimeoutTarget());
        return RouteResult.matched(timeoutTransition, ConditionResult.satisfied());
    }

    /**
     * Find AUTO transition - transitions that execute immediately after @OnEntry
     * These transitions don't wait for user input or events
     *
     * @param currentState current state
     * @return AUTO transition or not matched
     */
    public RouteResult<S> findAutoTransition(S currentState) {
        List<TransitionDefinition<S>> transitions = definition.getTransitionsFrom(currentState);

        // Find transitions with AUTO condition type
        List<TransitionDefinition<S>> autoTransitions = transitions.stream()
                .filter(t -> t.getCondition() != null && t.getCondition().getType() == ConditionType.AUTO)
                .sorted(Comparator.comparingInt(TransitionDefinition<S>::getPriority).reversed())
                .toList();

        if (!autoTransitions.isEmpty()) {
            TransitionDefinition<S> autoTransition = autoTransitions.get(0);
            log.info("Auto transition found: from={}, to={}, transitionId={}",
                    currentState, autoTransition.getTarget(), autoTransition.getTransitionId());
            return RouteResult.matched(autoTransition, ConditionResult.satisfied());
        }

        return RouteResult.notMatched();
    }

    private ConditionResult evaluateCondition(ConditionDefinition condition, C context) {
        if (condition == null || condition.getType() == ConditionType.ALWAYS) {
            return ConditionResult.satisfied();
        }

        ConditionEvaluator<C> evaluator = evaluatorMap.get(condition.getType());
        if (evaluator == null) {
            log.warn("No evaluator for condition type: {}", condition.getType());
            return ConditionResult.notSatisfied("No evaluator for type: " + condition.getType());
        }

        return evaluator.evaluate(condition, context);
    }
}
