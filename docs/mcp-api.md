# CaDoodle MCP modeling and project files

Connect using Streamable HTTP at `http://127.0.0.1:<port>/mcp`. For port 13220,
use `http://127.0.0.1:13220/mcp`. Enable the server and set its port in CaDoodle
settings. Rebuild and restart CaDoodle after changing the server implementation,
then reconnect your MCP client so it refreshes `tools/list`.

## Operation discovery

Call `get_operation_types` for the supported modeling operations and each
operation's `inputSchema`. Pass those parameters to `add_operation`:

```json
{
  "operationType": "ToSolid",
  "params": {"names": ["object-name"], "color": "#3388cc"}
}
```

Unsupported parameter names and invalid parameter values produce tool errors.
Use `get_current_state` and `get_csgs` to obtain object names and timeline indexes.
Operation indexes are zero-based; `currentOperationIndex` in scene/timeline
responses is the kernel cursor (the number of applied operations).

### Modeling coverage

| UI capability | MCP operation/tool |
| --- | --- |
| Move and rotate | `MoveCenter` with `location` |
| Drop to workplane | `MoveCenter` with `drop: true` and optional `workplane` |
| Resize | `Resize` or `set_bounds` |
| Align and mirror | `Align`, `Mirror` |
| Duplicate | `Paste` with source `names` and optional `location` |
| Linear and radial patterns | `LinearDistribution`, `RadialDistribution` |
| Union, intersection and hull | `Group`, with `intersect` or `hull` |
| XOR and ungroup | `Xor`, `UnGroup` |
| Break apart and simplify | `BreakUp`, `Simplify` |
| Extrude and surface sweep | `ExtrudeSurface`; `sweep` selects sweep mode, `workplane` is the slice plane |
| Fillet and chamfer | `Fillet`, followed by shape parameter editing |
| Bézier loft | `BezierLoft`, with two object names and their contact transforms |
| Hole, solid and color | `ToHole`, `ToSolid` with optional web-style `color` |
| Wireframe and filled view | `WireMeshView` with `toMesh: true` or `false` |
| Visibility and locking | `Hide`, `Show`, `Lock`, `UnLock` |
| Delete and display name | `Delete`, `SetUserDefinedName` |
| Material | `SetMaterial` |
| Local geometry import and SVG sweep | `AddFromFile`, `Sweep`, with host-local `path` |
| Repository script import | `AddFromScript`, with `git` and `file` |
| Palette shapes | `get_shapes_palette`, `add_shape_by_name` |
| External editable conversion | `ConvertToBlender`, `ConvertToFreeCAD`, `ConvertToOpenSCAD` |
| Robot Lab | `MakeRobot`, `AddRobotLimb`, `AddRobotController`, `ModifyLimb`; discover catalog choices using `get_robot_options` |

Modeling transforms use millimeters and degrees. Their rotation keys are
`rotateTilt`, `rotateAzimuth`, and `rotateElevation`. Legacy `rotateX/Y/Z` map
to azimuth/elevation/tilt, respectively; they are not Cartesian Euler angles.
Workplane tools and Robot Lab poses instead use `tilt`, `azimuth`, `elevation`.
Bézier loft contacts are explicit world-space poses, replacing the UI's two
surface clicks; local Z supplies the outward normal.

For independent drop-to-workplane placement, submit one `MoveCenter` operation
per object, matching the UI workflow. A multi-object kernel move uses a shared
translation.

Some parameters only exist after the operation generates its shapes. Call
`get_parameters` on a resulting object and use `set_parameter` with a full key
or unique suffix. This includes fillet size/faces/up-down/inner-outer, linear
pattern counts/spacing and radial pattern count/radius. These settings are
available through parameter editing rather than invented `add_operation`
arguments.

## Submit, read and edit scripts

These tools execute trusted code on the CaDoodle host with the application's
permissions. Submit only scripts you trust.

1. Call `submit_script_file` with a filename and complete UTF-8 source:

   ```json
   {
     "filename": "part.groovy",
     "contents": "import eu.mihosoft.vrl.v3d.Cube\nreturn new Cube(20).toCSG()\n"
   }
   ```

2. Keep the returned `operationIndex`. Submission stores a source file alongside
   the active `.doodle` and adds a real `AddFromFile` operation. Stored filenames
   include an operation-specific prefix, so repeated filenames create separate
   files instead of overwriting earlier submissions.
3. Call `list_script_files` to discover project `AddFromFile` sources, including
   UI imports. Call `read_script_file` with `{"operationIndex": 3}` to retrieve
   a source's `contents`.
4. Call `update_script_file` with the current index and complete replacement:

   ```json
   {
     "operationIndex": 3,
     "contents": "import eu.mihosoft.vrl.v3d.Cube\nreturn new Cube(30).toCSG()\n"
   }
   ```

   Updating edits the existing file and regenerates from the same operation,
   including downstream geometry. It preserves the timeline cursor. Refresh
   indexes after inserting or removing operations.

Submission requires a supported script extension and a filename, rather than a
path. Read/edit tools access project-owned files only. Nested `.doodle` editing,
symlink targets and malformed UTF-8 are rejected. Listing can include binary
geometry imports, but text editing requires valid UTF-8 contents.

**Execution limitation:** the current kernel can catch script errors and create
a pink fallback cube. Successful storage and completed regeneration do not
certify that a script evaluated successfully. Inspect the resulting geometry
and application log. If regeneration fails after a write, the edited source
remains on disk for correction.

## Projects, timeline and workplane

- `list_projects`, `new_project`, `open_project`, `save_project` manage projects.
  Opening accepts a host-local `.doodle` file or a project source ZIP; new/open
  switch the active project and clear selection.
- `undo`, `redo`, `set_timeline_position`, `unfreeze_timeline`,
  `remove_operation`, and `regenerate` control the timeline.
- `get_workplane` and `set_workplane` read or replace the active project plane.
  An empty `set_workplane` argument resets it to the origin; omitted coordinates
  are zero.
- Existing camera and screenshot tools remain available.

`export_project` exports visible geometry and/or a source ZIP and BOM notes:

```json
{
  "directory": "/path/to/new-export-directory",
  "formats": ["stl", "step"],
  "source": true,
  "notes": true,
  "manifold": true
}
```

The parent directory must exist and the output directory must be new and outside
the project. Supported formats are `stl`, `obj`, `svg`, `3mf`, `step`, `blend`, and
`freecad`. Install Blender/FreeCAD exporters through the UI before requesting
those formats. External conversions also require their applications. Robot Lab
catalog access can require a network connection.

This API exposes modeling operations and project workflows, rather than desktop
presentation settings, file dialogs, or interactive mouse picking. The server
still relies on the kernel's error reporting; external exporter and geometry
processing failures are not uniformly propagated by that kernel.
