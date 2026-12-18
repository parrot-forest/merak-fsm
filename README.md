<h1 align="center">Merak FSM</h1>

<p align="center">
  <strong>Deterministic, Auditable Java 17 Finite State Machine Engine with Spring Boot, R6RS Scheme & Parrot Federation</strong>
</p>

<p align="center">
  <a href="https://central.sonatype.com/artifact/io.github.parrot-forest/merak-fsm-core"><img src="https://img.shields.io/maven-central/v/io.github.parrot-forest/merak-fsm-core?label=Maven%20Central&color=blue" alt="Maven Central" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-green.svg" alt="License: Apache-2.0" /></a>
  <img src="https://img.shields.io/badge/Java-17%2B-orange.svg" alt="Java 17+" />
  <a href="CHANGELOG.md"><img src="https://img.shields.io/badge/Version-1.0.1-informational.svg" alt="Version 1.0.1" /></a>
</p>

<p align="center">
  <strong>English</strong> | <a href="README_CN.md">简体中文</a>
</p>

---

## Overview

**Merak FSM** is a lightweight, synchronous Java 17 finite state machine library in the [Parrot Forest](https://github.com/parrot-forest) ecosystem, engineered for **frozen definitions, deterministic execution, idempotent event deduplication, and versioned snapshot contracts**. The core module has zero external framework dependencies, with optional modules for Spring Boot auto-configuration, declarative R6RS Scheme definitions & inline guards/actions, and Parrot Wire 1.0 polyglot federation.

### Key Features

- **Strict Build-Time Validation & Definition Isolation**: Validates initial state, reachable targets, duplicate IDs, rule expressions, `AUTO` cycles, and handler bindings before building the engine; runtime definitions are isolated from external DTOs with pre-indexed, priority-sorted routing.
- **Deterministic Lifecycle & Fail-Stop Semantics**: Supports state-level `entry` / `exit` / `during` actions and multi-action transitions. Any failure or exception halts subsequent phases, marks the instance `FAILED`, and returns structured phase diagnostics, completed actions, emitted outputs, and context deltas.
- **Per-Instance Serialization, Idempotency & Versioned Snapshots**: Serializes per-instance mutations with CAS version checks, bounded `eventId` deduplication windows, terminal-state protection with explicit `reopen`, and bounded iterative `AUTO` micro-stepping.
- **Timeout & Completion Delay Hints**: Tracks `enteredAt` / `deadline` with stale-version guard in `handleTimeout`, plus injectable `Clock` support for `completionDelay` hints without spawning hidden background scheduler threads.
- **Declarative Scheme & Polyglot Federation**: Author complete state machines in L0 `.sexp` / L1 `.ss` with inline sandboxed Scheme actions and guards via `merak-fsm-scheme`, or expose state machines over Parrot Wire 1.0 (`/user/merak-fsm`, JSON + `+datum`) via `merak-fsm-parrot`.

---

## Module Matrix

| Module | Maven Coordinates (`io.github.parrot-forest:*`) | Description |
|---|---|---|
| `merak-fsm-core` | `merak-fsm-core:1.0.1` | Validation, execution engine, rule evaluator, shared definition compiler, `ContextAdapter` & `PersistenceProvider` SPI |
| `merak-fsm-spring` | `merak-fsm-spring:1.0.1` | Spring Boot annotation scanning, strict `fsm.*` configuration binding, per-machine persistence & context bindings |
| `merak-fsm-scheme` | `merak-fsm-scheme:1.0.1` | Bidirectional `parrot-scheme-jvm` integration, full L0/L1 `SchemeFsmConfigLoader`, and inline `scheme-ast` actions/guards |
| `merak-fsm-parrot` | `merak-fsm-parrot:1.0.1` | Parrot Wire 1.0 polyglot component (`/user/merak-fsm`, JSON and `+datum` negotiation) |

---

## Quick Start

### Maven Dependency

Add `merak-fsm-core` for standalone Java applications (or replace with `merak-fsm-spring` for Spring Boot):

```xml
<dependency>
  <groupId>io.github.parrot-forest</groupId>
  <artifactId>merak-fsm-core</artifactId>
  <version>1.0.1</version>
</dependency>
```

### Minimal Java Example

```java
import merak.fsm.core.StateMachineBuilder;
import java.util.Map;

enum Step { READY, DONE }

var engine = StateMachineBuilder.<Step, Map<String, Object>>create("steps", Step.class)
        .state(Step.READY).initial().end()
        .state(Step.DONE).finalState().end()
        .transition(Step.READY, Step.DONE).event("finish").always().end()
        .build();

engine.create("steps_001", Map.of());
var result = engine.fire("steps_001", "event-001", "finish", Map.of());
// result.isCompleted() == true
// Re-delivering "event-001" -> result.isDuplicate() == true without re-running actions
```

### Spring Boot Configuration

```yaml
fsm:
  enabled: true
  max-auto-steps: 128
  max-history: 1000
  max-output-history: 1000
  max-event-ids: 256
  max-instances: 10000
```

> Unknown configuration keys fail fast at startup. Plug in external storage via `PersistenceProvider` or `FSMPersistenceBinding`, and custom POJO contexts via `FSMContextBinding` + `ContextAdapter<C>`.

---

## Execution Boundaries & Persistence

- **In-Memory vs. External Persistence**: The default in-memory store uses striped locking and atomic creation without cross-restart durability. Multi-process production deployments must supply a `PersistenceProvider` implementing atomic snapshot reads/writes, CAS, and cross-process exclusive fencing (see [docs/PERSISTENCE.md](docs/PERSISTENCE.md)).
- **Observability**: Subscribe to post-commit immutable events via `ExecutionListener`; synchronous re-entrant state mutations from inside actions or listeners are rejected.
- **Scope**: Focused on deterministic finite state execution without built-in distributed transactions, outbox relays, or background timer daemons. Pair with [Merak](https://github.com/parrot-forest/merak) for DAG orchestration, durable long-running workflows, and AI Agent pipelines.

---

## Documentation & Examples

- **Guides**: [Tutorial](docs/tutorial.md) · [Persistence Contract](docs/PERSISTENCE.md) · [Scheme Integration Design](docs/SCHEME-INTEGRATION-DESIGN.md) · [Migration Guide](docs/MIGRATION.md) · [Releasing](docs/RELEASING.md)
- **Examples**: [`examples/core/`](examples/core) (Pure Java) · [`examples/spring/`](examples/spring) (Spring Boot) · [`examples/scheme/`](examples/scheme/README.md) (L0 `.sexp` / L1 `.ss` Scheme FSM configs)

---

## Building & Testing

Requires JDK 17+ (includes Maven Wrapper 3.9.9):

```sh
./mvnw -Pquality verify
./mvnw -pl examples/core exec:java
./mvnw -pl examples/spring exec:java
```

---

## Parrot Forest Ecosystem

| Project | Description |
|---|---|
| **[parrot](https://github.com/parrot-forest/parrot)** | Multi-engine Rust Actor framework & Wire 1.0 polyglot runtime |
| **[merak](https://github.com/parrot-forest/merak)** | In-process & clustered Java task-graph, durable workflow & Agent runtime |
| **[merak-fsm](https://github.com/parrot-forest/merak-fsm)** | Deterministic Java 17 finite state machine library with Spring, Scheme & Parrot adapters *(this repo)* |
| **[parrot-scheme-jvm](https://github.com/parrot-forest/parrot-scheme-jvm)** | R6RS Scheme VM for the JVM with tiered bytecode security & 1M+ Actor runtime |
| **[parrot-scheme-rust](https://github.com/parrot-forest/parrot-scheme-rust)** | Embeddable `no_std + alloc` Rust R6RS Scheme bytecode VM with slice scheduling |

---

## Contributing

Contributions are welcome through pull requests against `main`. Please open an issue first for
larger changes so the design can be discussed. Every commit must carry a verifiable author identity
(`git config user.name` / `user.email`), and `./tools/verify.sh` must pass locally before you push.

---

## Changelog & License

- **Changelog**: See [CHANGELOG.md](CHANGELOG.md).
- **License**: Licensed under the [Apache License 2.0](LICENSE).
