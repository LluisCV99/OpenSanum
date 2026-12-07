#!/usr/bin/env python3
"""
Reproducible 3D Anatomical Asset Pipeline for OpenSanum ("Quiet Clinical 3D").

Builds lightweight, smooth-shaded glTF 2.0 (.glb) meshes:
  - Body Shells (neutral / male / female, LOD0 & LOD1, OPAQUE):
      MakeHuman CC0 body mesh (below y=1.50) seamlessly joined with a 100%
      smooth, featureless sculptural mannequin head & chin.
  - Ghost Silhouette (neutral / male / female, BLEND, single-sided):
      Lightweight translucent faceless shell used in Internal Organs mode.
  - Studio Stage (studio_stage.glb):
      Subtle precision floor disc + ring under the feet for 360-degree grounding.
  - Internal Organs (LOD0 & LOD1, OPAQUE):
      14 cohesive, watertight parametric schematic organs with verified outward winding.

Coordinate convention:
  - Standing human facing +Z (anterior), +Y up (soles at y = 0.0, crown at y = 1.75).
  - Anatomical Right (_right) is at -X; Anatomical Left (_left) is at +X.
  - Smooth normals are computed on the continuous welded body mesh BEFORE partitioning
    into selectable region sub-meshes so neutral rendering is 100% seamless.
"""

import argparse
from collections import Counter, defaultdict
import json
import math
import struct
import urllib.request
from pathlib import Path

CACHE_DIR = Path("build/anatomy-sources")

MAKEHUMAN_BASE_URL = "https://raw.githubusercontent.com/makehumancommunity/makehuman/master/makehuman/data/3dobjs/base.obj"
MAKEHUMAN_MALE_URL = "https://raw.githubusercontent.com/makehumancommunity/makehuman/master/makehuman/data/targets/macrodetails/caucasian-male-young.target"
MAKEHUMAN_FEMALE_URL = "https://raw.githubusercontent.com/makehumancommunity/makehuman/master/makehuman/data/targets/macrodetails/caucasian-female-young.target"

CANONICAL_SHELL_NODES = {
    "head_neck",
    "eyes_right",
    "eyes_left",
    "ears_right",
    "ears_left",
    "oral_dental",
    "cervical_spine",
    "chest_wall",
    "breast_right",
    "breast_left",
    "thoracic_spine",
    "abdominal_wall",
    "lumbar_spine",
    "pelvis",
    "hip_right",
    "hip_left",
    "sacrum",
    "shoulder_right",
    "shoulder_left",
    "upper_arm_right",
    "upper_arm_left",
    "elbow_right",
    "elbow_left",
    "forearm_wrist_hand_right",
    "forearm_wrist_hand_left",
    "thigh_right",
    "thigh_left",
    "knee_right",
    "knee_left",
    "lower_leg_ankle_foot_right",
    "lower_leg_ankle_foot_left",
}

CANONICAL_ORGAN_NODES = {
    "brain",
    "thyroid",
    "heart",
    "lungs_right",
    "lungs_left",
    "liver",
    "gallbladder",
    "stomach",
    "pancreas",
    "intestines",
    "kidney_right",
    "kidney_left",
    "bladder",
    "pelvic_organs",
}


def download_cached(url: str, filename: str) -> Path:
    CACHE_DIR.mkdir(parents=True, exist_ok=True)
    dest = CACHE_DIR / filename
    if not dest.exists() or dest.stat().st_size == 0:
        print(f"Downloading {filename}...")
        req = urllib.request.Request(url, headers={"User-Agent": "OpenSanum-AssetPipeline/4.0"})
        with urllib.request.urlopen(req, timeout=60) as resp:
            dest.write_bytes(resp.read())
    return dest


def _normalize(v):
    length = math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
    if length < 1e-8:
        return (0.0, 1.0, 0.0)
    return (v[0] / length, v[1] / length, v[2] / length)


def _sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def _dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def _cross(a, b):
    return (
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )


def _smoothstep(edge0: float, edge1: float, x: float) -> float:
    t = max(0.0, min(1.0, (x - edge0) / max(edge1 - edge0, 1e-6)))
    return t * t * (3.0 - 2.0 * t)


def compute_smooth_normals(positions, triangles):
    normals = [[0.0, 0.0, 0.0] for _ in range(len(positions))]
    for ia, ib, ic in triangles:
        pa, pb, pc = positions[ia], positions[ib], positions[ic]
        ab = (pb[0] - pa[0], pb[1] - pa[1], pb[2] - pa[2])
        ac = (pc[0] - pa[0], pc[1] - pa[1], pc[2] - pa[2])
        nx = ab[1] * ac[2] - ab[2] * ac[1]
        ny = ab[2] * ac[0] - ab[0] * ac[2]
        nz = ab[0] * ac[1] - ab[1] * ac[0]
        for idx in (ia, ib, ic):
            normals[idx][0] += nx
            normals[idx][1] += ny
            normals[idx][2] += nz
    return [_normalize(n) for n in normals]


def signed_volume(positions, triangles) -> float:
    vol = 0.0
    for ia, ib, ic in triangles:
        pa, pb, pc = positions[ia], positions[ib], positions[ic]
        vol += _dot(pa, _cross(pb, pc))
    return vol / 6.0


def decimate_mesh(positions, normals, triangles, cell_size: float, extra_positions=None):
    """Fast grid-based vertex clustering preserving smooth normals (and optional pre-pose coords)."""
    if cell_size <= 0.0:
        if extra_positions is not None:
            return positions, normals, triangles, extra_positions
        return positions, normals, triangles
    cell_map = {}
    old_to_new = [0] * len(positions)
    accum_pos = []
    accum_extra = [] if extra_positions is not None else None
    accum_nrm = []
    accum_cnt = []

    for i, (px, py, pz) in enumerate(positions):
        key = (round(px / cell_size), round(py / cell_size), round(pz / cell_size))
        if key not in cell_map:
            idx = len(accum_pos)
            cell_map[key] = idx
            accum_pos.append([px, py, pz])
            if accum_extra is not None:
                ex, ey, ez = extra_positions[i]
                accum_extra.append([ex, ey, ez])
            nx, ny, nz = normals[i]
            accum_nrm.append([nx, ny, nz])
            accum_cnt.append(1)
        else:
            idx = cell_map[key]
            accum_pos[idx][0] += px
            accum_pos[idx][1] += py
            accum_pos[idx][2] += pz
            if accum_extra is not None:
                ex, ey, ez = extra_positions[i]
                accum_extra[idx][0] += ex
                accum_extra[idx][1] += ey
                accum_extra[idx][2] += ez
            nx, ny, nz = normals[i]
            accum_nrm[idx][0] += nx
            accum_nrm[idx][1] += ny
            accum_nrm[idx][2] += nz
            accum_cnt[idx] += 1
        old_to_new[i] = idx

    new_positions = [
        (p[0] / c, p[1] / c, p[2] / c) for p, c in zip(accum_pos, accum_cnt)
    ]
    new_normals = [_normalize(n) for n in accum_nrm]
    new_tris = []
    seen_tris = set()
    for ia, ib, ic in triangles:
        na, nb, nc = old_to_new[ia], old_to_new[ib], old_to_new[ic]
        if na == nb or nb == nc or nc == na:
            continue
        tri_key = tuple(sorted((na, nb, nc)))
        if tri_key in seen_tris:
            continue
        seen_tris.add(tri_key)
        new_tris.append((na, nb, nc))
    if accum_extra is not None:
        new_extra = [(p[0] / c, p[1] / c, p[2] / c) for p, c in zip(accum_extra, accum_cnt)]
        return new_positions, new_normals, new_tris, new_extra
    return new_positions, new_normals, new_tris


def _make_mannequin_head(
    sex: str,
    neck_z: float = -0.001,
    neck_rx: float = 0.053,
    neck_rz: float = 0.049,
    u_segs: int = 32,
    v_segs: int = 22,
):
    """
    Generates a 100% smooth, featureless sculptural mannequin head + jaw + chin
    with zero eyes, nose, lips, or ears, fitting seamlessly into the morphed neck.
    """
    sex_w = 0.94 if sex == "female" else (1.04 if sex == "male" else 0.99)
    y_bot = 1.495
    y_top = 1.750

    positions = []
    tris = []

    ring_starts = []
    for iv in range(0, v_segs):
        t = iv / v_segs
        y = y_bot + (y_top - y_bot) * (0.5 * t + 0.5 * (1.0 - math.cos(t * math.pi)) * 0.5)
        dome = math.sqrt(max(0.0, 1.0 - ((y - 1.655) / (y_top - 1.655)) ** 2)) if y > 1.655 else 1.0

        # Neck base at y_bot matches MakeHuman's morphed neck ring (neck_rx, neck_rz)
        jaw_t = _smoothstep(1.525, 1.595, y)
        cheek_t = _smoothstep(1.565, 1.645, y)
        base_rx = neck_rx * (1.0 - 0.04 * _smoothstep(1.495, 1.524, y))
        target_head_rx = 0.073 * sex_w
        rx = (base_rx + (target_head_rx - base_rx) * jaw_t + 0.004 * cheek_t) * dome

        chin_up = _smoothstep(1.522, 1.556, y)
        face_flat = _smoothstep(1.560, 1.645, y)
        rz_front = (neck_rz + (0.091 - neck_rz) * chin_up - 0.004 * face_flat) * dome
        chin_pinch = 0.22 * _smoothstep(1.522, 1.552, y) * (1.0 - _smoothstep(1.555, 1.605, y))

        occ_t = _smoothstep(1.520, 1.625, y)
        rz_back = (neck_rz + (0.095 - neck_rz) * occ_t) * dome
        z_center = neck_z - 0.004 * _smoothstep(1.660, 1.750, y)

        ring_start = len(positions)
        ring_starts.append(ring_start)
        for iu in range(u_segs):
            ang = 2.0 * math.pi * iu / u_segs
            ca = math.cos(ang)
            sa = math.sin(ang)
            rz = rz_front if sa >= 0.0 else rz_back
            x_scale = 1.0 - (chin_pinch * max(0.0, sa) * (1.0 - 0.4 * abs(ca)))
            px = rx * x_scale * ca
            pz = z_center + rz * sa
            positions.append((px, y, pz))

    top_pole_idx = len(positions)
    positions.append((0.0, y_top, neck_z - 0.004))

    # Side rings (outward CCW)
    for iv in range(len(ring_starts) - 1):
        ra = ring_starts[iv]
        rb = ring_starts[iv + 1]
        for iu in range(u_segs):
            iu_next = (iu + 1) % u_segs
            a, b = ra + iu, ra + iu_next
            c, d = rb + iu, rb + iu_next
            tris.append((a, c, d))
            tris.append((a, d, b))

    # Top cap fan (outward normal pointing +Y)
    r_last = ring_starts[-1]
    for iu in range(u_segs):
        iu_next = (iu + 1) % u_segs
        tris.append((r_last + iu, top_pole_idx, r_last + iu_next))

    if signed_volume(positions, tris) < 0.0:
        tris = [(a, c, b) for a, b, c in tris]

    normals = compute_smooth_normals(positions, tris)
    return positions, normals, tris


def _apply_relaxed_arm_pose(positions, tris, sex: str):
    """
    Smoothly adducts both arms inward from the wide MakeHuman A-pose into a
    natural, relaxed standing posture using harmonic Laplacian skinning weights
    around the shoulder pivots. Returns posed positions (same vertex count/order).
    """
    n_verts = len(positions)
    neighbors = [set() for _ in range(n_verts)]
    for a, b, c in tris:
        neighbors[a].update((b, c))
        neighbors[b].update((a, c))
        neighbors[c].update((a, b))
    adj = [list(s) for s in neighbors]

    sx = 0.184 if sex == "male" else (0.165 if sex == "female" else 0.175)
    sy = 1.395 if sex == "male" else (1.375 if sex == "female" else 1.385)
    sz = -0.008 if sex == "male" else (-0.020 if sex == "female" else -0.014)
    theta_deg = 27.5 if sex == "male" else (25.5 if sex == "female" else 26.5)
    theta_rad = math.radians(theta_deg)

    posed = [list(p) for p in positions]

    for sign in (-1.0, 1.0):
        weights = [0.0] * n_verts
        pinned = [False] * n_verts
        for i, (px, py, pz) in enumerate(positions):
            x_side = px * sign
            if x_side <= 0.0 or py < 0.72:
                weights[i] = 0.0
                pinned[i] = True
            elif (py >= 1.44 and x_side <= 0.115) or (
                py < 1.26 and x_side <= 0.230
            ) or (
                1.26 <= py < 1.44 and x_side <= torso_half_width(py, sex) - 0.012
            ):
                weights[i] = 0.0
                pinned[i] = True
            elif x_side >= sx + 0.085:
                weights[i] = 1.0
                pinned[i] = True
            else:
                weights[i] = _smoothstep(sx - 0.02, sx + 0.07, x_side)

        # Harmonic Laplacian smoothing over unpinned shoulder/axilla transition verts
        free_verts = [i for i in range(n_verts) if not pinned[i] and adj[i]]
        for _ in range(45):
            for i in free_verts:
                nbrs = adj[i]
                weights[i] = sum(weights[j] for j in nbrs) / len(nbrs)

        piv_x = sign * sx
        for i, w in enumerate(weights):
            if w <= 1e-4:
                continue
            px, py, pz = positions[i]
            ang = w * theta_rad
            ca = math.cos(ang)
            sa = math.sin(ang)
            dx = px - piv_x
            dy = py - sy
            if sign > 0.0:
                nx = piv_x + (dx * ca + dy * sa)
                ny = sy + (-dx * sa + dy * ca)
            else:
                nx = piv_x + (dx * ca - dy * sa)
                ny = sy + (dx * sa + dy * ca)

            # Gentle secondary forward-Z relaxation on forearm/hand so hands hang along thighs
            nz = pz
            if py < 1.22 and w > 0.90:
                z_relax = 0.28 * _smoothstep(1.22, 1.00, py) * w
                nz = pz + (sz - pz) * z_relax

            posed[i][0] = nx
            posed[i][1] = ny
            posed[i][2] = nz

    return [tuple(p) for p in posed]


def load_makehuman_body(sex: str, return_pre_pose: bool = False):
    """
    Loads MakeHuman CC0 body mesh below y = 1.500, welds the 100% smooth
    sculptural mannequin head, and applies a natural relaxed arm pose.
    """
    obj_path = download_cached(MAKEHUMAN_BASE_URL, "base.obj")
    verts = []
    body_tris = []
    cur_group = None

    with obj_path.open("r", encoding="utf-8") as f:
        for line in f:
            if line.startswith("v "):
                parts = line.split()
                verts.append([float(parts[1]), float(parts[2]), float(parts[3])])
            elif line.startswith("g "):
                cur_group = line[2:].strip()
            elif line.startswith("f ") and cur_group == "body":
                idxs = [int(tok.split("/")[0]) - 1 for tok in line.split()[1:]]
                for k in range(1, len(idxs) - 1):
                    body_tris.append((idxs[0], idxs[k], idxs[k + 1]))

    def apply_target(url: str, cache_name: str, weight: float):
        target_path = download_cached(url, cache_name)
        with target_path.open("r", encoding="utf-8") as f:
            for line in f:
                s = line.strip()
                if not s or s.startswith("#"):
                    continue
                parts = s.split()
                if len(parts) >= 4:
                    v_idx = int(parts[0])
                    if 0 <= v_idx < len(verts):
                        verts[v_idx][0] += weight * float(parts[1])
                        verts[v_idx][1] += weight * float(parts[2])
                        verts[v_idx][2] += weight * float(parts[3])

    if sex == "male":
        apply_target(MAKEHUMAN_MALE_URL, "male_young.target", 1.0)
    elif sex == "female":
        apply_target(MAKEHUMAN_FEMALE_URL, "female_young.target", 1.0)
    else:
        apply_target(MAKEHUMAN_MALE_URL, "male_young.target", 0.5)
        apply_target(MAKEHUMAN_FEMALE_URL, "female_young.target", 0.5)

    used_indices = sorted({i for tri in body_tris for i in tri})
    remap = {old: new for new, old in enumerate(used_indices)}
    mesh_verts = [verts[i] for i in used_indices]
    remapped_body = [(remap[a], remap[b], remap[c]) for a, b, c in body_tris]

    xs = [v[0] for v in mesh_verts]
    ys = [v[1] for v in mesh_verts]
    min_y, max_y = min(ys), max(ys)
    scale = 1.75 / max(max_y - min_y, 1e-6)
    cx = 0.5 * (min(xs) + max(xs))

    # Center Z strictly on the trunk
    trunk_zs = [
        v[2]
        for v in mesh_verts
        if 0.85 <= (v[1] - min_y) * scale <= 1.42 and abs((v[0] - cx) * scale) <= 0.14
    ]
    cz = 0.5 * (min(trunk_zs) + max(trunk_zs))

    norm_positions = [
        ((v[0] - cx) * scale, (v[1] - min_y) * scale, (v[2] - cz) * scale)
        for v in mesh_verts
    ]

    # Trim MakeHuman head cleanly at y = 1.500 (just below chin overhang)
    trimmed_tris = [
        (a, b, c)
        for a, b, c in remapped_body
        if max(norm_positions[a][1], norm_positions[b][1], norm_positions[c][1]) <= 1.500
    ]
    used_body = sorted({i for tri in trimmed_tris for i in tri})
    body_remap = {old: new for new, old in enumerate(used_body)}
    body_pos = [list(norm_positions[i]) for i in used_body]
    body_tri_final = [(body_remap[a], body_remap[b], body_remap[c]) for a, b, c in trimmed_tris]

    neck_pts = [p for p in body_pos if 1.492 <= p[1] <= 1.500 and abs(p[0]) <= 0.07]
    neck_z = 0.5 * (min(p[2] for p in neck_pts) + max(p[2] for p in neck_pts))
    neck_rx = 0.5 * (max(p[0] for p in neck_pts) - min(p[0] for p in neck_pts))
    neck_rz = 0.5 * (max(p[2] for p in neck_pts) - min(p[2] for p in neck_pts))

    # Snap MakeHuman neck boundary vertices to nearest vertex of head's bottom ring (0..u_segs_head-1) and weld
    u_segs_head = 32
    head_pos, _, head_tris = _make_mannequin_head(
        sex,
        neck_z=neck_z,
        neck_rx=neck_rx,
        neck_rz=neck_rz,
        u_segs=u_segs_head,
        v_segs=22,
    )

    edge_cnt = defaultdict(int)
    for a, b, c in body_tri_final:
        for u, v in ((a, b), (b, c), (c, a)):
            edge_cnt[(min(u, v), max(u, v))] += 1
    neck_bnd = {
        idx
        for (u, v), cnt in edge_cnt.items()
        if cnt == 1
        for idx in (u, v)
        if body_pos[idx][1] >= 1.475
    }

    base = len(body_pos)
    combined_pos = [tuple(p) for p in body_pos] + list(head_pos)
    weld_map = {}
    for idx in neck_bnd:
        px, _, pz = body_pos[idx]
        ang = math.atan2(pz - neck_z, px)
        if ang < 0.0:
            ang += 2.0 * math.pi
        iu = round(ang / (2.0 * math.pi) * u_segs_head) % u_segs_head
        weld_map[idx] = base + iu

    combined_tris = [
        (weld_map.get(a, a), weld_map.get(b, b), weld_map.get(c, c))
        for a, b, c in body_tri_final
    ] + [(a + base, b + base, c + base) for a, b, c in head_tris]
    # Remove any degenerate triangles created by snapping multiple body verts to one head ring vert
    combined_tris = [(a, b, c) for a, b, c in combined_tris if a != b and b != c and c != a]

    pre_pose_pos = list(combined_pos)
    posed_pos = _apply_relaxed_arm_pose(pre_pose_pos, combined_tris, sex)
    combined_nrm = compute_smooth_normals(posed_pos, combined_tris)
    if return_pre_pose:
        return posed_pos, combined_nrm, combined_tris, pre_pose_pos
    return posed_pos, combined_nrm, combined_tris


def torso_half_width(y: float, sex: str) -> float:
    """Returns approximate anatomical half-width of torso/hips vs A-pose arms."""
    if y >= 1.44:
        return 0.115
    if y >= 1.30:
        t = (1.44 - y) / 0.14
        base = 0.175 if sex != "female" else 0.155
        return 0.115 + (base - 0.115) * t
    if y >= 1.15:
        return 0.210
    return 0.225


def arm_seam_x(y: float, sex: str) -> float:
    """Straight diagonal anatomical sleeve seam from clavicle (y=1.44) to armpit (y=1.26)."""
    if y < 1.25:
        return 0.225
    x_top = 0.120 if sex == "female" else 0.130
    x_bot = 0.180 if sex == "female" else 0.195
    t = (y - 1.26) / (1.44 - 1.26)
    return x_bot + (x_top - x_bot) * t


def _is_arm_pre_pose(px: float, py: float, sex: str) -> bool:
    if py < 0.72:
        return False
    if py < 1.25:
        return abs(px) > 0.225
    if py <= 1.48:
        return abs(px) > arm_seam_x(py, sex)
    return False


def clip_mesh_by_plane(positions, normals, tris, extra_positions, plane_fn, scope_fn):
    """
    Exact watertight triangle plane clipping.
    Splits triangles crossing plane_fn(pre_p, posed_p) == 0 within scope_fn(pre_c, posed_c),
    sharing edge-split vertices so neighboring triangles remain 100% crack-free.
    """
    pos = list(positions)
    nrm = list(normals)
    ext = list(extra_positions)
    out_tris = []
    edge_cache = {}

    def get_split(u: int, v: int, du: float, dv: float) -> int:
        key = (u, v) if u < v else (v, u)
        cached = edge_cache.get(key)
        if cached is not None:
            return cached
        t = du / (du - dv)
        t = max(0.0, min(1.0, t))
        pu, pv = pos[u], pos[v]
        eu, ev = ext[u], ext[v]
        nu, nv = nrm[u], nrm[v]
        idx = len(pos)
        pos.append((pu[0] + (pv[0] - pu[0]) * t, pu[1] + (pv[1] - pu[1]) * t, pu[2] + (pv[2] - pu[2]) * t))
        ext.append((eu[0] + (ev[0] - eu[0]) * t, eu[1] + (ev[1] - eu[1]) * t, eu[2] + (ev[2] - eu[2]) * t))
        nrm.append(_normalize((nu[0] + (nv[0] - nu[0]) * t, nu[1] + (nv[1] - nu[1]) * t, nu[2] + (nv[2] - nu[2]) * t)))
        edge_cache[key] = idx
        return idx

    eps = 1e-5
    for ia, ib, ic in tris:
        pa, pb, pc = pos[ia], pos[ib], pos[ic]
        ea, eb, ec = ext[ia], ext[ib], ext[ic]
        posed_c = ((pa[0] + pb[0] + pc[0]) / 3.0, (pa[1] + pb[1] + pc[1]) / 3.0, (pa[2] + pb[2] + pc[2]) / 3.0)
        pre_c = ((ea[0] + eb[0] + ec[0]) / 3.0, (ea[1] + eb[1] + ec[1]) / 3.0, (ea[2] + eb[2] + ec[2]) / 3.0)
        if not scope_fn(pre_c, posed_c):
            out_tris.append((ia, ib, ic))
            continue

        da = plane_fn(ea, pa)
        db = plane_fn(eb, pb)
        dc = plane_fn(ec, pc)
        if abs(da) < eps:
            da = 0.0
        if abs(db) < eps:
            db = 0.0
        if abs(dc) < eps:
            dc = 0.0

        if (da >= 0.0 and db >= 0.0 and dc >= 0.0) or (da <= 0.0 and db <= 0.0 and dc <= 0.0):
            out_tris.append((ia, ib, ic))
            continue

        # Case 1: exactly one vertex lies on the plane, the other two straddle it
        zero_rot = None
        if da == 0.0 and db * dc < 0.0:
            zero_rot = (ia, ib, ic, db, dc)
        elif db == 0.0 and dc * da < 0.0:
            zero_rot = (ib, ic, ia, dc, da)
        elif dc == 0.0 and da * db < 0.0:
            zero_rot = (ic, ia, ib, da, db)

        if zero_rot is not None:
            v0, v1, v2, d1, d2 = zero_rot
            m12 = get_split(v1, v2, d1, d2)
            out_tris.append((v0, v1, m12))
            out_tris.append((v0, m12, v2))
            continue

        # Case 2: one lone vertex on one side, two on the other
        if da * db < 0.0 and da * dc < 0.0:
            v0, v1, v2, d0, d1, d2 = ia, ib, ic, da, db, dc
        elif db * da < 0.0 and db * dc < 0.0:
            v0, v1, v2, d0, d1, d2 = ib, ic, ia, db, dc, da
        else:
            v0, v1, v2, d0, d1, d2 = ic, ia, ib, dc, da, db

        m01 = get_split(v0, v1, d0, d1)
        m02 = get_split(v0, v2, d0, d2)
        out_tris.append((v0, m01, m02))
        out_tris.append((m01, v1, v2))
        out_tris.append((m01, v2, m02))

    out_tris = [(a, b, c) for a, b, c in out_tris if a != b and b != c and c != a]
    return pos, nrm, out_tris, ext


def classify_body_triangle(
    pre_cx: float, pre_cy: float, pre_cz: float,
    posed_cx: float, posed_cy: float, posed_cz: float,
    sex: str,
) -> str:
    # 1. Head & neck
    if pre_cy >= 1.545:
        if 1.615 <= pre_cy <= 1.675 and pre_cz > 0.045 and 0.012 <= abs(pre_cx) <= 0.062:
            return "eyes_right" if pre_cx < 0 else "eyes_left"
        if 1.595 <= pre_cy <= 1.665 and abs(pre_cx) >= 0.058 and -0.045 <= pre_cz <= 0.040:
            return "ears_right" if pre_cx < 0 else "ears_left"
        if 1.545 <= pre_cy <= 1.605 and pre_cz > 0.045 and abs(pre_cx) <= 0.048:
            return "oral_dental"
        return "head_neck"

    # 2. Upper limbs (clean sleeve cut + straight horizontal posed-Y cuffs)
    if _is_arm_pre_pose(pre_cx, pre_cy, sex):
        side = "right" if pre_cx < 0 else "left"
        if posed_cy >= 1.295:
            return f"shoulder_{side}"
        if posed_cy >= 1.075:
            return f"upper_arm_{side}"
        if posed_cy >= 0.985:
            return f"elbow_{side}"
        return f"forearm_wrist_hand_{side}"

    if 1.445 <= pre_cy < 1.545:
        return "cervical_spine"

    # 3. Torso (Thorax, Abdomen, Pelvis)
    if pre_cy >= 1.200:
        if pre_cz < 0.0 and abs(pre_cx) <= 0.072:
            return "thoracic_spine"
        if pre_cz > 0.0 and 1.225 <= pre_cy <= 1.370 and 0.022 <= abs(pre_cx) <= 0.135:
            return "breast_right" if pre_cx < 0 else "breast_left"
        return "chest_wall"

    if pre_cy >= 0.975:
        if pre_cz < 0.0 and abs(pre_cx) <= 0.072:
            return "lumbar_spine"
        return "abdominal_wall"

    if pre_cy >= 0.815:
        if pre_cz < 0.0 and abs(pre_cx) <= 0.072:
            return "sacrum"
        if abs(pre_cx) >= 0.125:
            return "hip_right" if pre_cx < 0 else "hip_left"
        return "pelvis"

    # 4. Lower limbs
    side = "right" if pre_cx < 0 else "left"
    if pre_cy >= 0.535:
        return f"thigh_{side}"
    if pre_cy >= 0.420:
        return f"knee_{side}"
    return f"lower_leg_ankle_foot_{side}"


def _clip_all_region_planes(positions, normals, tris, pre_pose_pos, sex: str):
    """Clips mesh triangles along all 35 region boundary planes for razor-straight borders."""
    pos, nrm, cur_tris, pre = positions, normals, tris, pre_pose_pos

    # 1. Straight sleeve seams (Left and Right shoulders vs torso/neck) in pre-pose space
    for sign in (-1.0, 1.0):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, s=sign: (e[0] * s) - arm_seam_x(e[1], sex),
            scope_fn=lambda ec, pc, s=sign: 1.24 <= ec[1] <= 1.48 and ec[0] * s > 0.08,
        )

    # 2. Straight horizontal arm cuffs in posed space (strictly on arm triangles)
    for y_cut in (1.295, 1.075, 0.985):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, yc=y_cut: p[1] - yc,
            scope_fn=lambda ec, pc: _is_arm_pre_pose(ec[0], ec[1], sex),
        )

    # 3. Straight horizontal body & leg band cuts (non-arm)
    pos, nrm, cur_tris, pre = clip_mesh_by_plane(
        pos, nrm, cur_tris, pre,
        plane_fn=lambda e, p: e[1] - 1.545,
        scope_fn=lambda ec, pc: 1.48 <= ec[1] <= 1.62,
    )
    pos, nrm, cur_tris, pre = clip_mesh_by_plane(
        pos, nrm, cur_tris, pre,
        plane_fn=lambda e, p: e[1] - 1.445,
        scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 1.38 <= ec[1] <= 1.52,
    )
    for y_cut in (1.200, 0.975, 0.815):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, yc=y_cut: e[1] - yc,
            scope_fn=lambda ec, pc, yc=y_cut: not _is_arm_pre_pose(ec[0], ec[1], sex) and abs(ec[1] - yc) < 0.12,
        )
    for y_cut in (0.535, 0.420):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, yc=y_cut: e[1] - yc,
            scope_fn=lambda ec, pc, yc=y_cut: abs(ec[1] - yc) < 0.10,
        )

    # 4. Anterior/Posterior torso midline plane (z = 0.0) so breast & spine cuts stay strictly per hemisphere
    pos, nrm, cur_tris, pre = clip_mesh_by_plane(
        pos, nrm, cur_tris, pre,
        plane_fn=lambda e, p: e[2],
        scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 0.815 <= ec[1] < 1.445 and abs(ec[2]) < 0.08,
    )

    # 5. Breast straight box cuts (anterior thorax: 1.200 <= y < 1.445, z > 0.0, not arm)
    for y_cut in (1.225, 1.370):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, yc=y_cut: e[1] - yc,
            scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 1.200 <= ec[1] < 1.445 and ec[2] > 0.0,
        )
    for x_cut in (-0.135, -0.022, 0.022, 0.135):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, xc=x_cut: e[0] - xc,
            scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 1.225 <= ec[1] <= 1.370 and ec[2] > 0.0,
        )

    # 6. Hip vertical cuts (full pelvis band front & back)
    for x_cut in (-0.125, 0.125):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, xc=x_cut: e[0] - xc,
            scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 0.815 <= ec[1] < 0.975,
        )

    # 7. Spine vertical cuts (full posterior torso: 0.815 <= y < 1.445, z < 0.0)
    for x_cut in (-0.072, 0.072):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, xc=x_cut: e[0] - xc,
            scope_fn=lambda ec, pc: not _is_arm_pre_pose(ec[0], ec[1], sex) and 0.815 <= ec[1] < 1.445 and ec[2] < 0.0,
        )

    # 8. Head sub-region straight cuts (y >= 1.545)
    for y_cut in (1.595, 1.605, 1.615, 1.665, 1.675):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, yc=y_cut: e[1] - yc,
            scope_fn=lambda ec, pc: ec[1] >= 1.545,
        )
    for x_cut in (-0.062, -0.058, -0.048, -0.012, 0.012, 0.048, 0.058, 0.062):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, xc=x_cut: e[0] - xc,
            scope_fn=lambda ec, pc: ec[1] >= 1.545,
        )
    for z_cut in (-0.045, 0.040, 0.045):
        pos, nrm, cur_tris, pre = clip_mesh_by_plane(
            pos, nrm, cur_tris, pre,
            plane_fn=lambda e, p, zc=z_cut: e[2] - zc,
            scope_fn=lambda ec, pc: ec[1] >= 1.545,
        )

    # 9. Groin midline cut (clean thigh_right / thigh_left separation)
    pos, nrm, cur_tris, pre = clip_mesh_by_plane(
        pos, nrm, cur_tris, pre,
        plane_fn=lambda e, p: e[0],
        scope_fn=lambda ec, pc: 0.70 <= ec[1] < 0.815 and abs(ec[0]) < 0.08,
    )

    return pos, nrm, cur_tris, pre


def build_body_shell_parts(sex: str, lod: int):
    positions, normals, tris, pre_pose_pos = load_makehuman_body(sex, return_pre_pose=True)
    cell = 0.011 if lod == 0 else 0.017
    positions, normals, tris, pre_pose_pos = decimate_mesh(
        positions, normals, tris, cell_size=cell, extra_positions=pre_pose_pos
    )
    positions, normals, tris, pre_pose_pos = _clip_all_region_planes(
        positions, normals, tris, pre_pose_pos, sex
    )

    tri_regions = []
    for ia, ib, ic in tris:
        pa, pb, pc = positions[ia], positions[ib], positions[ic]
        ea, eb, ec = pre_pose_pos[ia], pre_pose_pos[ib], pre_pose_pos[ic]
        posed_cx = (pa[0] + pb[0] + pc[0]) / 3.0
        posed_cy = (pa[1] + pb[1] + pc[1]) / 3.0
        posed_cz = (pa[2] + pb[2] + pc[2]) / 3.0
        pre_cx = (ea[0] + eb[0] + ec[0]) / 3.0
        pre_cy = (ea[1] + eb[1] + ec[1]) / 3.0
        pre_cz = (ea[2] + eb[2] + ec[2]) / 3.0
        tri_regions.append(
            classify_body_triangle(pre_cx, pre_cy, pre_cz, posed_cx, posed_cy, posed_cz, sex)
        )

    buckets = {name: [] for name in CANONICAL_SHELL_NODES}
    for tri, region in zip(tris, tri_regions):
        buckets[region].append(tri)

    parts = {}
    for name, reg_tris in buckets.items():
        if not reg_tris:
            raise RuntimeError(f"Region '{name}' received 0 triangles for sex={sex}, lod={lod}")
        used = sorted({i for t in reg_tris for i in t})
        remap = {old: new for new, old in enumerate(used)}
        sub_pos = [positions[i] for i in used]
        sub_nrm = [normals[i] for i in used]
        sub_idx = [remap[i] for t in reg_tris for i in t]
        parts[name] = (sub_pos, sub_nrm, sub_idx)
    return parts


def build_body_ghost_part(sex: str):
    """Builds a clean translucent faceless silhouette for Internal Organs mode."""
    positions, normals, tris = load_makehuman_body(sex)
    positions, normals, tris = decimate_mesh(positions, normals, tris, cell_size=0.018)
    flat_idx = [i for t in tris for i in t]
    return {"body_ghost": (positions, normals, flat_idx)}


def build_studio_stage():
    """Creates a subtle floor contact disc + precision ring under the feet."""
    # 1. Floor disc
    segs = 48
    disc_pos = [(0.0, -0.003, 0.0)]
    disc_nrm = [(0.0, 1.0, 0.0)]
    disc_idx = []
    r_disc = 0.42
    for i in range(segs):
        ang = 2.0 * math.pi * i / segs
        disc_pos.append((r_disc * math.cos(ang), -0.003, r_disc * math.sin(ang)))
        disc_nrm.append((0.0, 1.0, 0.0))
    for i in range(segs):
        nxt = (i + 1) % segs
        disc_idx.extend([0, 1 + nxt, 1 + i])

    # 2. Precision studio ring (thin annulus + anterior tick at +Z)
    r_segs = 64
    r_in, r_out = 0.418, 0.434
    ring_pos = []
    ring_nrm = []
    ring_idx = []
    for i in range(r_segs):
        ang = 2.0 * math.pi * i / r_segs
        ca, sa = math.cos(ang), math.sin(ang)
        ring_pos.append((r_in * ca, 0.000, r_in * sa))
        ring_pos.append((r_out * ca, 0.000, r_out * sa))
        ring_nrm.extend([(0.0, 1.0, 0.0), (0.0, 1.0, 0.0)])
    for i in range(r_segs):
        nxt = (i + 1) % r_segs
        i0, o0 = 2 * i, 2 * i + 1
        i1, o1 = 2 * nxt, 2 * nxt + 1
        ring_idx.extend([i0, i1, o1, i0, o1, o0])

    # Small anterior tick at +Z
    tb = len(ring_pos)
    ring_pos.extend([
        (-0.012, 0.001, 0.434),
        (0.012, 0.001, 0.434),
        (0.006, 0.001, 0.458),
        (-0.006, 0.001, 0.458),
    ])
    ring_nrm.extend([(0.0, 1.0, 0.0)] * 4)
    ring_idx.extend([tb, tb + 2, tb + 1, tb, tb + 3, tb + 2])

    return {
        "stage_disc": (disc_pos, disc_nrm, disc_idx),
        "stage_ring": (ring_pos, ring_nrm, ring_idx),
    }


# ── Parametric Schematic Internal Organs ──────────────────────────────────────

def _make_sculpted_ellipsoid(center, radii, u_segs=20, v_segs=14, deform_fn=None):
    cx, cy, cz = center
    rx, ry, rz = radii
    positions = []
    tris = []
    for iv in range(v_segs + 1):
        phi = math.pi * iv / v_segs
        sp, cp = math.sin(phi), math.cos(phi)
        for iu in range(u_segs):
            theta = 2.0 * math.pi * iu / u_segs
            x = cx + rx * sp * math.cos(theta)
            y = cy + ry * cp
            z = cz + rz * sp * math.sin(theta)
            if deform_fn:
                x, y, z = deform_fn(x, y, z, theta, phi)
            positions.append((x, y, z))
    for iv in range(v_segs):
        for iu in range(u_segs):
            iu_next = (iu + 1) % u_segs
            a, b = iv * u_segs + iu, iv * u_segs + iu_next
            c, d = (iv + 1) * u_segs + iu, (iv + 1) * u_segs + iu_next
            if iv > 0:
                tris.append((a, b, d))
            if iv < v_segs - 1:
                tris.append((a, d, c))
    assert signed_volume(positions, tris) > 0.0, "Ellipsoid has inverted winding"
    normals = compute_smooth_normals(positions, tris)
    return positions, normals, tris


def _make_lofted_tube(points_with_radii, radial_segs=14, cap_ends=True):
    n_pts = len(points_with_radii)
    assert n_pts >= 2

    pts = [(p[0], p[1], p[2]) for p in points_with_radii]
    rads = [(p[3], p[4]) for p in points_with_radii]

    tangents = []
    for i in range(n_pts):
        if i == 0:
            t = _sub(pts[1], pts[0])
        elif i == n_pts - 1:
            t = _sub(pts[-1], pts[-2])
        else:
            t = _sub(pts[i + 1], pts[i - 1])
        tangents.append(_normalize(t))

    t0 = tangents[0]
    ref = (0.0, 0.0, 1.0) if abs(t0[2]) < 0.85 else (1.0, 0.0, 0.0)
    u_axis = _normalize(_cross(ref, t0))
    v_axis = _normalize(_cross(t0, u_axis))

    rings = []
    for i in range(n_pts):
        t = tangents[i]
        if i > 0:
            proj = _dot(u_axis, t)
            u_cand = (u_axis[0] - proj * t[0], u_axis[1] - proj * t[1], u_axis[2] - proj * t[2])
            if math.sqrt(_dot(u_cand, u_cand)) > 1e-6:
                u_axis = _normalize(u_cand)
            v_axis = _normalize(_cross(t, u_axis))
        px, py, pz = pts[i]
        rx, ry = rads[i]
        ring = []
        for s in range(radial_segs):
            ang = 2.0 * math.pi * s / radial_segs
            ca, sa = math.cos(ang), math.sin(ang)
            vx = px + rx * ca * u_axis[0] + ry * sa * v_axis[0]
            vy = py + rx * ca * u_axis[1] + ry * sa * v_axis[1]
            vz = pz + rx * ca * u_axis[2] + ry * sa * v_axis[2]
            ring.append((vx, vy, vz))
        rings.append((ring, u_axis, v_axis, t, pts[i], rx, ry))

    positions = []
    tris = []

    def add_ring(ring_pts):
        start = len(positions)
        positions.extend(ring_pts)
        return start

    ring_starts = [add_ring(r[0]) for r in rings]
    for i in range(n_pts - 1):
        r0 = ring_starts[i]
        r1 = ring_starts[i + 1]
        for s in range(radial_segs):
            sn = (s + 1) % radial_segs
            a, b = r0 + s, r0 + sn
            c, d = r1 + s, r1 + sn
            tris.append((a, b, d))
            tris.append((a, d, c))

    if cap_ends:
        _, u0, v0, t0, p0, rx0, ry0 = rings[0]
        r_cap0 = 0.5 * (rx0 + ry0)
        mid0 = []
        for s in range(radial_segs):
            ang = 2.0 * math.pi * s / radial_segs
            ca, sa = math.cos(ang), math.sin(ang)
            f = 0.72
            d = -0.65 * r_cap0
            mid0.append((
                p0[0] + f * rx0 * ca * u0[0] + f * ry0 * sa * v0[0] + d * t0[0],
                p0[1] + f * rx0 * ca * u0[1] + f * ry0 * sa * v0[1] + d * t0[1],
                p0[2] + f * rx0 * ca * u0[2] + f * ry0 * sa * v0[2] + d * t0[2],
            ))
        m0_start = add_ring(mid0)
        pole0_idx = len(positions)
        positions.append((p0[0] - r_cap0 * t0[0], p0[1] - r_cap0 * t0[1], p0[2] - r_cap0 * t0[2]))
        r0 = ring_starts[0]
        for s in range(radial_segs):
            sn = (s + 1) % radial_segs
            tris.append((m0_start + s, m0_start + sn, r0 + sn))
            tris.append((m0_start + s, r0 + sn, r0 + s))
            tris.append((pole0_idx, m0_start + sn, m0_start + s))

        _, u1, v1, t1, p1, rx1, ry1 = rings[-1]
        r_cap1 = 0.5 * (rx1 + ry1)
        mid1 = []
        for s in range(radial_segs):
            ang = 2.0 * math.pi * s / radial_segs
            ca, sa = math.cos(ang), math.sin(ang)
            f = 0.72
            d = 0.65 * r_cap1
            mid1.append((
                p1[0] + f * rx1 * ca * u1[0] + f * ry1 * sa * v1[0] + d * t1[0],
                p1[1] + f * rx1 * ca * u1[1] + f * ry1 * sa * v1[1] + d * t1[1],
                p1[2] + f * rx1 * ca * u1[2] + f * ry1 * sa * v1[2] + d * t1[2],
            ))
        m1_start = add_ring(mid1)
        pole1_idx = len(positions)
        positions.append((p1[0] + r_cap1 * t1[0], p1[1] + r_cap1 * t1[1], p1[2] + r_cap1 * t1[2]))
        r_last = ring_starts[-1]
        for s in range(radial_segs):
            sn = (s + 1) % radial_segs
            tris.append((r_last + s, r_last + sn, m1_start + sn))
            tris.append((r_last + s, m1_start + sn, m1_start + s))
            tris.append((m1_start + s, m1_start + sn, pole1_idx))

    if signed_volume(positions, tris) < 0.0:
        tris = [(a, c, b) for a, b, c in tris]
    normals = compute_smooth_normals(positions, tris)
    return positions, normals, tris


def _merge_meshes(mesh_list):
    all_pos, all_nrm, all_tris = [], [], []
    for pos, nrm, tris in mesh_list:
        base = len(all_pos)
        all_pos.extend(pos)
        all_nrm.extend(nrm)
        all_tris.extend([(a + base, b + base, c + base) for a, b, c in tris])
    return all_pos, all_nrm, [i for t in all_tris for i in t]


def build_schematic_organs(lod: int):
    u = 16 if lod == 0 else 12
    v = 10 if lod == 0 else 8
    r_seg = 10 if lod == 0 else 8

    organs = {}

    # 1. Brain (cohesive 2 cerebral hemispheres + bilobed cerebellum + brainstem)
    brain_parts = []
    for sign in (-1.0, 1.0):
        brain_parts.append(
            _make_sculpted_ellipsoid(
                (sign * 0.023, 1.662, 0.022),
                (0.032, 0.044, 0.062),
                u,
                v,
                lambda x, y, z, th, ph, s=sign: (
                    x - s * 0.002 * (1.0 - abs(math.cos(th))) if (s * x < 0.010) else x,
                    y - 0.005 * max(0.0, -math.cos(ph)),
                    z,
                ),
            )
        )
        brain_parts.append(
            _make_sculpted_ellipsoid((sign * 0.019, 1.610, -0.014), (0.022, 0.018, 0.022), 14, 10)
        )
    brain_parts.append(
        _make_lofted_tube(
            [
                (0.0, 1.628, 0.012, 0.012, 0.012),
                (0.0, 1.608, 0.008, 0.010, 0.010),
                (0.0, 1.588, 0.003, 0.008, 0.008),
            ],
            r_seg,
        )
    )
    organs["brain"] = _merge_meshes(brain_parts)

    # 2. Thyroid (butterfly lobes + isthmus)
    thyroid_parts = [
        _make_sculpted_ellipsoid((-0.018, 1.482, 0.048), (0.011, 0.020, 0.010), 14, 10),
        _make_sculpted_ellipsoid((0.018, 1.482, 0.048), (0.011, 0.020, 0.010), 14, 10),
        _make_sculpted_ellipsoid((0.0, 1.478, 0.051), (0.016, 0.007, 0.006), 12, 8),
    ]
    organs["thyroid"] = _merge_meshes(thyroid_parts)

    # 3. Lungs
    for side, sign in (("right", -1.0), ("left", 1.0)):
        lp, ln, lt = _make_sculpted_ellipsoid(
            (sign * 0.072, 1.330, 0.018),
            (0.048, 0.095, 0.058),
            u,
            v,
            lambda x, y, z, th, ph, s=sign: (
                (x - s * 0.018 * (1.0 - ph / math.pi))
                + (0.016 * math.sin(ph) if s > 0 and x < 0.055 and y < 1.34 else 0.0),
                y + (0.014 * (1.0 - math.sin(ph)) if ph > 0.65 * math.pi else 0.0),
                z - 0.012 * math.cos(ph),
            ),
        )
        organs[f"lungs_{side}"] = (lp, ln, [i for t in lt for i in t])

    # 4. Heart
    heart_parts = [
        _make_lofted_tube(
            [
                (-0.004, 1.342, 0.040, 0.024, 0.022),
                (0.012, 1.312, 0.048, 0.034, 0.030),
                (0.028, 1.282, 0.056, 0.026, 0.024),
                (0.040, 1.262, 0.062, 0.013, 0.013),
            ],
            r_seg,
        ),
        _make_lofted_tube(
            [
                (0.002, 1.340, 0.042, 0.010, 0.010),
                (-0.004, 1.372, 0.046, 0.010, 0.010),
                (0.008, 1.386, 0.032, 0.009, 0.009),
                (0.012, 1.366, 0.014, 0.009, 0.009),
            ],
            max(8, r_seg - 2),
        ),
    ]
    organs["heart"] = _merge_meshes(heart_parts)

    # 5. Liver
    lv_p, lv_n, lv_t = _make_sculpted_ellipsoid(
        (-0.048, 1.168, 0.042),
        (0.072, 0.044, 0.050),
        u,
        v,
        lambda x, y, z, th, ph: (
            x,
            y - 0.016 * max(0.0, (x + 0.025) * 1.4),
            z,
        ),
    )
    organs["liver"] = (lv_p, lv_n, [i for t in lv_t for i in t])

    # 6. Gallbladder
    gb_p, gb_n, gb_t = _make_lofted_tube(
        [
            (-0.044, 1.132, 0.050, 0.006, 0.006),
            (-0.046, 1.124, 0.058, 0.011, 0.011),
            (-0.048, 1.116, 0.066, 0.009, 0.009),
        ],
        max(8, r_seg - 2),
    )
    organs["gallbladder"] = (gb_p, gb_n, [i for t in gb_t for i in t])

    # 7. Stomach
    st_p, st_n, st_t = _make_lofted_tube(
        [
            (0.048, 1.178, 0.034, 0.022, 0.020),
            (0.060, 1.150, 0.042, 0.028, 0.024),
            (0.054, 1.115, 0.048, 0.026, 0.022),
            (0.024, 1.092, 0.050, 0.018, 0.016),
            (-0.008, 1.110, 0.042, 0.012, 0.012),
        ],
        r_seg,
    )
    organs["stomach"] = (st_p, st_n, [i for t in st_t for i in t])

    # 8. Pancreas
    pn_p, pn_n, pn_t = _make_lofted_tube(
        [
            (-0.016, 1.094, 0.012, 0.016, 0.013),
            (0.016, 1.096, 0.010, 0.013, 0.011),
            (0.046, 1.102, 0.008, 0.011, 0.009),
            (0.070, 1.108, 0.004, 0.007, 0.006),
        ],
        max(8, r_seg - 2),
    )
    organs["pancreas"] = (pn_p, pn_n, [i for t in pn_t for i in t])

    # 9. Intestines
    colon = _make_lofted_tube(
        [
            (-0.078, 0.945, 0.042, 0.018, 0.017),
            (-0.082, 0.995, 0.044, 0.017, 0.016),
            (-0.078, 1.045, 0.048, 0.017, 0.016),
            (-0.040, 1.046, 0.056, 0.016, 0.015),
            (0.000, 1.038, 0.058, 0.016, 0.015),
            (0.042, 1.048, 0.054, 0.016, 0.015),
            (0.080, 1.052, 0.044, 0.017, 0.016),
            (0.082, 0.995, 0.040, 0.016, 0.015),
            (0.076, 0.945, 0.036, 0.016, 0.015),
            (0.042, 0.922, 0.028, 0.015, 0.014),
            (0.006, 0.918, 0.018, 0.015, 0.014),
            (0.000, 0.892, 0.006, 0.014, 0.014),
        ],
        r_seg,
    )
    small_bowel = _make_lofted_tube(
        [
            (-0.045, 1.015, 0.046, 0.012, 0.011),
            (0.000, 1.018, 0.052, 0.012, 0.011),
            (0.045, 1.010, 0.046, 0.012, 0.011),
            (0.042, 0.985, 0.048, 0.012, 0.011),
            (0.000, 0.982, 0.054, 0.012, 0.011),
            (-0.044, 0.980, 0.048, 0.012, 0.011),
            (-0.042, 0.954, 0.046, 0.012, 0.011),
            (0.000, 0.950, 0.052, 0.012, 0.011),
            (0.042, 0.952, 0.044, 0.012, 0.011),
        ],
        max(8, r_seg - 2),
    )
    organs["intestines"] = _merge_meshes([colon, small_bowel])

    # 10. Kidneys
    for side, sign, cy in (("right", -1.0, 1.090), ("left", 1.0, 1.106)):
        kp, kn, kt = _make_sculpted_ellipsoid(
            (sign * 0.064, cy, -0.024),
            (0.020, 0.036, 0.016),
            16,
            12,
            lambda x, y, z, th, ph, s=sign, c_y=cy: (
                x + s * 0.007 * math.exp(-((y - c_y) / 0.016) ** 2) if s * x < 0.062 else x,
                y,
                z,
            ),
        )
        organs[f"kidney_{side}"] = (kp, kn, [i for t in kt for i in t])

    # 11. Bladder
    bl_p, bl_n, bl_t = _make_sculpted_ellipsoid((0.0, 0.892, 0.052), (0.026, 0.022, 0.024), 16, 12)
    organs["bladder"] = (bl_p, bl_n, [i for t in bl_t for i in t])

    # 12. Pelvic organs
    po_p, po_n, po_t = _make_sculpted_ellipsoid((0.0, 0.878, 0.016), (0.030, 0.022, 0.020), 16, 12)
    organs["pelvic_organs"] = (po_p, po_n, [i for t in po_t for i in t])

    for name, (op, _, oidx) in organs.items():
        otris = [(oidx[k], oidx[k + 1], oidx[k + 2]) for k in range(0, len(oidx), 3)]
        vol = signed_volume(op, otris)
        assert vol > 0.0, f"Organ {name} has non-positive signed volume: {vol}"

    return organs


# ── glTF 2.0 (.glb) Exporter & Verifier ───────────────────────────────────────

def export_glb(
    parts: dict,
    output_path: Path,
    alpha_mode: str,
    roughness: float = 0.36,
    metallic: float = 0.14,
    double_sided: bool = False,
    per_node_alpha_mode: dict | None = None,
):
    bin_buf = bytearray()
    buffer_views = []
    accessors = []
    meshes = []
    materials = []
    nodes = []

    for name, (positions, normals, indices) in parts.items():
        while len(bin_buf) % 4 != 0:
            bin_buf.append(0)

        use_uint32 = len(positions) > 65535
        idx_offset = len(bin_buf)
        fmt = "<I" if use_uint32 else "<H"
        for index_val in indices:
            bin_buf.extend(struct.pack(fmt, index_val))
        idx_len = len(bin_buf) - idx_offset
        while len(bin_buf) % 4 != 0:
            bin_buf.append(0)

        idx_bv = len(buffer_views)
        buffer_views.append({"buffer": 0, "byteOffset": idx_offset, "byteLength": idx_len, "target": 34963})
        idx_acc = len(accessors)
        accessors.append({
            "bufferView": idx_bv,
            "componentType": 5125 if use_uint32 else 5123,
            "count": len(indices),
            "type": "SCALAR",
            "min": [0],
            "max": [len(positions) - 1],
        })

        pos_offset = len(bin_buf)
        min_p = [float("inf"), float("inf"), float("inf")]
        max_p = [float("-inf"), float("-inf"), float("-inf")]
        for x, y, z in positions:
            bin_buf.extend(struct.pack("<fff", x, y, z))
            min_p[0], min_p[1], min_p[2] = min(min_p[0], x), min(min_p[1], y), min(min_p[2], z)
            max_p[0], max_p[1], max_p[2] = max(max_p[0], x), max(max_p[1], y), max(max_p[2], z)
        pos_len = len(bin_buf) - pos_offset
        pos_bv = len(buffer_views)
        buffer_views.append({"buffer": 0, "byteOffset": pos_offset, "byteLength": pos_len, "target": 34962})
        pos_acc = len(accessors)
        accessors.append({
            "bufferView": pos_bv,
            "componentType": 5126,
            "count": len(positions),
            "type": "VEC3",
            "min": min_p,
            "max": max_p,
        })

        nrm_offset = len(bin_buf)
        for nx, ny, nz in normals:
            bin_buf.extend(struct.pack("<fff", nx, ny, nz))
        nrm_len = len(bin_buf) - nrm_offset
        nrm_bv = len(buffer_views)
        buffer_views.append({"buffer": 0, "byteOffset": nrm_offset, "byteLength": nrm_len, "target": 34962})
        nrm_acc = len(accessors)
        accessors.append({
            "bufferView": nrm_bv,
            "componentType": 5126,
            "count": len(normals),
            "type": "VEC3",
        })

        node_alpha = (per_node_alpha_mode or {}).get(name, alpha_mode)
        mat = {
            "name": f"mat_{name}",
            "pbrMetallicRoughness": {
                "baseColorFactor": [0.70, 0.69, 0.66, 1.0],
                "metallicFactor": metallic,
                "roughnessFactor": roughness,
            },
            "alphaMode": node_alpha,
            "doubleSided": double_sided,
        }
        mat_idx = len(materials)
        materials.append(mat)

        mesh_idx = len(meshes)
        meshes.append({
            "name": name,
            "primitives": [{
                "attributes": {"POSITION": pos_acc, "NORMAL": nrm_acc},
                "indices": idx_acc,
                "material": mat_idx,
            }],
        })
        nodes.append({"name": name, "mesh": mesh_idx})

    while len(bin_buf) % 4 != 0:
        bin_buf.append(0)

    gltf = {
        "asset": {"version": "2.0", "generator": "OpenSanum Schematic Anatomy Pipeline 4.0"},
        "scene": 0,
        "scenes": [{"nodes": list(range(len(nodes)))}],
        "nodes": nodes,
        "meshes": meshes,
        "materials": materials,
        "accessors": accessors,
        "bufferViews": buffer_views,
        "buffers": [{"byteLength": len(bin_buf)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4 != 0:
        json_bytes += b" "

    total_len = 12 + 8 + len(json_bytes) + 8 + len(bin_buf)
    output_path.parent.mkdir(parents=True, exist_ok=True)
    with output_path.open("wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total_len))
        f.write(struct.pack("<II", len(json_bytes), 0x4E4F534A))
        f.write(json_bytes)
        f.write(struct.pack("<II", len(bin_buf), 0x004E4942))
        f.write(bin_buf)


def verify_glb(path: Path, expected_nodes: set):
    data = path.read_bytes()
    magic, version, length = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67 and version == 2 and length == len(data), f"Invalid GLB header in {path}"
    json_len, json_type = struct.unpack_from("<II", data, 12)
    assert json_type == 0x4E4F534A, f"Invalid JSON chunk in {path}"
    gltf = json.loads(data[20 : 20 + json_len].decode("utf-8"))
    node_names = {n["name"] for n in gltf["nodes"]}
    assert node_names == expected_nodes, f"Node mismatch in {path}: diff={node_names ^ expected_nodes}"
    tri_count = sum(a["count"] // 3 for m in gltf["meshes"] for p in m["primitives"] for a in [gltf["accessors"][p["indices"]]])
    print(f"OK {path.name}: {len(node_names)} nodes, {tri_count} tris, {len(data) / 1024:.1f} KB")


def main():
    parser = argparse.ArgumentParser(description="Generate OpenSanum 3D anatomy GLB assets")
    parser.add_argument("--out", default="core/anatomy3d/src/main/assets/anatomy", help="Output directory")
    parser.add_argument("--verify", action="store_true", help="Verify generated GLB files")
    args = parser.parse_args()

    out_dir = Path(args.out)
    total_bytes = 0

    for sex in ("neutral", "male", "female"):
        for lod in (0, 1):
            path = out_dir / f"body_shell_{sex}_lod{lod}.glb"
            parts = build_body_shell_parts(sex, lod)
            export_glb(parts, path, alpha_mode="OPAQUE", roughness=0.88, metallic=0.0, double_sided=False)
            total_bytes += path.stat().st_size
            if args.verify:
                verify_glb(path, CANONICAL_SHELL_NODES)

        ghost_path = out_dir / f"body_ghost_{sex}.glb"
        ghost_parts = build_body_ghost_part(sex)
        export_glb(ghost_parts, ghost_path, alpha_mode="BLEND", roughness=0.90, metallic=0.0, double_sided=False)
        total_bytes += ghost_path.stat().st_size
        if args.verify:
            verify_glb(ghost_path, {"body_ghost"})

    for lod in (0, 1):
        path = out_dir / f"organs_internal_lod{lod}.glb"
        parts = build_schematic_organs(lod)
        export_glb(parts, path, alpha_mode="OPAQUE", roughness=0.82, metallic=0.0, double_sided=False)
        total_bytes += path.stat().st_size
        if args.verify:
            verify_glb(path, CANONICAL_ORGAN_NODES)

    stage_path = out_dir / "studio_stage.glb"
    stage_parts = build_studio_stage()
    export_glb(
        stage_parts,
        stage_path,
        alpha_mode="OPAQUE",
        roughness=0.92,
        metallic=0.0,
        double_sided=False,
        per_node_alpha_mode={"stage_disc": "BLEND", "stage_ring": "OPAQUE"},
    )
    total_bytes += stage_path.stat().st_size
    if args.verify:
        verify_glb(stage_path, {"stage_disc", "stage_ring"})

    print(f"Total anatomy assets size: {total_bytes / 1024:.1f} KB ({total_bytes / (1024 * 1024):.2f} MB)")


if __name__ == "__main__":
    main()
