"""Copy to main.py on each WuKong micro:bit V2; receiver_config selects its ID."""
import microbit
import radio
from config import load
from receiver import Receiver
from wukong import WuKong

INLINE_CONFIG = None


def main():
    receiver = Receiver(load('receiver_config.json', INLINE_CONFIG), radio, WuKong(microbit.i2c), microbit.accelerometer, microbit.compass)
    while True:
        try:
            receiver.poll()
        except (ValueError, UnicodeError) as error:
            print('Rejected:', error)
        microbit.sleep(5)


if __name__ == '__main__':
    main()
