# StateLens — Timeline Debugger Tracker

An IntelliJ IDEA plugin that logs debugger events and variable states during debugging sessions. It tracks breakpoint pauses, variable values, and a per-line execution timeline in a JSON log, with a tool window for quick access and a variable cahnge tracker.

---

## Features
- Automatic run: clears the log and then creates breakpoints at every line of code and runs a full debug, creating a log file full of data for the user to analyze via the tool window.
- Run (keep breakpoints): clears the log and then runs a full debug on breakpoints placed by the user, creating a log file full of data for the user to analyze via the tool window.
- Manual logging: starts the debugger tracking and gives user the freedom to log whatever they like and however many times they want to log it.
- Varaible changes: shows the user all changes to variables with the given name that are present in the log.
- When right-clicking on a line in your code, press "show line timeline" to see different variable values at its different executions.