package merak.fsm.spi;

import java.time.Instant;

/**
 * Immutable completion observation without business context or mutable snapshot references.
 *
 * @author zshuo336@gmail.com
 */
public record ExecutionEvent<S>(
    String executionId,
    String machineId,
    String instanceId,
    S fromState,
    S toState,
    InstanceStatus status,
    String failedPhase,
    boolean duplicate,
    int transitionCount,
    int outputCount,
    long durationNanos,
    Instant observedAt) {}
