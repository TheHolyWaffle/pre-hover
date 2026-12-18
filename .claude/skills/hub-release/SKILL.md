---
name: hub-release
description: Release a new version of Pre-Hover to the RuneLite Plugin Hub. Use when asked to publish, release, ship or update the plugin on the Hub: it covers the pre-release checks, the player-facing changelog, the plugin-hub manifest PR and seeing it through to merge.
---

# Releasing Pre-Hover to the Plugin Hub

The Hub builds whatever commit `plugins/pre-hover` in
[runelite/plugin-hub](https://github.com/runelite/plugin-hub) names. A release is a PR there that moves its `commit=`
line to a newer commit of this repo's `main`. There is no version number to bump. Players see release notes in two
places:

- **The plugin's page on runelite.net**, under "Recent updates": the last 3 commits to `plugins/pre-hover` in
  plugin-hub, each showing **its PR's description, as plain text** (`plugin-hub-show.js` and `fetchPluginUpdates` in
  `runelite/runelite.net`). Markdown isn't rendered (`**bold**`, backticks and `[text](url)` show as typed) and URLs
  aren't clickable. It's read live from GitHub, so editing a description, even a merged PR's, changes the page.
- `CHANGELOG.md` in this repo, linked from the README, which runelite.net also renders.

## 1. Find what's unreleased

The fork lives at `~/dev/plugin-hub` (`origin` = `TheHolyWaffle/plugin-hub`, `upstream` = `runelite/plugin-hub`).
If it's missing, `gh repo clone TheHolyWaffle/plugin-hub ~/dev/plugin-hub` (adds `upstream`).

```sh
git -C ~/dev/plugin-hub fetch -q upstream
git -C ~/dev/plugin-hub show upstream/master:plugins/pre-hover   # commit= is what players have
gh pr list -R runelite/plugin-hub --author @me --state open      # an update still open? update it, don't open another
git log --format='%h %s%n%b' <published>..main                     # what changed since
```

`main` must be clean and pushed. Nothing since the published commit means nothing to release.

## 2. Check the build like a reviewer would

- Build with JDK 11 (see `docs/agents/build-and-run.md`): `JAVA_HOME=$(/usr/libexec/java_home -v 11) ./gradlew build`.
- Look for deprecation warnings: put
  `allprojects { tasks.withType(JavaCompile).configureEach { options.compilerArgs << "-Xlint:deprecation" } }` in an
  init script in the scratchpad and run `./gradlew compileJava --rerun-tasks -I <script>`. Fix any in `src/main` in a
  commit of its own before releasing (2026-12-15: `LocalPoint.isInScene` → `WorldView.contains`).
- Read the diff since the published commit against `docs/agents/hub-restrictions.md`, `file-io.md` (all file access
  through `Filepath`, `Filepath.Chooser` for dialogs), `http-json.md`, `resources.md` and `build.gradle` (new
  dependencies need extra review). Anything new of that kind must be named in the PR description (step 4).
- The Hub's API scan (a `runelite-github-app` comment starting `<!-- RL CHECKS -->`) rejects classes RuneLite wraps,
  even when the build check passes. Known: any `javax.sound` use other than the exceptions `AudioPlayer.play` throws
  → `net.runelite.client.audio.AudioPlayer` (2026-12-18: a WAV header check through `AudioSystem` had to become a
  hand-written RIFF parser). Grep the diff for `javax.sound`, `java.io.File`, `java.nio.file.Files`, `JFileChooser`
  and `HttpURLConnection` before opening the PR.

## 3. Write the changelog for players

Add a section at the top of `CHANGELOG.md`, dated like `## December 15, 2026`, with `### New`, `### Changed` and
`### Fixed` as needed.

- Write for players, not developers: what they see or can now do, where to find it (setting name, side panel tab,
  menu entry), and whether it's off by default. No class names, no internal refactors, tests or docs.
- Only claim what the `src/main` diff shows. New test fixtures or replay recordings can be regression tests of
  behaviour that didn't change: if you can't confirm a change in the code, leave the line out.
- Keep the README's feature list in step with new features. Links in the README must be absolute
  (`https://github.com/TheHolyWaffle/pre-hover/blob/main/...`): runelite.net renders it, and relative links break there.
- Commit as `Changelog for the <Month D> update` and push `main`. The commit the Hub gets must be on `origin`.

## 4. Open the plugin-hub PR

```sh
SHA=$(git rev-parse HEAD)   # full 40 characters, already pushed
cd ~/dev/plugin-hub
git checkout -q -b pre-hover-$(date +%F) upstream/master
sed -i '' "s/^commit=.*/commit=$SHA/" plugins/pre-hover
git diff                    # exactly one line changes
git commit -qam "Update Pre-Hover"
git push -q -u origin pre-hover-$(date +%F)
gh pr create -R runelite/plugin-hub --base master --head TheHolyWaffle:pre-hover-$(date +%F) \
  --title "Update Pre-Hover" --body-file <scratchpad>/body.md
```

It's a cross-repo PR from the fork, so use `gh`, then link it to the thread.

**The description is the player's release notes** (runelite.net shows it verbatim, see the top), so write it for
players and in plain text: the changelog section's items, worded the same way, with no markdown at all (no `**`,
backticks, headings or links), no URLs, nothing addressed to the reviewer and no "Updates Pre-Hover" preamble. Name
settings and tabs in plain words or "quotes". The body:

```
New:
- <a changelog item, as players read it>

Fixed:
- ...

Generated-by: Claude Code
```

The `Generated-by` footer is required (`docs/agents/submitting.md`), even though players see it.

**Notes for the reviewer go in a PR comment** posted right after creating the PR (`gh pr comment`), and only when the
update adds something a reviewer checks: name it, e.g. new file I/O and what it writes, sounds, dialogs, a dependency.
Markdown is fine there. Never restate what hasn't changed ("still no new dependencies or HTTP calls", "menu entries are
client-only"): it's noise to the reviewer.

## 5. See it through

Watch the PR until it merges. The `runelite-github-app` comment (`<!-- rlphc -->`, a compare link between the two
commits) is automatic and needs nothing. Its `<!-- RL CHECKS -->` comment lists API uses to fix: fix them like a
reviewer's request, and the scan runs again on the push. For a reviewer's request: fix it in this repo, push `main`, then move the
same branch's `commit=` to the new SHA and push; don't open a second PR. If the fix changes what players get, update
the description to match. Once merged, players get the update the next time the Hub refreshes; check the plugin's
page on runelite.net (`https://runelite.net/plugin-hub/show/pre-hover`) shows the notes as intended.
