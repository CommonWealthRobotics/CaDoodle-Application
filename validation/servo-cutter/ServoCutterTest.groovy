import eu.mihosoft.vrl.v3d.*
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager
import com.neuronrobotics.sdk.addons.kinematics.math.TransformNR
import com.neuronrobotics.sdk.common.Log
import javafx.scene.transform.Affine

CSG.setDefaultOptType(CSG.OptType.Manifold3d)
def db = new CSGDatabaseInstance(new File('validation/servo-cutter/test-db.json'))
def generator = new GroovyShell(getClass().classLoader, new Binding([csgdb: db])).evaluate(new File(args[0]))
def builder = generator.servoCutter
def backend = CSG.getManifold()
CSG servo = new Cube(2, 10, 6).toCSG().union(new Cube(10, 2, 2).toCSG())
def parts = builder.build(servo)
assert parts.size() == 2
assert parts[0].is(servo)
CSG clearance = parts[1]
assert backend.intersection(clearance, servo).getTriCount() == 0
assert Math.abs(clearance.maxX - servo.maxX) < 1e-5
assert clearance.minX >= -1e-5
assert !clearance.intersect(new Cube(0.5).toCSG().movex(4).movey(4)).polygons.empty
assert clearance.intersect(new Cube(0.5).toCSG().movex(-4).movey(4)).polygons.empty
assert backend.difference(servo, parts[0]).getTriCount() == 0
println 'PASS: YZ slice extrudes +X; separate original servo and nonoverlapping clearance'

CSG ring = new Cube(2, 10, 10).toCSG().difference(new Cube(4, 6, 6).toCSG())
CSG complex = ring.union(new Cube(2).toCSG()).union(new Cube(2).toCSG().movey(9)).union(new Cube(10, 1, 1).toCSG().movey(-4))
def complexParts = builder.build(complex)
assert complexParts.size() == 2
assert backend.intersection(complexParts[1], complex).getTriCount() == 0
assert complexParts[1].intersect(new Cube(0.25).toCSG().movex(4).movey(2)).getTriCount() == 0
assert complexParts[1].intersect(new Cube(0.25).toCSG().movex(4).movey(9)).getTriCount() > 0
println 'PASS: holes, nested islands, disconnected contours survive subtraction'

def slice = { solid, plane, engine -> engine.sliceAtZero(solid, plane, 0d) }
def extrude = { profile, length -> Extrude.extrude(new Vector3d(0,0,length), profile) }
def combine = { a, b, subtract, engine -> subtract ? engine.difference(a,b) : engine.union(a,b) }
def failed = { Object... ignored -> throw new IllegalStateException('injected failure') }
def assertServoOnly = { result -> assert result.size() == 1 && result[0].is(servo) }
def bytes = new ByteArrayOutputStream()
def out = Log.getOutStream()
try {
    Log.setOutStream(new PrintStream(bytes))
    Log.disablePrint()
    assertServoOnly(builder.build(servo, { a,b,c -> [] }, extrude, combine))
    assert bytes.toString('UTF-8').contains('Empty servo slice: YZ plane at X=0')
    assert bytes.toString('UTF-8').contains('IllegalArgumentException')
    assertServoOnly(builder.build(servo, failed, extrude, combine))
    assertServoOnly(builder.build(servo, slice, failed, combine))
    assertServoOnly(builder.build(servo, slice, extrude, failed))
    assertServoOnly(builder.build(servo, slice, extrude, { a,b,c,d -> new CSG([]) }))
} finally { Log.setOutStream(out) }
CSG missed = new Cube(2).toCSG().movex(5)
assert builder.build(missed)[0].is(missed)
CSG negative = new Cube(2).toCSG().movex(-5)
assert builder.build(negative)[0].is(negative)
println 'PASS: empty slice, invalid bounds, extrusion and subtraction failures log and retain original servo'

MobileBaseCadManager.metaClass.'static'.vitaminMakeCSG = { database, vitamin -> servo }
def vitamin = { type -> new Expando(getType: { -> type }, getLocation: { -> new TransformNR() }) }
def place = generator.class.getDeclaredMethod('placedVitamins', Object, Affine, TransformNR, Boolean.TYPE, Double.TYPE)
place.accessible = true
def manipulator = new Affine()
def vitamins = [vitamin('hobbyServo'), vitamin('hobbyServoHorn')]
assert place.invoke(generator, vitamins, manipulator, new TransformNR(), false, 90d).size() == 1
for (double rotation : [90d,180d]) {
    def placed = place.invoke(generator, vitamins, manipulator, new TransformNR(12,3,4), true, rotation)
    assert placed.size() == 3
    for (int i=0; i<2; i++) {
        assert placed[i].isHole() && !placed[i].isWireFrame()
        assert placed[i].getManipulator().is(manipulator)
    }
    assert backend.intersection(placed[0], placed[1]).getTriCount() == 0
    CSG expected = servo.rotz(rotation).movex(12).movey(3).movez(4)
    assert Math.abs(placed[0].maxX - expected.maxX) < 1e-5
    assert Math.abs(placed[0].maxY - expected.maxY) < 1e-5
}
println 'PASS: both separate holes retain manipulator, placement and joint rotation'
