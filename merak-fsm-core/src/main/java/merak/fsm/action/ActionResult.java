package merak.fsm.action;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * @author zshuo336@gmail.com
 *     <p>Action Execution Result
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ActionResult {

  /** Source-compatible constructor for the original action result shape. */
  public ActionResult(
      boolean success,
      List<String> outputs,
      Map<String, Object> updates,
      String message,
      Exception exception,
      boolean skip) {
    this();
    this.success = success;
    this.outputs = outputs;
    this.contextUpdates = updates;
    this.errorMessage = message;
    this.exception = exception;
    this.skipRemaining = skip;
  }

  @Builder.Default private List<String> completedActionIds = new ArrayList<>();

  /** Whether the action executed successfully */
  private boolean success;

  /** Output values produced by actions */
  @Builder.Default private List<String> outputs = new ArrayList<>();

  /** Context updates to apply */
  @Builder.Default private Map<String, Object> contextUpdates = new HashMap<>();

  /** Error message if failed */
  private String errorMessage;

  /** Exception if any */
  private Exception exception;

  /** Whether to skip remaining actions */
  private boolean skipRemaining;

  /** Create a successful result */
  public static ActionResult success() {
    return ActionResult.builder().success(true).build();
  }

  /** Create a successful result with outputs */
  public static ActionResult success(List<String> outputs) {
    return ActionResult.builder()
        .success(true)
        .outputs(outputs != null ? outputs : new ArrayList<>())
        .build();
  }

  /** Create a successful result with context updates */
  public static ActionResult successWithUpdates(Map<String, Object> updates) {
    return ActionResult.builder()
        .success(true)
        .contextUpdates(updates != null ? updates : new HashMap<>())
        .build();
  }

  /** Create a failed result */
  public static ActionResult fail(String errorMessage) {
    return ActionResult.builder().success(false).errorMessage(errorMessage).build();
  }

  /** Create a failed result with exception */
  public static ActionResult fail(String errorMessage, Exception e) {
    return ActionResult.builder().success(false).errorMessage(errorMessage).exception(e).build();
  }

  /** Create a skip result (don't execute remaining actions) */
  public static ActionResult skip(String reason) {
    return ActionResult.builder().success(true).skipRemaining(true).errorMessage(reason).build();
  }
}
