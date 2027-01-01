"""Versioned application radio packets; not MakeCode radio protocol."""
import struct
from config import identifier, integer
from AbstractLink import number

MAGIC = b'CD\x01'
COMMAND = 1
TELEMETRY = 2


def packet(kind, robot, board, payload):
    r, b = identifier(robot).encode('utf-8'), identifier(board).encode('utf-8')
    data = MAGIC + bytes((kind, len(r), len(b))) + r + b + payload
    if len(data) > 251:
        raise ValueError('Radio packet too long')
    return data


def unpack(data):
    if len(data) < 6 or data[:3] != MAGIC or data[3] not in (COMMAND, TELEMETRY):
        raise ValueError('Unknown radio protocol')
    rlen, blen = data[4], data[5]
    end = 6 + rlen + blen
    if not 1 <= rlen <= 32 or not 1 <= blen <= 32 or len(data) < end:
        raise ValueError('Malformed radio IDs')
    robot = data[6:6+rlen].decode('utf-8')
    board = data[6+rlen:end].decode('utf-8')
    return data[3], robot, board, data[end:]


def commands(robot, board, values):
    payload = bytearray()
    if not values or len(values) > 10:
        raise ValueError('Expected 1..10 channel commands')
    for kind, channel, value in values:
        integer(kind, 0, 1)
        integer(channel, 0, 1 if kind else 7)
        number(value)
        if not (-100 <= value <= 100 if kind else 0 <= value <= 180):
            raise ValueError('Command outside hardware range')
        payload.extend(struct.pack('<BBh', kind, channel, int(round(value * 10))))
    return packet(COMMAND, robot, board, bytes(payload))


def decode_commands(payload):
    if not payload or len(payload) % 4 or len(payload) > 40:
        raise ValueError('Malformed commands')
    result, seen = [], set()
    for offset in range(0, len(payload), 4):
        kind, channel, value = struct.unpack('<BBh', payload[offset:offset+4])
        integer(kind, 0, 1)
        integer(channel, 0, 1 if kind else 7)
        port = (kind, channel)
        if port in seen:
            raise ValueError('Duplicate command channel')
        seen.add(port)
        result.append((kind, channel, value / 10))
    return result


def telemetry(robot, board, acceleration, heading):
    return packet(TELEMETRY, robot, board, struct.pack('<hhhh', acceleration[0], acceleration[1], acceleration[2], heading))


def decode_telemetry(payload):
    if len(payload) != 8:
        raise ValueError('Malformed telemetry')
    return struct.unpack('<hhhh', payload)


def configure(radio, config):
    radio.off()
    radio.config(group=config['group'], channel=config['channel'], length=251, queue=6)
    radio.on()
