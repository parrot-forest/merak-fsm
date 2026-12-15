package merak.fsm.spring.registry;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import merak.fsm.definition.*;
import merak.fsm.spi.ConditionType;
import merak.fsm.spring.annotation.*;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.ReflectionUtils;

/**
 * @author zshuo336@gmail.com
 *     <p>FSM Annotation Scanner - Scans beans for FSM annotations and builds definitions
 */
@Slf4j
public class FSMAnnotationScanner implements BeanPostProcessor {

  private final Map<String, StateMachineDefinition<?>> scannedDefinitions = new LinkedHashMap<>();
  private final Map<String, String> owners = new HashMap<>();

  @Override
  public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
    Class<?> targetClass = AopUtils.getTargetClass(bean);
    FSMDefinition fsmDef = AnnotationUtils.findAnnotation(targetClass, FSMDefinition.class);

    if (fsmDef != null) {
      try {
        StateMachineDefinition<?> definition = scanDefinition(targetClass, fsmDef);
        DefinitionValidator.validate(definition);
        String owner = owners.putIfAbsent(fsmDef.machineId(), beanName);
        if (owner != null && !owner.equals(beanName))
          throw new IllegalArgumentException("Duplicate machine ID: " + fsmDef.machineId());
        scannedDefinitions.put(fsmDef.machineId(), DefinitionSnapshots.copy(definition));
        log.info(
            "Scanned FSM definition: machineId={}, states={}, transitions={}",
            fsmDef.machineId(),
            definition.getStates().size(),
            definition.getTransitions().size());
      } catch (Exception e) {
        throw new BeanCreationException(
            beanName, "Invalid FSM definition: " + fsmDef.machineId(), e);
      }
    }

    return bean;
  }

  /** Get all scanned definitions */
  public Map<String, StateMachineDefinition<?>> getScannedDefinitions() {
    Map<String, StateMachineDefinition<?>> copies = new LinkedHashMap<>();
    scannedDefinitions.forEach(
        (id, definition) -> copies.put(id, DefinitionSnapshots.copy(definition)));
    return Collections.unmodifiableMap(copies);
  }

  /** Get a specific scanned definition */
  @SuppressWarnings("unchecked")
  public <S> StateMachineDefinition<S> getDefinition(String machineId) {
    var value = scannedDefinitions.get(machineId);
    return value == null ? null : (StateMachineDefinition<S>) DefinitionSnapshots.copy(value);
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private StateMachineDefinition<?> scanDefinition(Class<?> clazz, FSMDefinition fsmDef) {
    Class<? extends Enum<?>> stateEnumClass = fsmDef.stateEnum();

    List<StateDefinition> states = new ArrayList<>();
    List<TransitionDefinition> transitions = new ArrayList<>();
    Object initialState = null;

    // Scan methods for state and transition annotations
    for (Method method :
        Arrays.stream(ReflectionUtils.getUniqueDeclaredMethods(clazz))
            .filter(m -> !m.isBridge() && !m.isSynthetic())
            .sorted(Comparator.comparing(Method::toGenericString))
            .toList()) {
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
      FSMTransition transitionAnnotation =
          AnnotationUtils.findAnnotation(method, FSMTransition.class);
      if (transitionAnnotation != null) {
        transitions.add(scanTransition(method, transitionAnnotation, stateEnumClass));
      }

      // Scan @FSMTransitions (multiple)
      FSMTransitions transitionsAnnotation =
          AnnotationUtils.findAnnotation(method, FSMTransitions.class);
      if (transitionsAnnotation != null) {
        for (FSMTransition ta : transitionsAnnotation.value()) {
          transitions.add(scanTransition(method, ta, stateEnumClass));
        }
      }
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
  private StateDefinition scanState(
      Method method, FSMState stateAnnotation, Class<? extends Enum<?>> stateEnumClass) {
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

    // Handle timeout (fail-fast on invalid negative or half-configured timeouts)
    Duration timeout = null;
    Object timeoutTarget = null;
    if (stateAnnotation.timeoutMs() < 0) {
      throw new IllegalArgumentException(
          "timeoutMs cannot be negative on state " + stateAnnotation.value());
    }
    if (stateAnnotation.timeoutMs() > 0) {
      timeout = Duration.ofMillis(stateAnnotation.timeoutMs());
      if (stateAnnotation.timeoutTarget().isEmpty()) {
        throw new IllegalArgumentException(
            "timeoutTarget is required when timeoutMs > 0 on state " + stateAnnotation.value());
      }
      timeoutTarget = Enum.valueOf((Class) stateEnumClass, stateAnnotation.timeoutTarget());
    } else if (!stateAnnotation.timeoutTarget().isEmpty()) {
      throw new IllegalArgumentException(
          "timeoutMs > 0 is required when timeoutTarget is set on state "
              + stateAnnotation.value());
    }

    // Handle completion delay (only valid for FINAL states; fail-fast otherwise)
    Duration completionDelay = null;
    if (stateAnnotation.completionDelayMs() < 0) {
      throw new IllegalArgumentException(
          "completionDelayMs cannot be negative on state " + stateAnnotation.value());
    }
    if (stateAnnotation.completionDelayMs() > 0) {
      if (stateAnnotation.type() != StateType.FINAL) {
        throw new IllegalArgumentException(
            "completionDelayMs requires StateType.FINAL on state " + stateAnnotation.value());
      }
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
  private TransitionDefinition scanTransition(
      Method method, FSMTransition transitionAnnotation, Class<? extends Enum<?>> stateEnumClass) {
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

    String transitionId =
        transitionAnnotation.from()
            + "_to_"
            + transitionAnnotation.to()
            + "_"
            + method.getName()
            + "_"
            + DefinitionSnapshots.identity(
                method.getDeclaringClass().getName(),
                method.getName(),
                Arrays.stream(method.getParameterTypes()).map(Class::getName).toList(),
                DefinitionSnapshots.transitionIdentity(
                    transitionAnnotation.event(),
                    condition,
                    transitionAnnotation.priority(),
                    actions));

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
        .actionId("action_" + DefinitionSnapshots.identity(action.type(), action.ref()))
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
        .conditionId(
            "cond_"
                + DefinitionSnapshots.identity(
                    condition.type(), condition.expr(), condition.expectation()))
        .type(condition.type())
        .expression(condition.expr())
        .expectation(condition.expectation())
        .build();
  }
}
