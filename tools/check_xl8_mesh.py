"""Check the shipped XL8 meshes for shared visible planes, including around the sprockets.
Run with python3 tools/check_xl8_mesh.py. Distances are in blocks.
"""
from collections import defaultdict
from itertools import combinations
from math import cos, sin, pi
from pathlib import Path
import struct

ASSETS = Path(__file__).resolve().parents[1] / 'mines/src/main/resources/assets/terra_mines/xl8'


def parts(path):
    with path.open('rb') as f:
        count, = struct.unpack('>i', f.read(4))
        for _ in range(count):
            _, axis, x, y, z, size = struct.unpack('>?B3fi', f.read(18))
            assert size % 32 == 0
            data = list(struct.iter_unpack('>8f', f.read(4*size)))
            yield axis, (x, y, z), data
        assert not f.read()


def rotate(point, origin, axis, angle):
    i, j = (axis+1)%3, (axis+2)%3
    a, b = point[i]-origin[i], point[j]-origin[j]
    p = list(point)
    p[i] = origin[i]+a*cos(angle)-b*sin(angle)
    p[j] = origin[j]+a*sin(angle)+b*cos(angle)
    return p


def faces(model, feed, lift, sleeve, angle, shaft=None):
    # Match CrawlerRenderer's moving groups. A shoe is instanced 42 times per belt.
    for axis, pivot, data in model:
        for shoe in range(42 if axis == 8 else 1):
            turn, around = 0, 0
            offset = [0, 0, 0]
            if axis == 8:
                radius, length = 7/15, 16/3
                arc = pi*radius
                loop = 2*(length+arc)
                u = (shoe*loop/42+angle*radius) % loop
                if u < length:
                    z = u
                elif u < length+arc:
                    turn, z = (u-length)/radius, length
                elif u < 2*length+arc:
                    turn, z = pi, 2*length+arc-u
                else:
                    turn, z = pi+(u-2*length-arc)/radius, 0
                offset[2] = z
            if axis in (1, 3) or 9 <= axis <= 17:
                turn = angle
            if axis == 28:
                turn = angle if shaft is None else shaft
            if axis == 2:
                turn, around = angle, 2
            if axis in (2, 20, 21):
                offset[2] = feed
            if axis in (2, 21):
                offset[1] = lift
            if axis in (22, 23):
                offset[1] = .42
            if axis == 23:
                offset[2] = -sleeve
            if axis == 26:
                offset[1] = -.17 * bool(feed)
            if axis == 18:
                offset[0] = -.6
            for i in range(0, len(data), 4):
                normal = rotate(data[i][5:], (0, 0, 0), around, turn)
                quad = []
                for vertex in data[i:i+4]:
                    x, y, z = vertex[:3]
                    if axis == 24:
                        z += (z-1.98)*feed/.28
                    if axis == 25 and feed:
                        y += y-.37
                    if axis == 27:
                        z -= (z+3.88)*sleeve/.12
                    p = rotate((x, y, z), pivot, around, turn)
                    quad.append(tuple(a+b for a, b in zip(p, offset)))
                yield axis, normal, quad


def dot(a, b):
    return a[0]*b[0]+a[1]*b[1]+a[2]*b[2]


def overlap(a, b):
    # Separating axes of two parallel rectangles. Shared edges have zero area.
    for first, second in ((a, b), (b, a)):
        for corner in (1, 3):
            edge = tuple(x-y for x, y in zip(first[corner], first[0]))
            origin = dot(first[0], edge)
            projection = [dot(p, edge)-origin for p in second]
            if max(projection) < 1e-6 or min(projection) > dot(edge, edge)-1e-6:
                return False
    return True


def conflicts(model, pose):
    # Opposing faces at a joint are internal to the two closed solids.
    planes = defaultdict(list)
    for axis, normal, quad in faces(model, *pose):
        key = tuple(round(v, 5) for v in normal)
        planes[key].append((dot(normal, quad[0]), axis, quad))
    for plane in planes.values():
        for (d1, a, p), (d2, b, q) in combinations(plane, 2):
            if abs(d1-d2) < 1e-5 and overlap(p, q):
                yield a, b, p[0], q[0]


if __name__ == '__main__':
    for name in ('borer', 'dock'):
        mesh = list(parts(ASSETS / (name+'.mesh')))
        poses = [(0, 0, 0, 0), (1, 1, 0, pi/2), (1, -1, 0, pi/4), (0, 0, 1, 0)]
        poses += [(.5, 0, 0, i*pi/24) for i in range(1, 13)]
        if name == 'dock':
            # A powered, parked machine drives the input gear with its cable stationary.
            assert [a for a, _, _ in mesh].count(28)==1
            assert [a for a, _, _ in mesh].count(3)==1
            poses += [(0,0,0,0,i*pi/24) for i in range(-12,13) if i]
        for pose in poses:
            hits = list(conflicts(mesh, pose))
            if hits:
                raise SystemExit(f'{name} {pose} found {len(hits)} overlaps, first {hits[0]}')
        print(f'{name} passed {len(poses)} poses')
