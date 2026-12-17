import math,struct,zlib
from pathlib import Path
rows=[]
for y in range(64):
 row=bytearray([0])
 for x in range(64):
  if x<32:
   edge=min(x,31-x,y,63-y);s=int(85+28*math.sin(x*.18)+12*math.sin(x*13+y*7)+(65 if edge<2 else 0));rgb=(s-12,s,s+14)
  else:
   u=x-48;v=y-32;rune=abs(abs(u)*2+abs(v)-19)<2 or abs(u)<2 or abs(v)<2;s=255 if rune else 192+int(22*math.sin(y*.25));rgb=(s,s,s)
  row.extend((*[max(0,min(255,c)) for c in rgb],255))
 rows.append(row)
def chunk(t,d):return struct.pack('>I',len(d))+t+d+struct.pack('>I',zlib.crc32(t+d)&0xffffffff)
p=Path(__file__).resolve().parents[2]/'src/main/resources/assets/isekai_life/textures/entity/ranger_trap.png'
p.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',64,64,8,6,0,0,0))+chunk(b'IDAT',zlib.compress(b''.join(rows)))+chunk(b'IEND',b''))
