"""Optional contact sheet source: render the saved scene without modifying it."""
import bpy, math
from pathlib import Path
from mathutils import Vector
p=Path(__file__).resolve().parent
bpy.ops.wm.open_mainfile(filepath=str(p/'wrath_blacksmith.blend'))
scene=bpy.context.scene
scene.render.engine='CYCLES';scene.cycles.samples=24
scene.world.color=(.13,.13,.13)
bpy.ops.object.camera_add(location=(3,5,2.8));camera=bpy.context.object
camera.rotation_euler=(Vector((0,0,1.1))-camera.location).to_track_quat('-Z','Y').to_euler()
camera.data.type='ORTHO';camera.data.ortho_scale=3.4;scene.camera=camera
for loc,power,color in [((-2,4,5),650,(1,.77,.58)),((3,1,3),500,(.48,.65,1)),((0,-3,4),850,(1,.25,.07))]:
    bpy.ops.object.light_add(type='AREA',location=loc);o=bpy.context.object;o.data.energy=power;o.data.color=color;o.data.shape='DISK';o.data.size=4
    o.rotation_euler=(Vector((0,0,1.2))-o.location).to_track_quat('-Z','Y').to_euler()
scene.render.resolution_x=900;scene.render.resolution_y=900;scene.render.resolution_percentage=100
scene.render.filepath=str(p/'wrath_preview.png');bpy.ops.render.render(write_still=True)
