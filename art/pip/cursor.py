"""Render Pip's cursor with Blender 5.2.

    blender -b --factory-startup -t 4 --python-exit-code 1 -P art/pip/cursor.py -- --out ~/Pip --save

Place cursor.webp in website/assets and both pip_cursor images in
src/main/res/drawable-nodpi. The Android trim is wider for small screens.
"""

import argparse
from math import cos, exp, pi, sin
from pathlib import Path
import sys

import bpy
import numpy as np
from mathutils import Vector


def project(u, v, z):
    # Match the app's top-left origin.
    return Vector(((u - .5) * 4, (.5 - v) * 4, z))


def material(name, color, roughness, coat=0):
    mat = bpy.data.materials.new(name)
    shader = mat.node_tree.nodes['Principled BSDF'].inputs
    shader['Base Color'].default_value = (*color, 1.)
    shader['Roughness'].default_value = roughness
    shader['Coat Weight'].default_value = coat
    shader['Coat Roughness'].default_value = .24
    return mat


def surface(name, vertices, faces, down, mat):
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    if down:
        mesh.flip_normals()
    mesh.update()
    mesh.polygons.foreach_set('use_smooth', [True] * len(mesh.polygons))
    part = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(part)
    part.data.materials.append(mat)
    return part


def outline():
    # Reflect a Catmull-Rom spline about the diagonal for two soft feet.
    half = [
        (.094, .094), (.124, .083), (.184, .096), (.316, .127),
        (.505, .177), (.687, .236), (.824, .291), (.901, .349),
        (.934, .432), (.922, .530), (.877, .602), (.820, .641),
        (.748, .659), (.713, .674), (.690, .690),
    ]
    controls = np.array(half + [(y, x) for x, y in half[-2:0:-1]])
    a, b, c, d = (np.roll(controls, shift, 0) for shift in (1, 0, -1, -2))
    t = np.arange(8)[None, :, None] / 8.
    terms = (2*b, c-a, 2*a-5*b+4*c-d, 3*(b-c)+d-a)
    return sum(coef[:, None, :] * t**i for i, coef in enumerate(terms)).reshape(-1, 2) / 2


def shell(edge, down, offset):
    spokes = edge - .46
    center = .322 * spokes / np.linalg.norm(spokes, axis=1, keepdims=True)
    n = len(edge)
    vertices, colors, faces = [], [], []
    ivory = np.array([.985, .954, .978])
    iris = np.array([.139, .082, .365])
    petal = np.array([1., .385, .475])
    # Circular rings near the pole keep the split tail from creasing the face.
    for ring, phi in enumerate(np.linspace(pi/2 - .0002, -pi/2 + .0002, 161)):
        radius = cos(phi)
        z = .96 * sin(phi) * (1 + radius**2 * .28)
        u, v = (.46 + radius * (center + radius**2 * (spokes - center))).T
        if down:
            v = 1 - v
        blush = np.exp(-((np.abs(u - .465) - .174) / .056)**2 - ((v - .532 - offset) / .037)**2)
        border = exp(-((phi + .065) / .39)**2)
        color = ivory + (iris - ivory) * border
        colors.extend((*rgb, 1.) for rgb in color + (petal - color) * blush[:, None] * .82)
        start = len(vertices)
        vertices.extend(project(x, y, z) for x, y in zip(u, v))
        if ring:
            for i in range(n):
                a, b = start + i, start + (i+1) % n
                faces.append((a-n, b-n, b, a))
    faces.append(tuple(reversed(range(n))))
    faces.append(tuple(range(start, start+n)))
    mat = material('Pearl', ivory, .37, .18)
    body = surface('Pip cursor', vertices, faces, down, mat)
    tint = body.data.color_attributes.new(name='Porcelain', type='FLOAT_COLOR', domain='POINT')
    tint.data.foreach_set('color', np.array(colors, dtype=np.float32).ravel())
    nodes = mat.node_tree.nodes
    paint = nodes.new('ShaderNodeVertexColor')
    paint.layer_name = tint.name
    paint.location = (-530, 170)
    mat.node_tree.links.new(paint.outputs['Color'], nodes['Principled BSDF'].inputs['Base Color'])
    return body


def rim(contour, down, width):
    tangent = np.roll(contour, -1, 0) - np.roll(contour, 1, 0)
    normal = tangent[:, ::-1] * np.array([1., -1.])
    normal /= np.linalg.norm(normal, axis=1, keepdims=True)
    n = len(contour)
    vertices, faces = [], []
    for step in range(24):
        angle = step * pi / 12
        edge = contour + normal * (width * cos(angle))
        if down:
            edge[:, 1] = 1 - edge[:, 1]
        z = -.083 + .070 * sin(angle)
        vertices.extend(project(x, y, z) for x, y in edge)
        for i in range(n):
            a, b = step*n + i, step*n + (i+1) % n
            faces.append((a, (a+n) % (24*n), (b+n) % (24*n), b))
    mat = material('Deep lilac', (.108, .086, .224), .52)
    shader = mat.node_tree.nodes['Principled BSDF'].inputs
    shader['Emission Color'].default_value = (.077, .055, .142, 1.)
    shader['Emission Strength'].default_value = .83
    surface('Amethyst trim', vertices, faces, down, mat)


def face(body, offset):
    cocoa = material('Cocoa', (.020, .009, .022), .18, .26)
    plum = material('Smile', (.022, .006, .016), .56)
    bpy.context.view_layer.update()

    def on_shell(u, v):
        hit, where, _, _ = body.ray_cast(project(u, v + offset, 3), (0, 0, -1))
        assert hit
        return where

    for name, x in [('Left eye', .331), ('Right eye', .599)]:
        bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=32, location=on_shell(x, .445))
        eye = bpy.context.object
        eye.name = name
        eye.scale = (.167, .201, .12)
        eye.data.materials.append(cocoa)
        bpy.ops.object.shade_smooth()
    line = bpy.data.curves.new('Smile', 'CURVE')
    line.dimensions = '3D'
    line.bevel_depth = .052
    line.bevel_resolution = 6
    line.use_fill_caps = True
    path = line.splines.new('POLY')
    path.points.add(24)
    for i, point in enumerate(path.points):
        t = i / 12 - 1
        p = on_shell(.465 + t * .054, .499 - t*t * .027)
        point.co = (*p, 1.)
        if i in (0, 24):
            bpy.ops.mesh.primitive_uv_sphere_add(segments=24, ring_count=16, radius=line.bevel_depth, location=p)
            bpy.context.object.name = 'Smile end'
            bpy.context.object.data.materials.append(plum)
            bpy.ops.object.shade_smooth()
    smile = bpy.data.objects.new('Little smile', line)
    bpy.context.collection.objects.link(smile)
    smile.data.materials.append(plum)


def studio(scene):
    scene.world = bpy.data.worlds.new('Dawn')
    scene.world.color = (.47, .455, .59)
    bpy.ops.object.camera_add(location=(0, 0, 9))
    scene.camera = bpy.context.object
    scene.camera.data.type = 'ORTHO'
    scene.camera.data.ortho_scale = 4
    sources = [
        ('Warm softbox', (-3, 5, 6), 3.4, 565, (1, .955, .89)),
        ('Sky', (4, 1, 2), 4., 127, (.53, .61, 1.)),
        ('Peach', (0, -4, 0), 4., 115, (1., .515, .402)),
        ('Bounce', (-2, -4, 4), 4.5, 156, (1., .88, .81)),
        ('Edge', (4, -2, -2), 4., 200, (.99, .82, 1.)),
    ]
    for name, point, size, power, color in sources:
        bpy.ops.object.light_add(type='AREA', location=point)
        lamp = bpy.context.object
        lamp.name = name
        lamp.rotation_euler = (-lamp.location).to_track_quat('-Z', 'Y').to_euler()
        lamp.data.shape = 'DISK'
        lamp.data.size = size
        lamp.data.energy = power
        lamp.data.color = color


def render(args, name, size, down=False):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    scene = bpy.context.scene
    scene.render.engine = 'CYCLES'
    scene.cycles.samples = args.samples
    scene.cycles.use_denoising = True
    scene.cycles.max_bounces = 4
    scene.view_settings.view_transform = 'Khronos PBR Neutral'
    scene.render.film_transparent = True
    scene.render.resolution_percentage = 100
    scene.render.resolution_x = scene.render.resolution_y = size
    scene.render.image_settings.file_format = 'WEBP'
    scene.render.image_settings.color_mode = 'RGBA'
    scene.render.image_settings.quality = 96
    contour = outline()
    offset = .07 if down else 0
    rim(contour, down, .008 if name == 'cursor' else .020)
    face(shell(contour, down, offset), offset)
    studio(scene)
    bpy.ops.object.select_all(action='DESELECT')
    if args.save:
        scene.render.filepath = '//' + name + '.webp'
        bpy.ops.wm.save_as_mainfile(filepath=str(args.out / (name + '.blend')), compress=True, relative_remap=False)
    scene.render.filepath = str(args.out / (name + '.webp'))
    bpy.ops.render.render(write_still=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--samples', type=int, default=96)
    parser.add_argument('--save', action='store_true')
    options = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    options.out = options.out.expanduser().resolve()
    options.out.mkdir(parents=True, exist_ok=True)
    render(options, 'cursor', 640)
    render(options, 'pip_cursor', 160)
    render(options, 'pip_cursor_down', 160, down=True)
