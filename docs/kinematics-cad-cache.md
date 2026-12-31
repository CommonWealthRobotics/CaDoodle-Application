# Kinematic CAD geometry cache

Limb scripts can implement `ICachedCadGenerator` to reuse generated meshes while restoring their executable behavior. `MobileBaseCadManager` supplies the cache for every limb that uses this interface, including limbs on follower bases. Body generation and configuration-display fallback remain unchanged.

## Directory layout

The cache lives in the configured `ScriptingEngine` workspace:

```text
KinematicsCache/
  ThreeDPrintCad.groovy/
    <SHA-256 of script file bytes>/
      <SHA-256 of limb.getXml() UTF-8>/
        link-0.json
        link-0-0-green-linkage-<generation-id>.3mf
        link-0-1-passive-screw-<generation-id>.3mf
        link-1.json
        ...
```

Each 3MF contains one object's local geometry. Each link's Gson JSON manifest records output order, filenames, content checksums, frame bindings, original names, RGBA colors, and supported property values. The manifest is committed after its meshes. An incomplete or corrupt entry is treated as a miss for that link.

`kinematics-cache-name`, a string in the object's storage, supplies a descriptive filename label. Otherwise the object's name is used. Link indices, object ordinals, and generation identifiers distinguish duplicate names. Filename labels are sanitized; original object names are retained in the manifest.

## Script contract

Implement the three-argument overload. The map is ordered by the original output order and maps each cached file to its loaded `CSG` object.

```groovy
class MyCad implements ICadGenerator, ICachedCadGenerator {
    ArrayList<CSG> generateCad(DHParameterKinematics limb, int index,
                              Map<File, CSG> cachedParts) {
        ArrayList<CSG> parts = cachedParts.isEmpty()
            ? buildLinkGeometry(limb, index)
            : new ArrayList<CSG>(cachedParts.values())

        attachParameters(parts)
        attachManufacturingCallbacks(parts)
        attachAssemblySteps(parts)
        return parts
    }

    // Implement generateBody as usual;
}
```

A miss supplies an empty map. The manager caches the returned nonempty geometry. A hit still calls the three-argument method, so the script can attach callbacks without rerunning its link geometry construction. Scripts that also define the two-argument overload can call that method on a miss.

Existing implementations of `IgenerateCad` continue to run normally until they adopt the cache-aware interface. The manager does not replace their output with bare meshes that would lose callbacks.

## Adopting the cache in a limb script

1. Add `ICachedCadGenerator` to the script's implemented interfaces.
2. Move expensive mesh construction into the `cachedParts.isEmpty()` branch of the three-argument method.
3. On a hit, use the loaded objects from `cachedParts.values()` in their existing order.
4. Attach parameters, manufacturing callbacks, and assembly steps on both paths.
5. Give each object a descriptive name, or set its `kinematics-cache-name` storage property to a label such as `servo-horn` or `mounting-bracket`.

The [cache-aware Groovy fixture](../src/test/resources/robot-cad-cache/cacheAwareCad.groovy) is a runnable example of this contract. Its [integration test](../src/test/java/com/neuronrobotics/bowlerstudio/creature/GroovyKinematicsCacheTest.java) checks disk reuse, source invalidation, live frame rebinding, and restored manufacturing callbacks.

The cache is shared across generator and manager instances through files in the workspace. The source hash uses the saved file's contents, rather than its modification time. A script whose source file cannot be resolved still generates normally without using the cache.

Deleting any referenced 3MF makes that link a cache miss. The next generation rebuilds the link's parts and writes a replacement manifest. To rebuild every link for one cached limb configuration, remove that limb-hash directory while the application is stopped. Other cached scripts and configurations remain available.

## Frames and runtime properties

Frame descriptors identify the target limb's root or link listeners, the base root, and other limb or follower-base listeners by structural path. Loading resolves these descriptors to the current robot's live `Affine` objects. It does not flatten world transforms or reuse affines from a previous robot instance. A part with an unrecognized manipulator is generated normally but cannot be cached.

The manifest preserves primitive wrapper values, strings, and string lists/sets in `PropertyStorage`, including hole, wireframe, and `no-physics` flags. Store more complex script metadata as a JSON string. Java/Groovy callbacks, parameter bindings, arbitrary object-valued properties, and assembly steps belong to the script hook.

For a script that changes vitamin registrations while generating CAD, save the required records with the meshes and restore them on a hit. `ThreeDPrintCad.groovy` does this for its vitamin records and manufacturing policies. It uses the original quaternion components when restoring poses so the XML cache key remains stable. Its hook reloads vitamin definitions to reattach parameter callbacks, while retaining the cached link geometry and manipulators.

The source and XML hashes describe those two inputs only. Imported script files, external databases, and other runtime inputs are not automatically included. Cache-aware scripts must account for such dependencies in their design. The manifest also checks the limb's scripting name before reusing script-owned metadata.

## Diagnostics

`cadoodleLog.txt` records `Kinematics cache miss`, `Kinematics cache stored`, and `Kinematics cache hit` messages. Cache I/O errors are logged without discarding successfully generated geometry. Errors thrown by the script hook follow the manager's existing script-error handling.

Changing the script or limb XML selects a different cache directory. Old generations are retained; they can be removed when the application is not using them.
