# Robot controller scripts

Robot Lab loads its joystick mapping from a project-local Groovy file. The mapping owns axis interpretation, button actions, walking commands, pose behavior, and motion activity. Java owns scheduling, file watching, and the selected-robot lifecycle.

## Project files

`MobileBaseBuilder.getControllerScript(project)` resolves the builder's registered name in `project.getRobots()` and returns:

```text
<directory containing project.getSelf()>/<builder-name>-launch.groovy
```

When this file is missing, the builder copies `launch.groovy` from `https://github.com/OperationSmallKat/Katapult.git`, resolved through `ScriptingEngine.fileFromGit`. A copy matching the exact checksum of the known unmodified legacy default is upgraded from the same URL resolver. The kernel stores the checksum, instead of bundling Groovy scripts. Customized copies, including empty or invalid files, are preserved. A different project location resolves a different local file.

Editing the shared Git-cache template affects future copies. Edit the file beside the doodle to change an existing robot's mapping.

## Walking speed

The virtual controller's **Walking speed (m/s)** field sets full-stick translation speed. Its default is **0.1 m/s**, half the former forward maximum of 0.2 m/s. Press Enter or leave the field to apply a positive, finite value. Invalid input leaves the previous setting active. The preference is stored in `ConfigurationDatabase` under `CaDoodle / WalkingSpeedMetersPerSecond` and reused when switching robots or reopening the application.

The optional profile method `public void setWalkingSpeedMetersPerSecond(double speed)` opts into this setting. The host calls it before scheduling the mapping and whenever the user commits an override. Profiles without this method retain their own motion behavior; the field is disabled with an explanation. Pose-mode displacement remains independent of walking speed.

The default profile uses `WalkingSpeedLimits.driveDelta` to convert normalized forward, strafe, and turn inputs into a displacement over the existing 0.032-second command window. Diagonal translation is normalized so its planar speed stays within the configured value. Yaw speed is `speed / radius` in radians per second, where radius is the largest planar distance of a leg's home tip from the base origin. Home tips come from `base.calcHome(leg)` and are transformed into the base frame with `base.inverseOffset`, so custom home providers are honored and world translation or body tilt does not alter the radius.

Translation and rotation have independent limits; combined translation and turning can produce a higher speed at a foot than either limit alone. If there are no legs or their home tips have zero planar radius, yaw is zero rather than using an invented radius. Translation still works. Customized profiles can use the same helper while retaining their own input and pose policies.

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

The application tests cover script loading and isolation, editable mapping behavior, stale loads and ticks, reset ordering, watcher ownership, and walking-speed editing. Kernel tests cover speed conversion, home-tip geometry, builder-local copying, exact-default upgrades, and preservation of user edits. `src/test/resources/robot-controller/launch.groovy` preserves the legacy profile for compatibility tests; `launch-speed.groovy` exercises the speed-aware template. Neither fixture is a production fallback.
