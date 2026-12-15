package merak.fsm.spring.registry;

import java.time.Clock;
import java.util.*;
import merak.fsm.core.*;
import merak.fsm.definition.StateMachineDefinition;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import merak.fsm.spring.config.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ResolvableType;

/**
 * One validated assembly path, machine-scoped extensions and fail-fast initialization.
 *
 * @author zshuo336@gmail.com
 */
public class FSMEngineFactory implements SmartInitializingSingleton {
  private final StateMachineRegistry registry;
  private final FSMAnnotationScanner scanner;

  @Autowired(required = false)
  private List<ConditionEvaluator<?>> conditionEvaluators = List.of();

  @Autowired(required = false)
  private List<ActionHandler<?>> actionHandlers = List.of();

  @Autowired(required = false)
  private List<FSMContextBinding<?>> contextBindings = List.of();

  @Autowired(required = false)
  private List<FSMPersistenceBinding<?, ?>> storageBindings = List.of();

  @Autowired(required = false)
  private PersistenceProvider<?, ?> persistenceProvider;

  @Autowired(required = false)
  private FSMProperties properties = new FSMProperties();

  @Autowired(required = false)
  private Clock clock = Clock.systemUTC();

  @Autowired(required = false)
  private ExecutionListener<?> executionListener;

  public FSMEngineFactory(StateMachineRegistry registry, FSMAnnotationScanner scanner) {
    this.registry = registry;
    this.scanner = scanner;
  }

  public void afterSingletonsInstantiated() {
    properties.executionOptions();
    for (var definition : scanner.getScannedDefinitions().values())
      registry.register(createEngine(definition, null));
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  public <S, C> StateMachineEngine<S, C> createEngine(
      StateMachineDefinition<S> definition, PersistenceProvider<S, C> customPersistence) {
    var matches =
        contextBindings.stream()
            .filter(b -> b.machineId().equals(definition.getMachineId()))
            .toList();
    if (matches.size() > 1)
      throw new IllegalArgumentException(
          "Duplicate context binding for " + definition.getMachineId());
    ContextAdapter<C> adapter =
        matches.isEmpty()
            ? ContextValues.mapAdapter()
            : (ContextAdapter<C>) matches.get(0).adapter();
    Class<?> contextType = matches.isEmpty() ? Map.class : matches.get(0).contextType();
    var builder =
        StateMachineBuilder.<S, C>fromDefinition(definition)
            .contextAdapter(adapter)
            .clock(clock)
            .executionOptions(properties.executionOptions());
    for (var evaluator : conditionEvaluators)
      if (supports(evaluator.supportedMachineIds(), definition.getMachineId())) {
        checkContext(evaluator, ConditionEvaluator.class, contextType);
        builder.conditionEvaluator((ConditionEvaluator<C>) evaluator);
      }
    for (var handler : actionHandlers)
      if (supports(handler.supportedMachineIds(), definition.getMachineId())) {
        checkContext(handler, ActionHandler.class, contextType);
        builder.actionHandler((ActionHandler<C>) handler);
      }
    var selected =
        storageBindings.stream()
            .filter(b -> b.machineId().equals(definition.getMachineId()))
            .toList();
    if (selected.size() > 1)
      throw new IllegalArgumentException(
          "Duplicate storage binding for " + definition.getMachineId());
    if (!selected.isEmpty() && !selected.get(0).contextType().isAssignableFrom(contextType))
      throw new IllegalArgumentException(
          "Storage binding context type mismatch for " + definition.getMachineId());
    PersistenceProvider<S, C> storage =
        customPersistence != null
            ? customPersistence
            : !selected.isEmpty()
                ? (PersistenceProvider<S, C>) selected.get(0).provider()
                : persistenceProvider != null
                    ? (PersistenceProvider<S, C>) persistenceProvider
                    : new InMemoryPersistence<>(adapter, properties.getMaxInstances());
    Class<?> storedState =
        ResolvableType.forInstance(storage)
            .as(PersistenceProvider.class)
            .getGeneric(0)
            .resolve(Object.class);
    if (storedState != Object.class
        && definition.getStateClass() != null
        && !storedState.isAssignableFrom(definition.getStateClass()))
      throw new IllegalArgumentException(
          "Storage state type mismatch for " + definition.getMachineId());
    Class<?> storedContext =
        ResolvableType.forInstance(storage)
            .as(PersistenceProvider.class)
            .getGeneric(1)
            .resolve(Object.class);
    if (storedContext != Object.class && !storedContext.isAssignableFrom(contextType))
      throw new IllegalArgumentException(
          "Storage context type mismatch for " + definition.getMachineId());
    if (executionListener != null) {
      builder.executionListener((ExecutionListener<S>) executionListener);
    }
    return builder.persistence(storage).build();
  }

  private static boolean supports(Set<String> ids, String machineId) {
    return ids == null || ids.isEmpty() || ids.contains(machineId);
  }

  private static void checkContext(Object component, Class<?> contract, Class<?> contextType) {
    Class<?> expected =
        ResolvableType.forInstance(component).as(contract).getGeneric(0).resolve(Object.class);
    if (expected != Object.class && !expected.isAssignableFrom(contextType))
      throw new IllegalArgumentException(
          "Context type mismatch for "
              + component.getClass().getName()
              + "; scope this component to its machines");
  }
}
