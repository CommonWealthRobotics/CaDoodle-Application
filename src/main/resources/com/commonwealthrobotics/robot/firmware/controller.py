"""Joystick-side configuration, kinematics and addressed board dispatch."""
from config import validate_controller
from AbstractLink import AbstractLink
from DHParameterKinematics import DHParameterKinematics
from TransformNR import TransformNR
import protocol


class Controller:
    def __init__(self, config, radio):
        self.config, self.radio = validate_controller(config), radio
        self.driver = None
        self.select_robot(0)

    def select_robot(self, index):
        if self.driver is not None:
            self.driver.disconnect()
        self.robot = self.config['robots'][index]
        self.links = {item['name']: AbstractLink(item) for item in self.robot['links']}
        self.limb_configs = {limb['name']: limb for limb in self.robot['limbs']}
        self.chains = {name: DHParameterKinematics(limb, self.links) for name, limb in self.limb_configs.items()}
        self.joints = {name: 0 for name in self.links}
        self.telemetry = {}
        self.driver = None
        protocol.configure(self.radio, self.robot['radio'])

    def enable_drive(self, now_ms=0):
        if self.robot['drive']['type'] == 'unsupported':
            raise ValueError(self.robot['drive']['reason'])
        from WalkingDriveEngine import WalkingDriveEngine
        initial = {name: [self.joints[key] for key in limb['links']] for name, limb in self.limb_configs.items()}
        self.driver = WalkingDriveEngine(self.robot, self.chains, self.command_limb_joints, initial_joints=initial, now_ms=now_ms)

    def command_limb_joints(self, name, values):
        names = self.limb_configs[name]['links']
        if len(names) != len(values):
            raise ValueError('Wrong joint vector length')
        self.command_joints(dict(zip(names, values)))

    def command_joints(self, values):
        batches = {}
        # Calibrate every joint before sending any board packet;
        for name, value in values.items():
            link = self.links[name]
            raw = link.toLinkUnits(value)
            config = link.config
            quantized = round(raw * 10) / 10
            if not link.lower <= quantized <= link.upper:
                raise ValueError('Quantized command exceeds calibration')
            batches.setdefault(config['board'], []).append((1 if config['kind'] == 'motor' else 0, config['channel'], raw))
        packets = [protocol.commands(self.robot['id'], board, batch) for board, batch in batches.items()]
        for packet in packets:
            self.radio.send_bytes(packet)
        self.joints.update(values)

    def command_limb(self, name, target):
        limb = self.limb_configs[name]
        frame = TransformNR(matrix=self.robot['fiducial_to_global']).times(TransformNR(matrix=self.robot['robot_to_fiducial'])).times(TransformNR(matrix=limb['base_transform']))
        local = frame.inverse().times(target)
        values = self.chains[name].inverseKinematics(local, [self.joints[key] for key in limb['links']])
        self.command_limb_joints(name, values)

    def poll(self):
        data = self.radio.receive_bytes()
        if data is None:
            return False
        kind, robot, board, payload = protocol.unpack(data)
        if kind != protocol.TELEMETRY or robot != self.robot['id'] or board not in [item['id'] for item in self.robot['boards']]:
            return False
        self.telemetry[board] = protocol.decode_telemetry(payload)
        return True
