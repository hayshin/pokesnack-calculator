# AGENTS.md

Fabric 1.21.1 client mod (Yarn mappings). Cobblemon 1.8.4 runs in the dev client only.

## Commands

- Build: `devenv shell -- bash ./gradlew build`. Builds can take only 2–10 s; check that `build/classes/java/main/...` is fresh.
- Dev client: `devenv shell -- bash ./gradlew runClient`. It compiles the working tree, so restart it after code changes.

## Seeing and driving the client yourself (MC Puppet)

Don't ask the user for screenshots. Launch the client and drive it with [MC Puppet](https://github.com/pain-o-d/mc_puppet).

### Setup

It lives in `run/`, which is gitignored. Never add it to `build.gradle`: Loom remapping fails there, because a jar was built with Loom 1.17 and the project uses 1.11.8.

- `run/mods/mc_puppet-fabric-0.1.3+mc1.21.1.jar`
- `run/mods/architectury-13.0.12-fabric.jar`
- `run/config/mc_puppet.json` containing `{"enabled": true}`

If the setup is missing, download those exact versions from the Modrinth API and check their sha512. Never ship either jar in the release.

### Driving it

Run the command-line tool from Bash. It needs Node, and has no dependencies:

```bash
npx -y mc-puppet@0.1.3 --dir ~/dev/other/pokesnack-calculator client <op> key=value ...
```

The interactive shell is zsh, which doesn't word-split `$VAR`. Put that command in a small wrapper script rather than in a variable.

1. Start the client in the background. Poll `status` until it stops printing "No game is listening".
2. Open the test world:
   - `open_world name=agent-test`, or `create_world name=agent-test mode=creative flat=true` if it doesn't exist yet.
   - Then `wait for=world timeout_ms=180000`.
   - Don't use "New World": it may be open, and locked, in the user's own client.
3. Open the calculator with `key key=k`.
4. Inspect and act:
   - `screen`: class, size and widgets with their bounds.
   - `click_at x=.. y=..`, `type text=..` and `key key=escape|f11|...`.
   - `frame`: text drawn off screen, overlapping other text, or wider than its widget.
5. Before each screenshot, run `hover x=2 y=2` to move the cursor off the UI. Then run `screenshot name=<n>`, which writes `run/screenshots/<n>.png`. Open the PNG with the Read tool.
6. To zoom in on details, crop with `nix run nixpkgs#imagemagick -- in.png -crop WxH+X+Y -filter point -resize 600% out.png`. Don't put `magick` after `--`.

### Click coordinates on `FittedScreen`s

The K screen (`SnackCalculatorScreen`) is a `FittedScreen`. When the window is narrower than about 464 GUI px, it lays itself out at a smaller scale. Two different coordinate spaces then apply:

- `screen` reports widgets in the screen's layout coordinates (for example 638 wide).
- Clicks use window GUI coordinates (`info` → `window.scaled_width`, for example 426).

So multiply a widget's centre by `scaled_width / screen.width` before `click_at`. `click_widget` misses on such screens. Pickers, and fullscreen (854 GUI px wide), match 1:1.

### Window size

- `key key=f11` toggles fullscreen: 2560×1440 at GUI scale 3, so 854×480 GUI px.
- When not fullscreen, Hyprland tiles the window at 1276×1415, which is 426×472 GUI px. That size is the "narrow, K scaled down" case.
- MC Puppet's `window width/height` doesn't resize a tiled window.
- At 1276 px wide, the GUI scale tops out at 3.
