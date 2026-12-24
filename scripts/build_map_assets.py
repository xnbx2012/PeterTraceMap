#!/usr/bin/env python3
"""Pre-bake China standard GeoJSON files into compact little-endian .tmap binaries."""

import json
import math
import os
import struct
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC_DIR = ROOT / "中国标准地图geojson"
OUT_DIR = ROOT / "app" / "src" / "main" / "assets"

MAGIC = b"TMAP"
VERSION = 1

LEVEL_CONFIG = [
    ("省级.json", "map_province.tmap", 0.010, True),
    ("市级.json", "map_city.tmap", 0.007, False),
    ("县级.json", "map_county.tmap", 0.0035, False),
]

PROVINCE_SUFFIXES = [
    "壮族自治区",
    "维吾尔自治区",
    "回族自治区",
    "自治区",
    "特别行政区",
    "省",
    "市",
]


def normalize_gb(raw: str) -> str:
    s = str(raw).strip().replace('"', "")
    if len(s) >= 9:
        return s[:9]
    if len(s) == 6:
        return s + "000"
    return s.ljust(9, "0")[:9]


def make_short_name(name: str, is_province: bool) -> str:
    if is_province:
        for suf in PROVINCE_SUFFIXES:
            if name.endswith(suf) and len(name) > len(suf):
                return name[: -len(suf)]
        return name
    return name


def dp_simplify(pts, eps: float):
    """Iterative Douglas-Peucker simplification for a ring of [lon, lat] pairs."""
    n = len(pts)
    if n <= 4:
        return pts
    keep = [False] * n
    keep[0] = True
    keep[n - 1] = True
    stack = [(0, n - 1)]
    eps2 = eps * eps
    while stack:
        s, e = stack.pop()
        if e - s <= 1:
            continue
        x1, y1 = pts[s][0], pts[s][1]
        x2, y2 = pts[e][0], pts[e][1]
        dx = x2 - x1
        dy = y2 - y1
        len2 = dx * dx + dy * dy
        max_d2 = -1.0
        idx = -1
        for i in range(s + 1, e):
            x, y = pts[i][0], pts[i][1]
            if len2 == 0.0:
                tx = x - x1
                ty = y - y1
                d2 = tx * tx + ty * ty
            else:
                num = dx * (y1 - y) - dy * (x1 - x)
                d2 = (num * num) / len2
            if d2 > max_d2:
                max_d2 = d2
                idx = i
        if max_d2 > eps2 and idx != -1:
            keep[idx] = True
            stack.append((s, idx))
            stack.append((idx, e))
    return [pts[i] for i in range(n) if keep[i]]


def ring_signed_area(ring) -> float:
    n = len(ring)
    if n < 3:
        return 0.0
    s = 0.0
    for i in range(n - 1):
        x1, y1 = ring[i][0], ring[i][1]
        x2, y2 = ring[i + 1][0], ring[i + 1][1]
        s += x1 * y2 - x2 * y1
    return 0.5 * s


def ring_centroid(ring):
    area2 = 0.0
    cx = 0.0
    cy = 0.0
    n = len(ring)
    for i in range(n - 1):
        x1, y1 = ring[i][0], ring[i][1]
        x2, y2 = ring[i + 1][0], ring[i + 1][1]
        cross = x1 * y2 - x2 * y1
        area2 += cross
        cx += (x1 + x2) * cross
        cy += (y1 + y2) * cross
    if abs(area2) < 1e-12:
        xs = [p[0] for p in ring]
        ys = [p[1] for p in ring]
        return (min(xs) + max(xs)) * 0.5, (min(ys) + max(ys)) * 0.5
    return cx / (3.0 * area2), cy / (3.0 * area2)


def point_in_ring(px: float, py: float, ring) -> bool:
    inside = False
    n = len(ring)
    j = n - 1
    for i in range(n):
        xi, yi = ring[i][0], ring[i][1]
        xj, yj = ring[j][0], ring[j][1]
        if (yi > py) != (yj > py):
            x_int = (xj - xi) * (py - yi) / (yj - yi) + xi
            if px < x_int:
                inside = not inside
        j = i
    return inside


def scanline_best_interior_point(ring, target_lat: float):
    """Find midpoint of the widest horizontal interior segment at target_lat."""
    xs = []
    n = len(ring)
    for i in range(n - 1):
        x1, y1 = ring[i][0], ring[i][1]
        x2, y2 = ring[i + 1][0], ring[i + 1][1]
        if (y1 <= target_lat < y2) or (y2 <= target_lat < y1):
            t = (target_lat - y1) / (y2 - y1)
            xs.append(x1 + t * (x2 - x1))
    xs.sort()
    best_w = -1.0
    best_x = None
    for i in range(0, len(xs) - 1, 2):
        w = xs[i + 1] - xs[i]
        if w > best_w:
            best_w = w
            best_x = 0.5 * (xs[i] + xs[i + 1])
    return best_x, best_w


def compute_label_anchor(outer_ring):
    cx, cy = ring_centroid(outer_ring)
    if point_in_ring(cx, cy, outer_ring):
        return cx, cy

    # Try scanline at centroid latitude
    bx, bw = scanline_best_interior_point(outer_ring, cy)
    if bx is not None and bw > 0:
        return bx, cy

    # Fallback: sample horizontal scanlines across bbox to pick the widest interior point
    ys = [p[1] for p in outer_ring]
    min_y, max_y = min(ys), max(ys)
    best_w = -1.0
    best_pt = (cx, cy)
    for k in range(1, 10):
        ty = min_y + (max_y - min_y) * (k / 10.0)
        sx, sw = scanline_best_interior_point(outer_ring, ty)
        if sx is not None and sw > best_w:
            best_w = sw
            best_pt = (sx, ty)
    return best_pt


def write_str(buf: bytearray, s: str):
    b = s.encode("utf-8")
    buf.extend(struct.pack("<H", len(b)))
    buf.extend(b)


def load_geojson(name: str):
    path = SRC_DIR / name
    with open(path, encoding="utf-8") as f:
        return json.load(f)["features"]


def main():
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    provs_raw = load_geojson("省级.json")
    cities_raw = load_geojson("市级.json")
    counties_raw = load_geojson("县级.json")

    prov_codes = {normalize_gb(ft["properties"]["gb"]) for ft in provs_raw}
    city_codes = {normalize_gb(ft["properties"]["gb"]) for ft in cities_raw}

    # Resolve parent codes for every county and count children per city/province
    county_parents = {}
    city_child_count = {c: 0 for c in city_codes}
    prov_child_count = {p: 0 for p in prov_codes}

    for ft in counties_raw:
        gb = normalize_gb(ft["properties"]["gb"])
        p_prov = gb[:5] + "0000"
        if gb in city_codes:
            p_city = gb
        elif (gb[:7] + "00") in city_codes:
            p_city = gb[:7] + "00"
        else:
            p_city = p_prov
        county_parents[gb] = (p_prov, p_city)
        city_child_count[p_city] = city_child_count.get(p_city, 0) + 1
        prov_child_count[p_prov] = prov_child_count.get(p_prov, 0) + 1

    # Also resolve city -> parentProvince
    city_parents = {}
    for ft in cities_raw:
        gb = normalize_gb(ft["properties"]["gb"])
        city_parents[gb] = gb[:5] + "0000"

    raw_by_file = {
        "省级.json": provs_raw,
        "市级.json": cities_raw,
        "县级.json": counties_raw,
    }

    for src_name, out_name, eps, is_province in LEVEL_CONFIG:
        feats = raw_by_file[src_name]
        buf = bytearray()
        buf.extend(MAGIC)
        buf.extend(struct.pack("<II", VERSION, len(feats)))

        total_orig_pts = 0
        total_kept_pts = 0

        for ft in feats:
            props = ft["properties"]
            gb = normalize_gb(props["gb"])
            name = str(props.get("name") or "").strip()
            short_name = make_short_name(name, is_province)

            if src_name == "省级.json":
                p_prov = gb
                p_city = gb
                child_count = max(1, prov_child_count.get(gb, 1))
            elif src_name == "市级.json":
                p_prov = city_parents[gb]
                p_city = gb
                child_count = max(1, city_child_count.get(gb, 1))
            else:
                p_prov, p_city = county_parents[gb]
                child_count = 1

            geom = ft["geometry"]
            gtype = geom["type"]
            raw_polys = geom["coordinates"] if gtype == "MultiPolygon" else [geom["coordinates"]]

            min_lon = float("inf")
            min_lat = float("inf")
            max_lon = float("-inf")
            max_lat = float("-inf")

            largest_area = -1.0
            largest_ring = None
            raw_poly_entries = []

            for poly in raw_polys:
                if not poly or not poly[0]:
                    continue
                outer = poly[0]
                area = abs(ring_signed_area(outer))
                if area > largest_area:
                    largest_area = area
                    largest_ring = outer
                # Track full bbox
                for ring in poly:
                    total_orig_pts += len(ring)
                    for pt in ring:
                        lon, lat = pt[0], pt[1]
                        if lon < min_lon: min_lon = lon
                        if lon > max_lon: max_lon = lon
                        if lat < min_lat: min_lat = lat
                        if lat > max_lat: max_lat = lat
                raw_poly_entries.append((area, poly))

            if largest_ring is None:
                continue

            # Simplify rings; always preserve the largest polygon's outer ring!
            kept_polys = []
            for idx_p, (area, poly) in enumerate(raw_poly_entries):
                is_largest = (poly[0] is largest_ring)
                simplified_rings = []
                for r_idx, ring in enumerate(poly):
                    s_ring = dp_simplify(ring, eps)
                    if r_idx == 0 and is_largest and len(s_ring) < 4:
                        # Keep original points (sampled down if huge) so feature never vanishes
                        s_ring = ring
                    if len(s_ring) >= 4:
                        # Ensure closed
                        if s_ring[0] != s_ring[-1]:
                            s_ring = s_ring + [s_ring[0]]
                        simplified_rings.append(s_ring)
                        total_kept_pts += len(s_ring)
                    elif r_idx == 0:
                        # Drop tiny outer polygon & its holes
                        break
                if simplified_rings:
                    kept_polys.append(simplified_rings)

            if not kept_polys:
                # Guarantee at least one ring
                fallback_ring = largest_ring if len(largest_ring) >= 4 else largest_ring + [largest_ring[0]]
                kept_polys = [[fallback_ring]]
                total_kept_pts += len(fallback_ring)

            label_lon, label_lat = compute_label_anchor(largest_ring)
            # Clamp label anchor inside bbox just in case
            label_lon = max(min_lon, min(max_lon, label_lon))
            label_lat = max(min_lat, min(max_lat, label_lat))

            write_str(buf, gb)
            write_str(buf, name)
            write_str(buf, short_name)
            write_str(buf, p_prov)
            write_str(buf, p_city)
            buf.extend(struct.pack("<I", child_count))
            buf.extend(
                struct.pack(
                    "<7f",
                    min_lon,
                    min_lat,
                    max_lon,
                    max_lat,
                    label_lon,
                    label_lat,
                    max(largest_area, 0.0),
                )
            )
            buf.extend(struct.pack("<I", len(kept_polys)))
            for poly in kept_polys:
                buf.extend(struct.pack("<I", len(poly)))
                for ring in poly:
                    buf.extend(struct.pack("<I", len(ring)))
                    flat = []
                    for pt in ring:
                        flat.append(float(pt[0]))
                        flat.append(float(pt[1]))
                    buf.extend(struct.pack(f"<{len(flat)}f", *flat))

        out_path = OUT_DIR / out_name
        with open(out_path, "wb") as f:
            f.write(buf)
        print(
            f"Wrote {out_name}: {len(feats)} features, "
            f"{total_orig_pts} -> {total_kept_pts} pts ({total_kept_pts / max(1, total_orig_pts) * 100:.1f}%), "
            f"{len(buf) / 1024:.1f} KB"
        )

    # Sanity checks
    print("Direct municipality county counts:")
    for code, cname in [("156110000", "北京"), ("156120000", "天津"), ("156310000", "上海"), ("156500000", "重庆"), ("156450000", "广西")]:
        print(f"  {cname} ({code}): {prov_child_count.get(code, 0)} counties")
    print("  桂林 (156450300):", city_child_count.get("156450300", 0), "counties")
    print("  阳朔 (156450321) parents:", county_parents.get("156450321"))
    print("  仙桃 (156429004) parents:", county_parents.get("156429004"))
    print("  澳门 (156820000) parents:", county_parents.get("156820000"))
    print("  东城 (156110101) parents:", county_parents.get("156110101"))


if __name__ == "__main__":
    main()
