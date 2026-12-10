Formatting and linting should be done with `./gradlew spotlessApply`.

Always use Java 8-compatible syntax and Java 8 standard-library APIs in new or modified Java code, including tests, even when building with a newer JDK. Do not introduce newer constructs or APIs such as `var`, `Map.of`, `List.of`, `Path.of`, `String.isBlank`, or `Stream.toList`.

After any code change, a full unit test run (`./gradlew test`) must be executed and all unit tests must pass before the task is considered complete. Do not report a task as done with failing or unrun unit tests.
