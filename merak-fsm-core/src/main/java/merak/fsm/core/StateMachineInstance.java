package merak.fsm.core;

import java.io.Serializable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import merak.fsm.spi.InstanceStatus;

/**
 * @author zshuo336@gmail.com
 *     <p>State Machine Instance - Represents a running instance of a state machine This is the data
 *     that gets persisted
 * @param <S> State enum type
 * @param <C> Context type
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class StateMachineInstance<S, C> implements Serializable {

  /** Source-compatible constructor for snapshots preceding runtime metadata fields. */
  public StateMachineInstance(
      String instanceId,
      String machineId,
      S currentState,
      S previousState,
      C context,
      InstanceStatus status,
      Instant createdAt,
      Instant lastTransitionAt,
      Instant pausedAt,
      Instant resumedAt,
      Instant lastInputAt,
      List<S> skippedStates,
      List<TransitionRecord<S>> history,
      boolean dirty) {
    this();
    this.instanceId = instanceId;
    this.machineId = machineId;
    this.currentState = currentState;
    this.previousState = previousState;
    this.context = context;
    this.status = status;
    this.createdAt = createdAt;
    this.lastTransitionAt = lastTransitionAt;
    this.pausedAt = pausedAt;
    this.resumedAt = resumedAt;
    this.lastInputAt = lastInputAt;
    this.skippedStates = skippedStates;
    this.transitionHistory = history;
    this.contextDirty = dirty;
  }

  private static final long serialVersionUID = 1L;

  /** Unique instance ID (e.g., "steps_12345_1") */
  private String instanceId;

  /** Machine definition ID (e.g., "steps") */
  private String machineId;

  /** Current state */
  private S currentState;

  /** Previous state (for history tracking) */
  private S previousState;

  /** Application context */
  private C context;

  /** Instance status */
  @Builder.Default private InstanceStatus status = InstanceStatus.RUNNING;

  /** When the instance was created */
  private Instant createdAt;

  /** When the last transition occurred */
  private Instant lastTransitionAt;

  /** When the instance was paused */
  private Instant pausedAt;

  /** When the instance was resumed */
  private Instant resumedAt;

  /** When the last input was received */
  private Instant lastInputAt;

  /** States that were skipped (when starting from middle) */
  @Builder.Default private List<S> skippedStates = new ArrayList<>();

  /** Transition history for auditing */
  @Builder.Default private List<TransitionRecord<S>> transitionHistory = new ArrayList<>();

  /** Snapshot revision; adapters must use compare-and-set when coordinating processes. */
  private long version;

  private String definitionVersion;
  private Instant enteredAt;
  private Instant deadline;
  private Instant outputAvailableAt;
  private String failurePhase;
  private String failureMessage;
  @Builder.Default private List<String> processedEventIds = new ArrayList<>();
  @Builder.Default private List<String> outputHistory = new ArrayList<>();
  @Builder.Default private transient List<String> outputs = new ArrayList<>();

  /** Flag indicating context has been modified */
  @Builder.Default private transient boolean contextDirty = false;

  /** Add a transition record */
  public void addTransitionRecord(S from, S to, String transitionId) {
    if (transitionHistory == null) {
      transitionHistory = new ArrayList<>();
    }
    transitionHistory.add(
        TransitionRecord.<S>builder()
            .fromState(from)
            .toState(to)
            .transitionId(transitionId)
            .timestamp(Instant.now())
            .build());
  }

  /** Mark context as dirty (needs persistence) */
  public void markContextDirty() {
    this.contextDirty = true;
  }

  /** Clear context dirty flag */
  public void clearContextDirty() {
    this.contextDirty = false;
  }

  /** Check if instance is in a terminal state */
  public boolean isTerminal() {
    return status == InstanceStatus.COMPLETED
        || status == InstanceStatus.FAILED
        || status == InstanceStatus.CANCELLED;
  }

  /** Check if instance is running */
  public boolean isRunning() {
    return status == InstanceStatus.RUNNING;
  }

  /** Transition Record for history tracking */
  @Data
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class TransitionRecord<S> implements Serializable {
    private static final long serialVersionUID = 1L;

    private S fromState;
    private S toState;
    private String transitionId;
    private Instant timestamp;
    private String reason;
  }
}
