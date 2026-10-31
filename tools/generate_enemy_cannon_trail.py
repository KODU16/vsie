"""Author the enemy cannon's two-layer Photon trail from the existing AraTrail schema."""
from copy import deepcopy
from pathlib import Path
from uuid import NAMESPACE_URL, uuid5
import nbtlib as n

ROOT = Path(__file__).resolve().parents[1]
FX = ROOT / "src/main/resources/assets/vsie/fx"


def constant_color(argb):
    # Photon stores its ARGB color in a signed NBT integer.
    signed = argb if argb < 0x80000000 else argb - 0x100000000
    return n.Compound({"type": n.String("color"), "data": n.Compound({"number": n.Int(signed)})})


def main():
    source = n.load(FX / "missile_trail.fx")
    objects = []
    for name, color, width, order in [("gold_halo", 0xFFFFE000, 0.28, 0), ("warm_core", 0xFFFFFFB5, 0.10, 1)]:
        obj = deepcopy(source["fxData"]["fxObjects"][0])
        data = obj["data"]
        data["name"] = n.String(name)
        data["transform"]["id"] = n.String(str(uuid5(NAMESPACE_URL, "vsie/enemy_cannon_tracer/" + name)))
        data["transform"]["localScale"] = n.List[n.Float]([1, 1, 1])
        config = data["config"]
        config["time"] = n.Float(24 / 140)
        config["thickness"] = n.Float(width)
        config["timeInterval"] = n.Float(0.01)
        config["minDistance"] = n.Float(0.05)
        config["initialColor"] = constant_color(color)["data"]["number"]
        config["physicsSetting"]["_enable"] = n.Byte(0)
        # Both layers follow CBC's original tracer texture palette; fade at the old end of the ribbon.
        config["colorOverTime"] = constant_color(0xFFFFFFFF)
        config["colorOverSegmentTime"] = constant_color(0xFFFFFFFF)
        # The initial color already carries the palette; multiplying another tint would darken the tracer.
        rgb = [1.0, 1.0, 1.0]
        config["colorOverLength"] = n.Compound({"type": n.String("gradient"), "data": n.Compound({
            "gradientColor": n.Compound({"a": n.List[n.Float]([0, 0, 0.25, 0.3, 1, 1]),
                "rgb": n.List[n.Float]([0, *rgb, 1, *rgb])})})})
        config["renderer"]["orderInLayer"] = n.Int(order)
        for material in config["renderer"]["materials"]["payload"]:
            material["cull"] = n.Byte(0)
            material["material"]["data"]["discardThreshold"] = n.Float(0.001)
            material["blendMode"]["dstColorFactor"] = n.String("ONE")
        objects.append(obj)
    output = n.File({"fxData": n.Compound({"fxObjects": n.List[n.Compound](objects)})})
    output.save(FX / "enemy_cannon_tracer.fx", gzipped=True)
    # Verify the written asset rather than only the in-memory authoring data.
    saved = n.load(FX / "enemy_cannon_tracer.fx")["fxData"]["fxObjects"]
    assert len(saved) == 2
    assert [int(o["data"]["config"]["initialColor"]) & 0xFFFFFFFF for o in saved] == [0xFFFFE000, 0xFFFFFFB5]
    assert all(float(o["data"]["config"]["time"]) < 0.2 for o in saved)
    print("Photon trail generated and verified: gold halo + warm core")


if __name__ == "__main__":
    main()
