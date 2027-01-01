"""ELECFREAKS joystick:bit pins verified against joystickbit.ts."""


class JoystickBit:
    def __init__(self, microbit):
        self.device = microbit
        microbit.pin0.write_digital(0)
        microbit.pin16.write_digital(1)
        self.buttons = (microbit.pin12, microbit.pin13, microbit.pin14, microbit.pin15)
        for pin in self.buttons:
            pin.set_pull(pin.PULL_UP)

    def axes(self):
        return ((self.device.pin1.read_analog() - 512) / 512, (self.device.pin2.read_analog() - 512) / 512)

    def pressed(self, index):
        return self.buttons[index].read_digital() == 0

    def vibration(self, enabled):
        self.device.pin16.write_digital(0 if enabled else 1)
