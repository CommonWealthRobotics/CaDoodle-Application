"""Actuation and sensor endpoint; deliberately no kinematics on robot."""
from config import validate_receiver
import protocol


class Receiver:
    def __init__(self, config, radio, board, accelerometer, compass):
        self.config = validate_receiver(config)
        self.radio, self.board = radio, board
        self.accelerometer, self.compass = accelerometer, compass
        self.limits = {}
        for link in config['links']:
            self.limits[(1 if link['kind'] == 'motor' else 0, link['channel'])] = (link['lower'], link['upper'])
        protocol.configure(radio, config['radio'])

    def receive(self, data):
        kind, robot, board, payload = protocol.unpack(data)
        if kind != protocol.COMMAND or robot != self.config['robot'] or board != self.config['board']:
            return False
        values = protocol.decode_commands(payload)
        # Validate the complete board batch before any I2C write;
        for kind, channel, value in values:
            if (kind, channel) not in self.limits:
                raise ValueError('Unconfigured channel')
            low, high = self.limits[(kind, channel)]
            if not low <= value <= high:
                raise ValueError('Command exceeds receiver calibration')
        for kind, channel, value in values:
            if kind:
                self.board.motor(channel, value)
            else:
                self.board.servo(channel, value)
        heading = self.compass.heading() if self.compass.is_calibrated() else -1
        self.radio.send_bytes(protocol.telemetry(robot, board, self.accelerometer.get_values(), heading))
        return True

    def poll(self):
        data = self.radio.receive_bytes()
        if data is not None:
            return self.receive(data)
        return False
