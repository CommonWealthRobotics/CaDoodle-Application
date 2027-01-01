"""Bowler calibrated link conversion; bounds are device units."""
import math


def number(value):
    if isinstance(value, bool) or not isinstance(value, (int, float)) or (value != value or abs(value) == float('inf')):
        raise ValueError("Expected finite number")
    return value


class AbstractLink:
    def __init__(self, config):
        self.config = config
        self.scale = number(config['scale'])
        self.offset = number(config['offset'])
        self.lower = number(config['lower'])
        self.upper = number(config['upper'])
        if self.scale == 0 or self.lower > self.upper:
            raise ValueError("Invalid calibration")

    def toEngineeringUnits(self, value):
        return (number(value) - self.offset) * self.scale

    def toLinkUnits(self, value):
        result = number(value) / self.scale + self.offset
        if not self.lower <= result <= self.upper:
            raise ValueError("Joint target outside calibrated limits")
        return result
