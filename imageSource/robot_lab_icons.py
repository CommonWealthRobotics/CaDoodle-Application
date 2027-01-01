"""Draw original Robot Lab icons; requires Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
NAMES = ("robot-parts", "robot-firmware", "robot-firmware-folder", "robot-firmware-thonny")


def draw_icon(name, dark):
    image = Image.new("RGBA", (256, 256))
    pen = ImageDraw.Draw(image)
    ink = "#dce8ff" if dark else "#16294c"
    accent = "#89b4ff" if dark else "#356bc4"
    def line(points, fill=ink, width=10):
        pen.line([(x * 4, y * 4) for x, y in points], fill=fill, width=width, joint="curve")
    def box(bounds, fill=None, outline=ink):
        pen.rounded_rectangle(tuple(v * 4 for v in bounds), radius=8, fill=fill, outline=outline, width=9)
    if name == "robot-parts":
        for x, y in ((7, 7), (35, 7), (7, 35), (35, 35)):
            box((x, y, x + 22, y + 22), accent)
            line(((x + 7, y + 6), (x + 15, y + 6)), ink, 7)
    elif name == "robot-firmware":
        box((17, 17, 47, 47), accent)
        for p in (23, 32, 41):
            for points in (((p, 7), (p, 17)), ((p, 47), (p, 57)), ((7, p), (17, p)), ((47, p), (57, p))):
                line(points)
        line(((28, 24), (23, 32), (28, 40)), ink, 8)
        line(((36, 24), (41, 32), (36, 40)), ink, 8)
    elif name == "robot-firmware-folder":
        pen.polygon([(24, 72), (24, 44), (100, 44), (124, 72), (232, 72), (232, 212), (24, 212)], fill=accent)
        line(((6, 18), (6, 11), (25, 11), (31, 18), (58, 18), (58, 53), (6, 53), (6, 18)))
        line(((7, 26), (57, 26)))
    else:
        box((7, 9, 57, 55))
        line(((8, 20), (56, 20)))
        line(((17, 29), (24, 36), (17, 43)), accent, 12)
        line(((30, 43), (44, 43)), accent, 12)
    return image.resize((64, 64), Image.Resampling.LANCZOS)


if __name__ == "__main__":
    for variant in ("light", "dark"):
        target = ROOT / "src/main/resources/com/commonwealthrobotics" / variant
        target.mkdir(parents=True, exist_ok=True)
        for name in NAMES:
            draw_icon(name, variant == "dark").save(target / (name + ".png"))
