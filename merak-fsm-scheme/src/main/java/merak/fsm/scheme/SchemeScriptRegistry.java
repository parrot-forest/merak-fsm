package merak.fsm.scheme;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import parrot.lang.scheme.Engine;
import parrot.lang.scheme.EngineSecurityPolicy;

/**
 * Thread-safe registry and policy-checked compiled bytecode cache for Scheme FSM action/condition
 * scripts.
 *
 * <p>By default, {@link #resolve(String)} only resolves pre-registered script IDs (rejecting
 * arbitrary disk file paths and raw inline code injection). Hosts that intentionally need confined
 * file-based or inline resolution must explicitly opt in via {@link #allowScriptDirectory(Path)} or
 * {@link #allowInlineScripts(boolean)}.
 */
public final class SchemeScriptRegistry {
  public static final long MAX_SCRIPT_FILE_BYTES = 1024L * 1024L;

  private final Map<String, ScriptEntry> scripts = new ConcurrentHashMap<>();
  private final EngineSecurityPolicy compilePolicy;
  private volatile boolean allowInlineScripts = false;
  private volatile Path allowedScriptDirectory = null;

  public record ScriptEntry(
      String id,
      String source,
      Engine.CompiledProgram compiled,
      EngineSecurityPolicy compiledPolicy) {
    public ScriptEntry(String id, String source, Engine.CompiledProgram compiled) {
      this(id, source, compiled, null);
    }
  }

  public SchemeScriptRegistry() {
    this(
        SchemeFsmRuntime.defaultSandboxPolicy(
            SchemeFsmRuntime.DEFAULT_INSTRUCTION_BUDGET,
            SchemeFsmRuntime.DEFAULT_TIMEOUT,
            parrot.lang.scheme.ResourceLimits.DEFAULT,
            List.of()));
  }

  public SchemeScriptRegistry(EngineSecurityPolicy compilePolicy) {
    this.compilePolicy = Objects.requireNonNull(compilePolicy, "compilePolicy");
  }

  /**
   * Explicitly enables or disables inline {@code (...)} script resolution (default {@code false}).
   */
  public SchemeScriptRegistry allowInlineScripts(boolean allow) {
    this.allowInlineScripts = allow;
    return this;
  }

  /**
   * Explicitly authorizes resolving file paths strictly confined within {@code directory}
   * (rejecting symlinks and traversal escapes). Passing {@code null} disables disk reads (default).
   */
  public SchemeScriptRegistry allowScriptDirectory(Path directory) {
    this.allowedScriptDirectory = directory == null ? null : directory.toAbsolutePath().normalize();
    return this;
  }

  public Optional<Path> allowedScriptDirectory() {
    return Optional.ofNullable(allowedScriptDirectory);
  }

  public void register(String id, String source) {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(source, "source");
    Engine.CompiledProgram compiled = null;
    try {
      EngineSecurityPolicy effective = compilePolicy.isUnrestricted() ? null : compilePolicy;
      Engine.CompiledProgram candidate =
          Engine.compile(id + ".ss", source, Map.of(), List.of(), effective);
      if (candidate.isShareable()) compiled = candidate;
    } catch (RuntimeException ignored) {
      // Fall back to fresh evaluation so syntax/security/runtime errors surface through normal
      // handling.
    }
    scripts.put(id, new ScriptEntry(id, source, compiled, compiled == null ? null : compilePolicy));
  }

  public void registerFile(String id, Path file) throws IOException {
    Objects.requireNonNull(file, "file");
    long size = Files.size(file);
    if (size > MAX_SCRIPT_FILE_BYTES) {
      throw new IllegalArgumentException(
          "Scheme script exceeds max size of " + MAX_SCRIPT_FILE_BYTES + " bytes");
    }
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
        if (!allowInlineScripts) {
          throw new IllegalArgumentException(
              "Inline Scheme scripts are disabled by default; register script by ID or enable allowInlineScripts(true)");
        }
        return new ScriptEntry("inline", key, null, null);
      }
    }
    if (refOrInline.trim().startsWith("(")) {
      if (!allowInlineScripts) {
        throw new IllegalArgumentException(
            "Inline Scheme scripts are disabled by default; register script by ID or enable allowInlineScripts(true)");
      }
      return new ScriptEntry("inline", refOrInline, null, null);
    }
    Path baseDir = this.allowedScriptDirectory;
    if (baseDir != null) {
      String source = readConfinedFile(baseDir, refOrInline);
      register(refOrInline, source);
      return scripts.get(refOrInline);
    }
    throw new IllegalArgumentException("Unknown Scheme FSM script reference: " + refOrInline);
  }

  private static String readConfinedFile(Path baseDir, String requestedPath) {
    try {
      Path canonicalBase = baseDir.toRealPath();
      Path raw = Path.of(requestedPath);
      Path resolved = raw.isAbsolute() ? raw.normalize() : canonicalBase.resolve(raw).normalize();
      // The configured root may have a platform alias, such as /var on macOS.
      if (resolved.startsWith(baseDir)) {
        resolved = canonicalBase.resolve(baseDir.relativize(resolved));
      }
      if (!resolved.startsWith(canonicalBase)) {
        throw new IllegalArgumentException(
            "Scheme script path escapes allowed directory: " + requestedPath);
      }
      Path rel = canonicalBase.relativize(resolved);
      Path cursor = canonicalBase;
      for (Path segment : rel) {
        cursor = cursor.resolve(segment);
        if (Files.isSymbolicLink(cursor)) {
          throw new IllegalArgumentException(
              "Scheme script path must not traverse symbolic links: " + requestedPath);
        }
      }
      BasicFileAttributes attrs =
          Files.readAttributes(resolved, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
      if (!attrs.isRegularFile()) {
        throw new IllegalArgumentException(
            "Scheme script path is not a regular file: " + requestedPath);
      }
      if (attrs.size() > MAX_SCRIPT_FILE_BYTES) {
        throw new IllegalArgumentException(
            "Scheme script exceeds max size of " + MAX_SCRIPT_FILE_BYTES + " bytes");
      }
      return Files.readString(resolved, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException bad) {
      throw bad;
    } catch (IOException error) {
      throw new IllegalArgumentException(
          "Unknown or unreadable Scheme FSM script reference: " + requestedPath, error);
    }
  }
}
