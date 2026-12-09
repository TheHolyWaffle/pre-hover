# Pre-Hover

A RuneLite plugin that shows where your chosen objects will be on screen while a teleport,
loading screen or fade transition is still in progress. You can move your cursor there
during the transition and click as soon as the scene appears, saving a few ticks.

Status: scaffold only. See [docs/DESIGN.md](docs/DESIGN.md) for the planned design.

## Development

Use JDK 11. Gradle 8.10 (the wrapper) can't run on JDK 25, and on macOS JDK 17+ blocks the
`com.apple.eawt` access RuneLite needs, so the client fails to start:

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 11)
./gradlew build   # compile + test
./gradlew run     # launch RuneLite in developer mode with this plugin loaded
```

### Trying it out

1. Start the client: the **Run RuneLite** action in T3, or the `./gradlew run` command above.
   The first run downloads RuneLite, so it takes a while.
2. Log in with your Jagex account
   ([wiki](https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts)):
   - First time: click the Jagex account button in the sidebar, then **Add Jagex Account**, and
     sign in in the popup.
   - Every time: select your character, then click **Play Now**.
3. **Pre-Hover** is already enabled in the plugin list (wrench icon). Its log lines appear in
   the terminal running Gradle.
