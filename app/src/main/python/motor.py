# -*- coding: utf-8 -*-
"""
motor.py · Puente entre la app de Android (Kotlin) y el motor de Búho.

La interfaz (Kotlin + Jetpack Compose) llama a estas funciones mediante
Chaquopy. Todas reciben texto/números y devuelven un JSON en texto.

El código base (agente_base.py) se incluye SIN MODIFICAR: se leen solo sus
imports y funciones (elegir, tiene, sacar_nombre, calcular) igual que en la
versión de escritorio, y su ciclo de consola nunca se ejecuta.
"""

import ast
import json
import math
import os
import random
import re
import shutil
import threading
import time
import types
from datetime import date, datetime, timedelta
from functools import wraps

import nucleo as N
import ia_groq

CARPETA_CODIGO = os.path.dirname(os.path.abspath(__file__))
RETO = 'Reto contra el reloj'
APARIENCIAS = ['Cuaderno', 'Noche', 'Océano', 'Atardecer', 'Lavanda', 'Grafito']
DIAS = ['lun', 'mar', 'mié', 'jue', 'vie', 'sáb', 'dom']
CHISTES = [
    '¿Qué le dice un bit a otro? Nos vemos en el bus.',
    '¿Por qué el libro de matemáticas estaba triste? Porque tenía demasiados problemas.',
    'Estudiar es como un vuelo: lo difícil es despegar, después es pura salsa.',
    '¿Cuál es el colmo de un programador? Que su novia le diga que no tiene clase.',
    '¿Por qué los búhos sacan buenas calificaciones? Porque siempre están en la rama correcta.',
]


# ════════════════════════════════════════════════════════════════════
# Código base (sin modificar)
# ════════════════════════════════════════════════════════════════════

def _leer_fuente_base(ruta):
    """Lee agente_base.py. En Android (Chaquopy) el código vive dentro del APK y
    no existe como archivo suelto, así que se pide al cargador de módulos."""
    try:
        with open(ruta, encoding='utf-8') as f:
            return f.read()
    except OSError:
        pass
    try:
        return __loader__.get_data(ruta).decode('utf-8')
    except Exception:
        pass
    import importlib.util
    spec = importlib.util.find_spec('agente_base')
    fuente = spec.loader.get_source('agente_base') if spec and spec.loader else None
    if fuente is None:
        raise FileNotFoundError('No se encontró agente_base.py dentro de la app')
    return fuente


def cargar_agente_base(ruta):
    fuente = _leer_fuente_base(ruta)
    arbol = ast.parse(fuente, filename=ruta)
    arbol.body = [n for n in arbol.body
                  if isinstance(n, (ast.Import, ast.ImportFrom, ast.FunctionDef))]
    espacio = {'__name__': 'agente_base'}
    exec(compile(arbol, ruta, 'exec'), espacio)
    return types.SimpleNamespace(**{f: espacio[f] for f in
                                    ('elegir', 'tiene', 'sacar_nombre', 'calcular')})


# ════════════════════════════════════════════════════════════════════
# Estado
# ════════════════════════════════════════════════════════════════════

_candado = threading.RLock()
_estado = {'progreso': None, 'bibliotecas': {}, 'base': None, 'esperando': None,
           'logros_nuevos': [], 'errores': {}}


def _api(funcion):
    """Serializa el acceso y convierte el resultado a JSON."""
    @wraps(funcion)
    def envoltura(*args):
        with _candado:
            try:
                resultado = funcion(*args)
            except Exception as error:               # nunca tumbar la app
                resultado = {'error': f'{error.__class__.__name__}: {error}'}
            if isinstance(resultado, dict):
                resultado.setdefault('logros', [])
                resultado['logros'] += _estado['logros_nuevos']
                _estado['logros_nuevos'] = []
            return json.dumps(resultado, ensure_ascii=False)
    return envoltura


def P():
    return _estado['progreso']


def B():
    return _estado['base']


def _guardar():
    N.guardar_progreso(P())


def _tema(tid):
    return next((t for t in P()['temas'] if t['id'] == tid), None)


def _activo():
    return _tema(P().get('tema_activo'))


def _bib(tid=None):
    tid = tid or P().get('tema_activo')
    return _estado['bibliotecas'].get(tid) or N.Biblioteca()


def _cargar_tema(tema, nombres=None, quitar_malos=False):
    bib = _estado['bibliotecas'].setdefault(tema['id'], N.Biblioteca())
    errores = []
    for nombre in list(nombres if nombres is not None else tema['archivos']):
        ruta = os.path.join(N.carpeta_tema(tema), nombre)
        try:
            bib.agregar(N.leer_documento(ruta))
        except N.ErrorLectura as error:
            errores.append((nombre, str(error)))
            if quitar_malos and nombre in tema['archivos']:
                tema['archivos'].remove(nombre)
                try:
                    os.remove(ruta)
                except OSError:
                    pass
    return errores


def _resumen_tema(t):
    bib = _estado['bibliotecas'].get(t['id'])
    dominio = N.promedio(t['quizzes'][-5:])
    faltan = None
    if t.get('fecha_examen'):
        faltan = (date.fromisoformat(t['fecha_examen']) - date.today()).days
    return {'id': t['id'], 'nombre': t['nombre'], 'color': t['color'], 'creado': t['creado'],
            'archivos': t['archivos'], 'examenes': len(t['quizzes']),
            'dominio': None if dominio is None else round(dominio),
            'faltan': faltan, 'ideas': sum(len(d.oraciones) for d in bib.documentos) if bib else 0}


# ════════════════════════════════════════════════════════════════════
# Inicio y estado general
# ════════════════════════════════════════════════════════════════════

@_api
def iniciar(carpeta_datos):
    os.makedirs(carpeta_datos, exist_ok=True)
    N.ARCHIVO_PROGRESO = os.path.join(carpeta_datos, 'buho_progreso.json')
    N.CARPETA_TEMAS = os.path.join(carpeta_datos, 'buho_temas')
    _estado['base'] = cargar_agente_base(os.path.join(CARPETA_CODIGO, 'agente_base.py'))
    _estado['progreso'] = N.cargar_progreso()
    _estado['bibliotecas'] = {}
    _estado['ia'] = ia_groq.IA(os.path.join(carpeta_datos, 'buho_ia.json'))
    _estado['ia_tarjetas'] = {'en_curso': False, 'hechos': 0, 'error': '', 'aviso': False}
    N.Biblioteca.ia_activa = _estado['ia'].disponible
    for tema in P()['temas']:
        _cargar_tema(tema)
    return _estado_dict()


def _estado_dict():
    tema = _activo()
    docs = [{'nombre': d.nombre, 'ideas': len(d.oraciones), 'definiciones': len(d.tarjetas)}
            for d in _bib().documentos]
    return {'nombre': P().get('nombre'), 'apariencia': P().get('apariencia', 'Cuaderno'),
            'voz': bool(P().get('voz')), 'tema_activo': tema['id'] if tema else None,
            'tema_nombre': tema['nombre'] if tema else None,
            'tema_color': tema['color'] if tema else None,
            'temas': [_resumen_tema(t) for t in P()['temas']], 'documentos': docs,
            'colores': N.COLORES_TEMA, 'apariencias': APARIENCIAS,
            'tipos_examen': list(N.TIPOS_EXAMEN), 'ia': _ia_dict()}


@_api
def estado():
    return _estado_dict()


@_api
def saludo_inicial():
    nombre = P().get('nombre')
    if not nombre:
        return {'texto': f'Hola, soy {N.NOMBRE_AGENTE}, tu asistente de estudio. ¿Cómo te llamas?'}
    texto = (f'¡Hola de nuevo, {nombre}! ' +
             B().elegir('¿Qué estudiamos hoy?', '¿Listo para repasar?', 'Sigamos donde nos quedamos.') +
             '\nEscribe «ayuda» para ver todo lo que puedo hacer.')
    tema = _activo()
    if tema:
        texto += f'\n\nRetomamos tu tema «{tema["nombre"]}».' + _recordatorios(tema)
    return {'texto': texto}


@_api
def set_apariencia(nombre):
    if nombre in APARIENCIAS:
        P()['apariencia'] = nombre
        _guardar()
    return {'ok': True}


@_api
def set_voz(activa):
    P()['voz'] = bool(activa)
    _guardar()
    return {'ok': True}


# ════════════════════════════════════════════════════════════════════
# Temas
# ════════════════════════════════════════════════════════════════════

def _mensaje_tema(tema, aviso, errores=()):
    bib = _bib(tema['id'])
    docs = len(bib.documentos)
    ideas = sum(len(d.oraciones) for d in bib.documentos)
    defs = sum(len(d.tarjetas) for d in bib.documentos)
    imagenes = sum(getattr(d, 'imagenes', 0) for d in bib.documentos)
    nota = f' (incluye texto de {imagenes} imagen(es))' if imagenes else ''
    nombre = tema['nombre']
    if aviso == 'crear':
        texto = (f'✓ ¡Tema «{nombre}» listo! Leí {docs} documento(s){nota}: {ideas} ideas y {defs} '
                 'definiciones.\nYa puedo hacerte exámenes, tarjetas, resúmenes y un plan de '
                 'estudio. Prueba «examen», «tarjetas», «resumen» o pregúntame «qué es …».')
    elif aviso == 'agregar':
        texto = (f'✓ Actualicé el tema «{nombre}»: ahora tiene {docs} documento(s){nota} con '
                 f'{ideas} ideas y {defs} definiciones.')
    else:
        texto = (f'Ahora estudias «{nombre}» ({docs} documento(s)).' + _recordatorios(tema) +
                 '\n¿Qué hacemos: «resumen», «examen» o «tarjetas»?')
    for archivo, mensaje in errores:
        quitado = ' Lo quité del tema.' if aviso in ('crear', 'agregar') else ''
        texto += f'\n✗ No pude leer «{archivo}»: {mensaje}{quitado}'
    if docs == 0:
        texto += '\nEste tema no tiene documentos legibles; agrégale otros.'
    return texto


def _copiar(tema, archivos):
    """archivos: lista de {'ruta': ruta temporal, 'nombre': nombre original}."""
    destino = N.carpeta_tema(tema)
    os.makedirs(destino, exist_ok=True)
    nuevos, rechazados = [], []
    for a in archivos:
        nombre = os.path.basename(a['nombre'] or a['ruta'])
        if os.path.splitext(nombre)[1].lower() not in N.LECTORES:
            rechazados.append((nombre, 'formato no compatible'))
            continue
        nombre_final = N.nombre_libre(nombre, set(tema['archivos']) | set(os.listdir(destino)))
        try:
            shutil.copyfile(a['ruta'], os.path.join(destino, nombre_final))
        except OSError:
            rechazados.append((nombre, 'no se pudo abrir el archivo'))
            continue
        tema['archivos'].append(nombre_final)
        nuevos.append(nombre_final)
    return nuevos, rechazados


@_api
def crear_tema(nombre, color, archivos_json):
    nombre = re.sub(r'\s+', ' ', nombre or '').strip()
    archivos = json.loads(archivos_json)
    if not nombre:
        return {'error': 'Escribe un nombre para el tema.'}
    if any(N.normalizar(t['nombre']) == N.normalizar(nombre) for t in P()['temas']):
        return {'error': 'Ya tienes un tema con ese nombre.'}
    if not archivos:
        return {'error': 'Sube al menos un documento.'}
    tema = N.nuevo_tema(nombre, color if color in N.COLORES_TEMA else N.COLORES_TEMA[0])
    nuevos, rechazados = _copiar(tema, archivos)
    if not nuevos:
        shutil.rmtree(N.carpeta_tema(tema), ignore_errors=True)
        return {'error': 'No pude usar ninguno de los archivos. Formatos compatibles: Word, '
                         'Excel, PowerPoint, PDF, OpenDocument, RTF, HTML, texto, CSV e '
                         'imágenes.'}
    P()['temas'].append(tema)
    P()['tema_activo'] = tema['id']
    errores = _cargar_tema(tema, quitar_malos=True)
    errores += rechazados
    _guardar()
    _revisar_logros()
    return {'mensaje': _mensaje_tema(tema, 'crear', errores), 'estado': _estado_dict()}


@_api
def agregar_documentos(tid, archivos_json):
    tema = _tema(tid) or _activo()
    if not tema:
        return {'error': 'Primero crea un tema.'}
    nuevos, rechazados = _copiar(tema, json.loads(archivos_json))
    errores = _cargar_tema(tema, nuevos, quitar_malos=True)
    errores += rechazados
    _guardar()
    return {'mensaje': _mensaje_tema(tema, 'agregar', errores), 'estado': _estado_dict()}


@_api
def quitar_documento(nombre_doc):
    tema = _activo()
    if not tema:
        return {'error': 'No hay tema activo.'}
    bib = _bib()
    for d in list(bib.documentos):
        if d.nombre == nombre_doc:
            bib.quitar(d)
            try:
                os.remove(d.ruta)
            except OSError:
                pass
    if nombre_doc in tema['archivos']:
        tema['archivos'].remove(nombre_doc)
    _guardar()
    return {'mensaje': f'Quité «{nombre_doc}» del tema «{tema["nombre"]}».',
            'estado': _estado_dict()}


@_api
def activar_tema(tid):
    tema = _tema(tid)
    if not tema:
        return {'error': 'Ese tema ya no existe.'}
    P()['tema_activo'] = tid
    if tid not in _estado['bibliotecas']:
        _cargar_tema(tema)
    _guardar()
    return {'mensaje': _mensaje_tema(tema, 'abrir'), 'estado': _estado_dict()}


@_api
def borrar_tema(tid):
    tema = _tema(tid)
    if not tema:
        return {'error': 'Ese tema ya no existe.'}
    shutil.rmtree(N.carpeta_tema(tema), ignore_errors=True)
    P()['temas'] = [t for t in P()['temas'] if t['id'] != tid]
    _estado['bibliotecas'].pop(tid, None)
    if P().get('tema_activo') == tid:
        P()['tema_activo'] = None
    _guardar()
    return {'mensaje': f'Borré el tema «{tema["nombre"]}».', 'estado': _estado_dict()}


@_api
def cambiar_color(tid, color):
    tema = _tema(tid)
    if tema and color in N.COLORES_TEMA:
        tema['color'] = color
        _guardar()
    return {'estado': _estado_dict()}


@_api
def exportar_tema(tid, ruta_salida):
    tema = _tema(tid)
    if not tema:
        return {'error': 'Ese tema ya no existe.'}
    N.exportar_tema_zip(tema, ruta_salida)
    return {'ok': True, 'nombre': re.sub(r'[\\/:*?"<>|]', '', tema['nombre']) + '.buho'}


@_api
def importar_tema(ruta):
    try:
        tema = N.importar_tema_zip(ruta, P()['temas'])
    except Exception as error:
        return {'error': f'Ese archivo no es un tema válido ({error}).'}
    P()['temas'].append(tema)
    P()['tema_activo'] = tema['id']
    errores = _cargar_tema(tema, quitar_malos=True)
    _guardar()
    _revisar_logros()
    return {'mensaje': _mensaje_tema(tema, 'crear', errores), 'estado': _estado_dict()}


# ════════════════════════════════════════════════════════════════════
# Actividad, logros y recordatorios
# ════════════════════════════════════════════════════════════════════

def _registrar_actividad(examenes=0, minutos=0, tarjetas=0, vuelos=0):
    dia = P()['actividad'].setdefault(date.today().isoformat(), {})
    for clave, valor in (('examenes', examenes), ('minutos', minutos),
                         ('tarjetas', tarjetas), ('vuelos', vuelos)):
        dia[clave] = dia.get(clave, 0) + valor


def _dias_seguidos():
    actividad = P()['actividad']
    dia = date.today()
    if dia.isoformat() not in actividad:
        dia -= timedelta(days=1)
    cuenta = 0
    while dia.isoformat() in actividad:
        cuenta += 1
        dia -= timedelta(days=1)
    return cuenta


def _revisar_logros(racha=0, estudio=False):
    p = P()
    temas = p['temas']
    quizzes = [q for t in temas for q in t['quizzes']]
    total = {k: sum(t['stats'][k] for t in temas) + p['general'][k]
             for k in ('pomodoros', 'tarjetas')}
    hora = datetime.now().hour
    seguidos = _dias_seguidos()
    cumplidos = {
        'primer_tema': len(temas) >= 1, 'cinco_temas': len(temas) >= 5,
        'primer_examen': len(quizzes) >= 1, 'diez_examenes': len(quizzes) >= 10,
        'perfecto': any(q['aciertos'] >= q['total'] for q in quizzes),
        'racha_5': racha >= 5 or any(q.get('mejor_racha', 0) >= 5 for q in quizzes),
        'racha_10': racha >= 10 or any(q.get('mejor_racha', 0) >= 10 for q in quizzes),
        'dificil': any(q.get('dificultad') == 'Difícil' and q['aciertos'] / q['total'] >= .8
                       for q in quizzes),
        'todos_tipos': set(t for t in N.TIPOS_EXAMEN if t != RETO) <=
        {q.get('tipo') for q in quizzes},
        'reto_10': any(r['aciertos'] >= 10 for t in temas for r in t['retos']),
        'primer_enfoque': total['pomodoros'] >= 1, 'diez_enfoques': total['pomodoros'] >= 10,
        'tarjetas_50': total['tarjetas'] >= 50,
        'constancia_3': seguidos >= 3, 'constancia_7': seguidos >= 7,
        'nocturno': estudio and (hora >= 22 or hora < 4),
        'madrugador': estudio and 4 <= hora < 7,
        'plan': any(t.get('fecha_examen') for t in temas),
    }
    for ident, nombre, descripcion, _s in N.LOGROS:
        if cumplidos.get(ident) and ident not in p['logros']:
            p['logros'][ident] = date.today().isoformat()
            _estado['logros_nuevos'].append({'nombre': nombre, 'descripcion': descripcion})
    if _estado['logros_nuevos']:
        _guardar()


def _recordatorios(tema):
    partes = []
    bib = _estado['bibliotecas'].get(tema['id'])
    if bib and bib.documentos:
        pendientes, nuevas = N.tarjetas_pendientes(tema, bib.tarjetas())
        total = len(pendientes) + min(len(nuevas), N.NUEVAS_POR_DIA)
        if total:
            partes.append(f'Hoy tienes {total} tarjeta(s) para repasar.')
    hoy = _tarea_de_hoy(tema)
    if hoy:
        partes.append(hoy)
    return ('\n' + '\n'.join(partes)) if partes else ''


@_api
def logros():
    ganados = P()['logros']
    return {'lista': [{'id': i, 'nombre': n, 'descripcion': d, 'simbolo': s,
                       'ganado': i in ganados, 'fecha': ganados.get(i)}
                      for i, n, d, s in N.LOGROS]}


# ════════════════════════════════════════════════════════════════════
# Conversación
# ════════════════════════════════════════════════════════════════════

def _pide_material():
    tema = _activo()
    if not tema:
        if P()['temas']:
            return 'Elige un tema en «Mis temas» con el botón «Estudiar».'
        return 'Primero crea un tema en «Mis temas» con el botón «+ Crear tema».'
    return (f'El tema «{tema["nombre"]}» no tiene documentos legibles. '
            'Agrégale con «Agregar documentos».')


def _hay_material():
    return bool(_bib().documentos)


def _extraer_consulta(t):
    patron = (r'(?:qu[eé] (?:es|son|significa|era|fue)|expl[ií]ca(?:me)?|'
              r'define|definici[oó]n de|busca|h[aá]blame (?:de|sobre)|'
              r'dime (?:de|sobre|qu[eé] es)|informaci[oó]n (?:de|sobre)|'
              r'qui[eé]n (?:es|fue)|para qu[eé] sirve|c[oó]mo funciona|'
              r'cu[aá]l es|cu[aá]les son)\s+(.+)')
    m = re.search(patron, t)
    if m:
        consulta = m.group(1).strip(' ?¿.!¡')
        return re.sub(r'^(el|la|los|las|un|una|unos|unas|lo)\s+', '', consulta)
    return None


def _texto_busqueda(consulta):
    resultados, definiciones = _bib().buscar(consulta)
    if not resultados and not definiciones:
        return None
    partes = [f'Esto encontré sobre «{N.recortar(consulta, 50)}»:']
    for termino, definicion, doc in definiciones:
        partes.append(f'\n★ {termino}: {definicion}\n    — {doc.nombre}')
    for oracion, doc in resultados:
        if any(d.lower() in oracion.lower() for _t, d, _doc in definiciones):
            continue
        partes.append(f'\n• {oracion}\n    — {doc.nombre}')
    return '\n'.join(partes)


def _texto_busqueda_global(consulta):
    partes = []
    for tema in P()['temas']:
        bib = _estado['bibliotecas'].get(tema['id'])
        if not bib or not bib.documentos:
            continue
        resultados, definiciones = bib.buscar(consulta, n=2)
        if not resultados and not definiciones:
            continue
        partes.append(f'▸ En «{tema["nombre"]}»:')
        for termino, definicion, doc in definiciones[:1]:
            partes.append(f'   ★ {termino}: {N.recortar(definicion, 160)}  ({doc.nombre})')
        for oracion, doc in resultados:
            if any(d.lower() in oracion.lower() for _t, d, _doc in definiciones[:1]):
                continue
            partes.append(f'   • {N.recortar(oracion, 170)}  ({doc.nombre})')
    if not partes:
        return f'No encontré «{consulta}» en ninguno de tus temas.'
    return f'Resultados de «{consulta}» en todos tus temas:\n\n' + '\n'.join(partes)


@_api
def busqueda_global(consulta):
    return {'texto': _texto_busqueda_global(consulta)}


def _texto_resumen(t=''):
    if not _hay_material():
        return _pide_material()
    bib = _bib()
    doc = bib.buscar_documento(t) if t else None
    docs = [doc] if doc else bib.documentos
    partes = []
    for d in docs:
        ideas = bib.resumen(d, maximo=None if len(docs) == 1 else 4)
        if ideas:
            partes.append(f'Resumen de «{d.nombre}»:\n' +
                          '\n'.join(f'  {i}. {o}' for i, o in enumerate(ideas, 1)))
    return '\n\n'.join(partes) if partes else 'No encontré suficientes oraciones para resumir.'


def _texto_conceptos():
    if not _hay_material():
        return _pide_material()
    bib = _bib()
    partes = []
    for d in bib.documentos:
        if d.temas:
            partes.append(f'Subtemas de «{d.nombre}»:\n' +
                          '\n'.join(f'  • {tema}' for tema in d.temas[:12]))
    claves = bib.palabras_clave(n=15)
    if claves:
        partes.append('Conceptos clave: ' + ', '.join(claves) + '.')
    total = sum(len(d.tarjetas) for d in bib.documentos)
    if total:
        partes.append(f'Encontré {total} definiciones para tus tarjetas y exámenes.')
    partes.append('Pregúntame «qué es …» sobre cualquiera de ellos.')
    return '\n\n'.join(partes)


def _texto_lista_temas():
    temas = P()['temas']
    if not temas:
        return 'Aún no tienes temas. Escribe «crear tema» para empezar.'
    activo = P().get('tema_activo')
    lineas = ['Tus temas:']
    for t in temas:
        prom = N.promedio(t['quizzes'][-5:])
        nota = f' · dominio {prom:.0f}%' if prom is not None else ''
        marca = '  ← activo' if t['id'] == activo else ''
        lineas.append(f'  • {t["nombre"]} ({len(t["archivos"])} doc.){nota}{marca}')
    lineas.append('\nPara cambiar escribe «estudiar <nombre del tema>».')
    return '\n'.join(lineas)


def _texto_progreso():
    tema = _activo()
    if not tema:
        return 'Elige un tema para ver su progreso, o revisa «Mi progreso».'
    q = tema['quizzes']
    prom = N.promedio(q)
    linea = (f'En «{tema["nombre"]}» llevas {len(q)} examen(es) con promedio de {prom:.0f}%.'
             if q else f'Aún no haces exámenes de «{tema["nombre"]}».')
    s = tema['stats']
    record = max((r['aciertos'] for r in tema['retos']), default=0)
    return (f'{linea}\nVuelos de enfoque: {s["pomodoros"]} ({s["minutos"]} min).'
            f'\nTarjetas dominadas: {s["tarjetas"]}. Récord del reto: {record}.'
            f'\nDías seguidos estudiando: {_dias_seguidos()}.')


AYUDA = ('Esto es lo que puedo hacer:\n\n'
         '• «crear tema» / «importar tema»: temas con tus documentos (Word, Excel, '
         'PowerPoint, PDF, OpenDocument, RTF, HTML, texto, CSV y fotos; también leo el '
         'texto de las imágenes y de los PDF escaneados).\n'
         '• «mis temas» / «estudiar <tema>»: ver tus temas o cambiar de tema.\n'
         '• «qué es …» / «explica …»: respondo con los documentos del tema.\n'
         '• «buscar en todos <palabra>»: busco en todos tus temas.\n'
         '• «resumen» y «conceptos».\n'
         '• «examen»: mixto, opción múltiple, verdadero o falso, completar, abiertas o '
         'relacionar, en 3 dificultades. Ej.: «examen difícil de preguntas abiertas».\n'
         '• «reto»: contesta todo lo que puedas en 2 minutos.\n'
         '• «tarjetas»: repaso inteligente.\n'
         '• «plan» / «qué me toca hoy»: plan de estudio según tu fecha de examen.\n'
         '• «modo enfoque», «progreso» y «logros».\n'
         '• «modo oscuro», «modo claro» o «apariencia».\n'
         '• «activa la voz»: leo mis respuestas en voz alta.\n\n'
         'También sé decirte la hora, la fecha, hacer cuentas (ej. «cuánto es 12 por 4») y '
         'platicar un rato.')


def _config_examen(t):
    config = {'tipo': None, 'dificultad': None, 'n': None}
    tn = N.normalizar(t)
    for nivel in ('Fácil', 'Normal', 'Difícil'):
        if N.normalizar(nivel) in tn:
            config['dificultad'] = nivel
    for clave, tipo in (('abiert', 'Preguntas abiertas'), ('opcion multiple', 'Opción múltiple'),
                        ('verdadero', 'Verdadero o falso'), ('complet', 'Completar (escribir)'),
                        ('relacion', 'Relacionar columnas'), ('mixto', 'Mixto')):
        if clave in tn:
            config['tipo'] = tipo
    numero = re.search(r'\b(5|10|15|20)\b', t)
    if numero:
        config['n'] = int(numero.group(1))
    return config


def _tema_por_nombre(texto):
    texto = N.normalizar(texto)
    for t in P()['temas']:
        nombre = N.normalizar(t['nombre'])
        if nombre and (nombre in texto or texto in nombre):
            return t
    return None


@_api
def responder(original):
    """Devuelve {'texto': respuesta, 'accion': opcional, 'datos': opcional}."""
    b = B()
    t = (original or '').lower().strip()
    if not t:
        return {'texto': ''}

    def r(texto, accion=None, **datos):
        return {'texto': texto, 'accion': accion, 'datos': datos}

    if _estado['esperando'] == 'operacion':
        _estado['esperando'] = None
        resultado = b.calcular(t)
        return r(f'Da {resultado}.' if resultado else 'Mmm, no pude entender esa operación.')

    if not P().get('nombre'):                         # saludo del código base
        P()['nombre'] = b.sacar_nombre(original)
        _guardar()
        saludo = 'Hola'
        for s in ('buenos días', 'buenas tardes', 'buenas noches'):
            if s in t:
                saludo = s.capitalize()
        extra, accion = '', 'animo:feliz'
        if not P()['temas']:
            extra = ('\n\nEmpecemos creando tu primer tema: ve a «Mis temas», presiona '
                     '«+ Crear tema» y sube tus apuntes.')
        return r(f'{saludo}, {P()["nombre"]}. ' +
                 b.elegir('Mucho gusto.', 'Un placer.', 'Encantado de conocerte.') + extra +
                 '\nEscribe «ayuda» para ver todo lo que sé hacer.', accion, nombre=P()['nombre'])

    nombre = P()['nombre']
    if b.tiene(t, 'salir', 'adiós', 'adios', 'chao', 'bye'):
        return r(b.elegir('Hasta luego', 'Nos vemos', 'Cuídate mucho') +
                 f', {nombre}. ¡Éxito en tus estudios!', 'salir')
    if b.tiene(t, 'ayuda', 'comandos', 'help', 'qué puedes hacer', 'que puedes hacer',
               'qué sabes hacer', 'que sabes hacer'):
        return r(AYUDA)
    if re.search(r'(me llamo|mi nombre es|me dicen)\s+[a-záéíóúñ]', t):
        P()['nombre'] = b.sacar_nombre(original)
        _guardar()
        return r(f'Listo, ahora te llamaré {P()["nombre"]}.', 'nombre', nombre=P()['nombre'])

    if t.strip() in ('ia', 'inteligencia artificial', 'groq') or \
            b.tiene(t, 'configurar ia', 'activar ia', 'usar ia'):
        if _ia_lista():
            return {'texto': 'La IA (Groq) está activa: redacta tus exámenes y tarjetas. '
                             'Te abro la configuración por si quieres cambiar algo.',
                    'accion': 'ia', 'datos': {}}
        return {'texto': 'La IA está apagada. Te abro la configuración: pega tu clave '
                         'gratuita de Groq y Búho redactará tus exámenes y tarjetas con IA.',
                'accion': 'ia', 'datos': {}}

    if b.tiene(t, 'ocr', 'leer imágenes', 'leer imagenes', 'lees imágenes', 'lees imagenes',
               'reconocimiento de texto'):
        if N.motor_ocr():
            return r('La lectura de imágenes está activa con ML Kit: leo fotos, capturas, '
                     'imágenes dentro de tus documentos y PDF escaneados, sin internet.')
        return r('La lectura de imágenes no está disponible en este dispositivo.')

    # apariencia y voz
    if b.tiene(t, 'modo oscuro', 'tema oscuro', 'modo noche'):
        P()['apariencia'] = 'Noche'
        _guardar()
        return r('Activando el estilo «Noche».', 'apariencia', nombre='Noche')
    if b.tiene(t, 'modo claro', 'tema claro'):
        P()['apariencia'] = 'Cuaderno'
        _guardar()
        return r('Volviendo al estilo «Cuaderno».', 'apariencia', nombre='Cuaderno')
    for estilo in APARIENCIAS:
        if N.normalizar(estilo) in N.normalizar(t) and b.tiene(t, 'estilo', 'apariencia',
                                                               'colores', 'pon', 'cambia'):
            P()['apariencia'] = estilo
            _guardar()
            return r(f'Cambiando al estilo «{estilo}».', 'apariencia', nombre=estilo)
    if b.tiene(t, 'apariencia', 'estilos', 'colores'):
        return r('Tengo estos estilos: ' + ', '.join(APARIENCIAS) +
                 '.\nEscribe por ejemplo «pon el estilo Océano» o cámbialo en Ajustes.')
    if b.tiene(t, 'activa la voz', 'habla', 'lee en voz alta', 'desactiva la voz',
               'silencio', 'voz'):
        quiere = not b.tiene(t, 'desactiva', 'silencio', 'quita')
        P()['voz'] = quiere
        _guardar()
        return r('Voz activada.' if quiere else 'Voz desactivada.', 'voz', activa=quiere)

    # temas
    if b.tiene(t, 'crear tema', 'crear un tema', 'nuevo tema', 'agregar tema'):
        return r('Va, ponle nombre a tu tema y sube los documentos que quieras.', 'crear_tema')
    if b.tiene(t, 'importar tema', 'importar'):
        return r('Elige el archivo .buho que quieras importar.', 'importar')
    if b.tiene(t, 'exportar tema', 'exportar', 'compartir tema'):
        tema = _activo()
        if not tema:
            return r('Primero elige un tema.')
        return r(f'Elige dónde guardar «{tema["nombre"]}».', 'exportar', id=tema['id'])
    m = re.search(r'(?:busca(?:r)? en todos(?: mis temas)?|buscar en mis temas)\s+(.+)', t)
    if m:
        return r(_texto_busqueda_global(m.group(1).strip(' ?¿.!')))
    m = re.search(r'(?:estudiar|estudia|abre el tema|abrir el tema|abrir tema|'
                  r'cambia(?:r)? (?:de tema )?a|usa(?:r)? el tema)\s+(?:el tema\s+)?(.+)', t)
    if m:
        tema = _tema_por_nombre(m.group(1))
        if tema:
            if tema['id'] == P().get('tema_activo'):
                return r(f'Ya estamos estudiando «{tema["nombre"]}».')
            P()['tema_activo'] = tema['id']
            if tema['id'] not in _estado['bibliotecas']:
                _cargar_tema(tema)
            _guardar()
            return r(_mensaje_tema(tema, 'abrir'), 'tema_cambiado')
    if b.tiene(t, 'mis temas', 'temas', 'lista de temas', 'qué temas tengo', 'que temas tengo'):
        return r(_texto_lista_temas(), 'ir:temas')
    if b.tiene(t, 'cargar', 'abrir archivo', 'subir archivo', 'agregar archivo',
               'agregar documento', 'subir documento'):
        if _activo():
            return r('Elige los documentos para agregarlos a tu tema.', 'agregar_documentos')
        return r('Primero creemos un tema para guardar esos documentos.', 'crear_tema')
    if b.tiene(t, 'materiales', 'archivos', 'documentos', 'mis apuntes'):
        if not _hay_material():
            return r(_pide_material())
        lineas = [f'Documentos de «{_activo()["nombre"]}»:'] + [
            f'  • {d.nombre}: {len(d.oraciones)} ideas, {len(d.tarjetas)} definiciones'
            for d in _bib().documentos]
        return r('\n'.join(lineas))
    if b.tiene(t, 'resumen', 'resume', 'resúmeme', 'resumeme', 'resumir'):
        return r(_texto_resumen(t))
    if b.tiene(t, 'conceptos', 'palabras clave', 'subtemas', 'índice', 'indice'):
        return r(_texto_conceptos())

    # plan y logros
    if b.tiene(t, 'qué me toca', 'que me toca', 'plan', 'fecha de examen',
               'cuándo es mi examen', 'cuando es mi examen'):
        tema = _activo()
        if not tema:
            return r(_pide_material())
        tarea = _tarea_de_hoy(tema)
        if tarea:
            return r(tarea, 'ir:plan')
        return r(f'«{tema["nombre"]}» aún no tiene fecha de examen. En «Mi plan» ponla y te '
                 'reparto el tema por días.', 'ir:plan')
    if b.tiene(t, 'logros', 'insignias', 'medallas', 'trofeos'):
        return r(f'Llevas {len(P()["logros"])} de {len(N.LOGROS)} logros. ¡Vamos por más!',
                 'ir:logros')

    # estudio
    if b.tiene(t, 'reto', 'contra el reloj', 'contrarreloj'):
        if not _hay_material():
            return r(_pide_material())
        return r('¡Reto contra el reloj! Contesta todo lo que puedas en 2 minutos. ¡Ya!', 'reto')
    if b.tiene(t, 'quiz', 'examen', 'evalúame', 'evaluame', 'pregúntame', 'preguntame',
               'test', 'ponme a prueba', 'cuestionario'):
        if not _hay_material():
            return r(_pide_material())
        config = _config_examen(t)
        return r('¡Va! Te preparo un examen. Cada examen sale distinto. ¡Suerte!', 'examen',
                 **config)
    if b.tiene(t, 'tarjetas', 'flashcards', 'fichas', 'repasar', 'repaso'):
        if not _hay_material():
            return r(_pide_material())
        return r('Abriendo tu repaso. Toca la tarjeta para voltearla.', 'tarjetas')
    if b.tiene(t, 'pomodoro', 'enfoque', 'modo enfoque', 'temporizador', 'concentrarme',
               'concentración', 'concentracion'):
        return r('Abriendo el Modo enfoque: vuelos de 25 minutos, descansos de 5 y uno largo '
                 'cada 4 vuelos.', 'ir:enfoque')
    if b.tiene(t, 'progreso', 'estadísticas', 'estadisticas', 'cómo voy', 'como voy',
               'calificaciones'):
        return r(_texto_progreso(), 'ir:progreso')

    # funciones heredadas del código base
    if b.tiene(t, 'hora') and not b.tiene(t, 'horario'):
        h = datetime.now().strftime('%H:%M')
        return r(b.elegir(f'Son las {h}.', f'Ahorita son las {h}.'))
    if b.tiene(t, 'fecha') or 'qué día' in t or 'que dia' in t:
        return r('Hoy es ' + datetime.now().strftime('%d/%m/%Y') + '.')
    if (b.tiene(t, 'calcula', 'cuánto es', 'cuanto es', 'suma', 'resta', 'multiplica', 'divide')
            or re.search(r'\d\s*[+\-*/x]\s*\d', t)):
        resultado = b.calcular(t)
        if resultado:
            return r(f'Da {resultado}.')
        _estado['esperando'] = 'operacion'
        return r('Claro, ¿qué operación? (ejemplo: 5 + 3)')
    if b.tiene(t, 'tu nombre', 'cómo te llamas', 'como te llamas', 'quién eres', 'quien eres'):
        return r(f'Soy {N.NOMBRE_AGENTE}, un agente inteligente de estudio hecho en Python '
                 'y Kotlin.')
    if b.tiene(t, 'mi nombre', 'cómo me llamo', 'como me llamo'):
        return r(f'Te llamas {nombre}.')

    consulta = _extraer_consulta(t)
    if consulta:
        if not _hay_material():
            return r('Todavía no tengo material para responder eso. ' + _pide_material())
        respuesta = _texto_busqueda(consulta)
        if respuesta:
            return r(respuesta)
        return r(f'No encontré nada sobre «{consulta}» en «{_activo()["nombre"]}». Prueba con '
                 f'otras palabras o escribe «buscar en todos {consulta}».')

    if b.tiene(t, 'hola', 'buenas', 'buenos días', 'saludo', 'salúdame', 'saludame',
               'qué onda', 'que onda'):
        return r(b.elegir(f'¡Hola {nombre}!', f'¡Qué onda, {nombre}!', f'¡Buenas, {nombre}!') +
                 ' ¿Qué estudiamos?', 'animo:feliz')
    if b.tiene(t, 'cómo estás', 'como estas', 'cómo andas', 'como andas'):
        return r(b.elegir('Muy bien, gracias. ¿Y tú?', 'Todo tranquilo por aquí. ¿Y tú cómo vas?'))
    if b.tiene(t, 'bien', 'excelente', 'genial', 'contento'):
        return r(b.elegir('¡Qué bueno! Me da gusto.', 'Me alegra escuchar eso.') +
                 ' Aprovechemos esa energía para estudiar.', 'animo:feliz')
    if b.tiene(t, 'mal', 'cansado', 'triste', 'estresado'):
        return r(b.elegir('Ánimo, ya pasará. ¿Quieres platicar?', 'Lamento escucharlo. Aquí estoy.') +
                 '\nSi el estudio te está pesando, prueba el Modo enfoque: 25 minutos de '
                 'concentración y luego un descanso.', 'animo:triste')
    if b.tiene(t, 'gracias'):
        return r(b.elegir('¡De nada!', 'Para eso estoy.', f'Con gusto, {nombre}.'), 'animo:feliz')
    if b.tiene(t, 'chiste'):
        return r(random.choice(CHISTES), 'animo:feliz')
    if b.tiene(t, 'ia') or 'inteligencia artificial' in t:
        return r('La Inteligencia Artificial permite que las máquinas aprendan y tomen '
                 'decisiones. Yo la uso para entender tus apuntes, resumirlos, hacerte '
                 'preguntas y planear tu repaso.')
    if _hay_material():
        respuesta = _texto_busqueda(original)
        if respuesta:
            return r(respuesta)
    return r(b.elegir('Mmm, no estoy seguro de entender. ¿Me lo dices de otra forma?',
                      'Eso no me lo sé todavía. ¿Puedes explicarme mejor?') +
             '\n(Escribe «ayuda» para ver los comandos.)')


# ════════════════════════════════════════════════════════════════════
# Exámenes
# ════════════════════════════════════════════════════════════════════

def _docs(nombre_doc):
    bib = _bib()
    docs = [d for d in bib.documentos if d.nombre == nombre_doc]
    return docs or bib.documentos


def _limpiar_pregunta(p):
    p = dict(p)
    p.pop('usa', None)
    p['etiqueta'] = N.NOMBRE_TIPO[p['tipo']]
    return p


@_api
def generar_examen(tipo, dificultad, n, nombre_doc):
    tema = _activo()
    if not _hay_material():
        return {'error': _pide_material()}
    reto = tipo == RETO
    aviso_ia = ''
    con_ia = False
    if not reto and _ia_lista():
        try:
            preguntas = _bib().generar_examen_ia(
                _ia(), _docs(nombre_doc), int(n), tipo, dificultad, tema['vistas'],
                tema['fallos'], tema.get('ultimas_ia', []))
            hechas = [p['enunciado'][:90] for p in preguntas if p.get('ia')]
            con_ia = bool(hechas)
            tema['ultimas_ia'] = (tema.get('ultimas_ia', []) + hechas)[-40:]
        except ia_groq.ErrorIA as error:
            aviso_ia = str(error)
            preguntas = _bib().generar_examen(_docs(nombre_doc), int(n), tipo, dificultad,
                                              tema['vistas'], tema['fallos'])
    else:
        preguntas = _bib().generar_examen(_docs(nombre_doc), 40 if reto else int(n), tipo,
                                          dificultad, tema['vistas'], tema['fallos'])
    if not preguntas:
        return {'error': f'Con este material no alcanzo a armar un examen de tipo «{tipo}». '
                         'Prueba otro tipo o agrega más documentos al tema.'}
    _revisar_logros(estudio=True)
    tiempo = 0
    return {'preguntas': [_limpiar_pregunta(p) for p in preguntas], 'reto': reto,
            'segundos_reto': 120 if reto else 0, 'tiempo_dificil': N.TIEMPO_DIFICIL,
            'tiempo': tiempo, 'con_ia': con_ia, 'aviso_ia': aviso_ia}


@_api
def mas_preguntas_reto(dificultad, nombre_doc):
    preguntas = _bib().generar_examen(_docs(nombre_doc), 30, RETO, dificultad)
    return {'preguntas': [_limpiar_pregunta(p) for p in preguntas]}


@_api
def calificar(pregunta_json, respuesta_json):
    """respuesta: {'indice': n} | {'texto': '...'} | {'letras': [...]} | {'agotado': true}."""
    p = json.loads(pregunta_json)
    resp = json.loads(respuesta_json)
    modo = p['modo']
    agotado = bool(resp.get('agotado'))
    marcadas = []
    if modo == 'opciones':
        indice = resp.get('indice')
        puntos = 1 if indice == p['correcta'] else 0
        tu = p['opciones'][indice] if isinstance(indice, int) else '(sin respuesta)'
        correcta = p['opciones'][p['correcta']]
        detalle = '' if puntos else ('La respuesta era: ' + correcta + '\n\n' +
                                     N.recortar(p['explicacion'], 320))
    elif modo == 'texto':
        escrito = (resp.get('texto') or '').strip()
        esperado, dado = N.normalizar(p['respuesta']), N.normalizar(escrito)
        tolerancia = 1 if len(esperado) <= 6 else 2
        puntos = 1 if dado and (dado == esperado or N.raiz(dado) == N.raiz(esperado)
                                or N.distancia(dado, esperado) <= tolerancia) else 0
        tu, correcta = escrito or '(sin respuesta)', p['respuesta']
        detalle = (f'La palabra era «{p["respuesta"]}».' +
                   ('' if puntos else '\n\n' + N.recortar(p['explicacion'], 320)))
    elif modo == 'abierta':
        escrito = (resp.get('texto') or '').strip()
        puntos, aciertos, faltan = N.calificar_abierta(escrito, p['respuesta'], p['foco'])
        tu, correcta = escrito or '(sin respuesta)', p['respuesta']
        detalle = ''
        if aciertos:
            detalle += 'Mencionaste: ' + ', '.join(aciertos) + '.\n'
        if faltan and puntos < 1:
            detalle += 'Te faltó hablar de: ' + ', '.join(faltan) + '.\n'
        detalle += '\nRespuesta de referencia:\n' + N.recortar(p['explicacion'], 360)
    else:
        elegidas = list(resp.get('letras') or [])
        elegidas += ['—'] * (4 - len(elegidas))
        marcadas = [e == c for e, c in zip(elegidas, p['correctas'])]
        buenos = sum(marcadas)
        puntos = buenos / 4
        tu = ', '.join(f'{t} → {e}' for t, e in zip(p['terminos'], elegidas))
        correcta = p['explicacion'].replace('\n', ', ')
        detalle = f'Relacionaste bien {buenos} de 4.\n\nRespuestas correctas:\n' + p['explicacion']

    tema = _activo()
    if tema:
        if puntos >= 1 and p['foco'] in tema['fallos']:
            tema['fallos'].remove(p['foco'])
        elif puntos < 1 and p['foco'] not in tema['fallos']:
            tema['fallos'] = (tema['fallos'] + [p['foco']])[-120:]
        tema['vistas'] = (tema['vistas'] + [p['clave']])[-400:]
    if puntos >= 1:
        encabezado = '✓ ¡Correcto! ' + B().elegir('Muy bien.', 'Excelente.', 'Así se hace.')
    elif puntos > 0:
        encabezado = f'◐ Parcialmente correcto (+{puntos:g}).'
    elif agotado:
        encabezado = '⏱ Se acabó el tiempo.'
    else:
        encabezado = '✗ Incorrecto.'
    return {'puntos': puntos, 'encabezado': encabezado, 'detalle': detalle, 'tu': tu,
            'correcta': correcta, 'tipo_legible': N.TIPOS_LEGIBLES[p['tipo']],
            'marcadas': marcadas}


def _mensaje_resultado(porcentaje, dificultad):
    if porcentaje >= 90:
        mensaje = '¡Excelente! Dominas este tema.'
    elif porcentaje >= 70:
        mensaje = 'Muy bien, vas por buen camino.'
    elif porcentaje >= 50:
        mensaje = 'Bien, pero conviene repasar un poco más.'
    else:
        mensaje = 'Hay que repasar. Prueba primero con las tarjetas.'
    if dificultad != 'Difícil' and porcentaje >= 85:
        mensaje += ' ¿Te atreves con el nivel Difícil?'
    return mensaje


@_api
def terminar_examen(datos_json):
    """datos: tipo, dificultad, material, puntos, total, mejor_racha, por_tipo."""
    d = json.loads(datos_json)
    tema = _activo()
    total = max(1, int(d['total']))
    porcentaje = d['puntos'] / total * 100
    if tema:
        tema['quizzes'].append({
            'fecha': datetime.now().strftime('%d/%m %H:%M'), 'ts': time.time(),
            'dia': date.today().isoformat(), 'tipo': d['tipo'], 'dificultad': d['dificultad'],
            'material': d.get('material', 'Todo el tema'), 'aciertos': round(d['puntos'], 2),
            'total': total, 'mejor_racha': d.get('mejor_racha', 0),
            'por_tipo': d.get('por_tipo', {})})
    _registrar_actividad(examenes=1)
    _guardar()
    _revisar_logros(racha=d.get('mejor_racha', 0), estudio=True)
    return {'porcentaje': porcentaje, 'mensaje': _mensaje_resultado(porcentaje, d['dificultad']),
            'tema': tema['nombre'] if tema else '', 'nombre': P().get('nombre') or ''}


@_api
def terminar_reto(aciertos, respondidas, mejor_racha):
    tema = _activo()
    anterior = max((r['aciertos'] for r in tema['retos']), default=0) if tema else 0
    if tema:
        tema['retos'].append({'fecha': datetime.now().strftime('%d/%m %H:%M'),
                              'aciertos': int(aciertos), 'respondidas': int(respondidas)})
    _registrar_actividad(examenes=1)
    _guardar()
    _revisar_logros(racha=int(mejor_racha), estudio=True)
    return {'anterior': anterior, 'record': int(aciertos) > anterior and int(aciertos) > 0,
            'tema': tema['nombre'] if tema else '', 'nombre': P().get('nombre') or ''}


@_api
def racha(n):
    _revisar_logros(racha=int(n))
    return {'ok': True}


# ════════════════════════════════════════════════════════════════════
# Tarjetas con repaso inteligente
# ════════════════════════════════════════════════════════════════════

@_api
def info_repaso():
    tema = _activo()
    if not tema or not _hay_material():
        return {'pendientes': 0, 'nuevas': 0}
    pendientes, nuevas = N.tarjetas_pendientes(tema, _bib().tarjetas())
    return {'pendientes': len(pendientes), 'nuevas': min(len(nuevas), N.NUEVAS_POR_DIA)}


@_api
def mazo(seleccion, direccion, nombre_doc):
    tema = _activo()
    if not _hay_material():
        return {'error': _pide_material()}
    todas = _bib().tarjetas(_docs(nombre_doc))
    if seleccion == 'Repaso de hoy':
        pendientes, nuevas = N.tarjetas_pendientes(tema, todas)
        random.shuffle(nuevas)
        elegidas = pendientes + nuevas[:N.NUEVAS_POR_DIA]
    else:
        elegidas = todas
    cartas = []
    for frente, reverso in elegidas:
        invertir = (direccion == 'Significado → concepto' or
                    (direccion == 'Mixta' and random.random() < 0.5))
        if invertir:
            cartas.append({'frente': reverso, 'reverso': frente, 'lado_frente': 'SIGNIFICADO',
                           'lado_reverso': 'CONCEPTO', 'clave': frente})
        else:
            cartas.append({'frente': frente, 'reverso': reverso, 'lado_frente': 'CONCEPTO',
                           'lado_reverso': 'SIGNIFICADO', 'clave': frente})
    random.shuffle(cartas)
    return {'cartas': cartas}


@_api
def calificar_tarjeta(clave, la_se):
    tema = _activo()
    hoy = date.today()
    if tema:
        k = N.clave_tarjeta(clave)
        estado_t = tema['srs'].get(k, {'nivel': -1})
        if la_se:
            nivel = min(estado_t['nivel'] + 1, len(N.INTERVALOS_REPASO) - 1)
            tema['srs'][k] = {'nivel': nivel, 'proxima': (
                hoy + timedelta(days=N.INTERVALOS_REPASO[nivel])).isoformat()}
            tema['stats']['tarjetas'] += 1
            _registrar_actividad(tarjetas=1)
        else:
            tema['srs'][k] = {'nivel': -1, 'proxima': (hoy + timedelta(days=1)).isoformat()}
    _guardar()
    if la_se:
        _revisar_logros(estudio=True)
    return {'ok': True}


# ════════════════════════════════════════════════════════════════════
# Modo enfoque
# ════════════════════════════════════════════════════════════════════

@_api
def registrar_enfoque(minutos, completo):
    tema = _activo()
    stats = tema['stats'] if tema else P()['general']
    stats['minutos'] += int(minutos)
    if completo:
        stats['pomodoros'] += 1
    _registrar_actividad(minutos=int(minutos), vuelos=1 if completo else 0)
    _guardar()
    _revisar_logros(estudio=True)
    return {'vuelos_tema': stats['pomodoros']}


@_api
def vuelos_tema():
    tema = _activo()
    stats = tema['stats'] if tema else P()['general']
    return {'vuelos': stats['pomodoros']}


# ════════════════════════════════════════════════════════════════════
# Plan de estudio
# ════════════════════════════════════════════════════════════════════

def _generar_plan(tema):
    if not tema.get('fecha_examen'):
        return []
    hoy = date.today()
    examen = date.fromisoformat(tema['fecha_examen'])
    dias = (examen - hoy).days
    if dias < 0:
        return []
    bib = _bib(tema['id'])
    unidades = []
    for d in bib.documentos:
        subtemas = [s for s in d.temas if len(s) < 70][:8]
        unidades += subtemas or [os.path.splitext(d.nombre)[0]]
    if not unidades:
        unidades = [os.path.splitext(a)[0] for a in tema['archivos']] or ['Todo el tema']
    plan = []
    fechas = [hoy + timedelta(days=i) for i in range(dias)]
    simulacro = fechas[-1] if dias >= 2 else None
    normales = [f for f in fechas if f != simulacro]
    repasos = ({f for i, f in enumerate(normales) if (i + 1) % 3 == 0}
               if len(normales) >= 4 else set())
    estudio = [f for f in normales if f not in repasos]
    por_dia = math.ceil(len(unidades) / len(estudio)) if estudio else 0
    for i, f in enumerate(estudio):
        trozo = unidades[i * por_dia:(i + 1) * por_dia]
        if trozo:
            plan.append((f, 'Estudia: ' + ', '.join(trozo),
                         'Lee el resumen, haz 2 vuelos de Modo enfoque y tus tarjetas del día.'))
        else:
            plan.append((f, 'Repaso ligero', 'Tarjetas del día y un Reto contra el reloj.'))
    for f in repasos:
        plan.append((f, 'Repaso', 'Tarjetas del día y examen Mixto en Normal de 10 preguntas.'))
    if simulacro:
        plan.append((simulacro, 'Simulacro de examen',
                     'Examen Mixto en Difícil de 20 preguntas y repasa tus errores.'))
    plan.append((examen, '¡Día del examen!',
                 'Calienta con tus tarjetas y un examen Fácil corto. ¡Tú puedes!'))
    return sorted(plan)


def _tarea_de_hoy(tema):
    if not tema.get('fecha_examen'):
        return ''
    faltan = (date.fromisoformat(tema['fecha_examen']) - date.today()).days
    if faltan < 0:
        return ''
    hoy = next((p for p in _generar_plan(tema) if p[0] == date.today()), None)
    inicio = ('¡Hoy es tu examen!' if faltan == 0 else
              f'Faltan {faltan} día(s) para tu examen de «{tema["nombre"]}».')
    return inicio + (f' Hoy te toca: {hoy[1]}. {hoy[2]}' if hoy and faltan else '')


@_api
def plan():
    tema = _activo()
    if not tema:
        return {'tema': None}
    if not tema.get('fecha_examen'):
        return {'tema': tema['nombre'], 'fecha': None}
    examen = date.fromisoformat(tema['fecha_examen'])
    faltan = (examen - date.today()).days
    hechos = set(tema['plan_hecho'])
    dias = [{'iso': f.isoformat(), 'dia': 'HOY' if f == date.today() else DIAS[f.weekday()].upper(),
             'fecha': f.strftime('%d/%m'), 'titulo': titulo, 'detalle': detalle,
             'hecho': f.isoformat() in hechos, 'hoy': f == date.today()}
            for f, titulo, detalle in _generar_plan(tema)]
    return {'tema': tema['nombre'], 'fecha': examen.strftime('%d/%m/%Y'), 'faltan': faltan,
            'dias': dias, 'completados': sum(1 for d in dias if d['hecho'])}


@_api
def guardar_fecha(texto):
    tema = _activo()
    if not tema:
        return {'error': 'Primero elige o crea un tema.'}
    try:
        fecha = datetime.strptime(texto.strip(), '%d/%m/%Y').date()
    except ValueError:
        return {'error': 'Escribe la fecha como dd/mm/aaaa, por ejemplo 15/12/2026.'}
    if fecha < date.today():
        return {'error': 'Esa fecha ya pasó.'}
    tema['fecha_examen'] = fecha.isoformat()
    tema['plan_hecho'] = []
    _guardar()
    _revisar_logros()
    return {'ok': True, 'mensaje': f'Repartí «{tema["nombre"]}» hasta el {fecha:%d/%m/%Y}.'}


@_api
def quitar_fecha():
    tema = _activo()
    if tema:
        tema['fecha_examen'] = None
        _guardar()
    return {'ok': True}


@_api
def alternar_hecho(iso):
    tema = _activo()
    if tema:
        if iso in tema['plan_hecho']:
            tema['plan_hecho'].remove(iso)
        else:
            tema['plan_hecho'].append(iso)
        _guardar()
    return {'ok': True}


# ════════════════════════════════════════════════════════════════════
# Progreso
# ════════════════════════════════════════════════════════════════════

@_api
def progreso(tid):
    tema = _tema(tid) if tid else None
    temas = [tema] if tema else P()['temas']
    quizzes = sorted((q for t in temas for q in t['quizzes']), key=lambda q: q.get('ts', 0))
    extra = N.stats_vacias() if tema else P()['general']
    suma = {k: sum(t['stats'][k] for t in temas) + extra[k] for k in extra}
    prom = N.promedio(quizzes)
    totales = {}
    for q in quizzes:
        for tipo, (puntos, n) in q.get('por_tipo', {}).items():
            acumulado = totales.setdefault(tipo, [0, 0])
            acumulado[0] += puntos
            acumulado[1] += n
    actividad = P()['actividad']
    hoy = date.today()
    inicio = hoy - timedelta(days=hoy.weekday() + 7 * 19)
    calor = []
    for i in range(140):
        fecha = inicio + timedelta(days=i)
        registro = actividad.get(fecha.isoformat(), {})
        puntos = (registro.get('examenes', 0) * 10 + registro.get('minutos', 0) +
                  registro.get('tarjetas', 0))
        nivel = -1 if fecha > hoy else 0 if not puntos else 1 if puntos < 10 else \
            2 if puntos < 30 else 3 if puntos < 60 else 4
        calor.append(nivel)
    if tema:
        barras = [{'etiqueta': q['fecha'], 'valor': q['aciertos'] / q['total'] * 100,
                   'color': None} for q in tema['quizzes'][-10:]]
        record = max((r['aciertos'] for r in tema['retos']), default=0)
        detalle = (f'Conceptos por reforzar: {len(tema["fallos"])}  ·  Récord en el reto: '
                   f'{record}  ·  Tarjetas en repaso: {len(tema["srs"])}')
    else:
        barras = [{'etiqueta': N.recortar(t['nombre'], 14), 'valor': N.promedio(t['quizzes'][-5:]),
                   'color': t['color']} for t in P()['temas']]
        detalle = (f'{len(P()["temas"])} tema(s)  ·  {len(P()["logros"])} de {len(N.LOGROS)} '
                   'logros')
    return {
        'stats': {'documentos': sum(len(t['archivos']) for t in temas),
                  'examenes': len(quizzes), 'promedio': None if prom is None else round(prom),
                  'vuelos': suma['pomodoros'], 'minutos': suma['minutos'],
                  'tarjetas': suma['tarjetas'], 'dias': _dias_seguidos()},
        'linea': [{'valor': q['aciertos'] / q['total'] * 100, 'fecha': q['fecha']}
                  for q in quizzes[-15:]],
        'dona': [{'tipo': k, 'n': v[1], 'porcentaje': v[0] / v[1] * 100}
                 for k, v in sorted(totales.items(), key=lambda x: -x[1][1])],
        'calor': calor, 'barras': barras, 'detalle': detalle,
        'color': tema['color'] if tema else None,
        'historial': [{'fecha': q['fecha'], 'tipo': q.get('tipo', ''),
                       'dificultad': q.get('dificultad', ''),
                       'puntos': f'{q["aciertos"]:g}/{q["total"]}',
                       'porcentaje': round(q['aciertos'] / q['total'] * 100)}
                      for q in quizzes[-30:]],
        'resumen_temas': [{'nombre': t['nombre'], 'documentos': len(t['archivos']),
                           'examenes': len(t['quizzes']),
                           'promedio': None if N.promedio(t['quizzes']) is None
                           else round(N.promedio(t['quizzes'])),
                           'vuelos': t['stats']['pomodoros'], 'minutos': t['stats']['minutos'],
                           'tarjetas': t['stats']['tarjetas'],
                           'record': max((r['aciertos'] for r in t['retos']), default=0)}
                          for t in temas],
        'logros_ganados': len(P()['logros']), 'logros_total': len(N.LOGROS),
        'nombre': P().get('nombre') or '',
    }


@_api
def reiniciar_progreso(tid):
    tema = _tema(tid) if tid else None
    for t in ([tema] if tema else P()['temas']):
        t.update(quizzes=[], stats=N.stats_vacias(), vistas=[], fallos=[], retos=[], srs={})
    if not tema:
        P()['general'] = N.stats_vacias()
        P()['actividad'] = {}
    _guardar()
    return {'ok': True}


# ════════════════════════════════════════════════════════════════════
# Inteligencia artificial (Groq)
# ════════════════════════════════════════════════════════════════════

def _ia():
    return _estado.get('ia')


def _ia_lista():
    return bool(_ia() and _ia().disponible)


def _ia_dict():
    ia = _ia()
    datos = ia.estado() if ia else {'clave_guardada': False, 'activa': False}
    datos['lista'] = _ia_lista()
    datos['pagina_claves'] = ia_groq.PAGINA_CLAVES
    datos['tarjetas'] = dict(_estado.get('ia_tarjetas', {}))
    return datos


@_api
def ia_estado():
    return _ia_dict()


@_api
def ia_configurar(clave, activa):
    _ia().configurar(clave, bool(activa))
    N.Biblioteca.ia_activa = _ia_lista()
    return _ia_dict()


@_api
def ia_clave():
    return {'clave': _ia().config.get('clave', '')}


def ia_probar():
    """Sin el candado del motor: la prueba puede tardar y no debe bloquear lo demás."""
    try:
        texto = _ia().probar()
        resultado = {'ok': True, 'mensaje': 'Conexión correcta. La IA dice: ' + texto}
    except ia_groq.ErrorIA as error:
        resultado = {'ok': False, 'mensaje': str(error)}
    return json.dumps(resultado, ensure_ascii=False)


@_api
def ia_preparar_tarjetas():
    """Pide en segundo plano las tarjetas con IA de los documentos del tema activo."""
    estado = _estado['ia_tarjetas']
    tema = _activo()
    if not _ia_lista() or not tema or estado['en_curso']:
        return _ia_dict()
    bib = _bib()
    if not bib.faltan_tarjetas_ia():
        return _ia_dict()
    estado.update(en_curso=True, hechos=0, error='', aviso=False)

    def tarea():
        try:
            hechos, error = bib.preparar_tarjetas_ia(_ia()), ''
        except ia_groq.ErrorIA as e:
            hechos, error = 0, str(e)
        except Exception as e:                        # nunca tumbar la app
            hechos, error = 0, f'No se pudieron preparar las tarjetas ({e}).'
        estado.update(en_curso=False, hechos=hechos, error=error, aviso=True)
    threading.Thread(target=tarea, daemon=True).start()
    return _ia_dict()


@_api
def ia_aviso_tarjetas():
    """Devuelve (una sola vez) el resultado de la última preparación de tarjetas."""
    estado = _estado['ia_tarjetas']
    if estado['en_curso'] or not estado['aviso']:
        return {'listo': False, 'en_curso': estado['en_curso']}
    estado['aviso'] = False
    return {'listo': True, 'hechos': estado['hechos'], 'error': estado['error']}
