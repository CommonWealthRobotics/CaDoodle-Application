import com.neuronrobotics.bowlerstudio.creature.ICadGenerator
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager
import com.neuronrobotics.bowlerstudio.physics.TransformFactory
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins
import com.neuronrobotics.sdk.addons.kinematics.DHLink
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics
import com.neuronrobotics.sdk.addons.kinematics.MobileBase
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR

import eu.mihosoft.vrl.v3d.CSG
import eu.mihosoft.vrl.v3d.Cube
import eu.mihosoft.vrl.v3d.Cylinder
import eu.mihosoft.vrl.v3d.Sphere
import eu.mihosoft.vrl.v3d.Transform
import eu.mihosoft.vrl.v3d.Polygon
import eu.mihosoft.vrl.v3d.ext.org.poly2tri.PolygonUtil
import com.neuronrobotics.manifold3d.CSGManifold3d
import com.neuronrobotics.sdk.common.Log
import javafx.scene.transform.Affine


class ServoInsertionCutter {
	ArrayList<CSG> build(CSG servo, Closure slice = { solid, plane, backend -> backend.sliceAtZero(solid, plane, 0d) },
			Closure extrude = { profile, length -> extrudeProfile(profile, length) },
			Closure combine = { a, b, subtract, backend -> subtract ? backend.difference(a, b) : backend.union(a, b) }) {
		String stage = "bounds"
		try {
			double length = servo.getMaxX()
			if (!Double.isFinite(length) || length <= 0)
				throw new IllegalArgumentException("Servo X maximum must be finite and positive: " + length)
			// This library maps local +Z to world +X with rotY(-90);
			Transform plane = new Transform().rotY(-90)
			stage = "YZ slice at X=0"
			def backend = new CSGManifold3d()
			def profiles = slice(servo, plane, backend)
			if (profiles == null || profiles.isEmpty())
				throw new IllegalArgumentException("Empty servo slice: YZ plane at X=0 produced no contours")
			def rings = profiles.collect { profile ->
				def points = profile.getPoints()
				double area = 0
				for (int j = 0; j < points.size(); j++) {
					def a = points[j]
					def b = points[(j + 1) % points.size()]
					area += a.x * b.y - b.x * a.y
				}
				if (points.size() < 3 || !Double.isFinite(area) || area == 0)
					throw new IllegalArgumentException("Invalid slice contour")
				[area: area, profile: area > 0 ? profile : profile.flipped()]
			}.sort { a, b -> Math.abs(b.area) <=> Math.abs(a.area) }
			if (rings[0].area < 0)
				throw new IllegalArgumentException("Slice has no enclosing exterior contour")
			stage = "extrusion of exterior contour"
			CSG channel = requireGeometry(extrude(rings[0].profile, length))
			// Enclosing contours precede holes and nested islands;
			for (int i = 1; i < rings.size(); i++) {
				stage = "extrusion of contour " + i
				CSG solid = requireGeometry(extrude(rings[i].profile, length))
				stage = "combination of contour " + i
				channel = requireGeometry(combine(channel, solid, rings[i].area < 0, backend))
			}
			stage = "channel placement"
			channel = requireGeometry(channel.transformed(plane))
			stage = "subtract servo from extrusion"
			CSG clearance = requireGeometry(combine(channel, servo, true, backend))
			Log.debug("Servo insertion cutter: " + profiles.size() + " YZ contours at X=0; +X extrusion=" + length
				+ "; servo triangles=" + servo.getTriCount() + "; channel triangles=" + channel.getTriCount()
				+ "; clearance triangles=" + clearance.getTriCount() + "; returning two separate objects")
			return [servo, clearance]
		} catch (VirtualMachineError | ThreadDeath fatal) {
			throw fatal
		} catch (Throwable error) {
			reportFailure("Servo insertion cutter failed during " + stage + "; retaining servo-only hole geometry", error)
			return [servo]
		}
	}

	void reportFailure(String message, Throwable error) {
		int previousLevel = Log.getMinimumPrintLevel()
		Log.enableErrorPrint()
		Log.setMinimumPrintLevel(Math.min(previousLevel, Log.getMinimumPrintLevel()))
		Log.error(message)
		Log.error(error)
	}

	private CSG requireGeometry(CSG solid) {
		if (solid == null || solid.getTriCount() == 0)
			throw new IllegalStateException("Geometry operation returned no polygons")
		return solid
	}

	private CSG extrudeProfile(Polygon profile, double length) {
		// Build caps and sides explicitly; propagate triangulation errors instead of returning a placeholder cube;
		Transform rise = new Transform().movez(length)
		def faces = []
		for (Polygon triangle : PolygonUtil.triangulatePolygon(profile)) {
			faces.add(triangle.flipped())
			faces.add(triangle.transformed(rise))
		}
		def bottom = profile.getPoints()
		def top = profile.transformed(rise).getPoints()
		for (int i = 0; i < bottom.size(); i++) {
			int next = (i + 1) % bottom.size()
			faces.add(Polygon.fromPoints([bottom[next], top[i], bottom[i]]))
			faces.add(Polygon.fromPoints([bottom[next], top[next], top[i]]))
		}
		return requireGeometry(new CSG(faces))
	}
}

class myCadGen implements ICadGenerator{

	final ServoInsertionCutter servoCutter = new ServoInsertionCutter()

	final double SERVOhORNCIRCLERad = 12
	final double SERVOhORNCIRCLERHeight = 9
	final double SupportPinDistanceFromBottom = 2
	final double SupportPinDiameter = 10
	final double SupportPinHeight = 5
	final int NumberOfFaces = 64
	CSG mountKeepaway = new Cylinder(SERVOhORNCIRCLERad-2,SERVOhORNCIRCLERad-2, SERVOhORNCIRCLERHeight,NumberOfFaces).toCSG().toZMin()
	
	eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance csgdb;
	double offsetFromLinkToMounts = 30
	public myCadGen(eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance db) {
		csgdb=db;
	}
	private ArrayList<CSG> placedVitamins(def vitamins, Affine manipulator, TransformNR offset = new TransformNR(), boolean wireFrame = true, double servoRotation = 90) {
		ArrayList<CSG> placedParts = []
		// Bake poses into geometry; CaDoodle creates fresh meshes without mesh-only offsets;
		for (def vitamin : vitamins.findAll { wireFrame || it.getType() != "hobbyServo" }) {
			try {
				CSG origin = MobileBaseCadManager.vitaminMakeCSG(csgdb, vitamin)
				boolean isServo = vitamin.getType() == "hobbyServo"
				def parts = isServo ? servoCutter.build(origin.rotz(90)) : [origin]
				for (CSG part : parts) {
					appendGeometry(placedParts, "vitamin " + vitamin.getType()) {
						CSG local = isServo ? part.rotz(servoRotation-90) : part
						CSG placed = local.transformed(TransformFactory.nrToCSG(vitamin.getLocation()))
							.transformed(TransformFactory.nrToCSG(offset))
						placed.syncProperties(csgdb, origin)
						if (isServo)
							placed.setIsHole(true)
						placed.setIsWireFrame(isServo ? false : wireFrame)
						placed.setManipulator(manipulator)
						return placed
					}
				}
			} catch (VirtualMachineError | ThreadDeath fatal) {
				throw fatal
			} catch (Throwable error) {
				servoCutter.reportFailure("Failed to load vitamin " + vitamin.getType() + "; retaining previously generated geometry", error)
			}
		}
		return placedParts
	}
	private void appendGeometry(ArrayList<CSG> back, String stage, Closure generate) {
		try {
			CSG shape = generate()
			if (shape == null || shape.getTriCount() == 0)
				throw new IllegalStateException(stage + " returned no geometry")
			back.add(shape)
		} catch (VirtualMachineError | ThreadDeath fatal) {
			throw fatal
		} catch (Throwable error) {
			servoCutter.reportFailure("Failed to generate " + stage + "; retaining previously generated geometry", error)
		}
	}
	private CSG hornMount(def hornVitamin, TransformNR offset, Affine manipulator) {
		CSG horn = MobileBaseCadManager.vitaminMakeCSG(csgdb, hornVitamin)
		CSG mount = new Cylinder(SERVOhORNCIRCLERad,SERVOhORNCIRCLERad, SERVOhORNCIRCLERHeight,NumberOfFaces).toCSG().toZMin()
			.difference(horn.intersect(mountKeepaway))
			.transformed(TransformFactory.nrToCSG(hornVitamin.getLocation()))
			.transformed(TransformFactory.nrToCSG(offset))
		mount.setManipulator(manipulator)
		return mount
	}
	private CSG supportPin(double servoHalfHeight, Affine manipulator) {
		double radius = SupportPinDiameter / 2
		double gapRadius = (SupportPinDiameter + 5) / 2
		double chamfer = 1
		CSG pin = new Cylinder(radius-chamfer, radius, chamfer, NumberOfFaces).toCSG().toZMin()
			.union(new Cylinder(radius, radius, SupportPinHeight-chamfer, NumberOfFaces).toCSG().toZMin().movez(chamfer))
			.union(new Cylinder(gapRadius, gapRadius, SupportPinDistanceFromBottom, NumberOfFaces).toCSG().toZMin().movez(SupportPinHeight))
			.movez(-servoHalfHeight-SupportPinDistanceFromBottom-SupportPinHeight)
		pin.setManipulator(manipulator)
		return pin
	}
	private CSG footWithRod(DHLink link, Affine manipulator) {
		double linkLength = Math.abs(link.getR())
		if (offsetFromLinkToMounts < 0 || offsetFromLinkToMounts >= linkLength)
			throw new IllegalArgumentException("offsetFromLinkToMounts must be nonnegative and less than the final link length")

		CSG rod = new Cylinder(5, 5, linkLength - offsetFromLinkToMounts, NumberOfFaces).toCSG().toZMin()
			.roty(90)
		CSG foot = new Sphere(7.5).toCSG().union(rod)
		foot.setManipulator(manipulator)
		return foot
	}
	@Override
	public ArrayList<CSG> generateCad(DHParameterKinematics d, int i) {
		def conf = d.getLinkConfiguration(i)
		double servoRotation = i == 1 ? 180 : 90
		def servo = Vitamins.getConfiguration(conf.getElectroMechanicalType(), conf.getElectroMechanicalSize())
		double halfHeight = servo.servoShaftSideHeight / 2
		conf.getElectroMechanicalVitamin().getLocation().setZ(
			halfHeight - servo.bottomOfFlangeToTopOfBody + servo.flangeThickness)
		conf.getShaftVitamin().getLocation().setZ(halfHeight)
		TransformNR offset = d.getDHStep(i).inverse();
		
		ArrayList<CSG> back =[]

		Affine lastLinkAffine = i==0? d.getRootListener() :d.getListener(i-1);
		Affine manipulator = d.getListener(i);
		
		back.addAll(placedVitamins(d.getAbstractLink(i).getOriginVitamins(),
				manipulator,offset,false,servoRotation));
		back.addAll(placedVitamins(d.getAbstractLink(i).getDefaultVitamins(),
				manipulator,new TransformNR(),false,servoRotation));
		back.addAll(placedVitamins(d.getAbstractLink(i).getPreviousLinkVitamins(),
				lastLinkAffine,new TransformNR(),false,servoRotation));
		for(CSG c:back) {
			c.getStorage().set("no-physics",true)
		}
		back.addAll(placedVitamins(d.getAbstractLink(i).getOriginVitamins(),
				manipulator,offset,true,servoRotation));
		back.addAll(placedVitamins(d.getAbstractLink(i).getDefaultVitamins(),
				manipulator,new TransformNR(),true,servoRotation));
		back.addAll(placedVitamins(d.getAbstractLink(i).getPreviousLinkVitamins(),
				lastLinkAffine,new TransformNR(),true,servoRotation));
		for(CSG c:back) {
			if( c!=null) {
				c.setManufacturing({return null})
				c.setIsHole(true);
			}
		}
		appendGeometry(back, "horn mount") { hornMount(conf.getShaftVitamin(), offset, manipulator) }
		appendGeometry(back, "support pin") { supportPin(halfHeight, lastLinkAffine) }
		if (i == d.getNumberOfLinks() - 1) {
			appendGeometry(back, "foot") { footWithRod(d.getChain().getLinks().get(i), manipulator) }
		}
		return back;
	}

	@Override
	public ArrayList<CSG> generateBody(MobileBase b) {
		ArrayList<CSG> back =[]
		back.addAll(placedVitamins(b.getVitamins(),b.getRootListener(),new TransformNR(),false));
		for(CSG c:back) {
			c.getStorage().set("no-physics",true)
		}
		back.addAll(placedVitamins(b.getVitamins(),b.getRootListener()));
		for(CSG c:back) {
			c.setManufacturing({return null})
		}
		for(DHParameterKinematics kin:b.getAllDHChains()) {
			CSG limbRoot =new Cube(1).toCSG()
			limbRoot.setManipulator(kin.getRootListener())
			back.add(limbRoot)

		}
		return back;
	}
	
	
}

return new myCadGen(csgdb)


