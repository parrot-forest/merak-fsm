package merak.fsm.spring.registry;

import merak.fsm.definition.*;
import merak.fsm.spring.annotation.*;
import merak.fsm.spi.ActionType;
import merak.fsm.spi.ConditionType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.annotation.AnnotationUtils;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;

/**
 * @author zshuo336@gmail.com
 *
 * FSM Annotation Scanner - Scans beans for FSM annotations and builds definitions
 */
@Slf4j
public class FSMAnnotationScanner implements BeanPostProcessor {

    private final Map<String, StateMachineDefinition<?>> scannedDefinitions = new HashMap<>();

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        Class<?> targetClass = AopUtils.getTargetClass(bean);
        FSMDefinition fsmDef = AnnotationUtils.findAnnotation(targetClass, FSMDefinition.class);

        if (fsmDef != null) {
            try {
                StateMachineDefinition<?> definition = scanDefinition(targetClass, fsmDef);
                scannedDefinitions.put(fsmDef.machineId(), definition);
                log.info("Scanned FSM definition: machineId={}, states={}, transitions={}",
                        fsmDef.machineId(), definition.getStates().size(), definition.getTransitions().size());
            } catch (Exception e) {
                log.error("Error scanning FSM definition: beanName={}", beanName, e);
            }
        }

        return bean;
    }

    /**
     * Get all scanned definitions
     */
    public Map<String, StateMachineDefinition<?>> getScannedDefinitions() {
        return Collections.unmodifiableMap(scannedDefinitions);
    }

    /**
     * Get a specific scanned definition
     */
    @SuppressWarnings("unchecked")
    public <S> StateMachineDefinition<S> getDefinition(String machineId) {
        return (StateMachineDefinition<S>) scannedDefinitions.get(machineId);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private StateMachineDefinition<?> scanDefinition(Class<?> clazz, FSMDefinition fsmDef) {
        Class<? extends Enum<?>> stateEnumClass = fsmDef.stateEnum();

        List<StateDefinition> states = new ArrayList<>();
        List<TransitionDefinition> transitions = new ArrayList<>();
        Object initialState = null;

        // Scan methods for state and transition annotations
        for (Method method : clazz.getDeclaredMethods()) {
            // Scan @FSMState
            FSMState stateAnnotation = AnnotationUtils.findAnnotation(method, FSMState.class);
            if (stateAnnotation != null) {
                StateDefinition stateDef = scanState(method, stateAnnotation, stateEnumClass);
                states.add(stateDef);

                if (stateDef.getType() == StateType.INITIAL) {
                    initialState = stateDef.getState();
                }
            }

            // Scan @FSMTransition (single)
            FSMTransition transitionAnnotation = AnnotationUtils.findAnnotation(method, FSMTransition.class);
            if (transitionAnnotation != null) {
                transitions.add(scanTransition(method, transitionAnnotation, stateEnumClass));
            }

            // Scan @FSMTransitions (multiple)
            FSMTransitions transitionsAnnotation = AnnotationUtils.findAnnotation(method, FSMTransitions.class);
            if (transitionsAnnotation != null) {
                for (FSMTransition ta : transitionsAnnotation.value()) {
                    transitions.add(scanTransition(method, ta, stateEnumClass));
                }
            }
        }

        // If no initial state found, use first state
        if (initialState == null && !states.isEmpty()) {
            initialState = states.get(0).getState();
        }

        return StateMachineDefinition.builder()
                .machineId(fsmDef.machineId())
                .name(fsmDef.name().isEmpty() ? fsmDef.machineId() : fsmDef.name())
                .description(fsmDef.description())
                .stateClass((Class) stateEnumClass)
                .initialState(initialState)
                .states(states)
                .transitions(transitions)
                .build();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private StateDefinition scanState(Method method, FSMState stateAnnotation, Class<? extends Enum<?>> stateEnumClass) {
        Object stateValue = Enum.valueOf((Class) stateEnumClass, stateAnnotation.value());

        // Scan entry, exit, and during actions
        List<ActionDefinition> entryActions = new ArrayList<>();
        List<ActionDefinition> exitActions = new ArrayList<>();
        List<ActionDefinition> duringActions = new ArrayList<>();

        OnEntry onEntry = AnnotationUtils.findAnnotation(method, OnEntry.class);
        if (onEntry != null) {
            for (Action action : onEntry.value()) {
                entryActions.add(convertAction(action));
            }
        }

        OnExit onExit = AnnotationUtils.findAnnotation(method, OnExit.class);
        if (onExit != null) {
            for (Action action : onExit.value()) {
                exitActions.add(convertAction(action));
            }
        }

        During during = AnnotationUtils.findAnnotation(method, During.class);
        if (during != null) {
            for (Action action : during.value()) {
                duringActions.add(convertAction(action));
            }
        }

        // Handle timeout
        Duration timeout = null;
        Object timeoutTarget = null;
        if (stateAnnotation.timeoutMs() > 0) {
            timeout = Duration.ofMillis(stateAnnotation.timeoutMs());
            if (!stateAnnotation.timeoutTarget().isEmpty()) {
                timeoutTarget = Enum.valueOf((Class) stateEnumClass, stateAnnotation.timeoutTarget());
            }
        }

        // Handle completion delay (only for FINAL states)
        Duration completionDelay = null;
        if (stateAnnotation.completionDelayMs() > 0 && stateAnnotation.type() == StateType.FINAL) {
            completionDelay = Duration.ofMillis(stateAnnotation.completionDelayMs());
        }

        return StateDefinition.builder()
                .state(stateValue)
                .type(stateAnnotation.type())
                .entryActions(entryActions)
                .exitActions(exitActions)
                .duringActions(duringActions)
                .timeout(timeout)
                .timeoutTarget(timeoutTarget)
                .completionDelay(completionDelay)
                .description(stateAnnotation.description())
                .build();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private TransitionDefinition scanTransition(Method method, FSMTransition transitionAnnotation,
                                                 Class<? extends Enum<?>> stateEnumClass) {
        Object sourceState = Enum.valueOf((Class) stateEnumClass, transitionAnnotation.from());
        Object targetState = Enum.valueOf((Class) stateEnumClass, transitionAnnotation.to());

        // Convert condition
        ConditionDefinition condition = convertCondition(transitionAnnotation.condition());

        // Scan transition actions
        List<ActionDefinition> actions = new ArrayList<>();
        OnTransition onTransition = AnnotationUtils.findAnnotation(method, OnTransition.class);
        if (onTransition != null) {
            for (Action action : onTransition.value()) {
                actions.add(convertAction(action));
            }
        }

        String transitionId = transitionAnnotation.from() + "_to_" + transitionAnnotation.to();

        return TransitionDefinition.builder()
                .transitionId(transitionId)
                .source(sourceState)
                .target(targetState)
                .event(transitionAnnotation.event().isEmpty() ? null : transitionAnnotation.event())
                .condition(condition)
                .actions(actions)
                .priority(transitionAnnotation.priority())
                .description(transitionAnnotation.description())
                .build();
    }

    private ActionDefinition convertAction(Action action) {
        return ActionDefinition.builder()
                .actionId("action_" + System.nanoTime())
                .type(action.type())
                .handlerRef(action.ref())
                .description(action.description())
                .build();
    }

    private ConditionDefinition convertCondition(Condition condition) {
        if (condition.type() == ConditionType.ALWAYS && condition.expr().isEmpty()) {
            return ConditionDefinition.always();
        }

        return ConditionDefinition.builder()
                .conditionId("cond_" + System.nanoTime())
                .type(condition.type())
                .expression(condition.expr())
                .expectation(condition.expectation())
                .build();
    }
}
