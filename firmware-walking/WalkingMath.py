"""Bowler default ZYX/vector-operator transforms; distances mm, angles degrees."""
import math
from TransformNR import TransformNR


def copy_transform(value):
    matrix = value.matrix if hasattr(value, 'matrix') else value
    return TransformNR(matrix=[list(row) for row in matrix])


def rotation(tilt=0, azimuth=0, elevation=0, x=0, y=0, z=0):
    if not -90 <= elevation <= 90:
        raise ValueError('Bowler elevation must be within [-90, 90]')
    r, a, e = [math.radians(v) for v in (tilt, azimuth, elevation)]
    cr, sr, ca, sa, ce, se = math.cos(r), math.sin(r), math.cos(a), math.sin(a), math.cos(e), math.sin(e)
    return TransformNR(matrix=[
        [ca*ce, ca*se*sr-sa*cr, ca*se*cr+sa*sr, x],
        [sa*ce, sa*se*sr+ca*cr, sa*se*cr-ca*sr, y],
        [-se, ce*sr, ce*cr, z], [0, 0, 0, 1]])


def angles(value):
    m = value.matrix
    # Java jitters singular Euler decompositions; reject instead of random motion;
    if abs(m[2][0]) > 0.9999999999:
        raise ValueError('Singular Bowler ZYX rotation')
    return (math.degrees(math.atan2(m[2][1], m[2][2])),
            math.degrees(math.atan2(m[1][0], m[0][0])),
            math.degrees(math.asin(max(-1, min(1, -m[2][0])))))


def scale_transform(value, scale):
    tilt, azimuth, elevation = angles(value)
    return rotation(tilt*scale, azimuth*scale, elevation*scale,
                    value.getX()*scale, value.getY()*scale, value.getZ()*scale)


def java_round(value):
    return int(math.floor(value + 0.5))
