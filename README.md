# alltechplugin — Timeline Debugger Tracker

[![Build](https://github.com/NotABot5/alltechplugin/workflows/Build/badge.svg)](https://github.com/NotABot5/alltechplugin/actions)
[![Version](https://img.shields.io/jetbrains/plugin/v/MARKETPLACE_ID.svg)](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID)
[![Downloads](https://img.shields.io/jetbrains/plugin/d/MARKETPLACE_ID.svg)](https://plugins.jetbrains.com/plugin/MARKETPLACE_ID)

A JetBrains IDE plugin that logs debugger events and variable states during debugging sessions. It tracks breakpoint pauses, variable values, and a per-line execution timeline in a JSON log, with a tool window for quick access and an editor action to inspect the timeline for the current line.

---

## Overview
- Tool Window: "Timeline Tracker" (left tool window bar) created by `TimelineToolWindowFactory`.
- Editor Action: "Show Line Timeline" (`ShowLineTimelineAction`) shows recorded iterations for the current caret line.
- Debug Session Hook: `DebuggerTracker` attaches to `XDebugSession` to capture variables and events on pause/resume/stop, then auto-resumes.
- Logging: `TimelineLogger` writes structured JSON entries to a per-project file (path determined at runtime).
- Reading: `TimelineReader` parses the JSON file and returns entries grouped per file/line.

See `src/main/resources/META-INF/plugin.xml` for registrations (actions, tool window, dependencies).

## Tech Stack
- Language: Java (sources under `src/main/java`)
- Build: Gradle (Kotlin DSL) with wrapper
- Plugins: `org.jetbrains.intellij.platform`, `org.jetbrains.kotlin.jvm`, `org.jetbrains.changelog`
- IntelliJ Platform: `intellijIdea("2025.2.6.2")` (see `build.gradle.kts`)
- Tests: JUnit 4 + IntelliJ Platform Test Framework (see `src/test/...`)

## Requirements
- Operating System: macOS, Windows, or Linux
- IDE for running the plugin: A JetBrains IDE compatible with the declared IntelliJ Platform version (2025.2.x)
- Java Runtime: The 2025.2 IntelliJ Platform runs on JetBrains Runtime based on JDK 21. A matching JDK is typically required for Gradle builds.
  - TODO: Confirm the exact `java.toolchain`/JDK version to use for builds (JDK 21 recommended).
- Gradle: Use the provided Gradle Wrapper (`./gradlew`) — no local Gradle installation needed.

## Setup
1. Clone the repository
   ```bash
   git clone https://github.com/NotABot5/alltechplugin.git
   cd alltechplugin
   ```
2. Open in IntelliJ IDEA (Community or Ultimate) and import as a Gradle project.
3. Ensure the IDE uses a compatible JDK (see Requirements). The project uses the Gradle Kotlin DSL.

## Common Tasks (Gradle)
- Run the plugin in a sandbox IDE:
  ```bash
  ./gradlew runIde
  ```
- Build the distributable ZIP:
  ```bash
  ./gradlew buildPlugin
  ```
  The artifact will be in `build/distributions/*.zip`.
- Verify plugin configuration and compatibility checks:
  ```bash
  ./gradlew verifyPlugin
  ```
- Run tests:
  ```bash
  ./gradlew test
  ```
- Generate/update changelog (if configured):
  ```bash
  ./gradlew patchChangelog
  ```

Note: Some tasks (e.g., `publishPlugin`) require marketplace credentials and signing configuration; see TODOs below.

## Installation
- From source (local build):
  1. Build the plugin ZIP via `./gradlew buildPlugin`.
  2. In your IDE: Settings/Preferences > Plugins > ⚙️ > Install Plugin from Disk... and choose the ZIP.

- From JetBrains Marketplace: TODO — the plugin is not yet published.
  - Once published, you can install from the Marketplace page or via IDE Marketplace search for "alltechplugin".
  - Replace `MARKETPLACE_ID` in the badges and links when available.

## Environment Variables and Secrets
The following variables are commonly used when publishing/signing plugins. If you plan to automate releases, configure them as CI secrets or local environment variables.
- TODO: `PUBLISH_TOKEN` or `MARKETPLACE_TOKEN` — JetBrains Marketplace upload token
- TODO: `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD` — for Plugin Signing
- TODO: Any custom variables used by your CI workflow (none tracked in this repo right now)

There are no runtime environment variables required by the plugin itself.

## Project Structure
```
alltechplugin/
├─ build.gradle.kts
├─ settings.gradle.kts
├─ gradle.properties
├─ gradle/
│  └─ wrapper/
├─ src/
│  ├─ main/
│  │  ├─ java/
│  │  │  ├─ BreakpointSetup.java
│  │  │  ├─ DebuggerTracker.java
│  │  │  ├─ ShowLineTimelineAction.java
│  │  │  ├─ TimelineDetailsDialog.java
│  │  │  ├─ TimelineLogger.java
│  │  │  ├─ TimelineReader.java
│  │  │  ├─ TimelineToolWindowContent.java
│  │  │  └─ TimelineToolWindowFactory.java
│  │  └─ resources/
│  │     ├─ META-INF/plugin.xml   ← plugin metadata, actions, tool window
│  │     └─ messages/MyBundle.properties
│  └─ test/
│     ├─ kotlin/com/github/notabot5/alltechplugin/MyPluginTest.kt
│     └─ testData/rename/
├─ CHANGELOG.md
└─ README.md
```

## Entry Points and Actions
- Tool Window: id "Timeline Tracker" via `TimelineToolWindowFactory`.
- Actions (see `plugin.xml`):
  - `TimelineWatchAction` (class `TimelineWatchAction`) — starts debugger timeline logging.
  - `ShowLineTimelineAction` — shows recorded log for the current line and lets you choose the loop iteration.

## Testing
- Unit tests are located under `src/test/` and use JUnit 4 with the IntelliJ Platform Test Framework.
- Run with:
  ```bash
  ./gradlew test
  ```
- You can add UI/integration tests using the Platform test framework as needed.

## Development Notes
- The plugin listens to debug session events and logs them as JSON (`TimelineLogger`).
- On breakpoint pause, variables are captured and the session is auto-resumed to minimize manual stepping (`DebuggerTracker`).
- Use the editor popup action "Show Line Timeline" to visualize per-line iterations.

## Release and Publishing
- TODO: Set the correct `group` and `version` in `gradle.properties` (currently `group=com.github.notabot5.alltechplugin`, `version=0.0.1`).
- TODO: Add licensing information (no `LICENSE` file found).
- TODO: Publish the plugin and replace `MARKETPLACE_ID` in README badges/links.
- Optional: Configure CI (GitHub Actions) for building, verifying, signing, and publishing.

## License
- TODO: Choose and add a license (e.g., Apache-2.0, MIT). Add a `LICENSE` file and reference it here.

---
Plugin based on the [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template).
