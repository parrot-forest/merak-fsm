package merak.fsm.spi;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * @author zshuo336@gmail.com
 *
 * Condition Evaluation Result
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConditionResult {

    /**
     * Whether the condition is satisfied
     */
    private boolean satisfied;

    /**
     * Confidence score (0.0 - 1.0, mainly for LLM conditions)
     */
    private double confidence;

    /**
     * Matched branch identifier (for multi-branch conditions)
     */
    private String matchedBranch;

    /**
     * Data extracted during evaluation (e.g., intent from LLM)
     */
    private Map<String, Object> extractedData;

    /**
     * Reason for the result (for debugging)
     */
    private String reason;

    public static ConditionResult satisfied() {
        return ConditionResult.builder()
                .satisfied(true)
                .confidence(1.0)
                .build();
    }

    public static ConditionResult notSatisfied(String reason) {
        return ConditionResult.builder()
                .satisfied(false)
                .confidence(0.0)
                .reason(reason)
                .build();
    }

    public static ConditionResult withBranch(String branch, Map<String, Object> data) {
        return ConditionResult.builder()
                .satisfied(true)
                .confidence(1.0)
                .matchedBranch(branch)
                .extractedData(data)
                .build();
    }
}
