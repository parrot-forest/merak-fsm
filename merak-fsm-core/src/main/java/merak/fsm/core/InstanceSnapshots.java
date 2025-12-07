package merak.fsm.core;

import java.util.ArrayList;
import merak.fsm.spi.ContextAdapter;

/**
 * Copies instance metadata and delegates business context copying to its adapter. Transient
 * operation outputs are never included in persisted snapshots.
 *
 * @author zshuo336@gmail.com
 */
public final class InstanceSnapshots {
  private InstanceSnapshots() {}

  public static <S, C> StateMachineInstance<S, C> copy(
      StateMachineInstance<S, C> source, ContextAdapter<C> adapter) {
    if (source == null) return null;
    var records = new ArrayList<StateMachineInstance.TransitionRecord<S>>();
    if (source.getTransitionHistory() != null)
      for (var r : source.getTransitionHistory()) {
        records.add(
            new StateMachineInstance.TransitionRecord<>(
                r.getFromState(),
                r.getToState(),
                r.getTransitionId(),
                r.getTimestamp(),
                r.getReason()));
      }
    return source.toBuilder()
        .context(adapter.copy(source.getContext()))
        .skippedStates(new ArrayList<>(source.getSkippedStates()))
        .transitionHistory(records)
        .processedEventIds(new ArrayList<>(source.getProcessedEventIds()))
        .outputHistory(new ArrayList<>(source.getOutputHistory()))
        .outputs(new ArrayList<>())
        .build();
  }
}
