import com.neuronrobotics.bowlerstudio.creature.ICadGenerator
import com.neuronrobotics.bowlerstudio.creature.ICachedCadGenerator
import com.neuronrobotics.sdk.addons.kinematics.DHParameterKinematics
import com.neuronrobotics.sdk.addons.kinematics.MobileBase
import eu.mihosoft.vrl.v3d.CSG
import eu.mihosoft.vrl.v3d.Cube
import javafx.scene.transform.Affine

class LocalCacheAwareCad implements ICadGenerator, ICachedCadGenerator {
    int builds = 0
    int restores = 0
    List<File> cachedFiles = []
    List<DHParameterKinematics> manufacturingLimbs = []

    @Override
    ArrayList<CSG> generateCad(DHParameterKinematics limb, int index, Map<File, CSG> cached) {
        ArrayList<CSG> parts
        if (cached.isEmpty()) {
            builds++
            parts = new ArrayList<CSG>()
            parts.add(new Cube(4).toCSG().setName('local linkage')
                    .setManipulator((Affine) limb.getDhLink(index).getListener()))
        } else {
            restores++
            cachedFiles = new ArrayList<File>(cached.keySet())
            parts = new ArrayList<CSG>(cached.values())
        }
        parts.each { CSG part ->
            part.setManufacturing { CSG incoming ->
                manufacturingLimbs.add(limb)
                return incoming
            }
        }
        return parts
    }

    @Override
    ArrayList<CSG> generateBody(MobileBase base) {
        return new ArrayList<CSG>()
    }
}

return new LocalCacheAwareCad()
