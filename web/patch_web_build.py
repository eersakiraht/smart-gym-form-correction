"""Adds the USB (Web Serial) support to a fresh Unity web build.
Usage: python web/patch_web_build.py docs/index.html   (run after copying the build into docs/)"""
import shutil, sys, pathlib
index = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "docs/index.html")
html = index.read_text(encoding="utf-8")
if "smartgym-serial.js" not in html:
    hook = ".then((unityInstance) => {"
    assert hook in html, "Unity start-up code not found"
    html = html.replace(hook, hook + "\n                window.smartGymUnity = unityInstance;", 1)
    html = html.replace("</body>", '    <script src="smartgym-serial.js"></script>\n  </body>', 1)
    index.write_text(html, encoding="utf-8")
src = pathlib.Path(__file__).resolve().with_name("smartgym-serial.js")
dst = index.resolve().with_name("smartgym-serial.js")
if src != dst:
    shutil.copy(src, dst)
print("patched", index)
