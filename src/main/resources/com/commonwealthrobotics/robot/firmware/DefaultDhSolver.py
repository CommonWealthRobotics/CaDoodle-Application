"""Carl DefaultDhSolver's one-axis and yaw/shoulder/elbow branches."""
import math


class scriptJavaIKModel:
    def inverseKinematics(self, target, jointSpaceVector, chain):
        if any(link.kind != 'revolute' for link in chain):
            raise ValueError('Carl IK requires revolute joints')
        x, y, z = target.getX(), target.getY(), target.getZ()
        pan = math.degrees(math.atan2(y, x) - chain[0].theta)
        if len(chain) == 1:
            return [pan]
        if len(chain) != 3:
            raise ValueError('Unsupported IK topology; only 1/3-axis Carl solver is ported')
        a, b, c = chain
        expected_alpha = math.pi / 2 if c.theta < 0 else -math.pi / 2
        if abs(a.alpha - expected_alpha) > 1e-8 or abs(b.alpha) > 1e-8 or abs(b.d) > 1e-8 or abs(c.d) > 1e-8 or b.r <= 0 or c.r <= 0:
            raise ValueError('Unsupported Carl yaw/shoulder/elbow geometry')
        # JCSG rotz is clockwise; yaw removal gives radial x and zero y;
        x = math.sqrt(x*x + y*y) - a.r
        z -= a.d
        radius = math.sqrt(x*x + z*z)
        if radius == 0 or radius > b.r + c.r or radius < abs(b.r-c.r):
            raise ValueError('Unreachable or singular target')
        shoulder = math.degrees(math.acos(max(-1, min(1, (b.r*b.r + radius*radius - c.r*c.r)/(2*b.r*radius)))))
        elbow = math.degrees(math.acos(max(-1, min(1, (c.r*c.r + b.r*b.r - radius*radius)/(2*c.r*b.r)))))
        wrist = math.degrees(math.atan2(z, x))
        if c.theta < 0:
            return [pan, wrist + shoulder - math.degrees(b.theta), elbow - 180 - math.degrees(c.theta)]
        return [pan, -(wrist + shoulder + math.degrees(b.theta)), 180 - elbow - math.degrees(c.theta)]
