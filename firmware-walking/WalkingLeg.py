"""Motor-only adapter; joints track accepted commands, not measured feedback."""
from TransformNR import TransformNR
from WalkingMath import copy_transform


class WalkingLeg:
    def __init__(self, engine, config, chain, joints):
        self.engine = engine
        self.config = config
        self.name = config['name']
        self.chain = chain
        self.mount = engine.robot_to_fiducial.times(TransformNR(matrix=config['base_transform']))
        self.joints = list(joints)
        self.start = list(joints)

    def frame(self):
        return self.engine.global_pose.times(self.mount)

    def forwardOffset(self, pose):
        return self.frame().times(pose)

    def inverseOffset(self, pose):
        return self.frame().inverse().times(pose)

    def current(self):
        return self.forwardOffset(self.chain.forwardKinematics(self.joints))

    def calcHome(self):
        return self.forwardOffset(self.chain.forwardKinematics([0]*len(self.joints)))

    def solve(self, pose):
        return self.chain.inverseKinematics(self.inverseOffset(pose), self.joints)

    def checkTaskSpaceTransform(self, pose):
        try:
            self.solve(pose)
            return True
        except ValueError:
            return False

    def calcForward(self, pose):
        try:
            return self.solve(pose)
        except ValueError:
            return list(self.joints)

    def send(self, pose):
        joints = self.solve(pose)
        self.engine.on_joints(self.name, joints)
        self.joints = list(joints)

    def send_checked(self, pose):
        if self.checkTaskSpaceTransform(pose):
            self.send(pose)
            return True
        return False
