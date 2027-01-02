# Frozen robot checkpoints

A frozen boundary preserves the cached objects immediately before that timeline
operation. The later operations still replay normally.

## Stored files

The operation's `.csglist` file references a checkpoint directory containing:

- `robot-0.xml`, `robot-1.xml`, and so on: robot definitions at that boundary,
  including their placement in the document.
- `robot-frames.json`: builder state and object-to-kinematics references.
- `cache-name.txt`: ownership information for checkpoint cleanup.

All checkpoint files are written before the `.csglist` reference is replaced.
Re-freezing replaces the checkpoint without deleting an earlier valid copy if
serialization fails. Unfreezing removes that checkpoint's files.

## Frame references

The `objectFrames` section maps the unique names in the cached object list to
locations in the robot tree. For example:

```json
{
  "version": 1,
  "bindings": {
    "body": {
      "kind": "BASE",
      "robot": "robot-name",
      "followers": []
    },
    "arm-part": {
      "kind": "LINK",
      "robot": "robot-name",
      "followers": [],
      "limb": "left-arm",
      "link": 1
    },
    "floor": {
      "kind": "WORLD"
    }
  }
}
```

`link` is zero-based. `LIMB_ROOT` identifies the limb's root frame before its first
link. For a follower base, `followers` contains the parent limb/link steps needed
to reach that base; the final frame reference is relative to that follower.

There are no affine matrices, sampled joint positions, or actuator targets in the
frame map. XML defines the kinematics. Loading initializes the model's managed
render affines and attaches each cached part to the referenced affine. Subsequent
kinematic updates move the same affines, so the parts remain attached.

A `WORLD` object has no robot attachment. Any unmanaged render transform is baked
into its cached geometry when the checkpoint is captured.

## Builder state

The JSON also preserves each builder's source and XML naming, controller and limb
operations, actuator assignments, channel reservations, resource bookkeeping,
modification/fiducial registrations, and relevant history flags. Restored operations
are rebound to the loaded document, builder, and limbs. Project-local source paths
are relocated with the project.

Checkpoint metadata is captured with each operation's geometry cache. Selecting an
earlier freeze boundary therefore uses that boundary's robot definition instead of
serializing the currently displayed robot's later state.

## Loading and compatibility

Snapshot XML loads independent kinematic models, including follower bases, instead
of substituting previously cached device models with the same names. Frame paths
and object names are validated before the bindings are installed. Normal robot
motion/render support initializes without regenerating the frozen CAD.

Legacy geometry-only caches remain usable for ordinary models. Legacy robot caches
without a mapping require timeline replay. Missing XML, invalid frame references,
or incomplete checkpoints are rejected so initialization can replay the timeline
instead of publishing partially restored robot bindings.
