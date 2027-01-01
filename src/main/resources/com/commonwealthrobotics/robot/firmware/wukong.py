"""WuKong packets from elecfreaks/pxt-wukong main.ts; no MakeCode runtime."""
from AbstractLink import number


class WuKong:
    SERVO_REGISTERS = (3, 4, 5, 6, 7, 8, 9, 16)

    def __init__(self, i2c):
        self.i2c = i2c

    def servo(self, channel, angle):
        if type(channel) is not int or not 0 <= channel < 8 or not 0 <= number(angle) <= 180:
            raise ValueError('Invalid servo command')
        self.i2c.write(0x10, bytes((self.SERVO_REGISTERS[channel], int(angle), 0, 0)))

    def motor(self, channel, speed):
        if type(channel) is not int or not 0 <= channel < 2 or not -100 <= number(speed) <= 100:
            raise ValueError('Invalid motor command')
        self.i2c.write(0x10, bytes((channel + 1, 2 if speed < 0 else 1, int(abs(speed)), 0)))
