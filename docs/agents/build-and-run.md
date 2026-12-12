# Building and running

- Prefix Gradle commands with `JAVA_HOME=$(/usr/libexec/java_home -v 11)`. The default JDK 25
  can't run the Gradle 8.10 wrapper. On JDK 17+ the client dies at startup on macOS with
  `IllegalAccessError ... com.apple.eawt`, unless the JVM gets
  `--add-exports java.desktop/com.apple.eawt=ALL-UNNAMED`.
- `./gradlew build` compiles and runs tests.
- `./gradlew run` launches RuneLite in developer mode with this plugin loaded.
- Login in the dev client: the Jagex account panel in the sidebar (first time: "Add Jagex Account")
  → select character → "Play Now". The first run downloads RuneLite. Only the user does this.
