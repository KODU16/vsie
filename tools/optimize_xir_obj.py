"""Conservative palette-OBJ cleanup; run with Blender --background --python.

Only identical position/UV/normal/material vertices are welded. Planar edges
are dissolved without moving vertices; OBJ parts and external pivots stay intact.
"""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
import sys

import bmesh
from mathutils import Vector
from mathutils.bvhtree import BVHTree


def read_obj(path):
    positions, uvs, normals, faces = [], [], [], []
    material = ""
    for line in path.read_text(encoding="utf-8").splitlines():
        p = line.split()
        if not p:
            continue
        if p[0] == "v":
            positions.append(tuple(map(float, p[1:4])))
        elif p[0] == "vt":
            uvs.append(tuple(map(float, p[1:3])))
        elif p[0] == "vn":
            normals.append(tuple(map(float, p[1:4])))
        elif p[0] == "usemtl":
            material = p[1]
        elif p[0] == "f":
            corners = []
            for token in p[1:]:
                a = list(map(int, token.split("/")))
                if len(a) != 3 or min(a) <= 0:
                    raise ValueError("Expected positive v/vt/vn palette OBJ indices")
                corners.append((positions[a[0]-1], uvs[a[1]-1], normals[a[2]-1]))
            if len(corners) != 3 or len({c[1] for c in corners}) != 1:
                raise ValueError("This tool requires triangles with constant palette UVs")
            faces.append((material, corners))
    return positions, faces


def bounds(points):
    return [[min(p[i] for p in points) for i in range(3)],
            [max(p[i] for p in points) for i in range(3)]]


def optimize(path, output, angle_limit):
    positions, source = read_obj(path)
    bm = bmesh.new()
    normal_layer = bm.verts.layers.float_vector.new("source_normal")
    uv_layer = bm.verts.layers.float_vector.new("source_uv")
    vertices, materials, seen = {}, {}, set()
    removed = collections.Counter()
    reference_vertices, reference_faces = [], []
    for material, corners in source:
        a, b, c = [Vector(v[0]) for v in corners]
        if (b-a).cross(c-a).length_squared <= 1e-24:
            removed["degenerate"] += 1
            continue
        # Preserve winding: opposite-facing sheets are never treated as duplicates.
        key = (material, min(tuple(corners[i:]+corners[:i]) for i in range(3)))
        if key in seen:
            removed["duplicate"] += 1
            continue
        seen.add(key)
        vs = []
        for position, uv, normal in corners:
            key = (position, uv, normal, material)
            if key not in vertices:
                v = bm.verts.new(position)
                v[normal_layer] = normal
                v[uv_layer] = (*uv, 0)
                vertices[key] = v
            vs.append(vertices[key])
        if material not in materials:
            materials[material] = len(materials)
        try:
            face = bm.faces.new(vs)
            face.material_index = materials[material]
        except ValueError:
            removed["duplicate_topology"] += 1
            continue
        reference_faces.append(tuple(range(len(reference_vertices), len(reference_vertices)+3)))
        reference_vertices.extend(v[0] for v in corners)
    bm.normal_update()
    before_clean = len(bm.faces)
    # Only virtually coplanar faces are joined; palette and custom-normal seams
    # are already separate topology, so color boundaries cannot be dissolved.
    bmesh.ops.dissolve_limit(bm, angle_limit=angle_limit, use_dissolve_boundaries=False,
                             verts=list(bm.verts), edges=list(bm.edges),
                             delimit={"MATERIAL", "NORMAL"})
    bmesh.ops.triangulate(bm, faces=list(bm.faces), quad_method="BEAUTY", ngon_method="EAR_CLIP")
    bm.normal_update()
    bm.verts.index_update()
    bm.verts.ensure_lookup_table()
    names = list(materials)
    output_faces = list(bm.faces)
    used = sorted({v for f in output_faces for v in f.verts}, key=lambda v: v.index)
    index = {v: i+1 for i, v in enumerate(used)}
    out_points = [tuple(v.co) for v in used]
    output_triangles = [tuple(index[v]-1 for v in f.verts) for f in output_faces]
    # Bidirectional surface samples detect accidental holes or triangulation bridges.
    old_bvh = BVHTree.FromPolygons(reference_vertices, reference_faces, all_triangles=True)
    new_bvh = BVHTree.FromPolygons(out_points, output_triangles, all_triangles=True)
    def surface_error(points, triangles, target):
        error = 0.0
        for tri in triangles:
            a,b,c = [Vector(points[i]) for i in tri]
            for p in ((a+b+c)/3, (a+b)/2, (a+c)/2, (b+c)/2):
                hit = target.find_nearest(p)
                if hit is None or hit[0] is None:
                    raise ValueError("Missing reference surface")
                error = max(error, hit[3])
        return error
    forward_error = surface_error(reference_vertices, reference_faces, new_bvh)
    reverse_error = surface_error(out_points, output_triangles, old_bvh)
    if max(forward_error, reverse_error) > 0.003:
        raise ValueError(f"Surface changed: {forward_error}, {reverse_error}")
    old_bounds, new_bounds = bounds(positions), bounds(out_points)
    if max(abs(old_bounds[j][i]-new_bounds[j][i]) for j in range(2) for i in range(3)) > 2e-5:
        raise ValueError("Bounds changed")
    lines = ["# AeroIE conservative planar cleanup; coordinates and bone parts preserved",
             "mtllib " + path.with_suffix(".mtl").name]
    for v in used:
        lines.append("v " + " ".join(f"{x:.6f}" for x in v.co))
    for v in used:
        lines.append("vt " + " ".join(f"{x:.6f}" for x in v[uv_layer][:2]))
    for v in used:
        lines.append("vn " + " ".join(f"{x:.6f}" for x in v[normal_layer]))
    for mat in range(len(names)):
        lines.append("usemtl " + names[mat])
        for face in output_faces:
            if face.material_index == mat:
                lines.append("f " + " ".join(f"{index[v]}/{index[v]}/{index[v]}" for v in face.verts))
    output.write_text("\n".join(lines)+"\n", encoding="utf-8")
    result = dict(part=path.name, source_triangles=len(source), cleaned_triangles=before_clean,
                  output_triangles=len(output_faces), removed=dict(removed),
                  source_bytes=path.stat().st_size, output_bytes=output.stat().st_size,
                  bounds_before=old_bounds, bounds_after=new_bounds,
                  surface_error_blocks=[forward_error,reverse_error],
                  source_sha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                  output_sha256=hashlib.sha256(output.read_bytes()).hexdigest())
    bm.free()
    return result


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("directory", type=Path)
    parser.add_argument("--suffix", default=".optimized.obj")
    parser.add_argument("--angle", type=float, default=1e-6,
                        help="Planar dissolve angle in radians; keep small for hard-surface parts")
    args = parser.parse_args(sys.argv[sys.argv.index("--")+1:])
    report = []
    for name in ("base", "turret", "gun"):
        result = optimize(args.directory/(name+".obj"), args.directory/(name+args.suffix), args.angle)
        report.append(result)
        print(json.dumps(result), flush=True)
    (args.directory/"obj_optimization_report.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")


if __name__ == "__main__":
    main()

