package merak.fsm.integration;

import merak.fsm.action.ActionResult;
import merak.fsm.core.*;
import merak.fsm.definition.*;
import merak.fsm.persistence.InMemoryPersistence;
import merak.fsm.spi.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;

/**
 * @author zshuo336@gmail.com
 *
 * Integration tests for FSM Core module
 * Tests complete workflows and complex scenarios
 */
@DisplayName("FSM Core Integration Tests")
class FSMCoreIntegrationTest {

    enum StepState {
        READY, WAIT_INPUT, WAIT_MODE, PROCESS, COMPLETE, TIMEOUT, ERROR
    }

    private StateMachineEngine<StepState, Map<String, Object>> engine;
    private InMemoryPersistence<StepState, Map<String, Object>> persistence;
    private TestActionHandler actionHandler;

    @BeforeEach
    void setUp() {
        persistence = new InMemoryPersistence<>();
        actionHandler = new TestActionHandler();

        engine = StateMachineBuilder
                .<StepState, Map<String, Object>>create("step_flow", StepState.class)
                .name("Step Processing")
                .description("Process a sequence of neutral steps")
                .state(StepState.READY)
                .initial()
                .onEntry(ActionDefinition.fixed("@welcome.sendMessage"))
                .timeout(Duration.ofSeconds(60), StepState.TIMEOUT)
                .end()
                .state(StepState.WAIT_INPUT)
                .onEntry(ActionDefinition.fixed("@input.sendPrompt"))
                .during(ActionDefinition.fixed("@input.processInput"))
                .timeout(Duration.ofSeconds(30), StepState.TIMEOUT)
                .end()
                .state(StepState.WAIT_MODE)
                .onEntry(ActionDefinition.fixed("@mode.sendOptions"))
                .during(ActionDefinition.fixed("@mode.processChoice"))
                .end()
                .state(StepState.PROCESS)
                .onEntry(ActionDefinition.fixed("@process.generateContent"))
                .end()
                .state(StepState.COMPLETE).finalState()
                .onEntry(ActionDefinition.fixed("@complete.sendFinalMessage"))
                .end()
                .state(StepState.TIMEOUT).finalState()
                .onEntry(ActionDefinition.fixed("@timeout.sendReminder"))
                .end()
                .state(StepState.ERROR).finalState().end()
                // Transitions
                .transition(StepState.READY, StepState.WAIT_INPUT)
                .event("continue")
                .always()
                .end()
                .transition(StepState.WAIT_INPUT, StepState.WAIT_MODE)
                .when("hasInput == 'true'")
                .end()
                .transition(StepState.WAIT_MODE, StepState.PROCESS)
                .when("hasMode == 'true'")
                .action(ActionDefinition.fixed("@saveMode"))
                .end()
                .transition(StepState.PROCESS, StepState.COMPLETE)
                .always()
                .end()
                .actionHandler(actionHandler)
                .persistence(persistence)
                .build();
    }

    /**
     * Test Action Handler that tracks executions
     */
    static class TestActionHandler implements ActionHandler<Map<String, Object>> {
        private final List<String> executedActions = Collections.synchronizedList(new ArrayList<>());
        private final Map<String, ActionResult> customResults = new ConcurrentHashMap<>();

        @Override
        public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
            executedActions.add(action.getHandlerRef());

            if (customResults.containsKey(action.getHandlerRef())) {
                return customResults.get(action.getHandlerRef());
            }

            return ActionResult.success(List.of("Output from: " + action.getHandlerRef()));
        }

        @Override
        public ActionType supportedType() {
            return ActionType.FIXED;
        }

        public List<String> getExecutedActions() {
            return new ArrayList<>(executedActions);
        }

        public void setCustomResult(String handlerRef, ActionResult result) {
            customResults.put(handlerRef, result);
        }

        public void reset() {
            executedActions.clear();
            customResults.clear();
        }
    }

    @Nested
    @DisplayName("Complete Workflow Tests")
    class CompleteWorkflowTests {

        @Test
        @DisplayName("Should complete happy path workflow")
        void shouldCompleteHappyPathWorkflow() {
            // Create steps
            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 12345L);
            engine.create("steps_12345", context);

            // Verify welcome entry action executed
            assertThat(actionHandler.getExecutedActions()).contains("@welcome.sendMessage");

            // Continue to WAIT_INPUT
            TransitionResult<StepState> r1 = engine.fire("steps_12345", "continue", new HashMap<>());
            assertThat(r1.isTransitioned()).isTrue();
            assertThat(r1.getToState()).isEqualTo(StepState.WAIT_INPUT);
            assertThat(actionHandler.getExecutedActions()).contains("@input.sendPrompt");

            // Input value arrives
            Map<String, Object> nameInput = new HashMap<>();
            nameInput.put("inputValue", "sample");
            nameInput.put("hasInput", "true");
            TransitionResult<StepState> r2 = engine.evaluate("steps_12345", nameInput);
            assertThat(r2.isTransitioned()).isTrue();
            assertThat(r2.getToState()).isEqualTo(StepState.WAIT_MODE);

            // Mode value arrives
            Map<String, Object> prefInput = new HashMap<>();
            prefInput.put("mode", "standard");
            prefInput.put("hasMode", "true");
            TransitionResult<StepState> r3 = engine.evaluate("steps_12345", prefInput);
            assertThat(r3.isTransitioned()).isTrue();
            assertThat(r3.getToState()).isEqualTo(StepState.PROCESS);
            assertThat(actionHandler.getExecutedActions()).contains("@saveMode");

            // Complete processing
            TransitionResult<StepState> r4 = engine.evaluate("steps_12345", new HashMap<>());
            assertThat(r4.isTransitioned()).isTrue();
            assertThat(r4.getToState()).isEqualTo(StepState.COMPLETE);
            assertThat(r4.isCompleted()).isTrue();

            // Verify final state
            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_12345");
            assertThat(instance.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
            assertThat(instance.getTransitionHistory()).hasSize(4);
        }

        @Test
        @DisplayName("Should handle timeout scenario")
        void shouldHandleTimeoutScenario() {
            engine.create("steps_timeout", new HashMap<>());

            // Simulate timeout
            TransitionResult<StepState> result = engine.handleTimeout("steps_timeout");

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getToState()).isEqualTo(StepState.TIMEOUT);
            assertThat(result.isCompleted()).isTrue();
            assertThat(actionHandler.getExecutedActions()).contains("@timeout.sendReminder");
        }

        @Test
        @DisplayName("Should track complete transition history")
        void shouldTrackCompleteTransitionHistory() {
            engine.create("steps_history", new HashMap<>());
            engine.fire("steps_history", "continue", new HashMap<>());

            Map<String, Object> input = new HashMap<>();
            input.put("hasInput", "true");
            engine.evaluate("steps_history", input);

            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_history");

            assertThat(instance.getTransitionHistory()).hasSize(2);
            assertThat(instance.getTransitionHistory().get(0).getFromState()).isEqualTo(StepState.READY);
            assertThat(instance.getTransitionHistory().get(0).getToState()).isEqualTo(StepState.WAIT_INPUT);
            assertThat(instance.getTransitionHistory().get(1).getFromState()).isEqualTo(StepState.WAIT_INPUT);
            assertThat(instance.getTransitionHistory().get(1).getToState()).isEqualTo(StepState.WAIT_MODE);
        }
    }

    @Nested
    @DisplayName("Start From Middle Tests")
    class StartFromMiddleTests {

        @Test
        @DisplayName("Should start from intermediate state")
        void shouldStartFromIntermediateState() {
            Map<String, Object> context = new HashMap<>();
            context.put("inputValue", "Bob");  // Already have name
            context.put("hasInput", "true");

            engine.createFrom("steps_middle", StepState.WAIT_MODE, context);

            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_middle");
            assertThat(instance.getCurrentState()).isEqualTo(StepState.WAIT_MODE);
            assertThat(instance.getSkippedStates()).contains(StepState.READY);
            assertThat(actionHandler.getExecutedActions()).contains("@mode.sendOptions");
        }

        @Test
        @DisplayName("Should continue from middle state normally")
        void shouldContinueFromMiddleStateNormally() {
            engine.createFrom("steps_middle", StepState.WAIT_MODE, new HashMap<>());

            Map<String, Object> input = new HashMap<>();
            input.put("mode", "formal");
            input.put("hasMode", "true");
            TransitionResult<StepState> result = engine.evaluate("steps_middle", input);

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getToState()).isEqualTo(StepState.PROCESS);
        }
    }

    @Nested
    @DisplayName("Pause and Resume Tests")
    class PauseAndResumeTests {

        @Test
        @DisplayName("Should pause and resume workflow")
        void shouldPauseAndResumeWorkflow() {
            engine.create("steps_pause", new HashMap<>());
            engine.fire("steps_pause", "continue", new HashMap<>());

            // Pause
            engine.pause("steps_pause");
            StateMachineInstance<StepState, Map<String, Object>> paused = persistence.load("steps_pause");
            assertThat(paused.getStatus()).isEqualTo(InstanceStatus.PAUSED);

            // Verify cannot fire events while paused
            TransitionResult<StepState> result = engine.fire("steps_pause", "continue", new HashMap<>());
            assertThat(result.isTransitioned()).isFalse();
            assertThat(result.getErrorMessage()).contains("not running");

            // Resume
            StateMachineInstance<StepState, Map<String, Object>> resumed = engine.restore("steps_pause");
            assertThat(resumed.getStatus()).isEqualTo(InstanceStatus.RUNNING);
            assertThat(resumed.getResumedAt()).isNotNull();

            // Continue after resume
            Map<String, Object> input = new HashMap<>();
            input.put("hasInput", "true");
            TransitionResult<StepState> afterResume = engine.evaluate("steps_pause", input);
            assertThat(afterResume.isTransitioned()).isTrue();
        }
    }

    @Nested
    @DisplayName("Jump To State Tests")
    class JumpToStateTests {

        @Test
        @DisplayName("Should jump to any state")
        void shouldJumpToAnyState() {
            engine.create("steps_jump", new HashMap<>());

            StateMachineInstance<StepState, Map<String, Object>> result =
                    engine.jumpTo("steps_jump", StepState.PROCESS, "Skip to process for VIP user");

            assertThat(result.getCurrentState()).isEqualTo(StepState.PROCESS);
            assertThat(result.getPreviousState()).isEqualTo(StepState.READY);
        }

        @Test
        @DisplayName("Should complete when jumping to final state")
        void shouldCompleteWhenJumpingToFinalState() {
            engine.create("steps_jump_complete", new HashMap<>());

            StateMachineInstance<StepState, Map<String, Object>> result =
                    engine.jumpTo("steps_jump_complete", StepState.COMPLETE, "Admin force complete");

            assertThat(result.getStatus()).isEqualTo(InstanceStatus.COMPLETED);
        }
    }

    @Nested
    @DisplayName("Context Management Tests")
    class ContextManagementTests {

        @Test
        @DisplayName("Should accumulate context across transitions")
        void shouldAccumulateContextAcrossTransitions() {
            Map<String, Object> initialContext = new HashMap<>();
            initialContext.put("sequenceId", 123L);
            engine.create("steps_ctx", initialContext);

            engine.fire("steps_ctx", "continue", Map.of("step", "welcome_done"));

            Map<String, Object> nameInput = new HashMap<>();
            nameInput.put("inputValue", "Charlie");
            nameInput.put("hasInput", "true");
            engine.evaluate("steps_ctx", nameInput);

            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_ctx");
            Map<String, Object> context = instance.getContext();

            assertThat(context).containsEntry("sequenceId", 123L);
            assertThat(context).containsEntry("step", "welcome_done");
            assertThat(context).containsEntry("inputValue", "Charlie");
        }

        @Test
        @DisplayName("Should notify context update callback")
        void shouldNotifyContextUpdateCallback() {
            AtomicInteger callbackCount = new AtomicInteger(0);
            engine.setContextUpdateCallback(ctx -> callbackCount.incrementAndGet());

            engine.create("steps_callback", new HashMap<>());
            engine.fire("steps_callback", "continue", Map.of("key", "value"));

            assertThat(callbackCount.get()).isGreaterThan(0);
        }
    }

    @Nested
    @DisplayName("Concurrency Tests")
    class ConcurrencyTests {

        @Test
        @DisplayName("Should handle multiple instances concurrently")
        void shouldHandleMultipleInstancesConcurrently() throws InterruptedException {
            int numInstances = 50;
            ExecutorService executor = Executors.newFixedThreadPool(10);
            CountDownLatch latch = new CountDownLatch(numInstances);
            AtomicInteger successCount = new AtomicInteger(0);

            for (int i = 0; i < numInstances; i++) {
                final String instanceId = "concurrent_" + i;
                executor.submit(() -> {
                    try {
                        engine.create(instanceId, new HashMap<>());
                        engine.fire(instanceId, "continue", new HashMap<>());

                        Map<String, Object> input = new HashMap<>();
                        input.put("hasInput", "true");
                        engine.evaluate(instanceId, input);

                        successCount.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertThat(successCount.get()).isEqualTo(numInstances);
            assertThat(persistence.count()).isEqualTo(numInstances);
        }

        @Test
        @DisplayName("Should handle concurrent operations on same instance")
        void shouldHandleConcurrentOperationsOnSameInstance() throws InterruptedException {
            engine.create("shared_instance", new HashMap<>());
            engine.fire("shared_instance", "continue", new HashMap<>());

            int numOperations = 20;
            ExecutorService executor = Executors.newFixedThreadPool(5);
            CountDownLatch latch = new CountDownLatch(numOperations);

            for (int i = 0; i < numOperations; i++) {
                final int index = i;
                executor.submit(() -> {
                    try {
                        Map<String, Object> input = new HashMap<>();
                        input.put("iteration", index);
                        engine.evaluate("shared_instance", input);
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            // Instance should still be valid
            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("shared_instance");
            assertThat(instance).isNotNull();
        }
    }

    @Nested
    @DisplayName("Error Handling Tests")
    class ErrorHandlingTests {

        @Test
        @DisplayName("Should handle action failure gracefully")
        void shouldHandleActionFailureGracefully() {
            actionHandler.setCustomResult("@input.processInput",
                    ActionResult.fail("Failed to process input"));

            engine.create("steps_error", new HashMap<>());
            engine.fire("steps_error", "continue", new HashMap<>());

            // Evaluate should still work but return failure result
            TransitionResult<StepState> result = engine.evaluate("steps_error", new HashMap<>());

            // Instance should still be in WAIT_INPUT state (during action failed but state unchanged)
            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_error");
            assertThat(instance.getCurrentState()).isEqualTo(StepState.WAIT_INPUT);
        }
    }

    @Nested
    @DisplayName("Registry Integration Tests")
    class RegistryIntegrationTests {

        @Test
        @DisplayName("Should work with StateMachineRegistry")
        void shouldWorkWithStateMachineRegistry() {
            StateMachineRegistry registry = new StateMachineRegistry();

            registry.registerDefinition(engine.getDefinition());
            registry.registerEngine("step_flow", engine);

            assertThat(registry.hasDefinition("step_flow")).isTrue();
            assertThat(registry.hasEngine("step_flow")).isTrue();

            StateMachineEngine<StepState, Map<String, Object>> retrieved = registry.getEngine("step_flow");
            retrieved.create("registry_test", new HashMap<>());

            assertThat(registry.hasRunningInstance("registry_test")).isTrue();
        }
    }

    @Nested
    @DisplayName("ActionResult to Context Integration Tests")
    class ActionResultToContextIntegrationTests {

        @Test
        @DisplayName("Should correctly pass outputs from action to context outputFrames on create")
        void shouldPassOutputsToContextOnCreate() {
            // Reset and configure action handler to return specific outputs
            actionHandler.reset();
            actionHandler.setCustomResult("@welcome.sendMessage",
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Step sequence ready.", "Provide input to continue."))
                            .contextUpdates(Map.of("stepsPhase", "READY", "startTime", System.currentTimeMillis()))
                            .build());

            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 12345L);
            context.put("outputFrames", new ArrayList<String>());

            engine.create("steps_outputs_test", context);

            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_outputs_test");

            // Verify outputs were added to outputFrames
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).isNotNull();
            assertThat(outputFrames).containsExactly("Step sequence ready.", "Provide input to continue.");

            // Verify context updates were applied
            assertThat(instance.getContext()).containsEntry("stepsPhase", "READY");
            assertThat(instance.getContext()).containsKey("startTime");
        }

        @Test
        @DisplayName("Should correctly pass outputs on jumpTo for resume scenario")
        void shouldPassOutputsOnJumpToForResumeScenario() {
            // First create an instance
            actionHandler.reset();
            Map<String, Object> context = new HashMap<>();
            context.put("sequenceId", 12345L);
            context.put("outputFrames", new ArrayList<String>());
            engine.create("steps_resume_test", context);

            // Move to WAIT_INPUT state
            engine.fire("steps_resume_test", "continue", new HashMap<>());

            // Clear outputFrames to simulate new session
            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_resume_test");
            ((List<?>) instance.getContext().get("outputFrames")).clear();
            persistence.save(instance);

            // Configure action handler for resume scenario
            actionHandler.setCustomResult("@input.sendPrompt",
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Resumed: provide input."))
                            .contextUpdates(Map.of("isResume", true, "stepsPhase", "WAIT_INPUT"))
                            .build());

            // Simulate resume by jumping to current state
            instance = engine.jumpTo("steps_resume_test", StepState.WAIT_INPUT, "Resume session");

            // Verify outputs were added
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputFrames).contains("Resumed: provide input.");
            assertThat(instance.getContext()).containsEntry("isResume", true);
        }

        @Test
        @DisplayName("Should accumulate outputs from during actions on evaluate")
        void shouldAccumulateOutputsFromDuringActionsOnEvaluate() {
            actionHandler.reset();
            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("steps_during_test", context);
            engine.fire("steps_during_test", "continue", new HashMap<>());

            // Configure during action to return outputs
            actionHandler.setCustomResult("@input.processInput",
                    ActionResult.builder()
                            .success(true)
                            .outputs(List.of("Processing your input...", "Got it!"))
                            .contextUpdates(Map.of("inputProcessed", true))
                            .build());

            // Evaluate triggers during actions
            Map<String, Object> input = new HashMap<>();
            input.put("inputValue", "sample");
            var result = engine.evaluate("steps_during_test", input);

            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_during_test");
            @SuppressWarnings("unchecked")
            List<String> outputFrames = (List<String>) instance.getContext().get("outputFrames");

            assertThat(result.getOutputs()).contains("Processing your input...", "Got it!");
            assertThat(outputFrames).isEmpty();
            assertThat(instance.getContext()).containsEntry("inputProcessed", true);
        }

        @Test
        @DisplayName("Should correctly pass outputs through full workflow")
        void shouldPassOutputsThroughFullWorkflow() {
            actionHandler.reset();

            // Configure outputs for each action
            actionHandler.setCustomResult("@welcome.sendMessage",
                    ActionResult.builder().success(true)
                            .outputs(List.of("Ready."))
                            .contextUpdates(Map.of("phase", "welcome"))
                            .build());
            actionHandler.setCustomResult("@input.sendPrompt",
                    ActionResult.builder().success(true)
                            .outputs(List.of("Provide input."))
                            .contextUpdates(Map.of("phase", "ask_name"))
                            .build());
            actionHandler.setCustomResult("@input.processInput",
                    ActionResult.builder().success(true)
                            .outputs(List.of("Input accepted."))
                            .build());
            actionHandler.setCustomResult("@mode.sendOptions",
                    ActionResult.builder().success(true)
                            .outputs(List.of("Select a processing mode."))
                            .contextUpdates(Map.of("phase", "ask_mode"))
                            .build());

            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("steps_full_flow", context);

            // Check welcome outputs
            StateMachineInstance<StepState, Map<String, Object>> instance = persistence.load("steps_full_flow");
            @SuppressWarnings("unchecked")
            List<String> outputs = (List<String>) instance.getContext().get("outputFrames");
            assertThat(outputs).contains("Ready.");
            assertThat(instance.getContext()).containsEntry("phase", "welcome");

            // Continue to WAIT_INPUT
            var inputResult = engine.fire("steps_full_flow", "continue", new HashMap<>());
            instance = persistence.load("steps_full_flow");
            outputs = (List<String>) instance.getContext().get("outputFrames");
            assertThat(inputResult.getOutputs()).contains("Provide input.");
            assertThat(outputs).isEmpty();
            assertThat(instance.getContext()).containsEntry("phase", "ask_name");

            // Provide name and move to WAIT_MODE
            Map<String, Object> nameInput = new HashMap<>();
            nameInput.put("hasInput", "true");
            var modeResult = engine.evaluate("steps_full_flow", nameInput);

            instance = persistence.load("steps_full_flow");
            outputs = (List<String>) instance.getContext().get("outputFrames");
            assertThat(modeResult.getOutputs()).contains("Input accepted.", "Select a processing mode.");
            assertThat(outputs).isEmpty();
            assertThat(instance.getContext()).containsEntry("phase", "ask_mode");
        }

        @Test
        @DisplayName("Should return correct outputs from TransitionResult")
        void shouldReturnCorrectOutputsFromTransitionResult() {
            actionHandler.reset();
            actionHandler.setCustomResult("@welcome.sendMessage",
                    ActionResult.builder().success(true).outputs(List.of("Init output")).build());
            actionHandler.setCustomResult("@input.sendPrompt",
                    ActionResult.builder().success(true).outputs(List.of("Entry output")).build());

            Map<String, Object> context = new HashMap<>();
            context.put("outputFrames", new ArrayList<String>());
            engine.create("steps_result_test", context);

            TransitionResult<StepState> result = engine.fire("steps_result_test", "continue", new HashMap<>());

            assertThat(result.isTransitioned()).isTrue();
            assertThat(result.getOutputs()).isNotEmpty();
            // The outputs in result should match what was accumulated in context
        }
    }
}
