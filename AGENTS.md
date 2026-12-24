# AGENTS.md

**The project guide is [`CLAUDE.md`](CLAUDE.md)**: commands, modules, data paths, key files. It is the single source for every agent, so nothing is repeated here. The current state, what is frozen and the owner's decisions are in [`android/STATO.md`](android/STATO.md).

## Specialized agents (Gemini CLI)

Defined in `.gemini/agents/`:

1.  **`@android-core-architect`**: Architect for modular structure, Gradle, and Clean Architecture.
2.  **`@cv-domain-specialist`**: Expert in Classeviva APIs, HTML parsing (JSoup), and school logic.
3.  **`@data-alignment-guard`**: Specialist in Room, DataStore, and offline-first synchronization.
4.  **`@quality-assurance-lead`**: Lead for unit/UI testing, linting, and overall stability.
5.  **`@ui-ux-polisher`**: Designer for Jetpack Compose, the Fluid Engine components, and accessibility.
