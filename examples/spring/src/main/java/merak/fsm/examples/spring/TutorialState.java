package merak.fsm.examples.spring;

/**
 * 中立的多步骤处理状态。
 *
 * @author zshuo336@gmail.com
 */
public enum TutorialState {
  READY,
  WAITING,
  PROCESSING,
  DONE,
  EXPIRED,
  CANCELLED
}
