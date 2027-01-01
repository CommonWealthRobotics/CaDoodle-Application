"""Motor-only Bowler chain FK and explicitly bounded IK support."""
import math
from DHLink import DHLink
from TransformNR import TransformNR
from DefaultDhSolver import scriptJavaIKModel


class DHParameterKinematics:
    def __init__(self, limb, links):
        self.links = [links[name] for name in limb['links']]
        self.chain = [DHLink(dh, link.config['kind']) for dh, link in zip(limb['dh'], self.links)]
        self.solver = limb['solver']

    def forwardKinematics(self, joints):
        if len(joints) != len(self.chain):
            raise ValueError('Wrong joint vector length')
        result = TransformNR()
        for dh, value in zip(self.chain, joints):
            result = result.times(dh.DhStep(math.radians(value) if dh.kind == 'revolute' else value))
        return result

    def inverseKinematics(self, target, joints):
        if self.solver != 'default_dh':
            raise ValueError('Unsupported dynamic solver')
        result = scriptJavaIKModel().inverseKinematics(target, joints, self.chain)
        for link, value in zip(self.links, result):
            link.toLinkUnits(value)
        return result
