#!/usr/bin/env python3
"""Convierte los clips crudos de Flow en bucles de 3 s sin costura, listos para res/raw."""
import os, subprocess, sys, json
from PIL import Image, ImageChops, ImageStat

RAW = "/tmp/ef/build/raw"
OUT = "/tmp/ef/app/src/main/res/raw"
TMP = "/tmp/ef/build/tmp"

def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True)
    if p.returncode != 0:
        raise RuntimeError(" ".join(cmd) + "\n" + p.stderr[-1500:])
    return p.stdout

def probe(path):
    out = run(["ffprobe", "-v", "error", "-select_streams", "v:0", "-count_frames",
               "-show_entries", "stream=nb_read_frames,r_frame_rate,width,height",
               "-of", "json", path])
    st = json.loads(out)["streams"][0]
    num, den = st["r_frame_rate"].split("/")
    return int(st["nb_read_frames"]), float(num) / float(den), int(st["width"]), int(st["height"])

def frame(path, which, idx=0, out="f.png"):
    """Extrae el primer o el ultimo frame como PNG."""
    if which == "first":
        expr = "eq(n\\,0)"
        run(["ffmpeg", "-y", "-v", "error", "-i", path, "-vf", f"select={expr}",
             "-frames:v", "1", out])
    else:
        run(["ffmpeg", "-y", "-v", "error", "-sseof", "-0.2", "-i", path,
             "-vsync", "0", "-frames:v", "1", out])
    return Image.open(out).convert("RGB").resize((180, 320))

def seam_diff(path):
    a = frame(path, "first", out=os.path.join(TMP, "a.png"))
    b = frame(path, "last", out=os.path.join(TMP, "b.png"))
    st = ImageStat.Stat(ImageChops.difference(a, b))
    return sum(st.mean) / 3.0

def encode(src, dst, vf, crf=27):
    cmd = ["ffmpeg", "-y", "-v", "error", "-i", src]
    if vf:
        cmd += ["-vf", vf]
    cmd += ["-an", "-c:v", "libx264", "-profile:v", "baseline", "-level", "3.0",
            "-pix_fmt", "yuv420p", "-crf", str(crf), "-preset", "slow",
            "-movflags", "+faststart", "-r", "24", dst]
    run(cmd)

def crossfade_loop(src, dst, fps, dur, fade=0.5):
    """Corta el final y lo mezcla con el principio: el ultimo frame cae sobre el primero."""
    main = max(dur - fade, 0.5)
    fc = (
        f"[0:v]trim=0:{main:.3f},setpts=PTS-STARTPTS[a];"
        f"[0:v]trim={main:.3f}:{dur:.3f},setpts=PTS-STARTPTS[b];"
        f"[0:v]trim=0:{fade:.3f},setpts=PTS-STARTPTS[c];"
        f"[b][c]blend=all_expr='A*(1-(T/{fade:.3f}))+B*(T/{fade:.3f})'[x];"
        f"[a][x]concat=n=2:v=1:a=0[v]"
    )
    run(["ffmpeg", "-y", "-v", "error", "-i", src, "-filter_complex", fc, "-map", "[v]",
         "-an", "-c:v", "libx264", "-profile:v", "baseline", "-level", "3.0",
         "-pix_fmt", "yuv420p", "-crf", "27", "-preset", "slow",
         "-movflags", "+faststart", "-r", "24", dst])

def pingpong(src, dst, fps, dur):
    """Mitad de ida y mitad de vuelta: el ultimo frame es igual al primero."""
    half = dur / 2.0
    fc = (
        f"[0:v]trim=0:{half:.3f},setpts=PTS-STARTPTS,split[a][b];"
        f"[b]reverse[r];[a][r]concat=n=2:v=1:a=0[v]"
    )
    run(["ffmpeg", "-y", "-v", "error", "-i", src, "-filter_complex", fc, "-map", "[v]",
         "-an", "-c:v", "libx264", "-profile:v", "baseline", "-level", "3.0",
         "-pix_fmt", "yuv420p", "-crf", "27", "-preset", "slow",
         "-movflags", "+faststart", "-r", "24", dst])


def main():
    os.makedirs(OUT, exist_ok=True)
    os.makedirs(TMP, exist_ok=True)
    jobs = json.load(open(os.path.join(RAW, "index.json")))
    report = []
    for job in jobs:
        name, src = job["name"], os.path.join(RAW, job["file"])
        n, fps, w, h = probe(src)
        dur = n / fps
        d = seam_diff(src)
        direct = os.path.join(TMP, name + "_direct.mp4")
        encode(src, direct, None)
        size_direct = os.path.getsize(direct)
        chosen = "directo"
        best = direct
        if job.get("keep"):
            d = 0.0
        if d > 4.0:
            looped = os.path.join(TMP, name + "_loop.mp4")
            pingpong(src, looped, fps, dur)
            chosen = "pingpong"
            best = looped
        final = os.path.join(OUT, name + ".mp4")
        os.replace(best, final)
        n2, fps2, w2, h2 = probe(final)
        d2 = seam_diff(final)
        report.append(dict(name=name, frames=n, fps=round(fps, 2), dur=round(dur, 2),
                           seam_in=round(d, 1), modo=chosen, frames_out=n2,
                           dur_out=round(n2 / fps2, 2), seam_out=round(d2, 1),
                           kb=round(os.path.getsize(final) / 1024, 1)))
        print(report[-1])
    json.dump(report, open("/tmp/ef/build/loops_report.json", "w"), indent=1, ensure_ascii=False)

if __name__ == "__main__":
    main()
