package merak.fsm.scheme;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import parrot.lang.scheme.Engine;

/** Thread-safe registry and compiled bytecode cache for Scheme FSM action/condition scripts. */
public final class SchemeScriptRegistry {
  private final Map<String, ScriptEntry> scripts = new ConcurrentHashMap<>();

  public record ScriptEntry(String id, String source, Engine.CompiledProgram compiled) {}

  public void register(String id, String source) {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(source, "source");
    Engine.CompiledProgram compiled = null;
    try {
      Engine.CompiledProgram candidate = Engine.compile(id + ".ss", source, Map.of(), List.of());
      if (candidate.isShareable()) compiled = candidate;
    } catch (RuntimeException ignored) {
      // Fall back to fresh evaluation so syntax/runtime errors surface through normal handling.
    }
    scripts.put(id, new ScriptEntry(id, source, compiled));
  }

  public void registerFile(String id, Path file) throws IOException {
    register(id, Files.readString(file, StandardCharsets.UTF_8));
  }

  public ScriptEntry resolve(String refOrInline) {
    Objects.requireNonNull(refOrInline, "refOrInline");
    ScriptEntry existing = scripts.get(refOrInline);
    if (existing != null) return existing;
    if (refOrInline.startsWith("scheme.")) {
      existing = scripts.get(refOrInline.substring("scheme.".length()));
      if (existing != null) return existing;
    }
    if (refOrInline.startsWith("scheme:")) {
      String key = refOrInline.substring("scheme:".length());
      existing = scripts.get(key);
      if (existing != null) return existing;
      if (key.trim().startsWith("(")) {
        return new ScriptEntry("inline", key, null);
      }
    }
    if (refOrInline.trim().startsWith("(")) {
      return new ScriptEntry("inline", refOrInline, null);
    }
    Path candidate = Path.of(refOrInline);
    if (Files.isRegularFile(candidate)) {
      try {
        String source = Files.readString(candidate, StandardCharsets.UTF_8);
        register(refOrInline, source);
        return scripts.get(refOrInline);
      } catch (IOException error) {
        throw new IllegalStateException("Failed to read Scheme script: " + candidate, error);
      }
    }
    throw new IllegalArgumentException("Unknown Scheme FSM script reference: " + refOrInline);
  }
}
