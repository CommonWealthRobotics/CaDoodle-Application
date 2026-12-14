# Repository instructions

## Java compatibility

All new or modified Java code, including tests, MUST use Java 8-compatible syntax
and Java 8 standard-library APIs, even when the build uses a newer JDK. Agents
MUST NOT introduce newer constructs or APIs such as `var`, `Map.of`, `List.of`,
`Path.of`, `String.isBlank`, or `Stream.toList`.

## Formatting and validation

Agents MUST run `./format.sh` from the repository root before running tests.
Agents MUST NOT replace this command with a direct `./gradlew spotlessApply` call.
If formatting fails, agents MUST resolve the failure before running tests.

Before finishing any task, agents MUST run the full application unit-test suite
from the repository root and confirm that all unit tests pass:

```sh
./format.sh && ./gradlew test
```

A filtered test run, a single test class, or tests for only one subproject MUST NOT
replace the full test run. After further code changes, agents MUST repeat the
formatting and full test run. Agents MUST NOT report a task as complete when tests
fail or have not run. If validation is blocked, agents MUST report the blocker
and state that validation is incomplete.

CI MUST check formatting with `spotlessCheck` instead of applying formatting.
CI MUST NOT run `./format.sh`; its Gradle build and test commands MUST exclude
`spotlessApply` with `-x spotlessApply`, including indirect task dependencies.

## Add an operation and a button

When asked to add a CaDoodle operation with a UI button, the agent MUST read and
follow [the operation-and-button workflow](docs/workflows/add-operation-and-button.md).
The workflow includes the kernel/parser, Java 8 syntax, parametric controls and
regeneration, application UI, all translations, light/dark icons in every theme,
website documentation, and validation. The application change alone does not
complete the task.
