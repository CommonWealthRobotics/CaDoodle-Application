import eu.mihosoft.vrl.v3d.*
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance
import com.neuronrobotics.bowlerstudio.creature.MobileBaseCadManager
import com.neuronrobotics.bowlerstudio.vitamins.Vitamins
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics
import javax.xml.parsers.DocumentBuilderFactory

CSG.setDefaultOptType(CSG.OptType.Manifold3d)
def db = new CSGDatabaseInstance(new File('validation/servo-cutter/test-db.json'))
def generator = new GroovyShell(getClass().classLoader, new Binding([csgdb: db])).evaluate(new File(args[0]))
def doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File('temp/robot-validation-home/Documents/CaDoodle-workspace/gitcache/github.com/madhephaestus/carl-the-hexapod/CarlTheRobot.xml'))
for (String tag : ['cadEngine', 'kinematics']) {
    def nodes = doc.getElementsByTagName(tag)
    while (nodes.length > 0) nodes.item(0).parentNode.removeChild(nodes.item(0))
}
def limb = new DHParameterKinematics(null, doc.getElementsByTagName('leg').item(0))
Vitamins.metaClass.'static'.getConfiguration = { String type, String size ->
    [servoShaftSideHeight: 20d, bottomOfFlangeToTopOfBody: 5d, flangeThickness: 1d]
}
MobileBaseCadManager.metaClass.'static'.vitaminMakeCSG = { database, vitamin -> new Cube(10, 20, 6).toCSG() }
assert MobileBaseCadManager.get(db, limb.getLinkConfiguration(0)) == null
assert generator.generateCad(limb, 0).any { it.isHole() && !it.polygons.empty } : 'No servo returned without a registered CAD manager'
generator.offsetFromLinkToMounts = 100000d
assert generator.generateCad(limb, limb.numberOfLinks - 1).any { it.isHole() && !it.polygons.empty } : 'Later foot failure discarded the already-built servo'
println 'PASS: full generateCad returns hole geometry without manager and after later part failure'
System.exit(0)
