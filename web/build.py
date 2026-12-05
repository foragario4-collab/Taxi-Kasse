"""Baut die iPhone-Version (Web-App) aus derselben Seite wie die Android-App.

Aufruf: python3 web/build.py <Build-Nummer>
Ergebnis: Ordner _site/ (wird von GitHub Pages veröffentlicht)
"""
import os
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "app", "src", "main", "assets", "index.html")
WEB = os.path.join(ROOT, "web")
OUT = os.path.join(ROOT, "_site")
BUILD = sys.argv[1] if len(sys.argv) > 1 else "0"

s = open(SRC, encoding="utf-8").read()


def R(a, b):
    """Ersetzt genau eine Stelle; bricht ab, wenn die Stelle fehlt (dann lieber kein kaputter Build)."""
    global s
    n = s.count(a)
    if n != 1:
        sys.exit(f"Stelle nicht gefunden ({n}x): {a[:70]}")
    s = s.replace(a, b)


# Kopf: Home-Bildschirm-App fürs iPhone
R("<title>Taxi-Kasse</title>", """<title>Taxi-Kasse</title>
<link rel="manifest" href="manifest.webmanifest">
<link rel="apple-touch-icon" href="icons/apple-touch-icon.png">
<link rel="icon" type="image/png" href="icons/favicon-32.png">
<meta name="theme-color" content="#EEF0EC">
<meta name="apple-mobile-web-app-capable" content="yes">
<meta name="mobile-web-app-capable" content="yes">
<meta name="apple-mobile-web-app-title" content="Taxi-Kasse">
<meta name="apple-mobile-web-app-status-bar-style" content="default">
<meta name="format-detection" content="telephone=no">
<style>@media (max-width:600px){#fileBtn{display:none!important}}</style>""")

# Hell/Dunkel: Statusleiste am iPhone mitfärben
R("if(NATIVE){ try{ NATIVE.setDark(d); }catch(e){} } }",
  "if(NATIVE){ try{ NATIVE.setDark(d); }catch(e){} } var tc = document.querySelector('meta[name=\"theme-color\"]'); if(tc) tc.content = d ? \"#14191C\" : \"#EEF0EC\"; }")

# Sicherungskopie am iPhone: über das Teilen-Menü („In Dateien sichern“)
R('    const a = document.createElement("a"); a.href = URL.createObjectURL(',
  '''    try{
      const file = new File([json], filename, {type:"application/json"});
      if(navigator.canShare && navigator.canShare({files:[file]})){ await navigator.share({files:[file]}); setStatus("Sicherung gespeichert"); return; }
    }catch(e){ if(e && e.name==="AbortError"){ setStatus("Sicherung abgebrochen"); return; } }
    const a = document.createElement("a"); a.href = URL.createObjectURL(''')

# iPhone: Abstand zum Home-Balken unten (Strich statt Home-Button)
R('<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">',
  '<meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover">')
R("#fileBtn{display:none!important}}</style>", """#fileBtn{display:none!important}}
dialog.sheet{padding-bottom:calc(20px + env(safe-area-inset-bottom,0px))!important}
html.ios-home dialog.sheet{padding-bottom:46px!important}
html.ios-home .wrap{padding-bottom:70px}
</style>""")
R("<title>Taxi-Kasse</title>", """<title>Taxi-Kasse</title>
<script>
(function(){
  try{
    var standalone = window.navigator.standalone === true || (window.matchMedia && matchMedia("(display-mode: standalone)").matches);
    var iphone = /iPhone|iPod/.test(navigator.userAgent);
    if(!standalone || !iphone || Math.max(screen.width, screen.height) < 812) return;
    document.addEventListener("DOMContentLoaded", function(){
      var p = document.createElement("div");
      p.style.cssText = "position:fixed;bottom:0;left:0;width:1px;height:0;padding-bottom:env(safe-area-inset-bottom,0px);visibility:hidden;pointer-events:none";
      document.body.appendChild(p);
      if(p.offsetHeight < 10) document.documentElement.classList.add("ios-home");
      p.remove();
    });
  }catch(e){}
})();
</script>""")

# Offline-Betrieb und dauerhafter Speicher
R("""  initFile();
  connect();
})();""", """  initFile();
  connect();

  if(!NATIVE && "serviceWorker" in navigator && location.protocol === "https:"){
    navigator.serviceWorker.register("sw.js").catch(()=>{});
    try{ if(navigator.storage && navigator.storage.persist) navigator.storage.persist(); }catch(e){}
  }
})();""")

if os.path.exists(OUT):
    shutil.rmtree(OUT)
os.makedirs(os.path.join(OUT, "icons"))
open(os.path.join(OUT, "index.html"), "w", encoding="utf-8").write(s)
open(os.path.join(OUT, "sw.js"), "w", encoding="utf-8").write(
    open(os.path.join(WEB, "sw.js"), encoding="utf-8").read().replace("__BUILD__", BUILD))
shutil.copy(os.path.join(WEB, "manifest.webmanifest"), OUT)
for f in os.listdir(os.path.join(WEB, "icons")):
    shutil.copy(os.path.join(WEB, "icons", f), os.path.join(OUT, "icons", f))
open(os.path.join(OUT, ".nojekyll"), "w").close()
print("iPhone-Version gebaut:", sorted(os.listdir(OUT)))
