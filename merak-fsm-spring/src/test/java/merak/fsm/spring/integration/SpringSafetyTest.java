package merak.fsm.spring.integration;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import merak.fsm.action.ActionResult;
import merak.fsm.core.*;
import merak.fsm.definition.*;
import merak.fsm.spi.*;
import merak.fsm.spring.annotation.*;
import merak.fsm.spring.config.*;
import merak.fsm.spring.registry.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Container-level regressions: invalid models, scope, effective configuration and inheritance.
 *
 * @author zshuo336@gmail.com
 */
class SpringSafetyTest {
  enum Step {
    READY,
    DONE
  }

  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(FSMAutoConfiguration.class));

  @FSMDefinition(machineId = "invalid", stateEnum = Step.class)
  static class Invalid {
    @FSMState(value = "UNDEFINED", type = StateType.INITIAL)
    void state() {}
  }

  @Test
  void invalidModelFailsStartup() {
    runner
        .withBean(Invalid.class)
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  static class Base {
    @FSMState(value = "READY", type = StateType.INITIAL)
    void ready() {}
  }

  @FSMDefinition(machineId = "inherited", stateEnum = Step.class)
  static class Inherited extends Base {
    @FSMState(value = "DONE", type = StateType.FINAL)
    void done() {}

    @FSMTransition(from = "READY", to = "DONE", event = "go")
    void go() {}
  }

  @Test
  void inheritedMethodsProduceAUsableEngine() {
    runner
        .withBean(Inherited.class)
        .run(
            context -> {
              assertThat(context.getStartupFailure()).isNull();
              StateMachineEngine<Step, Map<String, Object>> engine =
                  context.getBean(StateMachineRegistry.class).getEngine("inherited");
              engine.create("one", new HashMap<>());
              assertThat(engine.fire("one", "go", Map.of()).isCompleted()).isTrue();
            });
  }

  @Test
  void duplicateMachinesFailStartup() {
    runner
        .withBean("first", Inherited.class, Inherited::new)
        .withBean("second", Inherited.class, Inherited::new)
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @FSMDefinition(machineId = "no_initial", stateEnum = Step.class)
  static class NoInitial {
    @FSMState("READY")
    void state() {}
  }

  @Test
  void missingInitialStateFailsStartup() {
    runner
        .withBean(NoInitial.class)
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @FSMDefinition(machineId = "needs_action", stateEnum = Step.class)
  static class NeedsAction {
    @FSMState(value = "READY", type = StateType.INITIAL)
    @OnEntry(@Action(type = ActionType.FIXED, ref = "action"))
    void ready() {}
  }

  @Test
  void missingHandlerFailsStartup() {
    runner
        .withBean(NeedsAction.class)
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void obsoleteStoragePromisesAreRejectedInsteadOfSilentlyBound() {
    runner
        .withPropertyValues("fsm.persistence.type=redis")
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void invalidExecutionBudgetsFailStartupEvenWithoutModels() {
    runner
        .withPropertyValues("fsm.max-auto-steps=0")
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @FSMDefinition(machineId = "bounded", stateEnum = Step.class)
  static class Bounded {
    @FSMState(value = "READY", type = StateType.INITIAL)
    void ready() {}

    @FSMTransition(from = "READY", to = "READY", event = "tick")
    void tick() {}
  }

  @Test
  void configuredBudgetsChangeActualRetention() {
    runner
        .withBean(Bounded.class)
        .withPropertyValues("fsm.max-history=2", "fsm.max-event-ids=2")
        .run(
            context -> {
              assertThat(context.getStartupFailure()).isNull();
              StateMachineEngine<Step, Map<String, Object>> engine =
                  context.getBean(StateMachineRegistry.class).getEngine("bounded");
              engine.create("one", new HashMap<>());
              for (int i = 0; i < 8; i++) engine.fire("one", "event-" + i, "tick", Map.of());
              assertThat(engine.getInstance("one").getTransitionHistory()).hasSize(2);
              assertThat(engine.getInstance("one").getProcessedEventIds()).hasSize(2);
            });
  }

  @FSMDefinition(machineId = "first", stateEnum = Step.class)
  static class First extends NeedsAction {}

  @FSMDefinition(machineId = "second", stateEnum = Step.class)
  static class Second extends NeedsAction {}

  static class ScopedHandler implements ActionHandler<Map<String, Object>> {
    final String id;

    ScopedHandler(String id) {
      this.id = id;
    }

    public Set<String> supportedMachineIds() {
      return Set.of(id);
    }

    public ActionType supportedType() {
      return ActionType.FIXED;
    }

    public ActionResult execute(ActionDefinition action, Map<String, Object> context) {
      return ActionResult.success(List.of(id));
    }
  }

  @Test
  void handlersCanBeScopedToSeparateMachines() {
    runner
        .withBean("firstDefinition", First.class, First::new)
        .withBean("secondDefinition", Second.class, Second::new)
        .withBean("firstHandler", ScopedHandler.class, () -> new ScopedHandler("first"))
        .withBean("secondHandler", ScopedHandler.class, () -> new ScopedHandler("second"))
        .run(
            context -> {
              assertThat(context.getStartupFailure()).isNull();
              StateMachineEngine<Step, Map<String, Object>> first =
                  context.getBean(StateMachineRegistry.class).getEngine("first");
              StateMachineEngine<Step, Map<String, Object>> second =
                  context.getBean(StateMachineRegistry.class).getEngine("second");
              assertThat(first.create("first_1", new HashMap<>()).getOutputs())
                  .containsExactly("first");
              assertThat(second.create("second_1", new HashMap<>()).getOutputs())
                  .containsExactly("second");
            });
  }

  static class WrongContextHandler implements ActionHandler<String> {
    public ActionType supportedType() {
      return ActionType.FIXED;
    }

    public ActionResult execute(ActionDefinition action, String context) {
      return ActionResult.success();
    }
  }

  @Test
  void contextMismatchFailsDuringAssemblyRatherThanExecution() {
    runner
        .withBean(NeedsAction.class)
        .withBean(WrongContextHandler.class)
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void duplicateHandlerIdentitiesFailStartup() {
    runner
        .withBean(NeedsAction.class)
        .withBean("firstHandler", ScopedHandler.class, () -> new ScopedHandler("needs_action"))
        .withBean("secondHandler", ScopedHandler.class, () -> new ScopedHandler("needs_action"))
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void repeatScanningOneBeanIsIdempotentAndResultsAreIsolated() {
    var scanner = new FSMAnnotationScanner();
    var bean = new Inherited();
    scanner.postProcessAfterInitialization(bean, "definition");
    scanner.postProcessAfterInitialization(bean, "definition");
    var definition = scanner.getDefinition("inherited");
    definition.setInitialState(Step.DONE);
    assertThat(scanner.getDefinition("inherited").getInitialState()).isEqualTo(Step.READY);
  }

  @Test
  void perMachineStorageBindingsKeepTheirInstancesSeparate() {
    var firstStore = new merak.fsm.persistence.InMemoryPersistence<Step, Map<String, Object>>();
    var secondStore = new merak.fsm.persistence.InMemoryPersistence<Step, Map<String, Object>>();
    runner
        .withBean("firstDefinition", First.class, First::new)
        .withBean("secondDefinition", Second.class, Second::new)
        .withBean("firstHandler", ScopedHandler.class, () -> new ScopedHandler("first"))
        .withBean("secondHandler", ScopedHandler.class, () -> new ScopedHandler("second"))
        .withBean(
            "firstStorage",
            FSMPersistenceBinding.class,
            () -> new FSMPersistenceBinding<>("first", Map.class, firstStore))
        .withBean(
            "secondStorage",
            FSMPersistenceBinding.class,
            () -> new FSMPersistenceBinding<>("second", Map.class, secondStore))
        .run(
            context -> {
              assertThat(context.getStartupFailure()).isNull();
              StateMachineEngine<Step, Map<String, Object>> first =
                  context.getBean(StateMachineRegistry.class).getEngine("first");
              StateMachineEngine<Step, Map<String, Object>> second =
                  context.getBean(StateMachineRegistry.class).getEngine("second");
              first.create("same", Map.of());
              second.create("same", Map.of());
              assertThat(firstStore.load("same").getMachineId()).isEqualTo("first");
              assertThat(secondStore.load("same").getMachineId()).isEqualTo("second");
            });
  }

  @Test
  void duplicateStorageBindingsFailStartup() {
    runner
        .withBean(Inherited.class)
        .withBean(
            "firstStorage",
            FSMPersistenceBinding.class,
            () ->
                new FSMPersistenceBinding<>(
                    "inherited", Map.class, new merak.fsm.persistence.InMemoryPersistence<>()))
        .withBean(
            "secondStorage",
            FSMPersistenceBinding.class,
            () ->
                new FSMPersistenceBinding<>(
                    "inherited", Map.class, new merak.fsm.persistence.InMemoryPersistence<>()))
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  @Test
  void incompatibleStorageBindingsFailStartup() {
    runner
        .withBean(Inherited.class)
        .withBean(
            "storage",
            FSMPersistenceBinding.class,
            () ->
                new FSMPersistenceBinding<>(
                    "inherited", String.class, new merak.fsm.persistence.InMemoryPersistence<>()))
        .run(context -> assertThat(context.getStartupFailure()).isNotNull());
  }

  static final class Pojo {
    int count;
  }

  @Test
  void pojoBindingCopiesAndUpdatesASeparateContext() {
    ContextAdapter<Pojo> adapter =
        new ContextAdapter<>() {
          public Pojo copy(Pojo value) {
            var result = new Pojo();
            result.count = value.count;
            return result;
          }

          public void apply(Pojo value, Map<String, Object> changes) {
            if (changes.containsKey("count"))
              value.count = ((Number) changes.get("count")).intValue();
          }
        };
    runner
        .withBean(Inherited.class)
        .withBean(
            "contextBinding",
            FSMContextBinding.class,
            () -> new FSMContextBinding<>("inherited", Pojo.class, adapter))
        .run(
            context -> {
              assertThat(context.getStartupFailure()).isNull();
              StateMachineEngine<Step, Pojo> engine =
                  context.getBean(StateMachineRegistry.class).getEngine("inherited");
              var original = new Pojo();
              engine.create("one", original);
              engine.fire("one", "go", Map.of("count", 4));
              assertThat(engine.getInstance("one").getContext().count).isEqualTo(4);
              assertThat(original.count).isZero();
            });
  }
}
