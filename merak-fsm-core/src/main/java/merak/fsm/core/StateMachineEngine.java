package merak.fsm.core;

import merak.fsm.action.ActionExecutor;
import merak.fsm.action.ActionResult;
import merak.fsm.definition.StateMachineDefinition;
import merak.fsm.definition.StateDefinition;
import merak.fsm.router.RouteResult;
import merak.fsm.router.TransitionRouter;
import merak.fsm.spi.InstanceStatus;
import merak.fsm.spi.PersistenceProvider;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * @author zshuo336@gmail.com
 *
 * State Machine Engine - The core engine that executes state machines
 *
 * @param <S> State enum type
 * @param <C> Context type
 */
@Slf4j
public class StateMachineEngine<S, C> {

    @Getter
    private final StateMachineDefinition<S> definition;
    private final TransitionRouter<S, C> router;
    private final ActionExecutor<C> actionExecutor;
    private final PersistenceProvider<S, C> persistence;

    /**
     * Optional callback for context updates
     */
    private Consumer<C> contextUpdateCallback;

    public StateMachineEngine(StateMachineDefinition<S> definition,
                              TransitionRouter<S, C> router,
                              ActionExecutor<C> actionExecutor,
                              PersistenceProvider<S, C> persistence) {
        this.definition = definition;
        this.router = router;
        this.actionExecutor = actionExecutor;
        this.persistence = persistence;
    }

    /**
     * Set callback for context updates
     */
    public void setContextUpdateCallback(Consumer<C> callback) {
        this.contextUpdateCallback = callback;
    }

    /**
     * Create a new instance starting from initial state
     *
     * @param instanceId unique instance ID
     * @param context    initial context
     * @return created instance
     */
    public StateMachineInstance<S, C> create(String instanceId, C context) {
        return createFrom(instanceId, definition.getInitialState(), context);
    }

    /**
     * Create a new instance starting from a specific state (skip previous states)
     *
     * @param instanceId unique instance ID
     * @param startState state to start from
     * @param context    initial context
     * @return created instance
     */
    public StateMachineInstance<S, C> createFrom(String instanceId, S startState, C context) {
        log.info("Creating FSM instance: instanceId={}, machineId={}, startState={}",
                instanceId, definition.getMachineId(), startState);

        // Validate start state
        if (definition.getStateDefinition(startState) == null) {
            throw new IllegalArgumentException("Invalid start state: " + startState);
        }

        // Calculate skipped states
        List<S> skipped = calculateSkippedStates(startState);

        StateMachineInstance<S, C> instance = StateMachineInstance.<S, C>builder()
                .instanceId(instanceId)
                .machineId(definition.getMachineId())
                .currentState(startState)
                .context(context)
                .status(InstanceStatus.RUNNING)
                .createdAt(Instant.now())
                .skippedStates(skipped)
                .transitionHistory(new ArrayList<>())
                .build();

        // Persist immediately
        persistence.save(instance);

        // Execute entry actions for initial state
        executeEntryActions(instance);

        // Persist again after entry actions
        persistence.save(instance);

        // Check and execute AUTO transition if exists
        checkAndExecuteAutoTransition(instance);

        log.info("FSM instance created: instanceId={}, state={}", instanceId, startState);
        return instance;
    }

    /**
     * Restore an existing instance
     *
     * @param instanceId instance ID to restore
     * @return restored instance or null if not found
     */
    public StateMachineInstance<S, C> restore(String instanceId) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);

        if (instance == null) {
            log.debug("Instance not found: instanceId={}", instanceId);
            return null;
        }

        // If paused, resume
        if (instance.getStatus() == InstanceStatus.PAUSED) {
            instance.setStatus(InstanceStatus.RUNNING);
            instance.setResumedAt(Instant.now());
            persistence.save(instance);
            log.info("FSM instance resumed: instanceId={}, state={}", instanceId, instance.getCurrentState());
        }

        return instance;
    }

    /**
     * Fire an event to trigger transition
     *
     * @param instanceId instance ID
     * @param event      event name
     * @param input      additional input data
     * @return transition result
     */
    public TransitionResult<S> fire(String instanceId, String event, Map<String, Object> input) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);

        if (instance == null) {
            return TransitionResult.error(null, "Instance not found: " + instanceId);
        }

        if (!instance.isRunning()) {
            return TransitionResult.error(instance.getCurrentState(),
                    "Instance is not running: status=" + instance.getStatus());
        }

        // Update context with input
        updateContext(instance, input);

        // Save input timestamp
        instance.setLastInputAt(Instant.now());
        persistence.save(instance);

        // Route
        RouteResult<S> routeResult = router.route(instance.getCurrentState(), event, instance.getContext());

        if (!routeResult.isMatched()) {
            // Execute during actions even if no transition
            ActionResult duringResult = executeDuringActions(instance);
            // Extract outputs before returning
            List<String> outputs = extractAndClearOutputFrames(instance);
            persistence.save(instance);
            TransitionResult<S> stayResult = TransitionResult.stay(instance.getCurrentState(), duringResult);
            stayResult.setOutputs(outputs);
            return stayResult;
        }

        // Execute transition
        TransitionResult<S> result = doTransition(instance, routeResult);
        // Extract outputs before returning
        List<String> outputs = extractAndClearOutputFrames(instance);
        result.setOutputs(outputs);
        persistence.save(instance);
        return result;
    }

    /**
     * Evaluate conditions and auto-transition (for LLM-based conditions)
     *
     * @param instanceId instance ID
     * @param input      user input data
     * @return transition result
     */
    public TransitionResult<S> evaluate(String instanceId, Map<String, Object> input) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);

        if (instance == null) {
            return TransitionResult.error(null, "Instance not found: " + instanceId);
        }

        if (!instance.isRunning()) {
            return TransitionResult.error(instance.getCurrentState(),
                    "Instance is not running: status=" + instance.getStatus());
        }

        // Update context with input
        updateContext(instance, input);

        // Save input timestamp
        instance.setLastInputAt(Instant.now());
        persistence.save(instance);

        // Execute during actions first
        ActionResult duringResult = executeDuringActions(instance);
        persistence.save(instance);

        // Auto-route based on conditions
        RouteResult<S> routeResult = router.autoRoute(instance.getCurrentState(), instance.getContext());

        if (!routeResult.isMatched()) {
            // Extract outputs from outputFrames and clear before returning
            List<String> outputs = extractAndClearOutputFrames(instance);
            TransitionResult<S> stayResult = TransitionResult.stay(instance.getCurrentState(), duringResult);
            stayResult.setOutputs(outputs);
            persistence.save(instance);
            return stayResult;
        }

        // Execute transition
        TransitionResult<S> result = doTransition(instance, routeResult);

        // Extract outputs from outputFrames and clear before returning
        List<String> outputs = extractAndClearOutputFrames(instance);
        result.setOutputs(outputs);
        persistence.save(instance);

        return result;
    }

    /**
     * Handle timeout for an instance
     *
     * @param instanceId instance ID
     * @return transition result
     */
    public TransitionResult<S> handleTimeout(String instanceId) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);

        if (instance == null || !instance.isRunning()) {
            return TransitionResult.error(null, "Instance not found or not running");
        }

        RouteResult<S> routeResult = router.timeoutRoute(instance.getCurrentState());

        if (!routeResult.isMatched()) {
            return TransitionResult.stay(instance.getCurrentState());
        }

        log.info("Handling timeout: instanceId={}, from={}, to={}",
                instanceId, instance.getCurrentState(), routeResult.getTargetState());

        TransitionResult<S> result = doTransition(instance, routeResult);
        // Extract outputs before returning
        List<String> outputs = extractAndClearOutputFrames(instance);
        result.setOutputs(outputs);
        persistence.save(instance);
        return result;
    }

    /**
     * Force jump to a specific state
     *
     * @param instanceId  instance ID
     * @param targetState target state
     * @param reason      reason for jump
     * @return updated instance
     */
    public StateMachineInstance<S, C> jumpTo(String instanceId, S targetState, String reason) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);

        if (instance == null) {
            throw new IllegalArgumentException("Instance not found: " + instanceId);
        }

        S previousState = instance.getCurrentState();

        // Execute exit actions
        executeExitActions(instance);

        // Update state
        instance.setPreviousState(previousState);
        instance.setCurrentState(targetState);
        instance.setLastTransitionAt(Instant.now());
        instance.addTransitionRecord(previousState, targetState, "MANUAL_JUMP");

        // Check if final
        if (definition.isFinalState(targetState)) {
            instance.setStatus(InstanceStatus.COMPLETED);
        }

        // Persist
        persistence.save(instance);

        // Execute entry actions
        executeEntryActions(instance);
        persistence.save(instance);

        // Check and execute AUTO transition if exists (unless already completed)
        if (instance.isRunning()) {
            checkAndExecuteAutoTransition(instance);
        }

        log.info("Jumped to state: instanceId={}, from={}, to={}, reason={}",
                instanceId, previousState, targetState, reason);

        return instance;
    }

    /**
     * Pause an instance
     */
    public void pause(String instanceId) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);
        if (instance != null && instance.isRunning()) {
            instance.setStatus(InstanceStatus.PAUSED);
            instance.setPausedAt(Instant.now());
            persistence.save(instance);
            log.info("FSM instance paused: instanceId={}", instanceId);
        }
    }

    /**
     * Cancel an instance
     */
    public void cancel(String instanceId) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);
        if (instance != null) {
            instance.setStatus(InstanceStatus.CANCELLED);
            persistence.save(instance);
            log.info("FSM instance cancelled: instanceId={}", instanceId);
        }
    }

    /**
     * Check if an instance exists and is running
     */
    public boolean hasRunningInstance(String instanceId) {
        StateMachineInstance<S, C> instance = persistence.load(instanceId);
        return instance != null && instance.isRunning();
    }

    /**
     * Get an existing instance by ID (returns null if not found)
     */
    public StateMachineInstance<S, C> getInstance(String instanceId) {
        return persistence.load(instanceId);
    }

    // ========== Private Methods ==========

    private TransitionResult<S> doTransition(StateMachineInstance<S, C> instance, RouteResult<S> routeResult) {
        S sourceState = instance.getCurrentState();
        S targetState = routeResult.getTargetState();
        String transitionId = routeResult.getTransition().getTransitionId();

        log.info("Executing transition: instanceId={}, transitionId={}, from={}, to={}",
                instance.getInstanceId(), transitionId, sourceState, targetState);

        // 1. Execute exit actions
        executeExitActions(instance);

        // 2. Execute transition actions and apply result to context
        ActionResult transitionResult = actionExecutor.execute(
                routeResult.getTransition().getActions(),
                instance.getContext()
        );
        applyActionResultToContext(instance, transitionResult);

        // 3. Update state
        instance.setPreviousState(sourceState);
        instance.setCurrentState(targetState);
        instance.setLastTransitionAt(Instant.now());
        instance.addTransitionRecord(sourceState, targetState, transitionId);

        // 4. Persist after state update
        persistence.save(instance);

        // 5. Execute entry actions (applyActionResultToContext is called inside)
        executeEntryActions(instance);

        // 6. Check if final state
        boolean completed = false;
        if (definition.isFinalState(targetState)) {
            instance.setStatus(InstanceStatus.COMPLETED);
            completed = true;
            log.info("FSM instance completed: instanceId={}, finalState={}", instance.getInstanceId(), targetState);
        }

        // 7. Final persist
        persistence.save(instance);

        // 8. Check and execute AUTO transition if exists (and not already completed)
        if (!completed && instance.isRunning()) {
            TransitionResult<S> autoResult = checkAndExecuteAutoTransition(instance);
            if (autoResult != null && autoResult.isTransitioned()) {
                // Return the auto transition result instead
                return autoResult;
            }
        }

        // Outputs accumulate in outputFrames and are collected by the public operation.

        if (completed) {
            // 9. Execute completion delay for FINAL state (after all work done, before returning)
            StateDefinition<S> targetStateDef = definition.getStateDefinition(targetState);
            executeCompletionDelay(targetStateDef);

            return TransitionResult.completed(sourceState, targetState, transitionId,
                    ActionResult.success());
        }

        return TransitionResult.success(sourceState, targetState, transitionId,
                ActionResult.success());
    }

    private ActionResult executeEntryActions(StateMachineInstance<S, C> instance) {
        StateDefinition<S> stateDef = definition.getStateDefinition(instance.getCurrentState());

        if (stateDef == null || stateDef.getEntryActions() == null || stateDef.getEntryActions().isEmpty()) {
            return ActionResult.success();
        }

        log.debug("Executing entry actions: state={}", instance.getCurrentState());
        ActionResult result = actionExecutor.execute(stateDef.getEntryActions(), instance.getContext());

        // Apply ActionResult to context
        applyActionResultToContext(instance, result);

        return result;
    }

    /**
     * Check and execute AUTO transition after @OnEntry completes
     * AUTO transitions trigger immediately without waiting for user input
     * This enables intermediate states that process and immediately proceed
     *
     * @param instance the FSM instance
     * @return TransitionResult if auto transition executed, null otherwise
     */
    private TransitionResult<S> checkAndExecuteAutoTransition(StateMachineInstance<S, C> instance) {
        if (instance == null || !instance.isRunning()) {
            return null;
        }

        S currentState = instance.getCurrentState();
        RouteResult<S> autoRoute = router.findAutoTransition(currentState);

        if (!autoRoute.isMatched()) {
            return null;
        }

        log.info("Executing AUTO transition: instanceId={}, from={}, to={}",
                instance.getInstanceId(), currentState, autoRoute.getTransition().getTarget());

        // Execute the auto transition (this will recursively check for more AUTO transitions)
        return doTransition(instance, autoRoute);
    }

    /**
     * Execute completion delay for FINAL state.
     * Called after all work (actions, persistence) is done, before returning to caller.
     * Useful for cleanup tasks, rate limiting, ensuring client receives all messages, etc.
     *
     * @param stateDef the state definition to check for completion delay
     */
    private void executeCompletionDelay(StateDefinition<S> stateDef) {
        if (stateDef == null || stateDef.getCompletionDelay() == null) {
            return;
        }

        long delayMs = stateDef.getCompletionDelay().toMillis();
        if (delayMs <= 0) {
            return;
        }

        log.info("Executing completion delay: state={}, delayMs={}", stateDef.getState(), delayMs);
        try {
            Thread.sleep(delayMs);
            log.debug("Completion delay finished: state={}", stateDef.getState());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Completion delay interrupted: state={}", stateDef.getState());
        }
    }

    private void executeExitActions(StateMachineInstance<S, C> instance) {
        StateDefinition<S> stateDef = definition.getStateDefinition(instance.getCurrentState());
        if (stateDef == null || stateDef.getExitActions() == null || stateDef.getExitActions().isEmpty()) {
            return;
        }

        log.debug("Executing exit actions: state={}", instance.getCurrentState());
        actionExecutor.execute(stateDef.getExitActions(), instance.getContext());
    }

    private ActionResult executeDuringActions(StateMachineInstance<S, C> instance) {
        StateDefinition<S> stateDef = definition.getStateDefinition(instance.getCurrentState());
        if (stateDef == null || stateDef.getDuringActions() == null || stateDef.getDuringActions().isEmpty()) {
            return ActionResult.success();
        }

        log.debug("Executing during actions: state={}", instance.getCurrentState());
        ActionResult result = actionExecutor.execute(stateDef.getDuringActions(), instance.getContext());

        // Apply ActionResult to context
        applyActionResultToContext(instance, result);

        return result;
    }

    @SuppressWarnings("unchecked")
    private void updateContext(StateMachineInstance<S, C> instance, Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return;
        }

        C context = instance.getContext();
        if (context instanceof Map) {
            ((Map<String, Object>) context).putAll(input);
            instance.markContextDirty();
        }

        // Notify callback
        if (contextUpdateCallback != null) {
            contextUpdateCallback.accept(context);
        }
    }

    /**
     * Apply ActionResult to context:
     * 1. Apply contextUpdates to context map
     * 2. Add outputs to outputFrames (transient, for current operation)
     * 3. Add outputs to outputHistory (persistent, for action reference)
     */
    @SuppressWarnings("unchecked")
    private void applyActionResultToContext(StateMachineInstance<S, C> instance, ActionResult result) {
        if (result == null) {
            return;
        }

        C context = instance.getContext();
        if (!(context instanceof Map)) {
            return;
        }

        Map<String, Object> contextMap = (Map<String, Object>) context;

        // 1. Apply context updates
        if (result.getContextUpdates() != null && !result.getContextUpdates().isEmpty()) {
            contextMap.putAll(result.getContextUpdates());
            instance.markContextDirty();
            log.debug("Applied {} context updates from ActionResult", result.getContextUpdates().size());
        }

        // 2. Add outputs to outputFrames (transient - cleared after retrieval, NOT persisted)
        // and outputHistory (persistent - kept for action reference)
        if (result.getOutputs() != null && !result.getOutputs().isEmpty()) {
            // outputFrames - transient, for current operation output
            Object framesObj = contextMap.get("outputFrames");
            List<String> frames;
            if (framesObj instanceof List) {
                frames = (List<String>) framesObj;
            } else {
                frames = new java.util.ArrayList<>();
                contextMap.put("outputFrames", frames);
            }
            frames.addAll(result.getOutputs());

            // outputHistory - persistent, for action reference to historical outputs
            Object historyObj = contextMap.get("outputHistory");
            List<String> history;
            if (historyObj instanceof List) {
                history = (List<String>) historyObj;
            } else {
                history = new java.util.ArrayList<>();
                contextMap.put("outputHistory", history);
            }
            history.addAll(result.getOutputs());

            instance.markContextDirty();
            log.debug("Added {} outputs to outputFrames and outputHistory", result.getOutputs().size());
        }
    }

    private List<S> calculateSkippedStates(S startState) {
        List<S> skipped = new ArrayList<>();
        S initial = definition.getInitialState();

        if (!initial.equals(startState)) {
            // Simple approach: just mark initial as skipped if not starting from it
            // A more sophisticated approach would trace the path
            skipped.add(initial);
        }

        return skipped;
    }

    /**
     * Extract outputs from outputFrames and clear it.
     * This should be called before returning results to ensure outputs are
     * passed to caller and not left in context (which gets persisted without outputFrames).
     */
    @SuppressWarnings("unchecked")
    private List<String> extractAndClearOutputFrames(StateMachineInstance<S, C> instance) {
        C context = instance.getContext();
        if (!(context instanceof Map)) {
            return new ArrayList<>();
        }

        Map<String, Object> contextMap = (Map<String, Object>) context;
        Object framesObj = contextMap.get("outputFrames");

        if (framesObj instanceof List) {
            List<String> frames = (List<String>) framesObj;
            List<String> result = new ArrayList<>(frames);
            frames.clear(); // Clear after extracting
            instance.markContextDirty();
            return result;
        }

        return new ArrayList<>();
    }
}
