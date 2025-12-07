package merak.fsm.spring.registry;

import merak.fsm.action.ActionExecutor;
import merak.fsm.condition.AlwaysTrueEvaluator;
import merak.fsm.condition.RuleConditionEvaluator;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineRegistry;
import merak.fsm.definition.StateMachineDefinition;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.router.TransitionRouter;
import merak.fsm.spi.ActionHandler;
import merak.fsm.spi.ConditionEvaluator;
import merak.fsm.spi.PersistenceProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * FSM Engine Factory - Creates and registers state machine engines
 * Implements SmartInitializingSingleton to ensure all beans are scanned before initialization
 */
@Slf4j
@RequiredArgsConstructor
public class FSMEngineFactory implements SmartInitializingSingleton {

    private final StateMachineRegistry registry;
    private final FSMAnnotationScanner scanner;

    @Autowired(required = false)
    private List<ConditionEvaluator<?>> conditionEvaluators;

    @Autowired(required = false)
    private List<ActionHandler<?>> actionHandlers;

    @Autowired(required = false)
    private PersistenceProvider<?, ?> persistenceProvider;

    /**
     * Initialize all scanned state machines after all singleton beans are instantiated
     */
    @Override
    public void afterSingletonsInstantiated() {
        Map<String, StateMachineDefinition<?>> definitions = scanner.getScannedDefinitions();

        for (Map.Entry<String, StateMachineDefinition<?>> entry : definitions.entrySet()) {
            String machineId = entry.getKey();
            StateMachineDefinition<?> definition = entry.getValue();

            try {
                createAndRegisterEngine(machineId, definition);
                log.info("Initialized FSM engine: machineId={}", machineId);
            } catch (Exception e) {
                log.error("Failed to initialize FSM engine: machineId={}", machineId, e);
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void createAndRegisterEngine(String machineId, StateMachineDefinition<?> definition) {
        // Register definition
        registry.registerDefinition(definition);

        // Create router
        TransitionRouter router = new TransitionRouter(definition);

        // Register default evaluators
        router.registerEvaluator(new AlwaysTrueEvaluator<>());
        router.registerEvaluator(new RuleConditionEvaluator<>());

        // Register custom evaluators
        if (conditionEvaluators != null) {
            for (ConditionEvaluator<?> evaluator : conditionEvaluators) {
                router.registerEvaluator((ConditionEvaluator) evaluator);
            }
        }

        // Create action executor
        ActionExecutor actionExecutor = new ActionExecutor();

        // Register action handlers
        if (actionHandlers != null) {
            for (ActionHandler<?> handler : actionHandlers) {
                actionExecutor.registerHandler((ActionHandler) handler);
            }
        }

        // Use provided persistence or default to in-memory
        PersistenceProvider persistence = persistenceProvider;
        if (persistence == null) {
            persistence = new InMemoryPersistence();
        }

        // Create engine
        StateMachineEngine engine = new StateMachineEngine(definition, router, actionExecutor, persistence);

        // Register engine
        registry.registerEngine(machineId, engine);
    }

    /**
     * Create a new engine for a specific machine (for dynamic registration)
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public <S, C> StateMachineEngine<S, C> createEngine(StateMachineDefinition<S> definition,
                                                         PersistenceProvider<S, C> customPersistence) {
        // Create router
        TransitionRouter<S, C> router = new TransitionRouter<>(definition);

        // Register default evaluators
        router.registerEvaluator(new AlwaysTrueEvaluator<>());
        router.registerEvaluator(new RuleConditionEvaluator<>());

        // Register custom evaluators
        if (conditionEvaluators != null) {
            for (ConditionEvaluator<?> evaluator : conditionEvaluators) {
                router.registerEvaluator((ConditionEvaluator<C>) evaluator);
            }
        }

        // Create action executor
        ActionExecutor<C> actionExecutor = new ActionExecutor<>();

        // Register action handlers
        if (actionHandlers != null) {
            for (ActionHandler<?> handler : actionHandlers) {
                actionExecutor.registerHandler((ActionHandler<C>) handler);
            }
        }

        // Use provided persistence or default to in-memory
        PersistenceProvider<S, C> persistence = customPersistence;
        if (persistence == null) {
            persistence = (PersistenceProvider<S, C>) (persistenceProvider != null
                    ? persistenceProvider
                    : new InMemoryPersistence<S, C>());
        }

        return new StateMachineEngine<>(definition, router, actionExecutor, persistence);
    }
}
