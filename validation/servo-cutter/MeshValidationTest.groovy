import eu.mihosoft.vrl.v3d.*
import eu.mihosoft.vrl.v3d.parametrics.CSGDatabaseInstance

def db = new CSGDatabaseInstance(new File('validation/servo-cutter/test-db.json'))
def generator = new GroovyShell(getClass().classLoader, new Binding([csgdb: db])).evaluate(new File(args[0]))
def append = generator.class.getDeclaredMethod('appendGeometry', ArrayList, String, Closure)
append.accessible = true
CSG mesh = new Cube(2).toCSG()
mesh.metaClass.getPolygons = { -> throw new IllegalStateException('Polygon reconstruction must not be used to check mesh emptiness') }
def returned = []
append.invoke(generator, returned, 'mesh regression', { mesh })
assert returned.size() == 1 && returned[0].is(mesh)
def empty = []
append.invoke(generator, empty, 'empty mesh regression', { new CSG([]) })
assert empty.empty
println 'PASS: mesh emptiness uses triangle storage without polygon reconstruction'
