package merak.fsm.scheme;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.NativeLibrary;
import parrot.lang.scheme.ResourceLimits;

/** Zero-Java CLI launcher that runs a pure Scheme script with {@code (merak fsm)} loaded. */
public final class MerakFsmSchemeLauncher {
  private MerakFsmSchemeLauncher() {}

  public static void main(String[] args) throws Exception {
    if (args.length < 1) {
      System.err.println("Usage: MerakFsmSchemeLauncher <entry.ss>");
      System.exit(2);
      return;
    }
    Path entry = Path.of(args[0]);
    String source = Files.readString(entry, StandardCharsets.UTF_8);
    SchemeScriptRegistry scripts = new SchemeScriptRegistry();
    try (SchemeFsmRuntime runtime = new SchemeFsmRuntime()) {
      NativeLibrary fsmLib =
          MerakFsmSchemeLibrary.create(FsmEngineRegistry.shared(), scripts, runtime);
      try (Engine engine =
          new Engine(System.out::print, Map.of(), List.of(fsmLib), ResourceLimits.DEFAULT)) {
        engine.evaluate(entry.getFileName().toString(), source);
      }
    }
  }
}
