# Changelog

All notable changes to **Merak FSM** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.0.1]

- Resolve absolute script paths under an explicitly configured directory alias on macOS.
- Use Parrot Protocol JVM 0.1.1 for Java 17 compatibility.
- Update Jackson, Netty and OpenTelemetry dependency management.

## [1.0.0] - 2026-12-16

### Added
- **Maven Central Release (`io.github.parrot-forest`)**: Published `merak-fsm-core`, `merak-fsm-spring`, `merak-fsm-scheme`, and `merak-fsm-parrot` (`1.0.0`) under Apache-2.0.
- **Core State Machine Engine (`merak-fsm-core`)**:
  - Validated, isolated flat state machine definitions with pre-indexed routing, bounded `AUTO` micro-step progression, and exact numeric rule evaluation.
  - Fail-stop action lifecycle (`entry`, `exit`, `during`, transition actions) with aggregated phase errors, outputs, decisions, and context updates.
  - Serialized per-instance execution, atomic creation, ownership/version checks, explicit terminal `reopen`, persisted event deduplication window, deadlines, completion delay hints, and bounded history retention.
  - `ContextAdapter<C>` SPI for immutable/POJO context copying and isolated output metadata.
  - Shared `StateMachineDefinitionCompiler` supporting declarative state machine construction across formats.
- **Spring Boot Integration (`merak-fsm-spring`)**:
  - Annotation scanning, strict configuration binding (`fsm.*`), per-machine persistence/context bindings, and startup validation.
- **Scheme Integration (`merak-fsm-scheme`)**:
  - Bidirectional `parrot-scheme-jvm` integration, full L0 `.sexp` and L1 `.ss` `SchemeFsmConfigLoader` covering state entry/exit/during actions, timeouts, completion delays, multi-action transitions, priorities, and inline `scheme-ast` guards/actions.
- **Parrot Polyglot Federation (`merak-fsm-parrot`)**:
  - Parrot Wire 1.0 component exposing `/user/merak-fsm` with dual JSON and `+datum` protocol negotiation.

### Security & Dependencies
- Aligned Log4j components to `2.25.6`.
- Updated Spring Boot dependency baseline to `3.5.16`.

See [docs/MIGRATION.md](docs/MIGRATION.md) for behavior changes and storage coordination requirements.
