# Robot controller scripts

Robot Lab loads its joystick mapping from a project-local Groovy file. The mapping owns axis interpretation, button actions, walking commands, pose behavior, and motion activity. Java owns scheduling, file watching, and the selected-robot lifecycle.

## Project files

`MobileBaseBuilder.getControllerScript(project)` resolves the builder's registered name in `project.getRobots()` and returns:

```text
<directory containing project.getSelf()>/<builder-name>-launch.groovy
```

When this file is missing, the builder copies `launch.groovy` from `https://github.com/OperationSmallKat/Katapult.git`, resolved through `ScriptingEngine.fileFromGit`. Existing project copies, including empty or invalid files, are preserved. A different project location resolves a different local file.

Editing the shared Git-cache template affects future copies. Edit the file beside the doodle to change an existing robot's mapping.

## Mapping factory

The local script must expose a public factory:

```groovy
def createControllerMapping(MobileBase base) {
    return new KatapultControllerMapping(base,
        { robot -> attachmentPivot(robot) },
        { robot, origin, pivot, delta, tips ->
            poseAtAttachmentCenter(robot, origin, pivot, delta, tips)
        })
}
```

The returned object implements the existing `IGameControlEvent`, `Runnable`, and `AutoCloseable` interfaces and exposes these public methods:

| Method | Host behavior |
| --- | --- |
| `onEvent(String name, float value)` | Receives mapped widget input. |
| `run()` | Called every 30 ms while this mapping is bound to an available robot. |
| `reset()` | Clears held input and mode; called before installation and on cancellation. |
| `boolean isMoving()` | Controls temporary hiding of editing handles. |
| `close()` | Releases the mapping when replaced, deactivated, or rejected. |

The application parses a fresh script instance and invokes the factory instead of running the script's top-level launcher body. The binding supplies `args = [base]` and the active project's `csgdb`. Initialize mapping configuration in the factory or mapping class, rather than relying on top-level launcher statements.

Keep the factory free of motion commands. A load can become obsolete before installation, and its object will then be closed without receiving input. Make `close()` idempotent and release only resources and motion owned by that mapping. Let the host schedule `run()` instead of creating another polling loop.

The default Katapult script retains its standalone device-discovery and gamepad loop. Both the standalone loop and Robot Lab use the same mapping factory, without importing application-specific interfaces into the script.

## Editing and reload

The active controller tab watches its local file for edits, creation, deletion, and replacement saves. On a change, it detaches the old mapping, clears held widget input, and loads a fresh mapping in the background. A superseded load is closed instead of being attached to a different robot or a closed tab.

Compilation, factory, contract, or reset failures leave the controller unbound and report the filename and error. The watcher remains available so a corrected save can reload the mapping. Deleting an active script does not replace it with the upstream template during reload.

Leaving the controller tab, changing its robot, closing Robot Lab, or starting an operation releases that context's mapping and watcher. Activating the tab again reads its local file afresh. Input that arrives while loading is discarded; fresh input is required after the reset.

## Tests

The application tests cover script loading and isolation, editable mapping behavior, stale loads and ticks, reset ordering, and watcher ownership. Kernel tests cover builder-local copying and preservation of user edits. `src/test/resources/robot-controller/launch.groovy` is a test fixture matching the Katapult template, rather than a production fallback.
