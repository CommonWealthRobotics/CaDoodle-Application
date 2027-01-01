"""Copy to main.py on the joystick:bit micro:bit V2."""
import microbit
import radio
from time import ticks_ms, ticks_diff
from config import load
from controller import Controller
from joystickbit import JoystickBit

# Optional replacement for controller_config.json; use a JSON string, not a dict;
INLINE_CONFIG = None


def main():
    controller = Controller(load('controller_config.json', INLINE_CONFIG), radio)
    joystick = JoystickBit(microbit)
    last_tick = ticks_ms()
    now = 0
    selected = 0
    print('A: enable drive; B: disable; C: select next robot while disabled')
    was_next = False
    while True:
        current = ticks_ms()
        elapsed = ticks_diff(current, last_tick)
        last_tick = current
        now += elapsed
        if microbit.button_b.was_pressed() and controller.driver is not None:
            controller.driver.disconnect()
            controller.driver = None
        next_robot = joystick.pressed(0)
        if next_robot and not was_next and controller.driver is None:
            selected = (selected + 1) % len(controller.config['robots'])
            controller.select_robot(selected)
            print('Selected:', controller.robot['id'])
        was_next = next_robot
        if microbit.button_a.was_pressed() and controller.driver is None:
            try:
                controller.enable_drive(now)
            except ValueError as error:
                print('Drive unavailable:', error)
        try:
            controller.poll()
            if controller.driver is not None:
                x, y = joystick.axes()
                mapping = controller.robot['drive'].get('joystick', {'linear_mm_s': 20, 'yaw_deg_s': 30, 'deadband': 0.1})
                x = 0 if abs(x) <= mapping['deadband'] else x
                y = 0 if abs(y) <= mapping['deadband'] else y
                controller.driver.drive_velocity(y * mapping['linear_mm_s'], 0, x * mapping['yaw_deg_s'], elapsed / 1000, now)
                controller.driver.tick(now)
        except ValueError as error:
            print('Rejected:', error)
        microbit.sleep(20)


if __name__ == '__main__':
    main()
