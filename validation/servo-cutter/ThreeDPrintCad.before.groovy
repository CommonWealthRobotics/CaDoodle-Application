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
import eu.mihosoft.vrl.v3d.Extrude
import eu.mihosoft.vrl.v3d.Slice
import eu.mihosoft.vrl.v3d.Sphere
import eu.mihosoft.vrl.v3d.Transform
import eu.mihosoft.vrl.v3d.Vector3d
import javafx.scene.transform.Affine


class myCadGen implements ICadGenerator{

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
		// Bake poses into geometry; CaDoodle creates fresh meshes without mesh-only offsets
		return vitamins.findAll { wireFrame || it.getType() != "hobbyServo" }.collect { vitamin ->
			CSG origin = MobileBaseCadManager.vitaminMakeCSG(csgdb, vitamin)
			boolean isServo = vitamin.getType() == "hobbyServo"
			CSG local = isServo ? servoInsertionCutter(origin.rotz(90)).rotz(servoRotation-90) : origin
			CSG placed = local.transformed(TransformFactory.nrToCSG(vitamin.getLocation()))
				.transformed(TransformFactory.nrToCSG(offset))
			placed.syncProperties(csgdb, origin)
			if (isServo)
				placed.setIsHole(true)
			placed.setIsWireFrame(wireFrame)
			placed.setManipulator(manipulator)
			return placed
		}
	}
	private CSG servoInsertionCutter(CSG servo) {
		double length = servo.getMaxY()
		if (length <= 0)
			throw new IllegalArgumentException("Servo Y maximum must be positive for the insertion cutter")
		Transform plane = new Transform().rotY(-90)
		def profiles = Slice.atHeight(servo.transformed(plane.inverse()), 0, CSG.getManifold())
		def sweeps = profiles.collect { profile ->
			def points = profile.getPoints()
			double area = 0
			for (int j = 0; j < points.size(); j++) {
				def a = points[j]
				def b = points[(j+1) % points.size()]
				area += a.x*b.y - b.x*a.y
			}
			[area: area, solid: Extrude.extrude(new Vector3d(0, 0, length), area > 0 ? profile : profile.flipped())]
		}.sort { a, b -> Math.abs(b.area) <=> Math.abs(a.area) }
		if (sweeps.isEmpty())
			throw new IllegalArgumentException("Servo does not intersect the YZ plane at X=0")
		// Apply containing outlines before nested holes and islands
		CSG channel = sweeps[0].solid
		for (def sweep : sweeps.drop(1))
			channel = sweep.area > 0 ? channel.union(sweep.solid) : channel.difference(sweep.solid)
		return servo.union(channel.transformed(plane))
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
		MobileBaseCadManager manager  = MobileBaseCadManager.get(csgdb,d.getLinkConfiguration(i));
		TransformNR offset = d.getDHStep(i).inverse();
		
		ArrayList<CSG> back =[]

		Affine lastLinkAffine = i==0? d.getRootListener() :d.getListener(i-1);
		Affine manipulator = d.getListener(i);
		
		if(manager!=null) {
			back.addAll(placedVitamins(d.getAbstractLink(i).getOriginVitamins(),
				manipulator,offset,false,servoRotation));
			back.addAll(placedVitamins(d.getAbstractLink(i).getDefaultVitamins(),
				manipulator,new TransformNR(),false,servoRotation));
			back.addAll(placedVitamins(d.getAbstractLink(i).getPreviousLinkVitamins(),
				lastLinkAffine,new TransformNR(),false,servoRotation));
		}else{
			println "No manager found for "+d.getScriptingName()+" "+i
		}
		for(CSG c:back) {
			c.getStorage().set("no-physics",true)
		}
		if(manager!=null) {
			back.addAll(placedVitamins(d.getAbstractLink(i).getOriginVitamins(),
				manipulator,offset,true,servoRotation));
			back.addAll(placedVitamins(d.getAbstractLink(i).getDefaultVitamins(),
				manipulator,new TransformNR(),true,servoRotation));
			back.addAll(placedVitamins(d.getAbstractLink(i).getPreviousLinkVitamins(),
				lastLinkAffine,new TransformNR(),true,servoRotation));
		}
		for(CSG c:back) {
			if( c!=null) {
				c.setManufacturing({return null})
				c.setIsHole(true);
			}
		}
		back.add(hornMount(conf.getShaftVitamin(), offset, manipulator))
		back.add(supportPin(halfHeight, lastLinkAffine))
		if (i == d.getNumberOfLinks() - 1) {
			back.add(footWithRod(d.getChain().getLinks().get(i), manipulator))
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


