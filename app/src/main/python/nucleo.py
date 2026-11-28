# -*- coding: utf-8 -*-
"""
nucleo.py · Motor de estudio de Búho para Android
Contiene las mismas herramientas de texto, lectura de documentos, búsqueda,
resúmenes, tarjetas y generación de exámenes que la versión de escritorio
(buho_estudio.py). Para funcionar en el celular, los lectores de Word,
PowerPoint y Excel usan solo la librería estándar de Python (zipfile + XML).
"""

import csv
import json
import math
import os
import random
import re
import shutil
import threading
import unicodedata
import zipfile
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import date, datetime

try:
    import ia_groq            # inteligencia artificial con Groq (opcional)
except ImportError:
    ia_groq = None

NOMBRE_AGENTE = 'Búho'
CARPETA = os.path.dirname(os.path.abspath(__file__))
ARCHIVO_PROGRESO = os.path.join(CARPETA, 'buho_progreso.json')   # motor.py lo cambia


# ════════════════════════════════════════════════════════════════════
# 2. HERRAMIENTAS DE TEXTO
# ════════════════════════════════════════════════════════════════════

def sin_acentos(texto):
    return ''.join(c for c in unicodedata.normalize('NFD', texto)
                   if unicodedata.category(c) != 'Mn')


STOP = set(sin_acentos("""
a ante bajo con contra de desde durante en entre hacia hasta mediante para
por segun sin sobre tras el la los las un una unos unas lo al del y e o u ni
que como cuando donde cual cuales quien quienes cuyo cuya este esta estos
estas ese esa esos esas aquel aquella aquellos aquellas esto eso aquello se
su sus si no mas muy ya tambien pero sino porque pues aunque es son era eran
ser sido siendo fue fueron sera seran estan estar estado estados ha han haber
habia hay tiene tienen tener puede pueden poder hace hacen hacer debe deben
cada otro otra otros otras todo toda todos todas mismo misma mismos mismas
tanto tanta tal tales algun alguna algunos algunas ningun ninguna mucho mucha
muchos muchas poco poca pocos pocas entonces asi bien solo vez veces forma
parte ejemplo etc usar uso usa usan permite permiten traves dentro fuera
antes despues luego mientras siempre nunca aqui alli ahi nos les le me mi
mis tu tus te usted ustedes ellos ellas ella yo nosotros cosa cosas manera
general primer primera segundo segunda nuevo nueva mayor menor gran grande
sean sea siguiente siguientes ademas dicho dicha cuyos cuyas segun sólo
explica explicame define definicion significa significado busca buscar
hablame dime informacion acerca quiero saber podrias puedes cual
usando utiliza utilizan utilizando mediante
the and of to in is are for with on as by an be this that from or it
""").split())


def palabras(texto):
    return re.findall(r'[a-záéíóúüñ0-9]+', texto.lower())


def raiz(palabra):
    """Raíz muy simple para comparar plurales y variantes."""
    p = sin_acentos(palabra.lower())
    for sufijo in ('ciones', 'cion', 'mente', 'es', 's'):
        if len(p) > len(sufijo) + 3 and p.endswith(sufijo):
            return p[:-len(sufijo)]
    return p


def es_relevante(palabra):
    p = sin_acentos(palabra.lower())
    return len(p) >= 4 and p not in STOP and not p.isdigit()


def es_buscable(palabra):
    """Más flexible que es_relevante: acepta siglas cortas como SQL o DNS."""
    p = sin_acentos(palabra.lower())
    return len(p) >= 2 and p not in STOP and not p.isdigit()


def recortar(texto, n):
    texto = re.sub(r'\s+', ' ', texto).strip()
    return texto if len(texto) <= n else texto[:n - 1].rstrip() + '…'


def dividir_oraciones(texto):
    partes = re.split(r'(?<=[.!?;])\s+|\n+', texto)
    oraciones = []
    for parte in partes:
        parte = re.sub(r'\s+', ' ', parte).strip(' -•·▪●\t')
        if len(parte.split()) < 5 or es_ruido(parte):
            continue
        if len(parte) > 450:                       # oraciones muy largas
            trozo = parte.split()
            for i in range(0, len(trozo), 45):
                pedazo = ' '.join(trozo[i:i + 45])
                if len(pedazo.split()) >= 5:
                    oraciones.append(pedazo)
        else:
            oraciones.append(parte)
    return oraciones


# Líneas que no son contenido: pies de figura, paginación, referencias, enlaces…
PATRON_RUIDO = re.compile(
    r'^(fig(ura)?\.?|tabla|imagen|ilustraci[oó]n|gr[aá]fic[oa]|ver|v[eé]ase|p[aá]g(ina)?\.?|'
    r'unidad|cap[ií]tulo|tema|m[oó]dulo|semana|sesi[oó]n|fuente|referencias?|bibliograf[ií]a|'
    r'elaborado por|autor(es)?|fecha|docente|profesor|alumno|matr[ií]cula|grupo)\b[^.]{0,80}$',
    re.I)


def es_ruido(linea):
    linea = linea.strip()
    if PATRON_RUIDO.match(linea) and len(linea.split()) <= 12:
        return True
    if re.search(r'https?://|www\.|@\w+\.\w', linea):
        return True
    letras = sum(c.isalpha() for c in linea)
    return letras < len(linea) * 0.55              # tablas de números, códigos, basura de OCR


PATRON_DOS_PUNTOS = re.compile(
    r'^([A-Za-zÁÉÍÓÚÑáéíóúñ0-9][^:]{1,55}?)\s*(?::|\s[–—-]\s)\s*(.{12,320})$')
PATRON_ES = re.compile(
    r'^(?:(?:El|La|Los|Las|Un|Una)\s+)?([A-ZÁÉÍÓÚÑ][\wáéíóúñ/ ]{1,45}?)\s+'
    r'(?:es|son|se define como|se conoce como|consiste en|consisten en|se refiere a|'
    r'se entiende como|representa|representan)\s+'
    r'(.{12,260})$')
# «El análisis costo/beneficio compara…», «Un SIE proporciona…»: sujeto + verbo de función
VERBOS_FUNCION = (
    'permite|permiten|proporciona|proporcionan|apoya|apoyan|compara|comparan|sirve para|'
    'sirven para|se encarga de|se encargan de|se utiliza para|se utilizan para|se usa para|'
    'se usan para|ayuda a|ayudan a|tiene como objetivo|tienen como objetivo|busca|buscan|mide|'
    'miden|identifica|identifican|describe|describen|establece|establecen|garantiza|garantizan|'
    'protege|protegen|almacena|almacenan|controla|controlan|gestiona|gestionan|evalúa|evalúan|'
    'determina|determinan|regula|regulan|transforma|transforman|produce|producen|contiene|'
    'contienen|está formad[oa] por|están formad[oa]s por|se compone de|se componen de|'
    'consta de|constan de|se divide en|se dividen en|se clasifica en|se clasifican en|'
    'se caracteriza por|se caracterizan por')
PATRON_FUNCION = re.compile(
    r'^(?:El|La|Los|Las|Un|Una)\s+([\wáéíóúñÁÉÍÓÚÑ/()\- ]{2,60}?)\s+'
    r'(' + VERBOS_FUNCION + r')\s+(.{10,260})$')
NO_TERMINO = set(sin_acentos("""
ejemplo ejemplos nota notas importante recuerda objetivo objetivos fuente fuentes segun ver
figura fig tabla imagen unidad tema capitulo pregunta preguntas respuesta respuestas conclusion
conclusiones introduccion resumen caracteristicas ventajas desventajas tipos pasos actividad
actividades tarea instrucciones observacion observaciones definicion concepto conceptos
importancia funciones elementos componentes etapas fases clasificacion caso casos esto eso
esta este estos estas ello donde cuando porque pero ademas tambien asi luego primero segundo
tercero finalmente nombre fecha grupo materia docente profesor alumno total
""").split())


ENCABEZADOS = set(sin_acentos('''
ventas total totales cantidad precio costo monto importe valor valores fecha mes dia ano
nombre descripcion definicion significado concepto respuesta resultado porcentaje unidades
''').split())
NO_SUSTANTIVO = set(sin_acentos('''
mejor mejores peor peores mayor mayores menor menores mismo misma mismos mismas primero primera
primeros primeras ultimo ultima ultimos ultimas siguiente siguientes principal principales nuevo
nueva nuevos nuevas gran grandes buen buena buenos buenas mal mala malos malas demas resto
anterior anteriores posterior posteriores propio propia propios propias unico unica cierto cierta
''').split())


def termino_valido(termino):
    """Descarta «términos» que en realidad son etiquetas, verbos o frases."""
    t = sin_acentos(termino.lower()).strip(' .')
    pal = t.split()
    if not pal or len(pal) > 6 or len(termino) > 60:
        return False
    if pal[0] in NO_TERMINO or t in NO_TERMINO:
        return False
    if pal[0] in STOP or re.search(r'\d{3,}', t):
        return False
    if len(pal) == 1 and re.search(r'(ar|er|ir)$', pal[0]) and len(pal[0]) > 4:
        return False                               # verbos sueltos: «Evaluar», «Proponer»
    if re.search(r'\b(es|son|fue|era|seran?|esta|estan|tiene|tienen|hay)$', t):
        return False
    return True


def _mayuscula(texto):
    texto = texto.strip()
    return texto[0].upper() + texto[1:] if texto else texto


def extraer_definiciones(lineas):
    """Busca 'Término: definición', 'X es …' y 'El X permite …'."""
    tarjetas = []
    for linea in lineas:
        linea = re.sub(r'\s+', ' ', linea).strip(' -•·▪●\t')
        if es_ruido(linea):
            continue
        for patron in (PATRON_DOS_PUNTOS, PATRON_ES, PATRON_FUNCION):
            m = patron.match(linea)
            if not m:
                continue
            termino = re.sub(r'^(el|la|los|las|un|una|unos|unas)\s+', '',
                             m.group(1).strip(' .'), flags=re.I)
            if patron is PATRON_FUNCION:
                definicion = m.group(2) + ' ' + m.group(3).strip()
            else:
                definicion = m.group(2).strip()
            internos = {'el', 'la', 'los', 'las', 'un', 'una'}
            pal_t = termino.lower().split()
            sueltos = [p for i, p in enumerate(pal_t[1:], 1)
                       if p in internos and pal_t[i - 1] not in ('de', 'a', 'en', 'por', 'con')]
            if patron is not PATRON_DOS_PUNTOS and sueltos:
                break                           # p. ej. título pegado al texto
            if patron is PATRON_DOS_PUNTOS and len(definicion.split()) < 4:
                break
            if termino_valido(termino) and len(definicion.split()) >= 3:
                tarjetas.append((_mayuscula(termino), _mayuscula(definicion)))
            break
    return tarjetas


def tarjeta_valida(termino, definicion):
    """Para pares sacados de tablas (Word, Excel, PowerPoint)."""
    termino, definicion = str(termino).strip(), str(definicion).strip()
    if not termino or not definicion or normalizar(termino) == normalizar(definicion):
        return False
    if re.fullmatch(r'[\d\s.,:/$%-]+', termino) or re.fullmatch(r'[\d\s.,:/$%-]+', definicion):
        return False                               # datos numéricos, no conceptos
    if sum(c.isalpha() for c in definicion) < 4 or len(termino.split()) > 8:
        return False
    if len(definicion.split()) < 2 and len(termino.split()) < 2 and \
            sin_acentos(definicion.lower()) in ENCABEZADOS:
        return False                               # fila de títulos de una tabla
    return sin_acentos(termino.lower()).strip(' .:') not in NO_TERMINO


def quitar_duplicadas(tarjetas):
    vistas, unicas = set(), []
    for termino, definicion in tarjetas:
        clave = ' '.join(raiz(p) for p in palabras(termino))
        if clave and clave not in vistas:
            vistas.add(clave)
            unicas.append((termino, definicion))
    return unicas


# ── Concordancia: para cambiar una palabra sin romper la gramática ──
FEMENINAS = ('ción', 'sión', 'dad', 'tad', 'tud', 'umbre', 'ie', 'ez', 'sis', 'itis')


def genero_numero(palabra, articulos=None):
    """('f'|'m', 's'|'p') usando los artículos vistos en el texto o la terminación."""
    p = palabra.lower()
    plural = p.endswith('s') and not p.endswith(('sis', 'us', 'is'))
    numero = 'p' if plural else 's'
    visto = articulos.get(raiz(p)) if articulos else None
    if visto:                      # el género sale del texto; el número, de la palabra
        return visto[0], numero
    base = p[:-2] if p.endswith('es') and plural else p[:-1] if plural else p
    if base.endswith(FEMENINAS) or base.endswith('a') and not base.endswith('ma'):
        genero = 'f'
    else:
        genero = 'm'
    return genero, numero


ARTICULOS = {'el': ('m', 's'), 'del': ('m', 's'), 'al': ('m', 's'), 'un': ('m', 's'),
             'la': ('f', 's'), 'una': ('f', 's'), 'los': ('m', 'p'), 'unos': ('m', 'p'),
             'las': ('f', 'p'), 'unas': ('f', 'p')}


def articulos_del_texto(texto):
    """Aprende qué palabras son sustantivos (van después de un artículo o determinante)
    y su género y número. Devuelve {raíz: (género, número) o None}."""
    conteo, sustantivos = {}, set()
    minusculas = texto.lower()
    for art, pal in re.findall(r'\b(el|la|los|las|un|una|unos|unas|del|al)\s+([a-záéíóúñ]{3,})',
                               minusculas):
        conteo.setdefault(raiz(pal), Counter())[ARTICULOS[art]] += 1
    for pal in re.findall(r'\b(?:su|sus|este|esta|estos|estas|ese|esa|esos|esas|cada|otro|otra|'
                          r'otros|otras|nuestro|nuestra|dicho|dicha)\s+([a-záéíóúñ]{3,})', minusculas):
        sustantivos.add(raiz(pal))
    resultado = {r: None for r in sustantivos}
    resultado.update({r: c.most_common(1)[0][0] for r, c in conteo.items()})
    return resultado


# ════════════════════════════════════════════════════════════════════
# 3. LECTURA DE ARCHIVOS
# ════════════════════════════════════════════════════════════════════

class ErrorLectura(Exception):
    pass


def _requiere(modulo, paquete):
    try:
        return __import__(modulo)
    except ImportError:
        raise ErrorLectura(f'Falta una librería. Instálala con:\n'
                           f'pip install {paquete}')


def _celdas_unicas(celdas):
    vistas, res = set(), []
    for c in celdas:
        c = str(c).strip() if c is not None else ''
        if c and c not in vistas:
            vistas.add(c)
            res.append(c)
    return res


def _es_encabezado(celdas):
    primera = sin_acentos(celdas[0].lower())
    return primera in ('pregunta', 'termino', 'concepto', 'palabra', 'tema',
                       'question', 'term', 'nombre', 'frente')



# ── Lectores sin dependencias externas (Office Open XML) ─────────
W = '{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
A = '{http://schemas.openxmlformats.org/drawingml/2006/main}'
P = '{http://schemas.openxmlformats.org/presentationml/2006/main}'
S = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'
R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
PR = '{http://schemas.openxmlformats.org/package/2006/relationships}'


def _texto_w(parrafo):
    return ''.join(t.text or '' for t in parrafo.iter(W + 't')).strip()


def leer_docx(ruta):
    with zipfile.ZipFile(ruta) as z:
        documento = ET.fromstring(z.read('word/document.xml'))
    cuerpo = documento.find(W + 'body')
    lineas, temas, tarjetas = [], [], []
    for elemento in (cuerpo if cuerpo is not None else []):
        if elemento.tag == W + 'p':
            texto = _texto_w(elemento)
            if not texto:
                continue
            estilo = elemento.find(f'{W}pPr/{W}pStyle')
            nombre = (estilo.get(W + 'val') or '').lower() if estilo is not None else ''
            if nombre.startswith(('heading', 'titulo', 'título', 'ttulo', 'title')):
                temas.append(texto)
            lineas.append(texto)
        elif elemento.tag == W + 'tbl':
            for fila in elemento.iter(W + 'tr'):
                celdas = _celdas_unicas(' '.join(_texto_w(p) for p in celda.iter(W + 'p')).strip()
                                        for celda in fila.findall(W + 'tc'))
                if len(celdas) == 2 and not _es_encabezado(celdas):
                    tarjetas.append(tuple(celdas))
                if celdas:
                    lineas.append(' — '.join(celdas))
    return '\n'.join(lineas), temas, tarjetas


def _numero(nombre):
    m = re.search(r'(\d+)\.xml$', nombre)
    return int(m.group(1)) if m else 0


def leer_pptx(ruta):
    lineas, temas, tarjetas = [], [], []
    with zipfile.ZipFile(ruta) as z:
        nombres = z.namelist()
        diapositivas = sorted((n for n in nombres
                               if re.match(r'ppt/slides/slide\d+\.xml$', n)), key=_numero)
        notas = {_numero(n): n for n in nombres
                 if re.match(r'ppt/notesSlides/notesSlide\d+\.xml$', n)}
        for nombre in diapositivas:
            raiz_xml = ET.fromstring(z.read(nombre))
            for forma in raiz_xml.iter(P + 'sp'):
                marcador = forma.find(f'.//{P}nvPr/{P}ph')
                es_titulo = marcador is not None and marcador.get('type') in ('title', 'ctrTitle')
                for parrafo in forma.iter(A + 'p'):
                    texto = ''.join(t.text or '' for t in parrafo.iter(A + 't')).strip()
                    if texto:
                        lineas.append(texto)
                        if es_titulo:
                            temas.append(texto)
            for tabla in raiz_xml.iter(A + 'tbl'):
                for fila in tabla.iter(A + 'tr'):
                    celdas = _celdas_unicas(''.join(t.text or '' for t in celda.iter(A + 't'))
                                            for celda in fila.findall(A + 'tc'))
                    if len(celdas) == 2 and not _es_encabezado(celdas):
                        tarjetas.append(tuple(celdas))
                    if celdas:
                        lineas.append(' — '.join(celdas))
        for numero in sorted(notas):                     # notas del orador
            raiz_xml = ET.fromstring(z.read(notas[numero]))
            for forma in raiz_xml.iter(P + 'sp'):
                marcador = forma.find(f'.//{P}nvPr/{P}ph')
                if marcador is not None and marcador.get('type') == 'body':
                    texto = ' '.join(''.join(t.text or '' for t in p.iter(A + 't'))
                                     for p in forma.iter(A + 'p')).strip()
                    if texto:
                        lineas.append(texto)
    return '\n'.join(lineas), list(dict.fromkeys(temas)), tarjetas


def leer_xlsx(ruta):
    lineas, temas, tarjetas = [], [], []
    with zipfile.ZipFile(ruta) as z:
        nombres = set(z.namelist())
        compartidas = []
        if 'xl/sharedStrings.xml' in nombres:
            for si in ET.fromstring(z.read('xl/sharedStrings.xml')).iter(S + 'si'):
                compartidas.append(''.join(t.text or '' for t in si.iter(S + 't')))
        libro = ET.fromstring(z.read('xl/workbook.xml'))
        relaciones = {}
        if 'xl/_rels/workbook.xml.rels' in nombres:
            for rel in ET.fromstring(z.read('xl/_rels/workbook.xml.rels')).iter(PR + 'Relationship'):
                relaciones[rel.get('Id')] = rel.get('Target')
        for hoja in libro.iter(S + 'sheet'):
            destino = relaciones.get(hoja.get(R + 'id'), '')
            destino = destino.lstrip('/')
            ruta_hoja = destino if destino.startswith('xl/') else 'xl/' + destino
            if ruta_hoja not in nombres:
                continue
            temas.append(hoja.get('name') or '')
            for fila in ET.fromstring(z.read(ruta_hoja)).iter(S + 'row'):
                valores = []
                for celda in fila.findall(S + 'c'):
                    tipo = celda.get('t')
                    v = celda.find(S + 'v')
                    if tipo == 's' and v is not None:
                        valor = compartidas[int(v.text)] if v.text and int(v.text) < len(compartidas) else ''
                    elif tipo == 'inlineStr':
                        valor = ''.join(t.text or '' for t in celda.iter(S + 't'))
                    elif v is not None and v.text is not None:
                        valor = v.text[:-2] if v.text.endswith('.0') else v.text
                        if tipo == 'b':
                            valor = 'VERDADERO' if v.text == '1' else 'FALSO'
                    else:
                        valor = ''
                    valores.append(valor)
                celdas = _celdas_unicas(valores)
                if not celdas or _es_encabezado(celdas):
                    continue
                if len(celdas) == 2:
                    tarjetas.append(tuple(celdas))
                lineas.append(' — '.join(celdas))
    return '\n'.join(lineas), temas, tarjetas


# ── Reconocimiento de texto en imágenes (OCR) ─────────────────────
EXT_IMAGEN = ('.png', '.jpg', '.jpeg', '.bmp', '.gif', '.tif', '.tiff', '.webp')
CARPETAS_MEDIA = {'.docx': 'word/media/', '.pptx': 'ppt/media/', '.xlsx': 'xl/media/',
                  '.xlsm': 'xl/media/', '.odt': 'Pictures/', '.odp': 'Pictures/',
                  '.ods': 'Pictures/'}
AYUDA_OCR = 'el reconocimiento de texto de ML Kit no está disponible en este dispositivo.'
MAX_IMAGENES_POR_DOCUMENTO = 40
_ocr = {'motor': None, 'idioma': None, 'revisado': False}
_candado_ocr = threading.Lock()


def motor_ocr():
    """En Android el OCR lo hace ML Kit desde Kotlin (clase com.eder.buho.Ocr)."""
    if _ocr['revisado']:
        return _ocr['motor']
    _ocr['revisado'] = True
    try:
        from java import jclass
        _ocr['clase'] = jclass('com.eder.buho.Ocr')
        _ocr['motor'] = 'android'
    except Exception:
        _ocr['motor'] = None
    return _ocr['motor']


def _limpiar_ocr(texto):
    lineas = []
    for linea in texto.replace('\r', '').split('\n'):
        linea = linea.strip()
        if linea and sum(c.isalpha() for c in linea) < 2:
            continue                                   # basura del reconocimiento
        lineas.append(linea)
    texto = '\n'.join(lineas)
    texto = re.sub(r'-\n\s*(?=[a-záéíóúñ])', '', texto)          # palabras cortadas
    texto = re.sub(r'\n\s*\n(?=\s*[a-záéíóúñ(])', ' ', texto)    # párrafo partido
    texto = re.sub(r'(?<![.!?:;])\n(?=\s*[a-záéíóúñ(])', ' ', texto)  # renglones del mismo párrafo
    texto = re.sub(r'[ \t]+', ' ', texto).strip()
    return texto if sum(c.isalpha() for c in texto) >= 15 else ''


def texto_de_imagen(datos):
    """Reconoce el texto de una imagen (bytes) con ML Kit."""
    if motor_ocr() is None or not datos:
        return ''
    try:
        texto = str(_ocr['clase'].reconocer(bytes(datos)))
    except Exception:
        return ''
    return _limpiar_ocr(texto)


def _texto_pagina_pdf(ruta, indice):
    """Convierte una página del PDF en imagen (PdfRenderer) y la lee con ML Kit."""
    try:
        return _limpiar_ocr(str(_ocr['clase'].paginaPdf(ruta, indice)))
    except Exception:
        return ''


def _con_cache(ruta, etiqueta, calcular):
    """Guarda lo que se leyó de las imágenes para no repetir el OCR cada vez."""
    archivo_cache = os.path.join(os.path.dirname(ruta), '.buho_ocr.json')
    try:
        datos = os.stat(ruta)
        firma = f'{datos.st_size}-{int(datos.st_mtime)}-{etiqueta}'
    except OSError:
        return calcular()
    clave = os.path.basename(ruta)
    with _candado_ocr:
        try:
            with open(archivo_cache, encoding='utf-8') as f:
                cache = json.load(f)
        except (OSError, ValueError):
            cache = {}
        guardado = cache.get(clave)
        if guardado and guardado.get('firma') == firma:
            return guardado['valor']
    valor = calcular()
    if motor_ocr() is None:
        return valor                                   # sin OCR no se guarda
    with _candado_ocr:
        try:
            with open(archivo_cache, encoding='utf-8') as f:
                cache = json.load(f)
        except (OSError, ValueError):
            cache = {}
        cache[clave] = {'firma': firma, 'valor': valor}
        try:
            with open(archivo_cache, 'w', encoding='utf-8') as f:
                json.dump(cache, f, ensure_ascii=False)
        except OSError:
            pass
    return valor


def imagenes_en_zip(ruta, carpeta):
    """Lee el texto de las imágenes guardadas dentro de un archivo de Office."""
    def calcular():
        textos, encontradas = [], 0
        with zipfile.ZipFile(ruta) as z:
            for nombre in sorted(z.namelist()):
                if not nombre.startswith(carpeta):
                    continue
                if os.path.splitext(nombre)[1].lower() not in EXT_IMAGEN:
                    continue
                if z.getinfo(nombre).file_size < 3000:
                    continue
                encontradas += 1
                if encontradas > MAX_IMAGENES_POR_DOCUMENTO or motor_ocr() is None:
                    continue
                texto = texto_de_imagen(z.read(nombre))
                if texto:
                    textos.append(texto)
        return {'textos': textos, 'encontradas': encontradas}
    return _con_cache(ruta, 'zip', calcular)


def leer_imagen(ruta):
    if motor_ocr() is None:
        raise ErrorLectura('No puedo leer imágenes: ' + AYUDA_OCR)

    def calcular():
        with open(ruta, 'rb') as f:
            return texto_de_imagen(f.read())
    texto = _con_cache(ruta, 'imagen', calcular)
    if not texto:
        raise ErrorLectura('No encontré texto legible en la imagen.')
    return texto, [], [], 1


def _ocr_pdf(ruta, paginas_escaneadas, paginas_con_texto):
    """OCR de páginas escaneadas (renderizadas) y de imágenes dentro de páginas con texto."""
    def calcular():
        resultado = {'paginas': {}, 'imagenes': [], 'encontradas': 0}
        if motor_ocr() is None:
            resultado['encontradas'] = len(paginas_escaneadas)
            return resultado
        for i in paginas_escaneadas[:80]:
            resultado['paginas'][str(i)] = _texto_pagina_pdf(ruta, i)
        from pypdf import PdfReader
        lector = PdfReader(ruta)
        leidas = 0
        for i in paginas_con_texto:
            try:
                imagenes = lector.pages[i].images
            except Exception:
                continue
            for imagen in imagenes:
                if leidas >= MAX_IMAGENES_POR_DOCUMENTO:
                    break
                try:
                    datos = imagen.data
                except Exception:
                    continue
                if len(datos) < 3000:
                    continue
                resultado['encontradas'] += 1
                leidas += 1
                texto = texto_de_imagen(datos)
                if texto:
                    resultado['imagenes'].append(texto)
        return resultado
    return _con_cache(ruta, 'pdf', calcular)


def leer_pdf(ruta):
    _requiere('pypdf', 'pypdf')
    from pypdf import PdfReader
    lector = PdfReader(ruta)
    paginas = [(pagina.extract_text() or '') for pagina in lector.pages]
    escaneadas = [i for i, t in enumerate(paginas) if len(t.strip()) < 40]
    con_texto = [i for i, t in enumerate(paginas) if len(t.strip()) >= 40]
    ocr = _ocr_pdf(ruta, escaneadas, con_texto)
    imagenes = 0
    for i, texto in ocr['paginas'].items():
        if texto:
            paginas[int(i)] = texto
            imagenes += 1
    texto = '\n\n'.join(paginas)
    texto = re.sub(r'-\n(?=[a-záéíóúñ])', '', texto)          # palabras cortadas
    texto = re.sub(r'(?<![.!?:;\n])\n(?!\n)', ' ', texto)     # saltos de línea
    if ocr['imagenes']:
        texto += '\n\n' + '\n\n'.join(ocr['imagenes'])
        imagenes += len(ocr['imagenes'])
    if len(texto.strip()) < 30:
        if motor_ocr() is None:
            raise ErrorLectura('El PDF está escaneado y ' + AYUDA_OCR)
        raise ErrorLectura('No encontré texto legible en el PDF.')
    sin_leer = 0 if motor_ocr() else ocr.get('encontradas', 0)
    return texto, [], [], imagenes, sin_leer


def leer_txt(ruta):
    texto = ''
    for codificacion in ('utf-8', 'latin-1'):
        try:
            with open(ruta, encoding=codificacion) as f:
                texto = f.read()
            break
        except UnicodeDecodeError:
            continue
    temas = [l.lstrip('# ').strip() for l in texto.splitlines()
             if l.startswith('#')]
    return texto, temas, []


def leer_csv(ruta):
    lineas, tarjetas = [], []
    with open(ruta, encoding='utf-8', errors='replace', newline='') as f:
        for fila in csv.reader(f):
            celdas = _celdas_unicas(fila)
            if not celdas:
                continue
            if len(celdas) == 2 and not _es_encabezado(celdas):
                tarjetas.append(tuple(celdas))
            lineas.append(' — '.join(celdas))
    return '\n'.join(lineas), [], tarjetas


ODF_TEXTO = '{urn:oasis:names:tc:opendocument:xmlns:text:1.0}'
ODF_TABLA = '{urn:oasis:names:tc:opendocument:xmlns:table:1.0}'


def leer_odf(ruta):
    """OpenDocument: .odt (texto), .odp (presentación) y .ods (hoja de cálculo)."""
    import xml.etree.ElementTree as ET
    with zipfile.ZipFile(ruta) as z:
        raiz_xml = ET.fromstring(z.read('content.xml'))
    lineas, temas, tarjetas = [], [], []
    en_tabla = set()
    for tabla in raiz_xml.iter(ODF_TABLA + 'table'):
        for elemento in tabla.iter():
            en_tabla.add(id(elemento))
        for fila in tabla.iter(ODF_TABLA + 'table-row'):
            celdas = _celdas_unicas(' '.join(''.join(p.itertext()).strip()
                                             for p in celda.iter(ODF_TEXTO + 'p'))
                                    for celda in fila.iter(ODF_TABLA + 'table-cell'))
            if not celdas or _es_encabezado(celdas):
                continue
            if len(celdas) == 2:
                tarjetas.append(tuple(celdas))
            lineas.append(' — '.join(celdas))
    for elemento in raiz_xml.iter():
        if id(elemento) in en_tabla or elemento.tag not in (ODF_TEXTO + 'p', ODF_TEXTO + 'h'):
            continue
        texto = ''.join(elemento.itertext()).strip()
        if texto:
            lineas.append(texto)
            if elemento.tag == ODF_TEXTO + 'h':
                temas.append(texto)
    return '\n'.join(lineas), temas, tarjetas


def _quitar_grupos_rtf(texto):
    """Elimina grupos de control del RTF (fuentes, colores, estilos, info)."""
    salida, i, n = [], 0, len(texto)
    while i < n:
        if texto[i] == '{' and re.match(r'\{\\(\*|fonttbl|colortbl|stylesheet|info|pict)',
                                        texto[i:i + 14]):
            nivel = 0
            while i < n:
                if texto[i] == '{':
                    nivel += 1
                elif texto[i] == '}':
                    nivel -= 1
                    if nivel == 0:
                        break
                i += 1
            i += 1
            continue
        salida.append(texto[i])
        i += 1
    return ''.join(salida)


def leer_rtf(ruta):
    with open(ruta, encoding='latin-1') as f:
        texto = f.read()
    texto = _quitar_grupos_rtf(texto)
    # \uN va seguido de un carácter de respaldo que se descarta
    texto = re.sub(r"\\u(-?\d+) ?(?:\\'[0-9a-fA-F]{2}|\?)?", lambda m: chr(int(m.group(1)) % 65536), texto)
    texto = re.sub(r"\\'([0-9a-fA-F]{2})", lambda m: bytes([int(m.group(1), 16)]).decode('cp1252', 'replace'), texto)
    texto = re.sub(r'\\(par|line|row)\b ?', '\n', texto)
    texto = re.sub(r'\\tab\b ?', ' ', texto)
    texto = re.sub(r'\\[a-zA-Z]+-?\d* ?', '', texto)
    texto = texto.replace('\\{', '{').replace('\\}', '}').replace('{', '').replace('}', '')
    return texto, [], []


def leer_html(ruta):
    import html
    texto, _, _ = leer_txt(ruta)
    texto = re.sub(r'(?is)<(script|style|head)[^>]*>.*?</\1>', ' ', texto)
    temas = [html.unescape(re.sub(r'<[^>]+>', '', t)).strip()
             for t in re.findall(r'(?is)<h[1-3][^>]*>(.*?)</h[1-3]>', texto)]
    texto = re.sub(r'(?i)<br\s*/?>|</(p|div|li|h[1-6]|tr)>', '\n', texto)
    texto = html.unescape(re.sub(r'<[^>]+>', ' ', texto))
    texto = re.sub(r'[ \t]+', ' ', texto)
    return texto, [t for t in temas if t], []


LECTORES = {
    '.docx': leer_docx, '.pptx': leer_pptx, '.xlsx': leer_xlsx,
    '.xlsm': leer_xlsx, '.pdf': leer_pdf, '.txt': leer_txt, '.md': leer_txt,
    '.csv': leer_csv, '.odt': leer_odf, '.odp': leer_odf, '.ods': leer_odf,
    '.rtf': leer_rtf, '.html': leer_html, '.htm': leer_html,
}
LECTORES.update({ext: leer_imagen for ext in EXT_IMAGEN})
FORMATOS_VIEJOS = {'.doc': '.docx', '.ppt': '.pptx', '.xls': '.xlsx'}


class Documento:
    def __init__(self, ruta, texto, temas, tarjetas, imagenes=0, sin_leer=0):
        self.ruta = ruta
        self.nombre = os.path.basename(ruta)
        self.texto = texto
        self.imagenes = imagenes            # imágenes de las que se leyó texto
        self.sin_leer = sin_leer            # imágenes que no se pudieron leer (sin OCR)
        self.temas = list(dict.fromkeys(t for t in temas if t))[:40]
        self.oraciones = dividir_oraciones(texto)
        detectadas = extraer_definiciones(texto.splitlines() + self.oraciones)
        validas = [(t, d) for t, d in tarjetas if tarjeta_valida(t, d)]
        self.tarjetas = quitar_duplicadas(validas + detectadas)


def leer_documento(ruta):
    extension = os.path.splitext(ruta)[1].lower()
    if extension in FORMATOS_VIEJOS:
        raise ErrorLectura(f'El formato {extension} es antiguo. Ábrelo y '
                           f'guárdalo como {FORMATOS_VIEJOS[extension]}.')
    lector = LECTORES.get(extension)
    if lector is None:
        raise ErrorLectura(f'No sé leer archivos {extension or "sin extensión"}.')
    try:
        resultado = lector(ruta)
        texto, temas, tarjetas = resultado[:3]
        imagenes = resultado[3] if len(resultado) > 3 else 0
        sin_leer = resultado[4] if len(resultado) > 4 else 0
        if extension in CARPETAS_MEDIA:                # imágenes dentro del archivo
            extra = imagenes_en_zip(ruta, CARPETAS_MEDIA[extension])
            if extra['textos']:
                texto += '\n\n' + '\n\n'.join(extra['textos'])
                imagenes += len(extra['textos'])
            if motor_ocr() is None:
                sin_leer += extra['encontradas']
    except ErrorLectura:
        raise
    except Exception as error:
        raise ErrorLectura(f'No se pudo leer el archivo ({error}).')
    documento = Documento(ruta, texto, temas, tarjetas, imagenes, sin_leer)
    if not documento.oraciones and not documento.tarjetas:
        if sin_leer:
            raise ErrorLectura('El archivo solo tiene imágenes y ' + AYUDA_OCR)
        raise ErrorLectura('El archivo no tiene texto suficiente para estudiar.')
    return documento


# ════════════════════════════════════════════════════════════════════
# 4. BIBLIOTECA: búsqueda, resúmenes, tarjetas y exámenes
# ════════════════════════════════════════════════════════════════════

TIPOS_EXAMEN = {
    'Mixto': ('definicion', 'concepto', 'completar_opc', 'afirmacion', 'vf',
              'completar', 'abierta', 'relacionar'),
    'Opción múltiple': ('definicion', 'concepto', 'completar_opc', 'afirmacion'),
    'Verdadero o falso': ('vf',),
    'Completar (escribir)': ('completar',),
    'Preguntas abiertas': ('abierta',),
    'Relacionar columnas': ('relacionar',),
    'Reto contra el reloj': ('definicion', 'concepto', 'completar_opc', 'vf'),
}
PESOS = {
    'Fácil': {'definicion': 3, 'concepto': 2, 'completar_opc': 3, 'afirmacion': 1,
              'vf': 3, 'completar': 1, 'abierta': 1, 'relacionar': 1},
    'Normal': {'definicion': 2, 'concepto': 2, 'completar_opc': 2, 'afirmacion': 2,
               'vf': 2, 'completar': 2, 'abierta': 1, 'relacionar': 1},
    'Difícil': {'definicion': 1, 'concepto': 2, 'completar_opc': 1, 'afirmacion': 3,
                'vf': 1, 'completar': 3, 'abierta': 2, 'relacionar': 2},
}
NOMBRE_TIPO = {
    'definicion': 'OPCIÓN MÚLTIPLE', 'concepto': 'OPCIÓN MÚLTIPLE',
    'completar_opc': 'OPCIÓN MÚLTIPLE', 'afirmacion': 'OPCIÓN MÚLTIPLE',
    'vf': 'VERDADERO O FALSO', 'completar': 'COMPLETA LA ORACIÓN',
    'abierta': 'PREGUNTA ABIERTA', 'relacionar': 'RELACIONA LAS COLUMNAS',
}
TIEMPO_DIFICIL = {'abierta': 90, 'relacionar': 60, 'completar': 40}


def normalizar(texto):
    texto = sin_acentos(texto.lower())
    return re.sub(r'\s+', ' ', texto).strip(' .,;:¡!¿?"\'«»')


def distancia(a, b):
    """Distancia de edición (para tolerar errores de dedo)."""
    previa = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        actual = [i]
        for j, cb in enumerate(b, 1):
            actual.append(min(previa[j] + 1, actual[j - 1] + 1,
                              previa[j - 1] + (ca != cb)))
        previa = actual
    return previa[-1]


def reemplazar(oracion, viejo, nuevo):
    def cambio(m):
        return nuevo[0].upper() + nuevo[1:] if m.group(0)[0].isupper() else nuevo
    return re.sub(r'\b' + re.escape(viejo) + r'\b', cambio, oracion, count=1,
                  flags=re.I)


def ideas_clave(texto, n=6, excluir=()):
    excluir = set(excluir)
    vistas, ideas = set(), []
    for p in palabras(texto):
        r = raiz(p)
        if es_relevante(p) and r not in vistas and r not in excluir:
            vistas.add(r)
            ideas.append((r, p))
    ideas.sort(key=lambda x: -len(x[1]))
    return ideas[:n]


def calificar_abierta(respuesta, esperado, termino):
    claves = ideas_clave(esperado, 6, {raiz(p) for p in palabras(termino)})
    if not claves:
        claves = ideas_clave(esperado, 6)
    escritas = {raiz(p) for p in palabras(respuesta)}

    def presente(r):
        return r in escritas or any(len(r) >= 5 and x.startswith(r[:5])
                                    for x in escritas)
    aciertos = [p for r, p in claves if presente(r)]
    faltan = [p for r, p in claves if not presente(r)]
    fraccion = len(aciertos) / len(claves) if claves else 0
    if len(palabras(respuesta)) < 2:
        puntos = 0
    elif fraccion >= 0.5:
        puntos = 1
    elif fraccion >= 0.25:
        puntos = 0.5
    else:
        puntos = 0
    return puntos, aciertos, faltan


class Biblioteca:
    def __init__(self):
        self.documentos = []
        self.indice = []
        self.idf = {}

    # ── administración ─────────────────────────────────────────────
    def agregar(self, documento):
        self.documentos = [d for d in self.documentos if d.ruta != documento.ruta]
        self.documentos.append(documento)
        self._indexar()

    def quitar(self, documento):
        self.documentos = [d for d in self.documentos if d is not documento]
        self._indexar()

    def buscar_documento(self, texto):
        texto = sin_acentos(texto.lower())
        for d in self.documentos:
            nombre = sin_acentos(os.path.splitext(d.nombre)[0].lower())
            if nombre and nombre in texto:
                return d
        return None

    def _indexar(self):
        self.indice = []
        frecuencia = Counter()
        for d in self.documentos:
            for o in d.oraciones:
                raices = {raiz(p) for p in palabras(o) if es_buscable(p)}
                self.indice.append((o, d, raices))
                frecuencia.update(raices)
        total = len(self.indice) or 1
        self.idf = {r: math.log((total + 1) / (n + 1)) + 1
                    for r, n in frecuencia.items()}

    # ── búsqueda ───────────────────────────────────────────────────
    def buscar(self, consulta, n=3):
        claves = {raiz(p) for p in palabras(consulta) if es_buscable(p)}
        if not claves:
            return [], []
        puntajes = []
        for i, (oracion, _doc, raices) in enumerate(self.indice):
            comunes = claves & raices
            if not comunes:
                continue
            puntaje = sum(self.idf.get(r, 1) for r in comunes)
            puntaje *= len(comunes) / len(claves)
            if re.search(r'\b(es|son|se define|consiste|significa)\b',
                         oracion.lower()):
                puntaje *= 1.25
            puntajes.append((puntaje, i))
        puntajes.sort(reverse=True)
        resultados, vistas = [], set()
        for _p, i in puntajes:
            oracion, doc, _r = self.indice[i]
            if oracion not in vistas:
                vistas.add(oracion)
                resultados.append((oracion, doc))
            if len(resultados) == n:
                break
        definiciones = []
        for d in self.documentos:
            for termino, definicion in d.tarjetas:
                raices_t = {raiz(p) for p in palabras(termino) if es_buscable(p)}
                if raices_t and raices_t <= claves:
                    definiciones.append((termino, definicion, d))
        return resultados, definiciones[:2]

    # ── conceptos clave y resumen ──────────────────────────────────
    def palabras_clave(self, docs=None, n=15):
        docs = docs or self.documentos
        conteo, forma = Counter(), {}
        for d in docs:
            for p in palabras(d.texto):
                if es_relevante(p) and len(p) >= 5 and termino_valido(p):
                    r = raiz(p)
                    conteo[r] += 1
                    forma.setdefault(r, Counter())[p] += 1
        frecuentes = [r for r, c in conteo.most_common() if c >= 2]
        orden = frecuentes if len(frecuentes) >= 12 else [r for r, _ in conteo.most_common()]
        return [forma[r].most_common(1)[0][0] for r in orden[:n]]

    def resumen(self, documento, maximo=None):
        oraciones = [o for o in documento.oraciones if len(o.split()) <= 60]
        if not oraciones:
            return []
        frecuencia = Counter(raiz(p) for p in palabras(documento.texto)
                             if es_relevante(p))
        puntajes = []
        for i, o in enumerate(oraciones):
            raices = [raiz(p) for p in palabras(o) if es_relevante(p)]
            if raices:
                puntaje = sum(frecuencia[r] for r in set(raices))
                puntajes.append((puntaje / math.sqrt(len(o.split())), i))
        maximo = maximo or max(3, min(7, len(oraciones) // 8))
        elegidas = sorted(i for _p, i in sorted(puntajes, reverse=True)[:maximo])
        return [oraciones[i] for i in elegidas]

    # ── inteligencia artificial (Groq) ─────────────────────────────
    ia_activa = False                  # lo ajusta la interfaz según la configuración de IA

    def tarjetas_ia_de(self, doc):
        """Tarjetas que la IA ya hizo para este documento (si siguen vigentes)."""
        if ia_groq is None:
            return None
        firma = ia_groq.firma_documento(doc.ruta)
        guardado = getattr(self, '_cache_ia', {}).get(doc.ruta)
        if guardado and guardado[0] == firma:
            return guardado[1]
        archivo = os.path.join(os.path.dirname(doc.ruta), '.tarjetas_ia.json')
        entrada = ia_groq.cargar_cache(archivo).get(doc.nombre)
        if not entrada or entrada.get('firma') != firma or not entrada.get('tarjetas'):
            return None
        tarjetas = [tuple(t) for t in entrada['tarjetas'] if len(t) == 2]
        self._cache_ia = getattr(self, '_cache_ia', {})
        self._cache_ia[doc.ruta] = (firma, tarjetas)
        return tarjetas

    def faltan_tarjetas_ia(self, docs=None):
        return [d for d in (docs or self.documentos) if self.tarjetas_ia_de(d) is None]

    def preparar_tarjetas_ia(self, ia, docs=None):
        """Pide a la IA las tarjetas de los documentos que aún no las tienen.
        Devuelve cuántos documentos se prepararon. Lanza ia_groq.ErrorIA si falla."""
        hechos = 0
        for doc in self.faltan_tarjetas_ia(docs):
            material = ia_groq.material_de([(doc.nombre, doc.texto)], 8000)
            if not material.strip():
                continue
            tarjetas = ia.tarjetas(material, 20 if len(doc.texto) > 3000 else 12)
            if not tarjetas:
                continue
            archivo = os.path.join(os.path.dirname(doc.ruta), '.tarjetas_ia.json')
            cache = ia_groq.cargar_cache(archivo)
            cache[doc.nombre] = {'firma': ia_groq.firma_documento(doc.ruta),
                                 'tarjetas': [list(t) for t in tarjetas]}
            ia_groq.guardar_cache(archivo, cache)
            self._cache_ia = getattr(self, '_cache_ia', {})
            self._cache_ia[doc.ruta] = (ia_groq.firma_documento(doc.ruta), tarjetas)
            hechos += 1
        return hechos

    def generar_examen_ia(self, ia, docs=None, n=10, tipo_examen='Mixto',
                          dificultad='Normal', vistas=(), fallos=(), evitar=()):
        """Examen redactado por la IA con el material del tema. Si la IA da menos
        preguntas de las pedidas, se completan con el generador propio."""
        docs = docs or self.documentos
        permitidos = TIPOS_EXAMEN.get(tipo_examen, TIPOS_EXAMEN['Mixto'])
        cuantas = min(n, ia_groq.MAX_PREGUNTAS_IA)
        material = ia_groq.material_de([(d.nombre, d.texto) for d in docs],
                                       9000 if cuantas <= 10 else 6000)
        preguntas = ia.examen(material, cuantas, permitidos, dificultad,
                              reforzar=[f for f in fallos if len(f) <= 80], evitar=evitar)
        if len(preguntas) < n:
            preguntas += self.generar_examen(docs, n - len(preguntas), tipo_examen,
                                             dificultad, vistas, fallos)
        return preguntas

    # ── tarjetas de repaso ─────────────────────────────────────────
    def tarjetas(self, docs=None):
        docs = docs or self.documentos
        con_ia, locales = [], []
        for doc in docs:
            hechas = self.tarjetas_ia_de(doc) if self.ia_activa else None
            if hechas:
                con_ia += hechas
            else:
                locales.append(doc)
        tarjetas = quitar_duplicadas(con_ia + [(t, d) for doc in locales for t, d in doc.tarjetas])
        docs = locales
        if docs and len(tarjetas) < 6:          # complementar con ideas sobre conceptos clave
            usadas = {normalizar(d) for _t, d in tarjetas}
            for clave in self.palabras_clave(docs, 25):
                if any(raiz(clave) in {raiz(p) for p in palabras(t)} for t, _ in tarjetas):
                    continue
                patron = re.compile(r'^(?:(?:el|la|los|las|un|una)\s+)?' + re.escape(clave) +
                                    r'\b', re.I)
                for doc in docs:
                    oracion = next((o for o in doc.oraciones
                                    if patron.search(o) and 6 <= len(o.split()) <= 45
                                    and o not in doc.temas
                                    and not any(u in normalizar(o) or normalizar(o) in u
                                                for u in usadas)), None)
                    if oracion:
                        usadas.add(normalizar(oracion))
                        tarjetas.append((_mayuscula(clave), oracion))
                        break
                if len(tarjetas) >= 25:
                    break
        return tarjetas

    # ── exámenes ───────────────────────────────────────────────────
    def generar_examen(self, docs=None, n=10, tipo_examen='Mixto',
                       dificultad='Normal', vistas=(), fallos=()):
        """Arma un examen distinto cada vez: elige tipos de pregunta al azar
        según la dificultad, prefiere lo que no has visto y vuelve a
        preguntar (con otra redacción) lo que fallaste."""
        docs = docs or self.documentos
        rng = random.Random()
        claves = self.palabras_clave(docs, 100)
        defs = quitar_duplicadas([(t, d) for doc in docs for t, d in doc.tarjetas])
        todas = self.tarjetas(docs)
        articulos = articulos_del_texto('\n'.join(d.texto for d in docs))
        oraciones = list(dict.fromkeys(
            o for doc in docs for o in doc.oraciones
            if 8 <= len(o.split()) <= 45 and o not in doc.temas
            and not re.match(r'(seg[uú]n|ejemplo|por ejemplo|como dice|de acuerdo con)\b', o, re.I)
            and not o.rstrip().endswith('?')))
        terminos = [t for t, _ in defs if len(t.split()) <= 4]
        # Para huecos y cambios solo sustantivos: los verbos o adjetivos romperían la frase
        sustantivos = [k for k in claves if raiz(k) in articulos
                       and sin_acentos(k.lower()) not in NO_SUSTANTIVO]

        presentes = {}
        candidatos = []
        if len(defs) >= 4:
            candidatos += [(tipo, t) for t, _ in defs
                           for tipo in ('definicion', 'afirmacion', 'vf')]
        if defs and len(defs) + len(claves) >= 4:
            candidatos += [('concepto', t) for t, _ in defs]
        for o in oraciones:
            pres = self._huecos(o, terminos, sustantivos)
            if pres:
                presentes[o] = pres
                candidatos += [(tipo, o) for tipo in
                               ('completar_opc', 'afirmacion', 'vf', 'completar')]
        base_abierta = defs if len(defs) >= 2 else todas
        candidatos += [('abierta', t) for t, _ in base_abierta]
        base_rel = defs if len(defs) >= 4 else todas
        if len(base_rel) >= 4:
            candidatos += [('relacionar', t) for t, _ in base_rel]
        permitidos = TIPOS_EXAMEN.get(tipo_examen, TIPOS_EXAMEN['Mixto'])
        candidatos = [c for c in candidatos if c[0] in permitidos]
        if not candidatos:
            return []

        ctx = {'defs': defs, 'dict_defs': dict(defs), 'todas': base_rel,
               'dict_todas': {**dict(todas), **dict(defs)}, 'claves': claves,
               'sustantivos': sustantivos,
               'terminos': terminos, 'presentes': presentes, 'articulos': articulos,
               'rng': rng, 'dificultad': dificultad}
        vistas, fallos = set(vistas), set(fallos)
        pesos = PESOS.get(dificultad, PESOS['Normal'])
        rng.shuffle(candidatos)

        def prioridad(c):
            if c[1] in fallos:
                return 0
            return 1 if f'{c[0]}|{c[1]}' not in vistas else 2

        preguntas, usados = [], set()
        limite_fallos = max(1, n * 3 // 10)
        bolsa = [t for t in permitidos for _ in range(pesos.get(t, 1))]
        intentos = 0
        while len(preguntas) < n and intentos < n * 30:
            intentos += 1
            if not bolsa:
                bolsa = list({c[0] for c in candidatos if c[1] not in usados})
                if not bolsa:
                    break
            tipo = rng.choice(bolsa)
            opciones = [c for c in candidatos if c[0] == tipo and c[1] not in usados]
            if not opciones:
                bolsa = [t for t in bolsa if t != tipo]
                continue
            if sum(1 for p in preguntas if p['foco'] in fallos) >= limite_fallos:
                opciones = [c for c in opciones if c[1] not in fallos] or opciones
            mejor = min(prioridad(c) for c in opciones)
            elegido = rng.choice([c for c in opciones if prioridad(c) == mejor])
            pregunta = self._construir(elegido, ctx)
            usados.add(elegido[1])
            if pregunta:
                usados.update(pregunta.get('usa', ()))
                preguntas.append(pregunta)
        return preguntas

    @staticmethod
    def _huecos(oracion, terminos, claves):
        """Palabras de la oración que tiene sentido quitar: primero los conceptos
        definidos (aunque sean de varias palabras), luego palabras clave sueltas.
        Se evitan las que van entre paréntesis o como complemento («base de datos»)."""
        sin_parentesis = re.sub(r'\([^)]*\)', lambda m: ' ' * len(m.group(0)), oracion)
        encontrados = []
        for termino in sorted(terminos, key=len, reverse=True):
            m = re.search(r'\b' + re.escape(termino) + r'\b', sin_parentesis, re.I)
            if m and m.start() > 0 and not any(m.start() < f and m.end() > i
                                               for _t, i, f in encontrados):
                encontrados.append((oracion[m.start():m.end()], m.start(), m.end()))
        for clave in claves:
            for m in re.finditer(r'\b' + re.escape(clave) + r'\b', sin_parentesis, re.I):
                antes = sin_parentesis[:m.start()].lower().split()
                if m.start() == 0 or (antes and antes[-1] in ('de', 'del')):
                    continue
                if any(m.start() < f and m.end() > i for _t, i, f in encontrados):
                    continue
                encontrados.append((oracion[m.start():m.end()], m.start(), m.end()))
                break
        return [(t, i) for t, i, _f in encontrados]

    def _distractores(self, respuesta, oracion, posicion, ctx, k):
        """Opciones falsas del mismo tipo y que concuerdan en género y número
        con la palabra que reemplazan (para que la frase siga siendo correcta)."""
        es_termino = any(normalizar(respuesta) == normalizar(t) for t in ctx['terminos'])
        if es_termino and len(ctx['terminos']) >= k + 1:
            pool = list(ctx['terminos'])
        else:
            pool = list(ctx['sustantivos'])
        texto_oracion = normalizar(oracion)
        pool = [c for c in pool if normalizar(c) != normalizar(respuesta)
                and raiz(c.split()[0]) != raiz(respuesta.split()[0])
                and not re.search(r'\b' + re.escape(normalizar(c)) + r'\b', texto_oracion)]
        previa = oracion[:posicion].lower().split()
        articulo = ARTICULOS.get(previa[-1]) if previa else None
        objetivo = articulo or genero_numero(respuesta.split()[0], ctx['articulos'])

        def concuerda(c):
            g, num = genero_numero(c.split()[0], ctx['articulos'])
            return (g, num) == objetivo if articulo else num == objetivo[1]
        pool = [c for c in pool if concuerda(c)]
        if len(pool) < k:
            return []
        if ctx['dificultad'] == 'Difícil':
            pool.sort(key=lambda c: abs(len(c) - len(respuesta)))
            pool = pool[:max(k + 2, 6)]
        else:
            pool = pool[:40]
        elegidos = ctx['rng'].sample(pool, k)
        if respuesta[:1].isupper():
            elegidos = [_mayuscula(c) for c in elegidos]
        elif es_termino:
            elegidos = [c[0].lower() + c[1:] if not c[:2].isupper() else c for c in elegidos]
        return elegidos

    def _construir(self, candidato, ctx):
        tipo, foco = candidato
        rng = ctx['rng']
        dificil = ctx['dificultad'] == 'Difícil'
        base = {'tipo': tipo, 'foco': foco, 'clave': f'{tipo}|{foco}',
                'modo': 'opciones'}

        if tipo == 'definicion':
            definicion = ctx['dict_defs'][foco]
            otras = [d for t, d in ctx['defs'] if t != foco]
            if len(otras) < 3:
                return None
            if dificil:
                otras.sort(key=lambda d: abs(len(d) - len(definicion)))
                otras = otras[:6]
            opciones = rng.sample(otras, 3) + [definicion]
            rng.shuffle(opciones)
            plantilla = rng.choice(['¿Qué es «{}»?', '¿Cuál es la definición correcta de «{}»?',
                                    'Elige lo que mejor describe a «{}».'])
            return {**base, 'enunciado': plantilla.format(foco),
                    'opciones': [recortar(o, 150) for o in opciones],
                    'correcta': opciones.index(definicion),
                    'explicacion': f'{foco}: {definicion}'}

        if tipo == 'concepto':
            definicion = ctx['dict_defs'][foco]
            terminos = [t for t, _ in ctx['defs'] if t != foco]
            usados = {raiz(x) for x in terminos + [foco]}
            if len(terminos) < 3:
                terminos += [k.capitalize() for k in ctx['claves'] if raiz(k) not in usados]
            if len(terminos) < 3:
                return None
            if dificil:
                terminos = sorted(terminos[:20], key=lambda x: abs(len(x) - len(foco)))[:6]
            else:
                terminos = terminos[:15]
            opciones = rng.sample(terminos, 3) + [foco]
            rng.shuffle(opciones)
            return {**base, 'enunciado': '¿A qué concepto corresponde esta descripción?'
                                         f'\n\n«{recortar(definicion, 240)}»',
                    'opciones': opciones, 'correcta': opciones.index(foco),
                    'explicacion': f'{foco}: {definicion}'}

        # Afirmaciones a partir de definiciones: se cambia la definición completa
        if tipo in ('afirmacion', 'vf') and foco in ctx['dict_defs'] \
                and foco not in ctx['presentes']:
            definicion = ctx['dict_defs'][foco]
            otras = [d for t, d in ctx['defs'] if t != foco]
            if len(otras) < 3:
                return None
            if tipo == 'afirmacion':
                falsas = rng.sample(otras, 3)
                opciones = [f'{foco}: {d}' for d in falsas + [definicion]]
                correcta = opciones[-1]
                rng.shuffle(opciones)
                return {**base, 'enunciado': '¿Cuál de estas afirmaciones es correcta?',
                        'opciones': [recortar(o, 200) for o in opciones],
                        'correcta': opciones.index(correcta),
                        'explicacion': f'{foco}: {definicion}'}
            verdadera = rng.random() < 0.5
            texto = definicion if verdadera else rng.choice(otras)
            return {**base, 'enunciado': f'¿Verdadero o falso?\n\n«{foco}: {recortar(texto, 240)}»',
                    'opciones': ['Verdadero', 'Falso'], 'correcta': 0 if verdadera else 1,
                    'explicacion': ('La afirmación es correcta tal como está.' if verdadera
                                    else f'Lo correcto es: {foco}: {definicion}')}

        if tipo in ('completar_opc', 'afirmacion', 'vf', 'completar'):
            oracion = foco
            pres = ctx['presentes'][oracion]
            respuesta, posicion = rng.choice(pres[:5])

            def cambiar(nuevo):
                return oracion[:posicion] + nuevo + oracion[posicion + len(respuesta):]

            if tipo == 'completar_opc':
                falsos = self._distractores(respuesta, oracion, posicion, ctx, 3)
                if len(falsos) < 3:
                    return None
                opciones = falsos + [respuesta]
                rng.shuffle(opciones)
                return {**base, 'enunciado': f'Elige lo que completa la frase:\n\n«{cambiar("_______")}»',
                        'opciones': opciones, 'correcta': opciones.index(respuesta),
                        'explicacion': oracion}

            if tipo == 'afirmacion':
                falsos = self._distractores(respuesta, oracion, posicion, ctx, 3)
                if len(falsos) < 3:
                    return None
                opciones = [oracion] + [cambiar(f) for f in falsos]
                rng.shuffle(opciones)
                return {**base, 'enunciado': '¿Cuál de estas afirmaciones es correcta?',
                        'opciones': [recortar(o, 200) for o in opciones],
                        'correcta': opciones.index(oracion),
                        'explicacion': oracion}

            if tipo == 'vf':
                verdadera = rng.random() < 0.5
                texto = oracion
                if not verdadera:
                    falso = self._distractores(respuesta, oracion, posicion, ctx, 1)
                    if not falso:
                        return None
                    texto = cambiar(falso[0])
                return {**base, 'enunciado': f'¿Verdadero o falso?\n\n«{texto}»',
                        'opciones': ['Verdadero', 'Falso'],
                        'correcta': 0 if verdadera else 1,
                        'explicacion': ('La afirmación es correcta tal como está.'
                                        if verdadera else 'Lo correcto es: ' + oracion)}

            # completar escribiendo
            hueco = cambiar('_______')
            if ctx['dificultad'] == 'Fácil':
                pista = (f'Pista: empieza con «{respuesta[0].upper()}» y tiene '
                         f'{len(respuesta)} letras.')
            elif ctx['dificultad'] == 'Normal':
                pista = f'Pista: tiene {len(respuesta)} letras.'
            else:
                pista = None
            return {**base, 'modo': 'texto',
                    'enunciado': f'Escribe lo que falta:\n\n«{hueco}»',
                    'respuesta': respuesta, 'pista': pista, 'explicacion': oracion}

        if tipo == 'abierta':
            esperado = ctx['dict_todas'][foco]
            plantilla = rng.choice([
                'Explica con tus palabras qué es «{}».',
                '¿Qué sabes de «{}»? Escribe una respuesta breve.',
                'Define «{}» y menciona su característica principal.'])
            return {**base, 'modo': 'abierta', 'enunciado': plantilla.format(foco),
                    'respuesta': esperado, 'explicacion': f'{foco}: {esperado}'}

        if tipo == 'relacionar':
            vistas_def = {normalizar(ctx['dict_todas'][foco])}
            otros = []
            for t, d in rng.sample(ctx['todas'], len(ctx['todas'])):
                if t != foco and normalizar(d) not in vistas_def:
                    vistas_def.add(normalizar(d))
                    otros.append(t)
            if len(otros) < 3:
                return None
            terminos = [foco] + otros[:3]
            rng.shuffle(terminos)
            definiciones = [ctx['dict_todas'][t] for t in terminos]
            orden = list(range(4))
            rng.shuffle(orden)
            letras = 'ABCD'
            columna_b = [definiciones[i] for i in orden]
            correctas = [letras[orden.index(i)] for i in range(4)]
            return {**base, 'modo': 'relacionar',
                    'enunciado': 'Relaciona cada concepto con su descripción.',
                    'terminos': terminos,
                    'columna_b': [recortar(d, 160) for d in columna_b],
                    'correctas': correctas, 'usa': terminos[1:],
                    'explicacion': '\n'.join(f'{t} → {letras[orden.index(i)]}'
                                             for i, t in enumerate(terminos))}
        return None


# ════════════════════════════════════════════════════════════════════
# 5. TEMAS, PROGRESO, LOGROS Y REPORTES
# ════════════════════════════════════════════════════════════════════

CARPETA_TEMAS = os.path.join(CARPETA, 'buho_temas')   # motor.py lo cambia
COLORES_TEMA = ['#2E7D6B', '#3B6EA8', '#B5527A', '#C0632B', '#6A5ACD', '#3E8E41',
                '#A0742B', '#2B8A9A', '#D35D47', '#8E44AD', '#1F6FB2', '#C2185B',
                '#5D6D7E', '#00897B', '#E67E22', '#7B5E3B']
INTERVALOS_REPASO = [1, 3, 7, 15, 30, 60]       # días entre repasos (repaso inteligente)
NUEVAS_POR_DIA = 15

LOGROS = [
    ('primer_tema', 'Primer tema', 'Creaste tu primer tema de estudio.', 'T'),
    ('cinco_temas', 'Coleccionista', 'Tienes 5 temas creados.', '5'),
    ('primer_examen', 'Primer examen', 'Terminaste tu primer examen.', 'E'),
    ('diez_examenes', 'Constante', 'Completaste 10 exámenes.', '10'),
    ('perfecto', 'Perfecto', 'Sacaste 100% en un examen.', '★'),
    ('racha_5', 'En racha', '5 respuestas correctas seguidas.', '5'),
    ('racha_10', 'Imparable', '10 respuestas correctas seguidas.', '10'),
    ('dificil', 'Sin miedo', '80% o más en nivel Difícil.', '!'),
    ('todos_tipos', 'Todoterreno', 'Probaste los 6 tipos de examen.', '6'),
    ('reto_10', 'Veloz', '10 aciertos en el Reto contra el reloj.', 'R'),
    ('primer_enfoque', 'Primer vuelo', 'Completaste tu primer vuelo de Modo enfoque.', 'V'),
    ('diez_enfoques', 'Piloto experto', '10 vuelos de Modo enfoque.', '10'),
    ('tarjetas_50', 'Memoria de búho', 'Dominaste 50 tarjetas.', '50'),
    ('constancia_3', 'Tres días', 'Estudiaste 3 días seguidos.', '3'),
    ('constancia_7', 'Semana completa', 'Estudiaste 7 días seguidos.', '7'),
    ('nocturno', 'Búho nocturno', 'Estudiaste después de las 10 de la noche.', 'N'),
    ('madrugador', 'Madrugador', 'Estudiaste antes de las 7 de la mañana.', 'M'),
    ('plan', 'Planeador', 'Pusiste fecha de examen a un tema.', 'P'),
]
TIPOS_LEGIBLES = {'definicion': 'Opción múltiple', 'concepto': 'Opción múltiple',
                  'completar_opc': 'Opción múltiple', 'afirmacion': 'Opción múltiple',
                  'vf': 'Verdadero/falso', 'completar': 'Completar',
                  'abierta': 'Abiertas', 'relacionar': 'Relacionar'}


def stats_vacias():
    return {'pomodoros': 0, 'minutos': 0, 'tarjetas': 0}


def cargar_progreso():
    datos = {'nombre': None, 'temas': [], 'tema_activo': None,
             'general': stats_vacias(), 'apariencia': 'Cuaderno', 'voz': False,
             'logros': {}, 'actividad': {}}
    try:
        with open(ARCHIVO_PROGRESO, encoding='utf-8') as f:
            guardado = json.load(f)
        for clave in datos:
            if clave in guardado:
                datos[clave] = guardado[clave]
    except (OSError, ValueError):
        pass
    for tema in datos['temas']:
        for clave, defecto in (('archivos', []), ('quizzes', []), ('vistas', []),
                               ('fallos', []), ('retos', []), ('plan_hecho', []),
                               ('srs', {}), ('fecha_examen', None),
                               ('color', COLORES_TEMA[0])):
            tema.setdefault(clave, defecto)
        tema.setdefault('stats', stats_vacias())
    return datos


def guardar_progreso(datos):
    try:
        with open(ARCHIVO_PROGRESO, 'w', encoding='utf-8') as f:
            json.dump(datos, f, ensure_ascii=False, indent=2)
    except OSError:
        pass


def carpeta_tema(tema):
    return os.path.join(CARPETA_TEMAS, tema['id'])


def nombre_libre(nombre, ocupados):
    base, ext = os.path.splitext(nombre)
    i = 2
    while nombre in ocupados:
        nombre = f'{base} ({i}){ext}'
        i += 1
    return nombre


def copiar_a_tema(tema, rutas):
    """Copia los documentos a la carpeta del tema (así el tema no depende
    de dónde estaban los archivos originales)."""
    destino = carpeta_tema(tema)
    os.makedirs(destino, exist_ok=True)
    nuevos = []
    for ruta in rutas:
        ocupados = set(tema['archivos']) | set(os.listdir(destino))
        nombre = nombre_libre(os.path.basename(ruta), ocupados)
        shutil.copy2(ruta, os.path.join(destino, nombre))
        tema['archivos'].append(nombre)
        nuevos.append(nombre)
    return nuevos


def nuevo_tema(nombre, color):
    return {'id': datetime.now().strftime('%Y%m%d%H%M%S') + str(random.randint(10, 99)),
            'nombre': nombre, 'creado': datetime.now().strftime('%d/%m/%Y'),
            'color': color, 'archivos': [], 'quizzes': [], 'stats': stats_vacias(),
            'vistas': [], 'fallos': [], 'retos': [], 'plan_hecho': [], 'srs': {},
            'fecha_examen': None}


def promedio(quizzes):
    if not quizzes:
        return None
    return sum(q['aciertos'] / q['total'] for q in quizzes) / len(quizzes) * 100


def clave_tarjeta(termino):
    return normalizar(termino)


def tarjetas_pendientes(tema, tarjetas):
    """Devuelve (pendientes de hoy, nuevas) según el repaso inteligente."""
    hoy = date.today().isoformat()
    pendientes, nuevas = [], []
    for termino, definicion in tarjetas:
        estado = tema['srs'].get(clave_tarjeta(termino))
        if estado is None:
            nuevas.append((termino, definicion))
        elif estado['proxima'] <= hoy:
            pendientes.append((termino, definicion))
    return pendientes, nuevas


def exportar_tema_zip(tema, ruta):
    with zipfile.ZipFile(ruta, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('tema.json', json.dumps(
            {'formato': 1, 'nombre': tema['nombre'], 'color': tema['color'],
             'archivos': tema['archivos']}, ensure_ascii=False, indent=2))
        for nombre in tema['archivos']:
            ruta_doc = os.path.join(carpeta_tema(tema), nombre)
            if os.path.exists(ruta_doc):
                z.write(ruta_doc, 'documentos/' + nombre)


def importar_tema_zip(ruta, temas_existentes):
    with zipfile.ZipFile(ruta) as z:
        info = json.loads(z.read('tema.json').decode('utf-8'))
        nombres = {normalizar(t['nombre']) for t in temas_existentes}
        nombre = info.get('nombre') or 'Tema importado'
        base, i = nombre, 2
        while normalizar(nombre) in nombres:
            nombre = f'{base} ({i})'
            i += 1
        tema = nuevo_tema(nombre, info.get('color') or random.choice(COLORES_TEMA))
        destino = carpeta_tema(tema)
        os.makedirs(destino, exist_ok=True)
        for miembro in z.namelist():
            if not miembro.startswith('documentos/') or miembro.endswith('/'):
                continue
            nombre_doc = os.path.basename(miembro)          # evita rutas peligrosas
            if os.path.splitext(nombre_doc)[1].lower() not in LECTORES:
                continue
            nombre_doc = nombre_libre(nombre_doc, set(tema['archivos']))
            with z.open(miembro) as origen, \
                    open(os.path.join(destino, nombre_doc), 'wb') as salida:
                shutil.copyfileobj(origen, salida)
            tema['archivos'].append(nombre_doc)
    return tema


