#!/usr/bin/env python3
"""Integra lotes de poses y props en Sprite.kt sin tocar los indices que ya estan.

Uso:
    python3 scripts/integrar_sprite.py app/src/main/java/com/estudio/focus/ui/Sprite.kt lote1.kt lote2.kt
    python3 scripts/integrar_sprite.py ... --write          # escribe el Sprite.kt
    python3 scripts/integrar_sprite.py ... --write --sprite-out /tmp/Sprite.kt

Lee tres formas de lote, que son las que llegan:
  A) un object con NOMBRES + POSES + MANOS + ANCLAS + SITIO_ANCLA (+ PROP_DE_POSE)
  B) un val por pose, con las filas, y los datos en los comentarios de la cabecera:
        MANOS (x,y)   ANCLAS (x,y)   y el nombre del prop en la misma linea o en la tabla
  C) un val por prop, con el ancla en el comentario de arriba: "ancla (x, y)"

No adivina: si a una pose le falta MANOS, ANCLAS o SITIO_ANCLA, se detiene y lo dice.
Falla en voz alta tambien si un nombre se repite, si una fila no mide 32, si un caracter no
esta en la paleta, o si los arrays por pose quedan con distinto largo.
"""
import re, sys, os

ANCHO_POSE = 32
ALTO_POSE = 32
PALETA = set("0123456789abcdefghijklmn")   # Sprite.PALETA, indices en base 36

ARRAYS_POR_POSE = ["POSE_NOMBRES", "POSES", "MANOS", "ANCLAS", "ANCLAS_POR_PROP", "SITIO_ANCLA", "CADERA", "PIERNA", "PROP_DE_POSE_IDX", "PROP_DE_POSE"]


class Error(Exception):
    pass


def sin_comentarios(texto):
    """Quita // ... de cada linea, respetando lo que va entre comillas."""
    salida = []
    for linea in texto.split("\n"):
        dentro = False
        corte = len(linea)
        i = 0
        while i < len(linea):
            c = linea[i]
            if c == '"':
                dentro = not dentro
            elif not dentro and c == "/" and i + 1 < len(linea) and linea[i + 1] == "/":
                corte = i
                break
            i += 1
        salida.append(linea[:corte] + " " * (len(linea) - corte))
    return "\n".join(salida)


def cerrar(texto, abre):
    """Indice del parentesis que cierra al que esta en `abre`, contando anidados."""
    prof = 0
    for i in range(abre, len(texto)):
        if texto[i] == "(":
            prof += 1
        elif texto[i] == ")":
            prof -= 1
            if prof == 0:
                return i
    raise Error("parentesis sin cerrar en la posicion %d" % abre)


def arrays_del_sprite(texto):
    """nombre -> (inicio_del_cuerpo, fin_del_cuerpo, texto_del_cuerpo) de cada val = arrayOf(...)."""
    limpio = sin_comentarios(texto)
    salida = {}
    for m in re.finditer(r"\bval\s+([A-Z][A-Z0-9_]*)\s*(?::[^=\n]+)?=\s*(?:intArrayOf|arrayOf)\s*\(", limpio):
        nombre = m.group(1)
        abre = limpio.index("(", m.end() - 1)
        cierra = cerrar(limpio, abre)
        salida[nombre] = (abre + 1, cierra, texto[abre + 1:cierra])
    return salida


def filas_de_bitmap(cuerpo):
    return re.findall(r'"([^"]*)"', cuerpo)


def entradas_de_lista(cuerpo):
    """Cantidad de entradas de primer nivel: comas fuera de parentesis y de comillas."""
    n = 0
    prof = 0
    dentro = False
    for c in cuerpo:
        if c == '"':
            dentro = not dentro
        elif not dentro:
            if c == "(":
                prof += 1
            elif c == ")":
                prof -= 1
            elif c == "," and prof == 0:
                n += 1
    return n + (1 if cuerpo.strip().rstrip(",").strip() else 0)


def leer_lote(ruta):
    """Devuelve (poses, props). Pose = dict(nombre, filas, manos, anclas, sitio, prop)."""
    texto = open(ruta).read()
    limpio = sin_comentarios(texto)
    poses, props = [], []

    # --- forma A: object con NOMBRES y POSES ---
    m = re.search(r"\bval\s+POSES\s*=\s*arrayOf\s*\(", limpio)
    if m:
        nombres = re.findall(r'"([^"]+)"', re.search(r"\bval\s+NOMBRES\s*=\s*arrayOf\s*\((.*?)\)", limpio, re.S).group(1)) \
                  or re.findall(r'"([^"]+)"', re.search(r"\bval\s+POSE_NOMBRES\s*=\s*arrayOf\s*\((.*?)\)", limpio, re.S).group(1))
        abre = limpio.index("(", m.end() - 1)
        cierra = cerrar(limpio, abre)
        cuerpo = limpio[abre + 1:cierra]
        bloques = re.findall(r"arrayOf\s*\((.*?)\)", cuerpo, re.S)
        if len(bloques) != len(nombres):
            raise Error("%s: %d nombres y %d bloques de filas" % (ruta, len(nombres), len(bloques)))
        def lista(nombre):
            mm = re.search(r"\bval\s+%s\s*=\s*arrayOf\s*\(" % nombre, limpio)
            if not mm:
                return None
            a = limpio.index("(", mm.end() - 1)
            c = cerrar(limpio, a)
            return limpio[a + 1:c]
        manos = re.findall(r"intArrayOf\s*\(\s*(-?\d+)\s*,\s*(-?\d+)\s*\)", lista("MANOS") or "")
        anclas = re.findall(r"intArrayOf\s*\(\s*(-?\d+)\s*,\s*(-?\d+)\s*\)", lista("ANCLAS") or "")
        sitio = re.findall(r'"([^"]*)"', lista("SITIO_ANCLA") or "")
        prop = re.findall(r'"([^"]*)"', lista("PROP_DE_POSE") or "")
        for i, nombre in enumerate(nombres):
            poses.append(dict(
                nombre=nombre,
                filas=filas_de_bitmap(bloques[i]),
                manos=[int(manos[i][0]), int(manos[i][1])] if i < len(manos) else None,
                anclas=[int(anclas[i][0]), int(anclas[i][1])] if i < len(anclas) else None,
                sitio=sitio[i] if i < len(sitio) else None,
                prop=prop[i] if i < len(prop) and prop[i] else None,
            ))
        return poses, props

    # --- forma B y C: un val por bloque ---
    PREFIJOS_POSE = ("DE_PIE_", "SENTADO_", "RECOSTADO_", "CAMINANDO_", "SALTANDO_", "ACOSTADO_")
    for mm in re.finditer(r"\bval\s+([A-Z][A-Z0-9_]*)\s*=\s*arrayOf\s*\(", limpio):
        nombre = mm.group(1)
        if nombre.startswith("PROPS_") or nombre in ("PALETA", "PAPELES"):
            continue
        a = limpio.index("(", mm.end() - 1)
        c = cerrar(limpio, a)
        filas = filas_de_bitmap(limpio[a + 1:c])
        # comentario que precede al val (hasta 6 lineas atras) y la linea de la cabecera que lo nombra
        es_pose = nombre.startswith(PREFIJOS_POSE)
        # todas las lineas de comentario que nombran a este bloque
        antes = texto[:mm.start()].rstrip("\n").split("\n")[-3:]
        lineas_nombre = [l for l in texto.split("\n")
                         if l.lstrip().startswith("//") and re.search(r"\b%s\b" % re.escape(nombre), l, re.I)]
        junto = "\n".join(antes + lineas_nombre)
        if not es_pose:
            ancla = re.search(r"ancla\s*\(\s*(\d+)\s*,\s*(\d+)\s*\)", junto, re.I)
            if not ancla:
                raise Error("%s: no se si %s es pose u objeto, y no encuentro su ancla" % (ruta, nombre))
            props.append(dict(nombre=nombre, filas=filas,
                              ancla=[int(ancla.group(1)), int(ancla.group(2))]))
            continue
        manos = re.search(r"MANOS\s*\(\s*(\d+)\s*,\s*(\d+)\s*\)", junto, re.I)
        anclas = re.search(r"ANCLAS\s*\(\s*(\d+)\s*,\s*(\d+)\s*\)", junto, re.I)
        poses.append(dict(
            nombre=nombre.lower(),
            filas=filas,
            manos=[int(manos.group(1)), int(manos.group(2))] if manos else None,
            anclas=[int(anclas.group(1)), int(anclas.group(2))] if anclas else None,
            sitio=None,
            prop=None,
        ))
    # el prop de cada pose: en la tabla de la cabecera (pose ... PROP_X_FRENTE MANOS ...)
    # o en la linea PROP_DE_POSE: "PROP_X" en nombre
    for x in poses:
        if x["prop"]:
            continue
        for linea in texto.split("\n"):
            if not linea.lstrip().startswith("//"):
                continue
            if not re.search(r"\b%s\b" % re.escape(x["nombre"]), linea, re.I):
                continue
            m2 = re.search(r"\b([A-Z][A-Z0-9_]*_(?:FRENTE|PERFIL|ESPALDAS)(?:_[0-9])?)\b", linea)
            if m2:
                x["prop"] = m2.group(1)
                break
    # estilo de cabecera "MANOS += intArrayOf(x, y) // nombre"
    bloque = None
    for linea in texto.split("\n"):
        if not linea.lstrip().startswith("//"):
            continue
        if re.search(r"\bMANOS\b", linea):
            bloque = "manos"
        elif re.search(r"\bANCLAS\b", linea):
            bloque = "anclas"
        elif re.search(r"SITIO_ANCLA", linea):
            bloque = "sitio"
        m4 = re.search(r"intArrayOf\s*\(\s*(-?\d+)\s*,\s*(-?\d+)\s*\)\s*//\s*([^\n]*)", linea)
        if m4 and bloque in ("manos", "anclas"):
            comentario = m4.group(3)
            destino = None
            for x in poses:
                if re.search(r"\b%s\b" % re.escape(x["nombre"]), comentario, re.I):
                    destino = x
                    break
            if destino is not None:
                destino[bloque] = [int(m4.group(1)), int(m4.group(2))]
            elif re.search(r"las otras", comentario, re.I):
                for x in poses:
                    if x[bloque] is None:
                        x[bloque] = [int(m4.group(1)), int(m4.group(2))]
    def por_corto(corto):
        """La pose del lote cuyo nombre termina en _corto, o se llama igual."""
        for x in poses:
            if x["nombre"] == corto or x["nombre"].endswith("_" + corto):
                return x
        return None
    for m5 in re.finditer(r'"([a-z]+)"\s+en\s+([a-z_]+)', texto):
        x = por_corto(m5.group(2))
        if x is not None:
            x["sitio"] = m5.group(1)
    for m5 in re.finditer(r'"([a-z]+)"\s+en\s+las otras', texto):
        for x in poses:
            if x["sitio"] is None:
                x["sitio"] = m5.group(1)
    for m3 in re.finditer(r'"([A-Z][A-Z0-9_]*)"\s+en\s+([a-z_]+)', texto):
        x = por_corto(m3.group(2))
        if x is not None and not x["prop"]:
            x["prop"] = m3.group(1)
    # nombre de catalogo de los props: PROPS_NOMBRES va por indice de PROPS_BITMAPS
    mn = re.search(r"\bval\s+PROPS_NOMBRES\s*=\s*arrayOf\s*\((.*?)\)", limpio, re.S)
    mb = re.search(r"\bval\s+PROPS_BITMAPS\s*=\s*arrayOf\s*\((.*?)\)", limpio, re.S)
    if mn and mb:
        catalogo = re.findall(r'"([^"]+)"', mn.group(1))
        bitmaps = re.findall(r"([A-Z][A-Z0-9_]*)", mb.group(1))
        for i, bm in enumerate(bitmaps):
            for x in props:
                if x["nombre"] == bm and i < len(catalogo):
                    x["catalogo"] = catalogo[i]
    for x in poses:
        if x["sitio"] is None:
            x["sitio"] = "mano" if x["manos"] else "ninguno"
        if x["prop"] and (x["manos"] is None or x["anclas"] is None):
            raise Error("%s: la pose %s lleva el prop %s y le falta MANOS o ANCLAS; no la integro a ciegas"
                        % (ruta, x["nombre"], x["prop"]))
        # sin prop, la pose no necesita manos ni ancla: se completa con (0,0), que es el valor
        # que ya usan las poses sin prop del sprite
        if x["manos"] is None:
            x["manos"] = [0, 0]
        if x["anclas"] is None:
            x["anclas"] = [0, 0]
    return poses, props


def revisar_pose(p, origen):
    if not p["filas"]:
        raise Error("%s: la pose %s no trae filas" % (origen, p["nombre"]))
    for i, fila in enumerate(p["filas"]):
        if len(fila) != ANCHO_POSE:
            raise Error("%s: la pose %s tiene la fila %d de %d celdas, no %d" % (origen, p["nombre"], i, len(fila), ANCHO_POSE))
        malos = set(fila) - PALETA
        if malos:
            raise Error("%s: la pose %s usa colores fuera de la paleta en la fila %d: %s" % (origen, p["nombre"], i, sorted(malos)))
    if len(p["filas"]) != ALTO_POSE:
        raise Error("%s: la pose %s tiene %d filas, no %d" % (origen, p["nombre"], len(p["filas"]), ALTO_POSE))
    faltan = [k for k in ("manos", "anclas", "sitio") if not p.get(k)]
    if faltan:
        raise Error("%s: a la pose %s le falta %s en la cabecera; no la integro a ciegas" % (origen, p["nombre"], ", ".join(faltan)))


def revisar_prop(p, origen):
    anchos = {len(f) for f in p["filas"]}
    if len(anchos) != 1:
        raise Error("%s: el prop %s tiene filas de anchos distintos: %s" % (origen, p["nombre"], sorted(anchos)))
    for i, fila in enumerate(p["filas"]):
        malos = set(fila) - PALETA
        if malos:
            raise Error("%s: el prop %s usa colores fuera de la paleta en la fila %d: %s" % (origen, p["nombre"], i, sorted(malos)))
    if not p.get("ancla"):
        raise Error("%s: al prop %s le falta el ancla" % (origen, p["nombre"]))


def contar(nombre, cuerpo):
    """Entradas de un array por pose, contadas por su forma y no por comas."""
    if nombre in ("MANOS", "ANCLAS"):
        return len(re.findall(r"intArrayOf\s*\(", cuerpo))
    if nombre == "ANCLAS_POR_PROP":
        return len(re.findall(r"mapOf\s*\(", cuerpo))
    if nombre in ("POSE_NOMBRES", "SITIO_ANCLA", "PROP_DE_POSE"):
        return len(re.findall(r'"', cuerpo)) // 2
    if nombre == "POSES":
        return len(re.findall(r"arrayOf\s*\(", cuerpo))
    return entradas_de_lista(cuerpo)


def main(argv):
    args = [a for a in argv if not a.startswith("--")]
    reemplazar = []
    if "--reemplazar" in argv:
        i = argv.index("--reemplazar") + 1
        while i < len(argv) and not argv[i].startswith("--"):
            reemplazar += [x.strip() for x in argv[i].split(",") if x.strip()]
            args = [x for x in args if x != argv[i]]
            i += 1
    reapuntar = []
    if "--reapuntar" in argv:
        i = argv.index("--reapuntar") + 1
        while i < len(argv) and not argv[i].startswith("--"):
            reapuntar.append(argv[i])
            args = [x for x in args if x != argv[i]]
            i += 1
    escribir = "--write" in argv
    salida = None
    if "--sprite-out" in argv:
        salida = argv[argv.index("--sprite-out") + 1]
        args = [a for a in args if a != salida]
    if len(args) < 1:
        print(__doc__)
        return 2
    ruta_sprite, lotes = args[0], args[1:]
    sprite = open(ruta_sprite).read()
    indice = arrays_del_sprite(sprite)
    for nombre in ARRAYS_POR_POSE + ["PROP_NOMBRES", "VARIANTES_BITMAPS"]:
        if nombre not in indice and nombre != "ANCLAS_POR_PROP":
            raise Error("Sprite.kt no tiene el array %s" % nombre)

    ya = set(re.findall(r'"([^"]+)"', indice["POSE_NOMBRES"][2]))
    ya_props = set(re.findall(r'"([^"]+)"', indice["PROP_NOMBRES"][2]))
    print("Sprite.kt: %d poses y %d props" % (len(ya), len(ya_props)))

    poses, props = [], []
    for lote in lotes:
        p, q = leer_lote(lote)
        print("  %s: %d poses, %d props" % (os.path.basename(lote), len(p), len(q)))
        for x in p:
            revisar_pose(x, lote)
        for x in q:
            revisar_prop(x, lote)
        poses += p
        props += q

    vistos = set()
    for x in poses:
        if x["nombre"] in ya:
            raise Error("la pose %s ya esta en Sprite.kt" % x["nombre"])
        if x["nombre"] in vistos:
            raise Error("la pose %s viene dos veces en el lote" % x["nombre"])
        vistos.add(x["nombre"])
    vals_del_sprite = set(re.findall(r"\bval\s+([A-Z][A-Z0-9_]*)\s*=\s*arrayOf", sprite))
    props_utiles = []
    for x in props:
        if x["nombre"] in vals_del_sprite:
            iguales = filas_de_bitmap(indice[x["nombre"]][2]) if x["nombre"] in indice else None
            if iguales == x["filas"]:
                print("  el prop %s ya estaba en Sprite.kt y es igual: no se agrega" % x["nombre"])
                continue
            if x["nombre"] not in reemplazar:
                raise Error("el prop %s ya existe en Sprite.kt con otro dibujo: no lo piso sin --reemplazar %s"
                            % (x["nombre"], x["nombre"]))
            ini, fin, _ = arrays_del_sprite(sprite)[x["nombre"]]
            cuerpo = "".join('\n        "%s",' % f for f in x["filas"]) + "\n    "
            sprite = sprite[:ini] + cuerpo + sprite[fin:]
            print("  el prop %s se reemplaza por la version del lote" % x["nombre"])
            continue
        if x["nombre"] in [y["nombre"] for y in props_utiles]:
            raise Error("el prop %s viene dos veces en el lote" % x["nombre"])
        props_utiles.append(x)
    props = props_utiles

    # --- armar lo que se agrega a cada array ---
    nombres_poses = "".join('        "%s",\n' % x["nombre"] for x in poses)
    bloques = []
    for x in poses:
        bloques.append("        arrayOf(  // %s\n" % x["nombre"] + "".join('            "%s",\n' % f for f in x["filas"]) + "        ),\n")
    manos = "".join("        intArrayOf(%d, %d),  // %s\n" % (x["manos"][0], x["manos"][1], x["nombre"]) for x in poses)
    anclas = "".join("        intArrayOf(%d, %d),  // %s\n" % (x["anclas"][0], x["anclas"][1], x["nombre"]) for x in poses)
    sitio = "".join(', "%s"' % x["sitio"] for x in poses)
    cadera = "".join(", %d" % 21 for x in poses)
    anclas_por_prop = "".join("        mapOf(),  // %s\n" % x["nombre"] for x in poses)
    pierna = "".join(", %d" % 11 for x in poses)

    variantes = re.findall(r"[A-Z][A-Z0-9_]*", indice["VARIANTES_BITMAPS"][2])
    for x in props:
        if x["nombre"] not in variantes:
            variantes.append(x["nombre"])
    nuevos_props_bitmap = "".join(
        "    val %s = arrayOf(\n" % x["nombre"] + "".join('        "%s",\n' % f for f in x["filas"]) + "    )\n\n" for x in props)
    idx, prop_de_pose = [], []
    for x in poses:
        if x["prop"]:
            if x["prop"] not in variantes:
                raise Error("la pose %s pide el prop %s y ese bitmap no esta en VARIANTES_BITMAPS ni en el lote" % (x["nombre"], x["prop"]))
            idx.append(", %d" % variantes.index(x["prop"]))
            prop_de_pose.append(', "%s"' % x["prop"])
        else:
            idx.append(", -1")
            prop_de_pose.append(', ""')
    # a PROP_NOMBRES solo entra un prop de catalogo nuevo: una variante de dibujo de un prop
    # que ya esta (AUDIFONOS_PERFIL sobre audifonos) no agrega nombre
    ya_catalogo = set(re.findall(r'"([^"]+)"', indice["PROP_NOMBRES"][2]))
    catalogo_nuevo = []
    for x in props:
        nombre_cat = x.get("catalogo") or re.sub(r"_(FRENTE|PERFIL|ESPALDAS)(_\d+)?$", "", x["nombre"]).lower()
        if nombre_cat in ya_catalogo:
            continue
        ya_catalogo.add(nombre_cat)
        catalogo_nuevo.append(nombre_cat)
    nombres_props = "".join(', "%s"' % n for n in catalogo_nuevo)

    # --- insertar al final de cada array, sin tocar lo que ya esta ---
    def insertar(texto, nombre, agregado):
        """Agrega al final del array, con o sin comentario en la ultima entrada."""
        ini, fin, _ = arrays_del_sprite(texto)[nombre]
        cuerpo = texto[ini:fin]
        if re.search(r",\s*(//[^\n]*)?\s*$", cuerpo):
            # ya termina en coma: la entrada nueva va en su propia linea, con la sangria de 8
            return texto[:fin].rstrip() + "\n" + agregado + "    " + texto[fin:]
        # array de una sola linea sin coma final
        return texto[:fin].rstrip() + agregado + "\n    " + texto[fin:]

    nuevo = sprite
    if poses:
        nuevo = insertar(nuevo, "POSE_NOMBRES", nombres_poses)
        nuevo = insertar(nuevo, "POSES", "".join(bloques))
        nuevo = insertar(nuevo, "MANOS", manos)
        nuevo = insertar(nuevo, "ANCLAS", anclas)
        if "ANCLAS_POR_PROP" in arrays_del_sprite(nuevo):
            nuevo = insertar(nuevo, "ANCLAS_POR_PROP", anclas_por_prop)
        nuevo = insertar(nuevo, "SITIO_ANCLA", sitio)
        nuevo = insertar(nuevo, "CADERA", cadera)
        nuevo = insertar(nuevo, "PIERNA", pierna)
        nuevo = insertar(nuevo, "PROP_DE_POSE_IDX", "".join(idx))
        nuevo = insertar(nuevo, "PROP_DE_POSE", "".join(prop_de_pose))
    if props:
        nuevo = insertar(nuevo, "PROP_NOMBRES", nombres_props)
        nuevo = insertar(nuevo, "VARIANTES_BITMAPS", "".join(", %s" % x["nombre"] for x in props
                                                         if x["nombre"] not in re.findall(r"[A-Z][A-Z0-9_]*", indice["VARIANTES_BITMAPS"][2])))
        # los bitmaps nuevos van antes de PROP_NOMBRES
        marca = nuevo.index("    val PROP_NOMBRES")
        nuevo = nuevo[:marca] + nuevos_props_bitmap + nuevo[marca:]

    # --- reapuntar el prop de una pose que ya existe (cambio de prop, no de dibujo) ---
    for par in reapuntar:
        if "=" not in par:
            raise Error("--reapuntar espera pose=PROP, no %r" % par)
        pose, prop = par.split("=", 1)
        nombres_ok = re.findall(r'"([^"]+)"', arrays_del_sprite(nuevo)["POSE_NOMBRES"][2])
        if pose not in nombres_ok:
            raise Error("--reapuntar: la pose %s no esta en Sprite.kt" % pose)
        nombres_var = re.findall(r"[A-Z][A-Z0-9_]*", arrays_del_sprite(nuevo)["VARIANTES_BITMAPS"][2])
        if prop not in nombres_var:
            raise Error("--reapuntar: el prop %s no esta en VARIANTES_BITMAPS" % prop)
        cuerpo_pd = arrays_del_sprite(nuevo)["PROP_DE_POSE"][2]
        lista_pd = re.findall(r'"([^"]*)"', cuerpo_pd)
        lista_pd[nombres_ok.index(pose)] = prop
        ini, fin, _ = arrays_del_sprite(nuevo)["PROP_DE_POSE"]
        nuevo = nuevo[:ini] + ", ".join('"%s"' % x for x in lista_pd) + nuevo[fin:]
        cuerpo_ix = arrays_del_sprite(nuevo)["PROP_DE_POSE_IDX"][2]
        lista_ix = [int(x) for x in cuerpo_ix.replace("\n", " ").split(",") if x.strip()]
        lista_ix[nombres_ok.index(pose)] = nombres_var.index(prop)
        ini, fin, _ = arrays_del_sprite(nuevo)["PROP_DE_POSE_IDX"]
        nuevo = nuevo[:ini] + ", ".join(str(x) for x in lista_ix) + nuevo[fin:]
        print("  reapuntada %s -> %s (variante %d)" % (pose, prop, nombres_var.index(prop)))

    # --- revision final: los arrays por pose tienen que quedar parejos ---
    fin_indice = arrays_del_sprite(nuevo)
    largos = {}
    for nombre in ARRAYS_POR_POSE:
        if nombre not in fin_indice and nombre == "ANCLAS_POR_PROP":
            continue
        largos[nombre] = contar(nombre, fin_indice[nombre][2])
    if len(set(largos.values())) != 1:
        raise Error("los arrays por pose quedaron desparejos: %s" % largos)
    print("  quedan %d poses, todos los arrays con %d entradas" % (largos["POSE_NOMBRES"], largos["POSE_NOMBRES"]))
    if props:
        print("  quedan %d props" % len(re.findall(r'"[^"]*"', fin_indice["PROP_NOMBRES"][2])))

    for x in poses:
        print("    + %-32s manos %-9s anclas %-9s %s" % (x["nombre"], x["manos"], x["anclas"], x["sitio"]))
    for x in props:
        print("    + %-32s prop, ancla %s" % (x["nombre"], x["ancla"]))

    if escribir:
        destino = salida or ruta_sprite
        open(destino, "w").write(nuevo)
        print("escrito %s" % destino)
    else:
        print("(sin --write no se toca nada)")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main(sys.argv[1:]))
    except Error as e:
        print("ERROR: %s" % e, file=sys.stderr)
        sys.exit(1)
