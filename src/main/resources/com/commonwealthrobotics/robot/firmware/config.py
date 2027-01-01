"""Strict configuration validation shared by host tests and MicroPython."""
import json
from AbstractLink import AbstractLink, number


def integer(value, low, high):
    if type(value) is not int or not low <= value <= high:
        raise ValueError('Integer outside range')
    return value


def identifier(value):
    if not isinstance(value, str) or not 1 <= len(value.encode('utf-8')) <= 32:
        raise ValueError('ID must be 1..32 UTF-8 bytes')
    return value


def validate_radio(config):
    integer(config['group'], 0, 255)
    integer(config['channel'], 0, 83)


def matrix(value):
    if len(value) != 4 or any(len(row) != 4 for row in value):
        raise ValueError('Expected 4x4 matrix')
    for row in value:
        for item in row:
            number(item)
    if value[3] != [0, 0, 0, 1]:
        raise ValueError('Expected homogeneous transform')


def validate_links(links, boards):
    names, ports = set(), set()
    for link in links:
        name = link['name']
        if not isinstance(name, str) or not name or name in names:
            raise ValueError('Missing or duplicate link name')
        names.add(name)
        if link['board'] not in boards or link['kind'] not in ('revolute', 'prismatic', 'motor'):
            raise ValueError('Unknown board or link kind')
        channel = integer(link['channel'], 0, 1 if link['kind'] == 'motor' else 7)
        port = (link['board'], link['kind'] == 'motor', channel)
        if port in ports:
            raise ValueError('Duplicate hardware channel')
        ports.add(port)
        calibration = AbstractLink(link)
        low, high = (-100, 100) if link['kind'] == 'motor' else (0, 180)
        if not low <= calibration.lower <= calibration.upper <= high:
            raise ValueError('Calibration exceeds hardware range')
    return names


def validate_robot(config):
    if config['schema_version'] != 1:
        raise ValueError('Unsupported schema')
    identifier(config['id'])
    validate_radio(config['radio'])
    boards = set()
    for board in config['boards']:
        name = identifier(board['id'])
        if name in boards or board['type'] != 'wukong' or board['servo_count'] != 8:
            raise ValueError('Unsupported or duplicate controller board')
        boards.add(name)
    names = validate_links(config['links'], boards)
    limbs = set()
    for limb in config['limbs']:
        if limb['name'] in limbs or len(limb['links']) != len(limb['dh']) or not limb['links']:
            raise ValueError('Invalid limb chain')
        limbs.add(limb['name'])
        if len(set(limb['links'])) != len(limb['links']) or any(name not in names for name in limb['links']):
            raise ValueError('Invalid limb link reference')
        for dh in limb['dh']:
            for field in ('theta', 'd', 'r', 'alpha'):
                number(dh[field])
        for field in ('base_transform', 'tip_transform'):
            if field in limb:
                matrix(limb[field])
    for field in ('robot_to_fiducial', 'fiducial_to_global', 'imu_from_centroid'):
        if field in config:
            matrix(config[field])
    return config


def validate_controller(config):
    if config['schema_version'] != 1 or not config['robots']:
        raise ValueError('Controller needs schema 1 and robots')
    ids, routes = set(), set()
    for robot in config['robots']:
        validate_robot(robot)
        route = (robot['radio']['group'], robot['radio']['channel'])
        if robot['id'] in ids or route in routes:
            raise ValueError('Robots require unique IDs and radio routes')
        ids.add(robot['id'])
        routes.add(route)
    return config


def validate_receiver(config):
    if config['schema_version'] != 1 or config['servo_count'] != 8:
        raise ValueError('Unsupported receiver')
    identifier(config['board'])
    identifier(config['robot'])
    validate_radio(config['radio'])
    validate_links(config['links'], {config['board']})
    return config


def load(path, inline_json=None):
    try:
        with open(path) as stream:
            return json.load(stream)
    except OSError:
        if inline_json is None:
            raise ValueError('Missing config file: ' + path)
        return json.loads(inline_json)
