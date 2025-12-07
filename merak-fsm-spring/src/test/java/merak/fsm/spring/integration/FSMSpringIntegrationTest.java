package merak.fsm.spring.integration;

import merak.fsm.action.ActionResult;
import merak.fsm.core.StateMachineEngine;
import merak.fsm.core.StateMachineInstance;
import merak.fsm.core.StateMachineRegistry;
import merak.fsm.core.TransitionResult;
import merak.fsm.definition.ActionDefinition;
import merak.fsm.definition.StateType;
import merak.fsm.spring.annotation.*;
import merak.fsm.spring.config.FSMAutoConfiguration;
import merak.fsm.spring.registry.FSMAnnotationScanner;
import merak.fsm.spring.registry.FSMEngineFactory;
import merak.fsm.spi.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Integration tests for FSM Spring module
 * Tests annotation scanning, auto-configuration, and complete Spring integration
 */
@SpringBootTest(classes = FSMSpringIntegrationTest.TestConfig.class)
@DisplayName("FSM Spring Integration Tests")
class FSMSpringIntegrationTest {

    @Configuration
    @Import(FSMAutoConfiguration.class)
    static class TestConfig {

        @Bean
        public TestActionHandler testActionHandler() {
            return new TestActionHandler();
        }

        @Bean
        public TaskFlowDefinition taskFlowDefinition() {
            return new TaskFlowDefinition();
        }
    }

    enum TaskState {
        CREATED, WAITING, READY, RUNNING, FINISHED, CANCELLED
    }

    @FSMDefinition(
            machineId = "task_flow",
            name = "Task Processing Flow",
            description = "Handles task lifecycle",
            stateEnum = TaskState.class
    )
    static class TaskFlowDefinition {

        @FSMState(value = "CREATED", type = StateType.INITIAL, description = "Task created")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.onTaskCreated"))
        void createdState() {}

        @FSMState(value = "WAITING", description = "Waiting for signal")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.sendSignalReminder"))
        @During(@Action(type = ActionType.FIXED, ref = "@taskActions.checkSignalStatus"))
        void pendingSignalState() {}

        @FSMState(value = "READY", description = "Signal received")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.confirmSignal"))
        void paidState() {}

        @FSMState(value = "RUNNING", description = "Task started")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.notifyStarted"))
        void startedState() {}

        @FSMState(value = "FINISHED", type = StateType.FINAL, description = "Task finished")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.completeTask"))
        void finishedState() {}

        @FSMState(value = "CANCELLED", type = StateType.FINAL, description = "Task cancelled")
        @OnEntry(@Action(type = ActionType.FIXED, ref = "@taskActions.cancelTask"))
        void cancelledState() {}

        @FSMTransition(from = "CREATED", to = "WAITING", event = "submit",
                condition = @Condition(type = ConditionType.ALWAYS))
        @OnTransition(@Action(type = ActionType.FIXED, ref = "@taskActions.validateTask"))
        void submitTransition() {}

        @FSMTransition(from = "WAITING", to = "READY", event = "signal",
                condition = @Condition(type = ConditionType.RULE, expr = "signalReceived == 'true'"))
        void signalTransition() {}

        @FSMTransition(from = "WAITING", to = "CANCELLED", event = "cancel",
                condition = @Condition(type = ConditionType.ALWAYS))
        void cancelFromPendingTransition() {}

        @FSMTransition(from = "READY", to = "RUNNING", event = "start",
                condition = @Condition(type = ConditionType.ALWAYS))
        void startTransition() {}

        @FSMTransition(from = "RUNNING", to = "FINISHED", event = "finish",
                condition = @Condition(type = ConditionType.ALWAYS))
        void finishTransition() {}
    }

    @Component("testActionHandler")
    static class TestActionHandler implements ActionHandler<Map<String, Object>> {
        private final List<String> executedActions = new ArrayList<>();

        @Override
        public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
            executedActions.add(action.getHandlerRef());
            return ActionResult.success(List.of("Executed: " + action.getHandlerRef()));
        }

        @Override
        public ActionType supportedType() {
            return ActionType.FIXED;
        }

        public List<String> getExecutedActions() {
            return new ArrayList<>(executedActions);
        }

        public void reset() {
            executedActions.clear();
        }
    }

    @Autowired
    private StateMachineRegistry registry;

    @Autowired
    private FSMAnnotationScanner scanner;

    @Autowired
    private FSMEngineFactory engineFactory;

    @Autowired
    private TestActionHandler actionHandler;

    @Nested
    @DisplayName("Auto-Configuration Tests")
    class AutoConfigurationTests {

        @Test
        @DisplayName("Should auto-configure all FSM beans")
        void shouldAutoConfigureAllFSMBeans() {
            assertThat(registry).isNotNull();
            assertThat(scanner).isNotNull();
            assertThat(engineFactory).isNotNull();
        }

        @Test
        @DisplayName("Should scan and register FSM definition")
        void shouldScanAndRegisterFSMDefinition() {
            assertThat(scanner.getScannedDefinitions()).containsKey("task_flow");
            assertThat(registry.hasDefinition("task_flow")).isTrue();
        }

        @Test
        @DisplayName("Should create engine for scanned definition")
        void shouldCreateEngineForScannedDefinition() {
            assertThat(registry.hasEngine("task_flow")).isTrue();
        }
    }

    @Nested
    @DisplayName("Complete Workflow Tests")
    class CompleteWorkflowTests {

        @Test
        @DisplayName("Should execute complete task flow")
        void shouldExecuteCompleteTaskFlow() {
            actionHandler.reset();

            StateMachineEngine<TaskState, Map<String, Object>> engine = registry.getEngine("task_flow");
            assertThat(engine).isNotNull();

            // Create task
            Map<String, Object> context = new HashMap<>();
            context.put("taskId", "TASK-001");
            context.put("stepCount", 0);
            engine.create("task_001", context);

            assertThat(actionHandler.getExecutedActions()).contains("@taskActions.onTaskCreated");

            // Submit task
            TransitionResult<TaskState> r1 = engine.fire("task_001", "submit", new HashMap<>());
            assertThat(r1.isTransitioned()).isTrue();
            assertThat(r1.getToState()).isEqualTo(TaskState.WAITING);

            // Signal task
            Map<String, Object> signalInput = new HashMap<>();
            signalInput.put("signalReceived", "true");
            TransitionResult<TaskState> r2 = engine.fire("task_001", "signal", signalInput);
            assertThat(r2.isTransitioned()).isTrue();
            assertThat(r2.getToState()).isEqualTo(TaskState.READY);

            // Start task
            TransitionResult<TaskState> r3 = engine.fire("task_001", "start", new HashMap<>());
            assertThat(r3.isTransitioned()).isTrue();
            assertThat(r3.getToState()).isEqualTo(TaskState.RUNNING);

            // Finish task
            TransitionResult<TaskState> r4 = engine.fire("task_001", "finish", new HashMap<>());
            assertThat(r4.isTransitioned()).isTrue();
            assertThat(r4.getToState()).isEqualTo(TaskState.FINISHED);
            assertThat(r4.isCompleted()).isTrue();

            // Verify final state
            StateMachineInstance<TaskState, Map<String, Object>> instance = engine.restore("task_001");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
        }

        @Test
        @DisplayName("Should execute cancellation flow")
        void shouldExecuteCancellationFlow() {
            actionHandler.reset();

            StateMachineEngine<TaskState, Map<String, Object>> engine = registry.getEngine("task_flow");

            engine.create("task_cancel", new HashMap<>());
            engine.fire("task_cancel", "submit", new HashMap<>());
            TransitionResult<TaskState> result = engine.fire("task_cancel", "cancel", new HashMap<>());

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getToState()).isEqualTo(TaskState.CANCELLED);
            assertThat(result.isCompleted()).isTrue();
            assertThat(actionHandler.getExecutedActions()).contains("@taskActions.cancelTask");
        }
    }

    @Nested
    @DisplayName("Multiple Instance Tests")
    class MultipleInstanceTests {

        @Test
        @DisplayName("Should handle multiple tasks concurrently")
        void shouldHandleMultipleTasksConcurrently() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = registry.getEngine("task_flow");

            // Create multiple tasks
            for (int i = 0; i < 10; i++) {
                String instanceId = "multi_task_" + i;
                engine.create(instanceId, new HashMap<>(Map.of("taskId", "TASK-" + i)));
                engine.fire(instanceId, "submit", new HashMap<>());
            }

            // Verify all tasks are in WAITING state
            for (int i = 0; i < 10; i++) {
                String instanceId = "multi_task_" + i;
                StateMachineInstance<TaskState, Map<String, Object>> instance = engine.restore(instanceId);
                assertThat(instance.getCurrentState()).isEqualTo(TaskState.WAITING);
            }
        }
    }

    @Nested
    @DisplayName("Engine Factory Tests")
    class EngineFactoryTests {

        @Test
        @DisplayName("Should create custom engine with factory")
        void shouldCreateCustomEngineWithFactory() {
            StateMachineEngine<TaskState, Map<String, Object>> existingEngine = registry.getEngine("task_flow");
            var definition = existingEngine.getDefinition();

            StateMachineEngine<TaskState, Map<String, Object>> customEngine =
                    engineFactory.createEngine(definition, null);

            assertThat(customEngine).isNotNull();

            // Use the custom engine
            customEngine.create("custom_task", new HashMap<>());
            TransitionResult<TaskState> result = customEngine.fire("custom_task", "submit", new HashMap<>());

            assertThat(result.isTransitioned()).isTrue();
        }
    }

    @Nested
    @DisplayName("Registry Lookup Tests")
    class RegistryLookupTests {

        @Test
        @DisplayName("Should find engine by instance ID prefix")
        void shouldFindEngineByInstanceIdPrefix() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = registry.getEngine("task_flow");
            engine.create("task_flow_lookup_test", new HashMap<>());

            StateMachineEngine<TaskState, Map<String, Object>> found =
                    registry.getEngineByInstanceId("task_flow_lookup_test");

            assertThat(found).isNotNull();
        }

        @Test
        @DisplayName("Should check running instance across all engines")
        void shouldCheckRunningInstanceAcrossAllEngines() {
            StateMachineEngine<TaskState, Map<String, Object>> engine = registry.getEngine("task_flow");
            engine.create("task_flow_running_check", new HashMap<>());

            assertThat(registry.hasRunningInstance("task_flow_running_check")).isTrue();
            assertThat(registry.hasRunningInstance("non_existent_instance")).isFalse();
        }
    }
}
