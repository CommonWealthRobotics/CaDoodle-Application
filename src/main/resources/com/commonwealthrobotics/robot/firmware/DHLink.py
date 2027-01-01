"""Bowler DHLink: TransZ * RotZ * TransX * RotX; internal radians."""
import math
from TransformNR import TransformNR


class DHLink:
    def __init__(self, config, kind='revolute'):
        self.theta = math.radians(config['theta'])
        self.alpha = math.radians(config['alpha'])
        self.d, self.r, self.kind = config['d'], config['r'], kind

    def DhStep(self, value):
        theta = self.theta + (value if self.kind == 'revolute' else 0)
        d = self.d + (value if self.kind == 'prismatic' else 0)
        c, s = math.cos(theta), math.sin(theta)
        ca, sa = math.cos(self.alpha), math.sin(self.alpha)
        return TransformNR(matrix=[[c, -s*ca, s*sa, self.r*c], [s, c*ca, -c*sa, self.r*s], [0, sa, ca, d], [0, 0, 0, 1]])
