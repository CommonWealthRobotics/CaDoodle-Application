package com.commonwealthrobotics.mcp;

import java.util.*;
import java.util.function.Supplier;
import com.neuronrobotics.bowlerstudio.scripting.cadoodle.*;
import com.neuronrobotics.sdk.addons.kinematics.math.RotationNR;
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR;
import javafx.scene.paint.Color;

/** Typed modeling-operation configuration; creating an operation does not process geometry; local imports copy files into the project. */
public final class McpOperations {
	private McpOperations() {
	}
	private static final Map<String, Supplier<CaDoodleOperation>> TYPES = new LinkedHashMap<>();
	private static final Map<String, Map<String, Object>> SCHEMAS = new LinkedHashMap<>();
	private static final String TRANSFORM_KEYS = "x y z translateX translateY translateZ rotateAzimuth rotateElevation rotateTilt rotateX rotateY rotateZ";
	static {
		TYPES.put("Align", Align::new);
		TYPES.put("Delete", Delete::new);
		TYPES.put("ExtrudeSurface", ExtrudeSurface::new);
		TYPES.put("Fillet", FilletChamfer::new);
		TYPES.put("Group", Group::new);
		TYPES.put("Hide", Hide::new);
		TYPES.put("LinearDistribution", LinearDistribution::new);
		TYPES.put("Lock", Lock::new);
		TYPES.put("Mirror", Mirror::new);
		TYPES.put("MoveCenter", MoveCenter::new);
		TYPES.put("Paste", Paste::new);
		TYPES.put("RadialDistribution", RadialDistribution::new);
		TYPES.put("Resize", Resize::new);
		TYPES.put("SetMaterial", SetMaterial::new);
		TYPES.put("Show", Show::new);
		TYPES.put("ToHole", ToHole::new);
		TYPES.put("ToSolid", ToSolid::new);
		TYPES.put("UnGroup", UnGroup::new);
		TYPES.put("UnLock", UnLock::new);
		TYPES.put("WireMeshView", WireMeshView::new);
		TYPES.put("BreakUp", BreakUp::new);
		TYPES.put("Simplify", Simplify::new);
		TYPES.put("Xor", Xor::new);
		TYPES.put("ConvertToBlender", ConvertToBlender::new);
		TYPES.put("ConvertToFreeCAD", ConvertToFreeCAD::new);
		TYPES.put("ConvertToOpenSCAD", ConvertToOpenSCAD::new);
		TYPES.put("ConvertToBowlerScript", ConvertToBowlerScript::new);
		TYPES.put("SetUserDefinedName", SetUserDefinedName::new);
		TYPES.put("BezierLoft", BezierLoftOperation::new);
		TYPES.put("AddFromScript", AddFromScript::new);
		TYPES.put("AddFromFile", AddFromFile::new);
		TYPES.put("Sweep", Sweep::new);
		schema("Align", "names:strings bounds:strings workplane:transform x:alignment y:alignment z:alignment");
		schema("Delete", "names:strings");
		schema("ExtrudeSurface",
				"names:strings toExtrude:strings toFillet:strings workplane:transform sweep:boolean defz:number defrad:number defstep:number defangle:number defSpiral:number");
		schema("Fillet", "names:strings toFillet:strings workplane:transform");
		schema("Group", "names:strings intersect:boolean hull:boolean");
		schema("Hide", "names:strings");
		schema("LinearDistribution", "names:strings workplane:transform");
		schema("Lock", "names:strings");
		schema("Mirror", "names:strings mirrorPlane:axis location:axis workplane:transform");
		schema("MoveCenter",
				"names:strings workplane:transform location:transform drop:boolean x:number y:number z:number translateX:number translateY:number translateZ:number rotateAzimuth:number rotateElevation:number rotateTilt:number rotateX:number rotateY:number rotateZ:number");
		schema("Paste",
				"names:strings location:transform x:number y:number z:number translateX:number translateY:number translateZ:number rotateAzimuth:number rotateElevation:number rotateTilt:number rotateX:number rotateY:number rotateZ:number");
		schema("RadialDistribution", "names:strings workplane:transform");
		schema("Resize",
				"names:strings workplane:transform height:transform leftFront:transform rightRear:transform minX:number minY:number minZ:number maxX:number maxY:number maxZ:number");
		schema("SetMaterial", "names:strings materialType:string material:string infillPercent:number density:number");
		schema("Show", "names:strings");
		schema("ToHole", "names:strings");
		schema("ToSolid", "names:strings color:string");
		schema("UnGroup", "names:strings");
		schema("UnLock", "names:strings");
		schema("WireMeshView", "names:strings toMesh:boolean");
		schema("BreakUp", "names:strings");
		schema("Simplify",
				"names:strings simplify:number calculateNormals:integer smoothByNormals:integer smoothOut:number smoothness:number refine:integer refineToLength:number refineToTolerance:number normalAngle:number");
		schema("Xor", "names:strings");
		schema("ConvertToBlender", "names:strings");
		schema("ConvertToFreeCAD", "names:strings");
		schema("ConvertToOpenSCAD", "names:strings");
		schema("ConvertToBowlerScript", "names:strings");
		schema("SetUserDefinedName", "target:string newUserDefinedName:string");
		schema("BezierLoft",
				"object1:string contact1:transform object2:string contact2:transform sectionCount:integer handleExtensionPolicy:policy");
		schema("AddFromFile", "path:string location:transform preventBoM:boolean");
		schema("Sweep",
				"path:string location:transform preventBoM:boolean defz:number defrad:number defstep:number defangle:number defSpiral:number");
		schema("AddFromScript", "git:string file:string location:transform preventBoM:boolean");
	}
	public static List<String> getTypes() {
		return new ArrayList<>(TYPES.keySet());
	}

	public static List<Map<String, Object>> getDescriptions() {
		List<Map<String, Object>> result = new ArrayList<>();
		for (String type : TYPES.keySet()) {
			Map<String, Object> description = new LinkedHashMap<>();
			description.put("type", type);
			description.put("description", description(type));
			description.put("inputSchema", SCHEMAS.get(type));
			result.add(description);
		}
		return result;
	}

	private static String description(String type) {
		if (type.equals("Fillet"))
			return "Create fillet/chamfer geometry on the workplane; size, faces, up/down and inner/outer are post-creation CSG parameters, not operation setters.";
		if (type.equals("BezierLoft"))
			return "Loft between two named objects at explicit contact planes; contact plane local Z is the outward normal.";
		if (type.equals("AddFromFile") || type.equals("Sweep"))
			return "Import a local file; configuration copies the source into the project. Sweep requires an SVG profile.";
		if (type.equals("AddFromScript"))
			return "Import geometry from a git repository script; execution occurs only when added to the project.";
		if (type.equals("ConvertToBowlerScript"))
			return "Convert selected objects to an editable Bowler script with live 3MF input; no external application required.";
		if (type.startsWith("ConvertTo"))
			return "Convert selected objects to an external editable file; requires the corresponding installed application.";
		return "Apply " + type + " to the named objects using the same kernel operation as the UI.";
	}

	public static CaDoodleOperation create(String type, Map<String, Object> params, CaDoodleFile project,
			TransformNR defaultWorkplane) {
		Supplier<CaDoodleOperation> factory = TYPES.get(type);
		if (factory == null)
			throw new IllegalArgumentException("Unknown operation type: " + type);
		validate(type, params);
		CaDoodleOperation op = factory.get();
		configure(op, type, params, project, defaultWorkplane);
		return op;
	}

	private static void configure(CaDoodleOperation op, String type, Map<String, Object> params, CaDoodleFile project,
			TransformNR defaultWorkplane) {
		if (params.containsKey("names")) {
			List<String> names = toStringList(params.get("names"));
			if (op instanceof Align)
				((Align) op).setNames(names);
			if (op instanceof Delete)
				((Delete) op).setNames(names);
			if (op instanceof Group)
				((Group) op).setNames(names);
			if (op instanceof Hide)
				((Hide) op).setNames(names);
			if (op instanceof LinearDistribution)
				((LinearDistribution) op).setNames(names);
			if (op instanceof Lock)
				((Lock) op).setNames(names);
			if (op instanceof Mirror)
				((Mirror) op).setNames(names);
			if (op instanceof Paste)
				((Paste) op).setNames(names);
			if (op instanceof RadialDistribution)
				((RadialDistribution) op).setNames(names);
			if (op instanceof Resize)
				((Resize) op).setNames(names);
			if (op instanceof SetMaterial)
				((SetMaterial) op).setNames(names);
			if (op instanceof Show)
				((Show) op).setNames(names);
			if (op instanceof ToHole)
				((ToHole) op).setNames(names);
			if (op instanceof ToSolid)
				((ToSolid) op).setNames(names);
			if (op instanceof UnGroup)
				((UnGroup) op).setNames(names);
			if (op instanceof UnLock)
				((UnLock) op).setNames(names);
			if (op instanceof WireMeshView)
				((WireMeshView) op).setNames(names);
			if (op instanceof BreakUp)
				((BreakUp) op).setNames(names);
			if (op instanceof Simplify)
				((Simplify) op).setNames(names);
			if (op instanceof Xor)
				((Xor) op).setNames(names);
			if (op instanceof ConvertToBlender)
				((ConvertToBlender) op).setNames(names);
			if (op instanceof ConvertToFreeCAD)
				((ConvertToFreeCAD) op).setNames(names);
			if (op instanceof ConvertToBowlerScript)
				((ConvertToBowlerScript) op).setNames(names);
			if (op instanceof ConvertToOpenSCAD)
				((ConvertToOpenSCAD) op).setNames(names);
		}
		TransformNR wp = params.containsKey("workplane")
				? toTransformNR(params.get("workplane"))
				: defaultWorkplane.copy();
		if (op instanceof Align)
			((Align) op).setWorkplane(wp);
		if (op instanceof FilletChamfer)
			((FilletChamfer) op).setWorkplane(wp);
		if (op instanceof LinearDistribution)
			((LinearDistribution) op).setWorkplane(wp);
		if (op instanceof Mirror)
			((Mirror) op).setWorkplane(wp);
		if (op instanceof RadialDistribution)
			((RadialDistribution) op).setWorkplane(wp);
		if (op instanceof Resize)
			((Resize) op).setWorkplane(wp);
		if (op instanceof ExtrudeSurface)
			((ExtrudeSurface) op).setSlicePlane(wp);
		if (op instanceof ToSolid && params.containsKey("color"))
			((ToSolid) op).setColor(Color.web((String) params.get("color")));
		if (op instanceof WireMeshView && params.containsKey("toMesh"))
			((WireMeshView) op).setToMesh((Boolean) params.get("toMesh"));
		if (op instanceof SetUserDefinedName)
			((SetUserDefinedName) op).setTarget(requiredString(params, "target"))
					.setNewUserDefinedName(requiredString(params, "newUserDefinedName"));
		if (op instanceof BezierLoftOperation) {
			BezierLoftOperation loft = (BezierLoftOperation) op;
			require(params, "contact1", "contact2");
			loft.setFirst(requiredString(params, "object1"), toTransformNR(params.get("contact1")));
			loft.setSecond(requiredString(params, "object2"), toTransformNR(params.get("contact2")));
			if (params.containsKey("sectionCount"))
				loft.setSectionCount(((Number) params.get("sectionCount")).intValue());
			if (params.containsKey("handleExtensionPolicy"))
				loft.setHandleExtensionPolicy(BezierLoftOperation.HandleExtensionPolicy
						.valueOf((String) params.get("handleExtensionPolicy")));
		}
		if (op instanceof AddFromScript) {
			AddFromScript add = (AddFromScript) op;
			add.set(requiredString(params, "git"), requiredString(params, "file"));
			add.setLocation(params.containsKey("location") ? toTransformNR(params.get("location")) : wp);
			if (params.containsKey("preventBoM"))
				add.setPreventBoM((Boolean) params.get("preventBoM"));
		}
		if (type.equals("AddFromFile") || type.equals("Sweep")) {
			if (project == null)
				throw new IllegalArgumentException("Local imports require a project to copy the source file into");
			java.io.File source = new java.io.File(requiredString(params, "path")).getAbsoluteFile();
			if (!source.isFile())
				throw new IllegalArgumentException("Import source is not a file: " + source);
			try {
				java.io.File root = project.getSelf().getCanonicalFile().getParentFile();
				source = source.getCanonicalFile();
				if (root.equals(source.getParentFile())) {
					if (source.getName().toLowerCase(Locale.ROOT).endsWith(".doodle")) {
						throw new IllegalArgumentException("Cannot import a project into itself");
					}
					java.io.File copy = new java.io.File(root,
							((INamedOperation) op).getName() + "-" + source.getName());
					java.nio.file.Files.copy(source.toPath(), copy.toPath());
					source = copy;
				}
			} catch (java.io.IOException e) {
				throw new IllegalArgumentException("Cannot copy local import source", e);
			}
			TransformNR location = params.containsKey("location") ? toTransformNR(params.get("location")) : wp;
			boolean preventBoM = Boolean.TRUE.equals(params.get("preventBoM"));
			if (op instanceof AddFromFile)
				((AddFromFile) op).set(source, project).setLocation(location).setPreventBoM(preventBoM);
			else {
				Sweep sweep = (Sweep) op;
				try {
					sweep.set(source, project).setLocation(location).setPreventBoM(preventBoM);
				} catch (Exception e) {
					throw new IllegalArgumentException("Cannot import sweep source", e);
				}
				if (params.containsKey("defz"))
					sweep.setDefz(((Number) params.get("defz")).doubleValue());
				if (params.containsKey("defrad"))
					sweep.setDefrad(((Number) params.get("defrad")).doubleValue());
				if (params.containsKey("defstep"))
					sweep.setDefstep(((Number) params.get("defstep")).doubleValue());
				if (params.containsKey("defangle"))
					sweep.setDefangle(((Number) params.get("defangle")).doubleValue());
				if (params.containsKey("defSpiral"))
					sweep.setDefSpiral(((Number) params.get("defSpiral")).doubleValue());
			}
		}
		if (op instanceof Simplify) {
			Simplify simplify = (Simplify) op;
			if (params.containsKey("simplify"))
				simplify.setSimplify(((Number) params.get("simplify")).doubleValue());
			if (params.containsKey("calculateNormals"))
				simplify.setCalculateNormals(((Number) params.get("calculateNormals")).intValue());
			if (params.containsKey("smoothByNormals"))
				simplify.setSmoothByNormals(((Number) params.get("smoothByNormals")).intValue());
			if (params.containsKey("smoothOut"))
				simplify.setSmoothOut(((Number) params.get("smoothOut")).doubleValue());
			if (params.containsKey("smoothness"))
				simplify.setSmoothness(((Number) params.get("smoothness")).doubleValue());
			if (params.containsKey("refine"))
				simplify.setRefine(((Number) params.get("refine")).intValue());
			if (params.containsKey("refineToLength"))
				simplify.setRefineToLength(((Number) params.get("refineToLength")).doubleValue());
			if (params.containsKey("refineToTolerance"))
				simplify.setRefineToTolerance(((Number) params.get("refineToTolerance")).doubleValue());
			if (params.containsKey("normalAngle"))
				simplify.setNormalAngle(((Number) params.get("normalAngle")).doubleValue());
		}
		// Type-specific configuration
		switch (type) {
			case "Align" :
				if (op instanceof Align) {
					Align align = (Align) op;
					if (params.containsKey("bounds")) {
						List<String> boundNames = toStringList(params.get("bounds"));
						align.setBounds(boundNames);
					}
					// Set alignment parameters (x, y, z)
					if (params.containsKey("x")) {
						try {
							com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment alignment = com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment
									.valueOf(params.get("x").toString());
							align.x = alignment;
						} catch (Exception e) {
							throw new IllegalArgumentException("Invalid x alignment", e);
						}
					}
					if (params.containsKey("y")) {
						try {
							com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment alignment = com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment
									.valueOf(params.get("y").toString());
							align.y = alignment;
						} catch (Exception e) {
							throw new IllegalArgumentException("Invalid y alignment", e);
						}
					}
					if (params.containsKey("z")) {
						try {
							com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment alignment = com.neuronrobotics.bowlerstudio.scripting.cadoodle.Alignment
									.valueOf(params.get("z").toString());
							align.z = alignment;
						} catch (Exception e) {
							throw new IllegalArgumentException("Invalid z alignment", e);
						}
					}
				}
				break;
			case "Delete" :
			case "Hide" :
			case "Show" :
			case "Lock" :
			case "UnLock" :
			case "ToHole" :
			case "ToSolid" :
			case "UnGroup" :
			case "WireMeshView" :
				// Configured via setNames above
				break;
			case "Group" :
				if (op instanceof Group) {
					Group group = (Group) op;
					if (params.containsKey("intersect")) {
						group.setIntersect(Boolean.parseBoolean(params.get("intersect").toString()));
					}
					if (params.containsKey("hull")) {
						group.setHull(Boolean.parseBoolean(params.get("hull").toString()));
					}
				}
				break;
			case "ExtrudeSurface" :
				if (op instanceof ExtrudeSurface) {
					ExtrudeSurface ext = (ExtrudeSurface) op;
					Object targets = params.containsKey("toExtrude") ? params.get("toExtrude") : params.get("toFillet");
					Set<String> toExtrude = toStringSet(targets);
					if (toExtrude.isEmpty() && params.containsKey("names")) {
						toExtrude = toStringSet(params.get("names"));
					}
					if (!toExtrude.isEmpty()) {
						ext.setToExtrude(toExtrude);
					}
					if (params.containsKey("sweep")) {
						ext.setSweep(Boolean.parseBoolean(params.get("sweep").toString()));
					}
					if (params.containsKey("defz")) {
						ext.setDefz(((Number) params.get("defz")).doubleValue());
					}
					if (params.containsKey("defrad")) {
						ext.setDefrad(((Number) params.get("defrad")).doubleValue());
					}
					if (params.containsKey("defstep")) {
						ext.setDefstep(((Number) params.get("defstep")).doubleValue());
					}
					if (params.containsKey("defangle")) {
						ext.setDefangle(((Number) params.get("defangle")).doubleValue());
					}
					if (params.containsKey("defSpiral")) {
						ext.setDefSpiral(((Number) params.get("defSpiral")).doubleValue());
					}
				}
				break;
			case "Fillet" :
				if (op instanceof FilletChamfer) {
					FilletChamfer fillet = (FilletChamfer) op;
					Set<String> toFillet = toStringSet(params.get("toFillet"));
					if (toFillet.isEmpty() && params.containsKey("names")) {
						toFillet = toStringSet(params.get("names"));
					}
					if (!toFillet.isEmpty()) {
						fillet.setToFillet(toFillet);
					}
				}
				break;
			case "LinearDistribution" :
				if (op instanceof LinearDistribution) {
					LinearDistribution dist = (LinearDistribution) op;
					if (params.containsKey("names")) {
						dist.setNames(toStringList(params.get("names")));
					}
					if (params.containsKey("workplane")) {
						dist.setWorkplane(toTransformNR(params.get("workplane")));
					}
				}
				break;
			case "Mirror" :
				if (op instanceof Mirror) {
					Mirror mirror = (Mirror) op;
					if (params.containsKey("mirrorPlane") || params.containsKey("location")) {
						Object planeVal = params.containsKey("mirrorPlane")
								? params.get("mirrorPlane")
								: params.get("location");
						try {
							MirrorOrientation plane = MirrorOrientation.valueOf(planeVal.toString());
							mirror.setLocation(plane);
						} catch (Exception e) {
							throw new IllegalArgumentException("Invalid mirror plane: " + planeVal, e);
						}
					}
				}
				break;
			case "MoveCenter" :
				if (op instanceof MoveCenter) {
					MoveCenter move = (MoveCenter) op;
					List<String> moveNames = toStringList(params.get("names"));
					if (!moveNames.isEmpty()) {
						if (project == null)
							throw new IllegalArgumentException("MoveCenter names require a project");
						move.setNames(moveNames, project);
					}
					try {
						if (Boolean.TRUE.equals(params.get("drop"))) {
							move.setDropMode(params.containsKey("workplane")
									? toTransformNR(params.get("workplane"))
									: defaultWorkplane.copy());
						} else if (params.containsKey("location")) {
							move.setLocation(toTransformNR(params.get("location")));
						} else {
							move.setLocation(toTransformNR(transformFields(params)));
						}
					} catch (Exception e) {
						throw new RuntimeException("Invalid MoveCenter location: " + e.getMessage(), e);
					}
				}
				break;
			case "Paste" :
				if (op instanceof Paste) {
					Paste paste = (Paste) op;
					if (params.containsKey("location")) {
						paste.setLocation(toTransformNR(params.get("location")));
					} else if (!transformFields(params).isEmpty()) {
						paste.setLocation(toTransformNR(transformFields(params)));
					} else {
						// Default paste offset like the UI
						paste.setLocation(new TransformNR(20, 0, 0));
					}
				}
				break;
			case "RadialDistribution" :
				if (op instanceof RadialDistribution) {
					RadialDistribution dist = (RadialDistribution) op;
					if (params.containsKey("names")) {
						dist.setNames(toStringList(params.get("names")));
					}
					if (params.containsKey("workplane")) {
						dist.setWorkplane(toTransformNR(params.get("workplane")));
					}
				}
				break;
			case "Resize" :
				if (op instanceof Resize) {
					Resize resize = (Resize) op;
					if (params.containsKey("names")) {
						resize.setNames(toStringList(params.get("names")));
					}
					if (params.containsKey("workplane")) {
						resize.setWorkplane(toTransformNR(params.get("workplane")));
					} else {
						try {
							resize.setWorkplane(defaultWorkplane.copy());
						} catch (Exception e) {
							resize.setWorkplane(new TransformNR());
						}
					}
					if (params.containsKey("height") && params.containsKey("leftFront")
							&& params.containsKey("rightRear")) {
						resize.setResize(toTransformNR(params.get("height")), toTransformNR(params.get("leftFront")),
								toTransformNR(params.get("rightRear")));
					} else if (paramsContainsBounds(params)) {
						applyBoundsToResize(resize, params);
					}
				}
				break;
			case "SetMaterial" :
				if (op instanceof SetMaterial) {
					SetMaterial setMat = (SetMaterial) op;
					if (params.containsKey("materialType")) {
						setMat.setMaterialType(params.get("materialType").toString());
					}
					if (params.containsKey("material")) {
						setMat.setMaterial(params.get("material").toString());
					}
					if (params.containsKey("infillPercent")) {
						setMat.setInfillPercent(((Number) params.get("infillPercent")).doubleValue());
					}
					if (params.containsKey("density")) {
						setMat.setDensity(((Number) params.get("density")).doubleValue());
					}
				}
				break;
		}
	}

	private static boolean paramsContainsBounds(Map<String, Object> params) {
		return params.containsKey("minX") && params.containsKey("minY") && params.containsKey("minZ")
				&& params.containsKey("maxX") && params.containsKey("maxY") && params.containsKey("maxZ");
	}

	private static void applyBoundsToResize(Resize resize, Map<String, Object> params) {
		double minX = ((Number) params.get("minX")).doubleValue();
		double minY = ((Number) params.get("minY")).doubleValue();
		double minZ = ((Number) params.get("minZ")).doubleValue();
		double maxX = ((Number) params.get("maxX")).doubleValue();
		double maxY = ((Number) params.get("maxY")).doubleValue();
		double maxZ = ((Number) params.get("maxZ")).doubleValue();
		TransformNR rightRear = new TransformNR(minX, minY, minZ);
		TransformNR leftFront = new TransformNR(maxX, maxY, minZ);
		TransformNR height = new TransformNR(0, 0, maxZ);
		resize.setResize(height, leftFront, rightRear);
	}

	private static List<String> toStringList(Object value) {
		List<String> result = new ArrayList<>();
		if (value == null)
			return result;
		if (value instanceof String) {
			result.add((String) value);
			return result;
		}
		if (!(value instanceof Collection))
			throw new IllegalArgumentException("Expected string or array of strings");
		for (Object item : (Collection<?>) value) {
			if (!(item instanceof String))
				throw new IllegalArgumentException("Names must be strings");
			result.add((String) item);
		}
		return result;
	}

	private static Set<String> toStringSet(Object value) {
		return new LinkedHashSet<>(toStringList(value));
	}

	private static void schema(String type, String fields) {
		Map<String, Object> properties = new LinkedHashMap<>();
		for (String field : fields.split(" ")) {
			String[] parts = field.split(":");
			properties.put(parts[0], parameterSchema(parts[1]));
		}
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "object");
		schema.put("properties", Collections.unmodifiableMap(properties));
		schema.put("additionalProperties", false);
		if (type.equals("BezierLoft"))
			schema.put("required", Arrays.asList("object1", "object2", "contact1", "contact2"));
		if (type.equals("SetUserDefinedName"))
			schema.put("required", Arrays.asList("target", "newUserDefinedName"));
		if (type.equals("AddFromScript"))
			schema.put("required", Arrays.asList("git", "file"));
		if (type.equals("AddFromFile") || type.equals("Sweep"))
			schema.put("required", Collections.singletonList("path"));
		SCHEMAS.put(type, Collections.unmodifiableMap(schema));
	}

	private static Map<String, Object> parameterSchema(String kind) {
		Map<String, Object> schema = new LinkedHashMap<>();
		if (kind.equals("strings")) {
			List<Object> alternatives = new ArrayList<>();
			alternatives.add(Collections.singletonMap("type", "string"));
			Map<String, Object> array = new LinkedHashMap<>();
			array.put("type", "array");
			array.put("items", Collections.singletonMap("type", "string"));
			alternatives.add(array);
			schema.put("anyOf", alternatives);
		} else if (kind.equals("transform")) {
			schema.put("type", "object");
			Map<String, Object> properties = new LinkedHashMap<>();
			for (String key : TRANSFORM_KEYS.split(" "))
				properties.put(key, Collections.singletonMap("type", "number"));
			schema.put("properties", properties);
			schema.put("additionalProperties", false);
			schema.put("description",
					"Translation in mm; rotation in degrees. rotateX/Y/Z alias azimuth/elevation/tilt, not Cartesian Euler angles.");
		} else if (kind.equals("alignment") || kind.equals("axis") || kind.equals("policy")) {
			schema.put("type", "string");
			schema.put("enum",
					kind.equals("alignment")
							? Arrays.asList("positive", "negative", "middle")
							: kind.equals("axis")
									? Arrays.asList("x", "y", "z")
									: Arrays.asList("DISABLED", "EXTEND_OUTWARD_TO_ENDPOINT_DISTANCE"));
		} else
			schema.put("type", kind);
		return schema;
	}

	@SuppressWarnings("unchecked")
	private static void validate(String type, Map<String, Object> params) {
		Objects.requireNonNull(params, "params");
		Map<String, Object> properties = (Map<String, Object>) SCHEMAS.get(type).get("properties");
		for (Map.Entry<String, Object> entry : params.entrySet()) {
			if (!properties.containsKey(entry.getKey()))
				throw new IllegalArgumentException("Unsupported " + type + " parameter: " + entry.getKey());
			validateValue(entry.getKey(), entry.getValue(), (Map<String, Object>) properties.get(entry.getKey()));
		}
		Object required = SCHEMAS.get(type).get("required");
		if (required instanceof List)
			for (String key : (List<String>) required)
				require(params, key);
		if (type.equals("Resize")) {
			String[] corners = {"height", "leftFront", "rightRear"};
			String[] bounds = {"minX", "minY", "minZ", "maxX", "maxY", "maxZ"};
			for (String key : corners)
				if (params.containsKey(key))
					require(params, corners);
			for (String key : bounds)
				if (params.containsKey(key))
					require(params, bounds);
			if (params.containsKey("minX"))
				for (String axis : Arrays.asList("X", "Y", "Z")) {
					if (numberOr(params, "max" + axis, 0) < numberOr(params, "min" + axis, 0))
						throw new IllegalArgumentException("Bounds max must be >= min: " + axis);
				}
		}
		if (type.equals("MoveCenter") && Boolean.TRUE.equals(params.get("drop"))) {
			if (params.containsKey("location"))
				throw new IllegalArgumentException("drop and location are mutually exclusive");
			for (String key : TRANSFORM_KEYS.split(" "))
				if (params.containsKey(key))
					throw new IllegalArgumentException("drop and translation/rotation are mutually exclusive");
		}
	}

	@SuppressWarnings("unchecked")
	private static void validateValue(String key, Object value, Map<String, Object> schema) {
		if (value == null)
			throw new IllegalArgumentException(key + " must not be null");
		if (schema.containsKey("anyOf")) {
			toStringList(value);
			return;
		}
		String type = (String) schema.get("type");
		boolean valid;
		if (type.equals("object")) {
			toTransformNR(value);
			return;
		}
		if (type.equals("number") || type.equals("integer")) {
			valid = value instanceof Number && Double.isFinite(((Number) value).doubleValue());
			if (valid && type.equals("integer")) {
				double number = ((Number) value).doubleValue();
				valid = number == Math.rint(number) && number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE;
			}
		} else if (type.equals("boolean"))
			valid = value instanceof Boolean;
		else
			valid = value instanceof String;
		if (!valid)
			throw new IllegalArgumentException(key + " must be " + type);
		if (schema.containsKey("enum") && !((List<?>) schema.get("enum")).contains(value))
			throw new IllegalArgumentException("Invalid " + key + "; expected " + schema.get("enum"));
	}

	private static void require(Map<String, Object> params, String... keys) {
		for (String key : keys)
			if (!params.containsKey(key))
				throw new IllegalArgumentException("Missing required parameter: " + key);
	}

	private static String requiredString(Map<String, Object> params, String key) {
		require(params, key);
		String value = (String) params.get(key);
		if (value.trim().isEmpty())
			throw new IllegalArgumentException(key + " must not be empty");
		return value;
	}

	private static Map<String, Object> transformFields(Map<String, Object> params) {
		Map<String, Object> fields = new LinkedHashMap<>();
		for (String key : TRANSFORM_KEYS.split(" "))
			if (params.containsKey(key))
				fields.put(key, params.get(key));
		return fields;
	}

	@SuppressWarnings("unchecked")
	private static TransformNR toTransformNR(Object value) {
		if (value instanceof TransformNR)
			return ((TransformNR) value).copy();
		if (!(value instanceof Map))
			throw new IllegalArgumentException("Transform must be an object");
		Map<String, Object> map = (Map<String, Object>) value;
		Set<String> allowed = new HashSet<>(Arrays.asList(TRANSFORM_KEYS.split(" ")));
		for (String key : map.keySet()) {
			if (!allowed.contains(key))
				throw new IllegalArgumentException("Unknown transform parameter: " + key);
			validateValue(key, map.get(key), Collections.singletonMap("type", "number"));
		}
		return new TransformNR(numberOr(map, "translateX", numberOr(map, "x", 0)),
				numberOr(map, "translateY", numberOr(map, "y", 0)), numberOr(map, "translateZ", numberOr(map, "z", 0)),
				new RotationNR(numberOr(map, "rotateTilt", numberOr(map, "rotateZ", 0)),
						numberOr(map, "rotateAzimuth", numberOr(map, "rotateX", 0)),
						numberOr(map, "rotateElevation", numberOr(map, "rotateY", 0))));
	}

	private static double numberOr(Map<String, Object> map, String key, double fallback) {
		return map.containsKey(key) ? ((Number) map.get(key)).doubleValue() : fallback;
	}
}
