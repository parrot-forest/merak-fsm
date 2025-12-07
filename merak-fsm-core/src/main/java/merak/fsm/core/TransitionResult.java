package merak.fsm.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import merak.fsm.action.ActionResult;
import merak.fsm.spi.ConditionResult;

/**
 * @author zshuo336@gmail.com
 *     <p>Transition Result - Result of a state machine operation
 * @param <S> State enum type
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransitionResult<S> {

  /** Source-compatible constructor for the original public result shape. */
  public TransitionResult(
      boolean transitioned,
      S from,
      S to,
      String transitionId,
      ConditionResult condition,
      ActionResult action,
      List<String> outputs,
      boolean completed,
      String error) {
    this();
    this.transitioned = transitioned;
    this.fromState = from;
    this.toState = to;
    this.transitionId = transitionId;
    this.conditionResult = condition;
    this.actionResult = action;
    this.outputs = outputs;
    this.completed = completed;
    this.errorMessage = error;
  }

  private String executionId;
  private java.time.Instant outputAvailableAt;
  private String failedPhase;
  private boolean duplicate;
  @Builder.Default private List<StateMachineInstance.TransitionRecord<S>> steps = new ArrayList<>();
  @Builder.Default private List<ConditionResult> conditionResults = new ArrayList<>();

  /** Whether a transition occurred */
  private boolean transitioned;

  /** Source state */
  private S fromState;

  /** Target state (same as fromState if no transition) */
  private S toState;

  /** Transition ID that was taken */
  private String transitionId;

  /** Condition evaluation result */
  private ConditionResult conditionResult;

  /** Action execution result */
  private ActionResult actionResult;

  /** Output frames from actions */
  @Builder.Default private List<String> outputs = new ArrayList<>();

  /** Whether the machine reached a final state */
  private boolean completed;

  /** Error message if any */
  private String errorMessage;

  /**
   * Create a successful transition result Copies action outputs; engine operations replace them
   * with all accumulated outputs.
   */
  public static <S> TransitionResult<S> success(
      S from, S to, String transitionId, ActionResult actionResult) {
    return TransitionResult.<S>builder()
        .transitioned(true)
        .fromState(from)
        .toState(to)
        .transitionId(transitionId)
        .actionResult(actionResult)
        .outputs(
            actionResult != null && actionResult.getOutputs() != null
                ? new ArrayList<>(actionResult.getOutputs())
                : new ArrayList<>())
        .build();
  }

  /** Create a no-transition result (stayed in same state) */
  public static <S> TransitionResult<S> stay(S currentState) {
    return TransitionResult.<S>builder()
        .transitioned(false)
        .fromState(currentState)
        .toState(currentState)
        .build();
  }

  /**
   * Create a no-transition result with action outputs Copies action outputs; engine operations
   * replace them with all accumulated outputs.
   */
  public static <S> TransitionResult<S> stay(S currentState, ActionResult actionResult) {
    return TransitionResult.<S>builder()
        .transitioned(false)
        .fromState(currentState)
        .toState(currentState)
        .actionResult(actionResult)
        .outputs(
            actionResult != null && actionResult.getOutputs() != null
                ? new ArrayList<>(actionResult.getOutputs())
                : new ArrayList<>())
        .build();
  }

  /**
   * Create a completion result Copies action outputs; engine operations replace them with all
   * accumulated outputs.
   */
  public static <S> TransitionResult<S> completed(
      S from, S to, String transitionId, ActionResult actionResult) {
    return TransitionResult.<S>builder()
        .transitioned(true)
        .fromState(from)
        .toState(to)
        .transitionId(transitionId)
        .actionResult(actionResult)
        .outputs(
            actionResult != null && actionResult.getOutputs() != null
                ? new ArrayList<>(actionResult.getOutputs())
                : new ArrayList<>())
        .completed(true)
        .build();
  }

  /** Create an error result */
  public static <S> TransitionResult<S> error(S currentState, String errorMessage) {
    return TransitionResult.<S>builder()
        .transitioned(false)
        .fromState(currentState)
        .toState(currentState)
        .errorMessage(errorMessage)
        .build();
  }

  /** Get all outputs as a list */
  public List<String> getOutputs() {
    if (outputs == null) {
      outputs = new ArrayList<>();
    }
    return outputs;
  }

  /** Get context updates from action result */
  public Map<String, Object> getContextUpdates() {
    return actionResult != null ? actionResult.getContextUpdates() : null;
  }
}
