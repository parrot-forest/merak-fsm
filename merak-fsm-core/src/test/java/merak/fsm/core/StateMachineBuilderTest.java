package merak.fsm.core;

import merak.fsm.action.ActionResult;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Comprehensive unit tests for StateMachineBuilder
 */
@DisplayName("StateMachineBuilder Tests")
class StateMachineBuilderTest {

    enum TaskState {
        CREATED, WAITING, READY, RUNNING, FINISHED, CANCELLED
    }

    @Nested
    @DisplayName("Basic Builder Tests")
    class BasicBuilderTests {

        @Test
        @DisplayName("Should create builder with machineId and state class")
        void shouldCreateBuilderWithMachineIdAndStateClass() {
            StateMachineBuilder<TaskState, Map<String, Object>> builder =
                    StateMachineBuilder.create("task_flow", TaskState.class);

            assertThat(builder).isNotNull();
        }

        @Test
        @DisplayName("Should set name and description")
        void shouldSetNameAndDescription() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .name("Task Processing Flow")
                    .description("Handles task lifecycle")
                    .initialState(TaskState.CREATED)
                    .buildDefinition();

            assertThat(definition.getName()).isEqualTo("Task Processing Flow");
            assertThat(definition.getDescription()).isEqualTo("Handles task lifecycle");
        }

        @Test
        @DisplayName("Should use machineId as name when not specified")
        void shouldUseMachineIdAsNameWhenNotSpecified() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .initialState(TaskState.CREATED)
                    .buildDefinition();

            assertThat(definition.getName()).isEqualTo("task_flow");
        }

        @Test
        @DisplayName("Should set initial state")
        void shouldSetInitialState() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .initialState(TaskState.CREATED)
                    .buildDefinition();

            assertThat(definition.getInitialState()).isEqualTo(TaskState.CREATED);
        }
    }

    @Nested
    @DisplayName("State Builder Tests")
    class StateBuilderTests {

        @Test
        @DisplayName("Should define state with type")
        void shouldDefineStateWithType() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.CREATED).type(StateType.INITIAL).end()
                    .state(TaskState.FINISHED).type(StateType.FINAL).end()
                    .buildDefinition();

            assertThat(definition.getStateDefinition(TaskState.CREATED).getType()).isEqualTo(StateType.INITIAL);
            assertThat(definition.getStateDefinition(TaskState.FINISHED).getType()).isEqualTo(StateType.FINAL);
        }

        @Test
        @DisplayName("Should define state as initial")
        void shouldDefineStateAsInitial() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.CREATED).initial().end()
                    .buildDefinition();

            assertThat(definition.getInitialState()).isEqualTo(TaskState.CREATED);
            assertThat(definition.getStateDefinition(TaskState.CREATED).getType()).isEqualTo(StateType.INITIAL);
        }

        @Test
        @DisplayName("Should define state as final")
        void shouldDefineStateAsFinal() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .initialState(TaskState.CREATED)
                    .state(TaskState.FINISHED).finalState().end()
                    .buildDefinition();

            assertThat(definition.isFinalState(TaskState.FINISHED)).isTrue();
        }

        @Test
        @DisplayName("Should define entry actions")
        void shouldDefineEntryActions() {
            ActionDefinition action = ActionDefinition.fixed("@handler.sendConfirmation");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.READY).onEntry(action).end()
                    .buildDefinition();

            assertThat(definition.getStateDefinition(TaskState.READY).getEntryActions())
                    .hasSize(1)
                    .first()
                    .extracting(ActionDefinition::getHandlerRef)
                    .isEqualTo("@handler.sendConfirmation");
        }

        @Test
        @DisplayName("Should define exit actions")
        void shouldDefineExitActions() {
            ActionDefinition action = ActionDefinition.fixed("@handler.cleanup");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.WAITING).onExit(action).end()
                    .buildDefinition();

            assertThat(definition.getStateDefinition(TaskState.WAITING).getExitActions())
                    .hasSize(1);
        }

        @Test
        @DisplayName("Should define during actions")
        void shouldDefineDuringActions() {
            ActionDefinition action = ActionDefinition.fixed("@handler.checkSignal");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.WAITING).during(action).end()
                    .buildDefinition();

            assertThat(definition.getStateDefinition(TaskState.WAITING).getDuringActions())
                    .hasSize(1);
    }

    @Test
        @DisplayName("Should define timeout")
        void shouldDefineTimeout() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.WAITING)
                    .timeout(Duration.ofMinutes(30), TaskState.CANCELLED)
                    .end()
                    .buildDefinition();

            StateDefinition<TaskState> stateDef = definition.getStateDefinition(TaskState.WAITING);
            assertThat(stateDef.getTimeout()).isEqualTo(Duration.ofMinutes(30));
            assertThat(stateDef.getTimeoutTarget()).isEqualTo(TaskState.CANCELLED);
        }

        @Test
        @DisplayName("Should define state description")
        void shouldDefineStateDescription() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.READY)
                    .description("Task has been paid successfully")
                    .end()
                    .buildDefinition();

            assertThat(definition.getStateDefinition(TaskState.READY).getDescription())
                    .isEqualTo("Task has been paid successfully");
        }

        @Test
        @DisplayName("Should chain multiple state configurations")
        void shouldChainMultipleStateConfigurations() {
            ActionDefinition entryAction = ActionDefinition.fixed("@entry");
            ActionDefinition exitAction = ActionDefinition.fixed("@exit");
            ActionDefinition duringAction = ActionDefinition.fixed("@during");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.WAITING)
                    .type(StateType.NORMAL)
                    .onEntry(entryAction)
                    .onExit(exitAction)
                    .during(duringAction)
                    .timeout(Duration.ofHours(1), TaskState.CANCELLED)
                    .description("Waiting for signal")
                    .end()
                    .buildDefinition();

            StateDefinition<TaskState> stateDef = definition.getStateDefinition(TaskState.WAITING);
            assertThat(stateDef.getEntryActions()).hasSize(1);
            assertThat(stateDef.getExitActions()).hasSize(1);
            assertThat(stateDef.getDuringActions()).hasSize(1);
            assertThat(stateDef.getTimeout()).isNotNull();
            assertThat(stateDef.getDescription()).isNotNull();
        }
    }

    @Nested
    @DisplayName("Transition Builder Tests")
    class TransitionBuilderTests {

        @Test
        @DisplayName("Should define basic transition")
        void shouldDefineBasicTransition() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.CREATED, TaskState.WAITING).end()
                    .buildDefinition();

            assertThat(definition.getTransitionsFrom(TaskState.CREATED)).hasSize(1);
            assertThat(definition.getTransitionsFrom(TaskState.CREATED).get(0).getTarget())
                    .isEqualTo(TaskState.WAITING);
        }

        @Test
        @DisplayName("Should define transition with custom ID")
        void shouldDefineTransitionWithCustomId() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.CREATED, TaskState.WAITING)
                    .id("submit_task")
                    .end()
                    .buildDefinition();

            assertThat(definition.getTransitionsFrom(TaskState.CREATED).get(0).getTransitionId())
                    .isEqualTo("submit_task");
        }

        @Test
        @DisplayName("Should define transition with event trigger")
        void shouldDefineTransitionWithEventTrigger() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.CREATED, TaskState.WAITING)
                    .event("submit")
                    .end()
                .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.CREATED).get(0);
            assertThat(trans.getEvent()).isEqualTo("submit");
            assertThat(trans.isEventTriggered()).isTrue();
    }

    @Test
        @DisplayName("Should define transition with condition definition")
        void shouldDefineTransitionWithConditionDefinition() {
            ConditionDefinition condition = ConditionDefinition.rule("amount > 0");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.WAITING, TaskState.READY)
                    .when(condition)
                    .end()
                    .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.WAITING).get(0);
            assertThat(trans.getCondition().getExpression()).isEqualTo("amount > 0");
        }

        @Test
        @DisplayName("Should define transition with rule expression")
        void shouldDefineTransitionWithRuleExpression() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.WAITING, TaskState.READY)
                    .when("signalReceived == 'true'")
                    .end()
                .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.WAITING).get(0);
            assertThat(trans.getCondition().getType()).isEqualTo(ConditionType.RULE);
            assertThat(trans.getCondition().getExpression()).isEqualTo("signalReceived == 'true'");
    }

    @Test
        @DisplayName("Should define transition with always condition")
        void shouldDefineTransitionWithAlwaysCondition() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.READY, TaskState.RUNNING)
                    .always()
                    .end()
                .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.READY).get(0);
            assertThat(trans.getCondition().getType()).isEqualTo(ConditionType.ALWAYS);
    }

    @Test
        @DisplayName("Should define transition with action")
        void shouldDefineTransitionWithAction() {
            ActionDefinition action = ActionDefinition.fixed("@handler.processSignal");

            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.WAITING, TaskState.READY)
                    .action(action)
                    .end()
                    .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.WAITING).get(0);
            assertThat(trans.getActions()).hasSize(1);
        }

        @Test
        @DisplayName("Should define transition with priority")
        void shouldDefineTransitionWithPriority() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.WAITING, TaskState.READY)
                    .priority(10)
                    .end()
                .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.WAITING).get(0);
            assertThat(trans.getPriority()).isEqualTo(10);
    }

    @Test
        @DisplayName("Should define transition with description")
        void shouldDefineTransitionWithDescription() {
            StateMachineDefinition<TaskState> definition = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .transition(TaskState.WAITING, TaskState.READY)
                    .description("Signal received transition")
                    .end()
                .buildDefinition();

            TransitionDefinition<TaskState> trans = definition.getTransitionsFrom(TaskState.WAITING).get(0);
            assertThat(trans.getDescription()).isEqualTo("Signal received transition");
        }
    }

    @Nested
    @DisplayName("Custom Handler Registration Tests")
    class CustomHandlerRegistrationTests {

        @Test
        @DisplayName("Should register condition evaluator")
        void shouldRegisterConditionEvaluator() {
            ConditionEvaluator<Map<String, Object>> customEvaluator = new ConditionEvaluator<>() {
                @Override
                public ConditionResult evaluate(ConditionDefinition condition, Map<String, Object> context) {
                    return ConditionResult.satisfied();
                }

                @Override
                public ConditionType supportedType() {
                    return ConditionType.LLM;
                }
            };

            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .initialState(TaskState.CREATED)
                    .conditionEvaluator(customEvaluator)
                    .build();

            assertThat(engine).isNotNull();
        }

        @Test
        @DisplayName("Should register action handler")
        void shouldRegisterActionHandler() {
            ActionHandler<Map<String, Object>> customHandler = new ActionHandler<>() {
                @Override
                public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
                    return ActionResult.success();
                }

                @Override
                public ActionType supportedType() {
                    return ActionType.AGENT;
                }
            };

            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .initialState(TaskState.CREATED)
                    .actionHandler(customHandler)
                    .build();

            assertThat(engine).isNotNull();
        }

        @Test
        @DisplayName("Should register custom persistence provider")
        void shouldRegisterCustomPersistenceProvider() {
            InMemoryPersistence<TaskState, Map<String, Object>> customPersistence = new InMemoryPersistence<>();

            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.CREATED).initial().end()
                    .persistence(customPersistence)
                    .build();

            // Create instance and verify it's persisted in custom persistence
            engine.create("test_1", new HashMap<>());
            assertThat(customPersistence.exists("test_1")).isTrue();
        }
    }

    @Nested
    @DisplayName("Build Engine Tests")
    class BuildEngineTests {

        @Test
        @DisplayName("Should build complete engine")
        void shouldBuildCompleteEngine() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .name("Task Flow")
                    .initialState(TaskState.CREATED)
                    .state(TaskState.CREATED).initial().end()
                    .state(TaskState.WAITING).end()
                    .state(TaskState.READY).end()
                    .state(TaskState.FINISHED).finalState().end()
                    .transition(TaskState.CREATED, TaskState.WAITING).event("submit").always().end()
                    .transition(TaskState.WAITING, TaskState.READY).event("signal").always().end()
                    .transition(TaskState.READY, TaskState.FINISHED).event("finish").always().end()
                    .build();

            assertThat(engine).isNotNull();
            assertThat(engine.getDefinition().getMachineId()).isEqualTo("task_flow");
        }

        @Test
        @DisplayName("Should use in-memory persistence by default")
        void shouldUseInMemoryPersistenceByDefault() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.CREATED).initial().end()
                    .state(TaskState.WAITING).end()
                    .build();

            // Create and restore should work with default persistence
            engine.create("test_1", new HashMap<>());
            StateMachineInstance<TaskState, Map<String, Object>> restored = engine.restore("test_1");

            assertThat(restored).isNotNull();
        }
    }

    @Nested
    @DisplayName("Integration Flow Tests")
    class IntegrationFlowTests {

        @Test
        @DisplayName("Should build and execute complete task flow")
        void shouldBuildAndExecuteCompleteTaskFlow() {
            // Build the engine
            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .name("Task Processing")
                    .state(TaskState.CREATED).initial().end()
                    .state(TaskState.WAITING).end()
                    .state(TaskState.READY).end()
                    .state(TaskState.RUNNING).end()
                    .state(TaskState.FINISHED).finalState().end()
                    .state(TaskState.CANCELLED).finalState().end()
                    .transition(TaskState.CREATED, TaskState.WAITING).event("submit").always().end()
                    .transition(TaskState.WAITING, TaskState.READY).event("signal").always().end()
                    .transition(TaskState.WAITING, TaskState.CANCELLED).event("cancel").always().end()
                    .transition(TaskState.READY, TaskState.RUNNING).event("start").always().end()
                    .transition(TaskState.RUNNING, TaskState.FINISHED).event("finish").always().end()
                    .build();

            // Execute the happy path
            Map<String, Object> context = new HashMap<>();
            context.put("taskId", "TASK-001");

            engine.create("task_001", context);

            TransitionResult<TaskState> r1 = engine.fire("task_001", "submit", Map.of());
            assertThat(r1.getToState()).isEqualTo(TaskState.WAITING);

            TransitionResult<TaskState> r2 = engine.fire("task_001", "signal", Map.of());
            assertThat(r2.getToState()).isEqualTo(TaskState.READY);

            TransitionResult<TaskState> r3 = engine.fire("task_001", "start", Map.of());
            assertThat(r3.getToState()).isEqualTo(TaskState.RUNNING);

            TransitionResult<TaskState> r4 = engine.fire("task_001", "finish", Map.of());
            assertThat(r4.getToState()).isEqualTo(TaskState.FINISHED);
            assertThat(r4.isCompleted()).isTrue();
        }

        @Test
        @DisplayName("Should handle cancellation flow")
        void shouldHandleCancellationFlow() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = StateMachineBuilder
                    .<TaskState, Map<String, Object>>create("task_flow", TaskState.class)
                    .state(TaskState.CREATED).initial().end()
                    .state(TaskState.WAITING).end()
                    .state(TaskState.CANCELLED).finalState().end()
                    .transition(TaskState.CREATED, TaskState.WAITING).event("submit").always().end()
                    .transition(TaskState.WAITING, TaskState.CANCELLED).event("cancel").always().end()
                    .build();

            engine.create("task_001", new HashMap<>());
            engine.fire("task_001", "submit", Map.of());
            TransitionResult<TaskState> result = engine.fire("task_001", "cancel", Map.of());

            assertThat(result.getToState()).isEqualTo(TaskState.CANCELLED);
            assertThat(result.isCompleted()).isTrue();
        }
    }
}
