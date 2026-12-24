# Repeating Mod, 1.21.11 (unofficial rewrite)

Based on the idea of TheMixRay's Repeating Mod: https://modrinth.com/mod/repeating-mod
Status: **not yet compiled or tested in game.**

## Build
Option A (nothing to install): create a GitHub repository, upload the contents of this folder
(including `.github`), open the Actions tab, and download `repeating-port-jar` from the finished run.

Option B: install JDK 21 and Gradle 9.2.1, then run `gradle build`. The jar is in `build/libs/`.

Use the jar without `-sources` in its name. It needs Fabric Loader and Fabric API.
Remove the old repeating-mod jar.

## Overlap trigger
Press U, turn the trigger on, set the time (0.5 to 30s) and pick a saved recording.
If another player's hitbox overlaps yours for that long during a replay, the second recording
plays once from where you are standing, then everything stops. Make it on flat, open ground.
The damage, screen and off-path stops still apply.

## Use
| Key | Action |
|-----|--------|
| J | start / stop recording |
| K | start / stop replay |
| H | toggle looping |
| U | overlap trigger settings |

`/repeat save name`, `/repeat load name`, `/repeat list`

- Set sneak, sprint, attack and use to **Hold**, not Toggle.
- Start a replay where you started recording. For loops, end the recording there too.
- Keep the game window focused; press F3+P to stop it pausing when focus is lost.
- Replay stops on damage, death, world change, opening any screen, or leaving the path.
- Menus and inventory clicks are not recorded. Old saved recordings do not load.
