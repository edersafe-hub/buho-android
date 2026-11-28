"""
Búho · Inteligencia artificial con Groq (plan gratuito)
=======================================================
Arma exámenes y tarjetas de repaso a partir de los documentos del tema usando
un modelo de lenguaje en la nube (Groq). Si no hay clave, no hay internet o se
alcanza el límite gratuito, Búho sigue funcionando con su generador propio.

Solo usa la biblioteca estándar de Python (urllib), así funciona igual en la
PC (Windows / Linux) y en Android (Chaquopy).
"""

import hashlib
import json
import os
import random
import re
import ssl
import threading
import time
import urllib.error
import urllib.request

URL = 'https://api.groq.com/openai/v1/chat/completions'
MODELOS = ('openai/gpt-oss-120b', 'qwen/qwen3.8-27b', 'openai/gpt-oss-20b')
PAGINA_CLAVES = 'https://console.groq.com/keys'
MAX_PREGUNTAS_IA = 15                 # por petición (el plan gratuito limita tokens/minuto)
LETRAS = 'ABCD'


class ErrorIA(Exception):
    """Error explicado en español para mostrarlo al usuario."""


# ════════════════════════════════════════════════════════════════════
# Conexión
# ════════════════════════════════════════════════════════════════════

_SSL = []


def _contexto_ssl():
    """Certificados de confianza: los de certifi (incluido en la app de Android)
    o, si no está, los del sistema operativo."""
    if _SSL:
        return _SSL[0]
    contexto = None
    try:
        import pkgutil
        pem = pkgutil.get_data('certifi', 'cacert.pem')
        if pem:
            contexto = ssl.create_default_context(cadata=pem.decode('ascii'))
    except Exception:
        contexto = None
    _SSL.append(contexto or ssl.create_default_context())
    return _SSL[0]


class IA:
    def __init__(self, archivo_config):
        self.archivo = archivo_config
        self.config = {'clave': '', 'activa': True, 'modelo': MODELOS[0]}
        self.ultimo_error = ''
        self._candado = threading.Lock()
        try:
            with open(self.archivo, encoding='utf-8') as f:
                self.config.update(json.load(f))
        except (OSError, ValueError):
            pass

    # ── configuración ──────────────────────────────────────────────
    def guardar(self):
        carpeta = os.path.dirname(self.archivo)
        if carpeta:
            os.makedirs(carpeta, exist_ok=True)
        with open(self.archivo, 'w', encoding='utf-8') as f:
            json.dump(self.config, f, ensure_ascii=False, indent=1)

    def configurar(self, clave=None, activa=None):
        if clave is not None:
            self.config['clave'] = clave.strip()
        if activa is not None:
            self.config['activa'] = bool(activa)
        self.guardar()

    @property
    def disponible(self):
        return bool(self.config.get('clave')) and bool(self.config.get('activa', True))

    def estado(self):
        clave = self.config.get('clave', '')
        return {'clave_guardada': bool(clave),
                'clave_oculta': (clave[:4] + '…' + clave[-4:]) if len(clave) > 10 else '',
                'activa': bool(self.config.get('activa', True)),
                'modelo': self.config.get('modelo', MODELOS[0]),
                'ultimo_error': self.ultimo_error}

    # ── petición HTTP ──────────────────────────────────────────────
    def _http(self, cuerpo, tiempo=90):
        """Envía la petición y devuelve (código, encabezados, texto)."""
        solicitud = urllib.request.Request(
            URL, data=json.dumps(cuerpo).encode('utf-8'), method='POST',
            headers={'Authorization': 'Bearer ' + self.config['clave'],
                     'Content-Type': 'application/json', 'User-Agent': 'Buho/1.0'})
        try:
            with urllib.request.urlopen(solicitud, timeout=tiempo,
                                        context=_contexto_ssl()) as r:
                return r.status, dict(r.headers), r.read().decode('utf-8')
        except urllib.error.HTTPError as error:
            return error.code, dict(error.headers or {}), error.read().decode('utf-8', 'replace')

    def pedir_json(self, sistema, usuario, max_tokens=4000, temperatura=0.7):
        """Pide al modelo una respuesta en JSON. Prueba otros modelos si uno no está."""
        if not self.config.get('clave'):
            raise ErrorIA('Falta tu clave de Groq. Pégala en la configuración de IA.')
        preferido = self.config.get('modelo') or MODELOS[0]
        modelos = [preferido] + [m for m in MODELOS if m != preferido]
        with self._candado:
            ultimo = ''
            for modelo in modelos:
                cuerpo = {'model': modelo, 'temperature': temperatura,
                          'max_completion_tokens': max_tokens,
                          'response_format': {'type': 'json_object'},
                          'messages': [{'role': 'system', 'content': sistema},
                                       {'role': 'user', 'content': usuario}]}
                if 'gpt-oss' in modelo:
                    cuerpo['reasoning_effort'] = 'low'
                for intento in range(2):
                    try:
                        codigo, encabezados, texto = self._http(cuerpo)
                    except OSError as error:
                        raise self._error('Sin conexión a internet o Groq no responde '
                                          f'({getattr(error, "reason", error)}).')
                    if codigo == 429 and intento == 0:
                        espera = _segundos(encabezados.get('retry-after') or
                                           encabezados.get('Retry-After'))
                        if espera is not None and espera <= 25:
                            time.sleep(espera + 0.5)
                            continue
                    break
                if codigo == 200:
                    try:
                        contenido = json.loads(texto)['choices'][0]['message']['content']
                        datos = _leer_json(contenido)
                    except (ValueError, KeyError, IndexError, TypeError):
                        ultimo = 'La IA respondió en un formato inesperado.'
                        continue
                    if modelo != self.config.get('modelo'):
                        self.config['modelo'] = modelo
                        self.guardar()
                    self.ultimo_error = ''
                    return datos
                mensaje = _mensaje_error(texto)
                if codigo in (401, 403):
                    raise self._error('Groq rechazó la clave. Revisa que la copiaste completa '
                                      f'desde {PAGINA_CLAVES}.')
                if codigo == 429:
                    raise self._error('Llegaste al límite gratuito de Groq por ahora. Búho usará '
                                      'su generador propio; intenta con IA en un rato.')
                if codigo in (400, 404) and re.search(r'model|decommission|not found|'
                                                      r'does not exist|json', mensaje, re.I):
                    ultimo = mensaje
                    continue                         # se prueba el siguiente modelo
                if codigo >= 500:
                    ultimo = 'Groq tiene problemas en este momento.'
                    continue
                raise self._error(f'Groq devolvió un error ({codigo}): {mensaje[:160]}')
            raise self._error(ultimo or 'Ningún modelo de Groq respondió.')

    def _error(self, texto):
        self.ultimo_error = texto
        return ErrorIA(texto)

    def probar(self):
        datos = self.pedir_json('Responde solo JSON.',
                                'Devuelve {"ok": true, "saludo": "<un saludo corto en español>"}',
                                max_tokens=300, temperatura=0)
        return str(datos.get('saludo') or 'Conexión correcta.')

    # ════════════════════════════════════════════════════════════════
    # Exámenes
    # ════════════════════════════════════════════════════════════════
    def examen(self, material, n, tipos, dificultad='Normal', reforzar=(), evitar=()):
        """Devuelve preguntas en el formato interno de Búho.
        tipos: tipos internos permitidos ('concepto', 'vf', 'completar', 'abierta', ...)."""
        n = max(1, min(n, MAX_PREGUNTAS_IA))
        pedidos = sorted({TIPO_IA[t] for t in tipos if t in TIPO_IA})
        if not pedidos:
            return []
        nivel = {'Fácil': 'fácil: preguntas directas sobre las ideas principales',
                 'Normal': 'intermedio: comprensión y relación entre ideas',
                 'Difícil': 'difícil: detalles, comparaciones y aplicación; distractores '
                            'muy parecidos a la respuesta correcta'}.get(dificultad, dificultad)
        extra = ''
        if reforzar:
            extra += ('\nEl estudiante ha fallado en esto; incluye algunas preguntas al respecto '
                      '(redactadas distinto): ' + '; '.join(list(reforzar)[:8]))
        if evitar:
            extra += ('\nNo repitas estas preguntas que ya se hicieron: ' +
                      ' | '.join(list(evitar)[-15:]))
        usuario = (f'MATERIAL DE ESTUDIO:\n"""\n{material}\n"""\n\n'
                   f'Crea {n} preguntas de examen en español, nivel {nivel}.\n'
                   f'Tipos permitidos (repártelos variados): {", ".join(pedidos)}.{extra}\n\n'
                   + FORMATO_EXAMEN)
        datos = self.pedir_json(SISTEMA_EXAMEN, usuario,
                                max_tokens=min(6000, 800 + n * 280),
                                temperatura=0.8)
        preguntas = []
        vistos = set()
        for crudo in datos.get('preguntas') or []:
            p = _convertir(crudo, tipos)
            if p and p['enunciado'] not in vistos:
                vistos.add(p['enunciado'])
                preguntas.append(p)
        return preguntas[:n]

    # ════════════════════════════════════════════════════════════════
    # Tarjetas de repaso
    # ════════════════════════════════════════════════════════════════
    def tarjetas(self, material, maximo=20):
        usuario = (f'MATERIAL DE ESTUDIO:\n"""\n{material}\n"""\n\n'
                   f'Crea hasta {maximo} tarjetas de repaso con los conceptos más importantes '
                   'del material. Frente: el concepto (de 1 a 6 palabras, tal como aparece en '
                   'el material). Reverso: su definición o explicación clara en 1 o 2 '
                   'oraciones, fiel al material. Sin conceptos repetidos ni etiquetas como '
                   '"Ejemplo" o "Introducción".\n'
                   'Responde SOLO este JSON: {"tarjetas": [{"frente": "...", "reverso": "..."}]}')
        datos = self.pedir_json(SISTEMA_TARJETAS, usuario, max_tokens=3500, temperatura=0.3)
        tarjetas, vistos = [], set()
        for t in datos.get('tarjetas') or []:
            if not isinstance(t, dict):
                continue
            frente = _limpio(t.get('frente'))
            reverso = _limpio(t.get('reverso'))
            clave = frente.lower()
            if (2 <= len(frente) <= 70 and len(reverso.split()) >= 3 and clave not in vistos
                    and frente.lower() != reverso.lower()):
                vistos.add(clave)
                tarjetas.append((frente[0].upper() + frente[1:], reverso[0].upper() + reverso[1:]))
        return tarjetas


# ════════════════════════════════════════════════════════════════════
# Instrucciones para el modelo
# ════════════════════════════════════════════════════════════════════
SISTEMA_EXAMEN = (
    'Eres Búho, un profesor universitario que prepara exámenes en español de México. '
    'Usa ÚNICAMENTE la información del material que te dan; no inventes datos. Cada pregunta '
    'debe tener una sola respuesta correcta, estar bien redactada, con buena ortografía y '
    'concordancia, y entenderse sin ver el material. No preguntes por números de página, '
    'figuras, autores del documento ni datos de formato. Responde solo con JSON válido.')
SISTEMA_TARJETAS = (
    'Eres Búho, un asistente que hace tarjetas de estudio en español. Usa únicamente la '
    'información del material. Responde solo con JSON válido.')
FORMATO_EXAMEN = '''Responde SOLO este JSON:
{"preguntas": [ ... ]}
Cada pregunta según su tipo:
- opcion_multiple: {"tipo":"opcion_multiple","pregunta":"...","opciones":["...","...","...","..."],"correcta":0,"explicacion":"...","concepto":"..."}
  (4 opciones distintas y creíbles, del mismo tipo y largo parecido; "correcta" es el índice 0-3)
- verdadero_falso: {"tipo":"verdadero_falso","afirmacion":"...","verdadera":true,"explicacion":"...","concepto":"..."}
  (si es falsa, que el error sea de contenido, no de redacción; mezcla verdaderas y falsas)
- completar: {"tipo":"completar","frase":"... _____ ...","respuesta":"...","explicacion":"...","concepto":"..."}
  (una sola laguna "_____" que reemplaza una palabra o término clave de 1 a 3 palabras)
- abierta: {"tipo":"abierta","pregunta":"...","respuesta_modelo":"...","concepto":"..."}
  (respuesta_modelo de 1 a 3 oraciones con las ideas que se esperan)
- relacionar: {"tipo":"relacionar","pares":[{"concepto":"...","descripcion":"..."}, x4],"concepto":"..."}
  (exactamente 4 pares distintos)
"concepto" es el tema breve que evalúa la pregunta. "explicacion" dice por qué la respuesta es correcta.'''

# tipo interno de Búho → tipo que se pide a la IA
TIPO_IA = {'definicion': 'opcion_multiple', 'concepto': 'opcion_multiple',
           'completar_opc': 'opcion_multiple', 'afirmacion': 'opcion_multiple',
           'vf': 'verdadero_falso', 'completar': 'completar', 'abierta': 'abierta',
           'relacionar': 'relacionar'}


# ════════════════════════════════════════════════════════════════════
# Utilidades
# ════════════════════════════════════════════════════════════════════

def _segundos(valor):
    try:
        return float(valor)
    except (TypeError, ValueError):
        return None


def _mensaje_error(texto):
    try:
        return str(json.loads(texto)['error'].get('message', texto))
    except Exception:
        return texto or ''


def _leer_json(contenido):
    contenido = (contenido or '').strip()
    contenido = re.sub(r'^```(?:json)?\s*|\s*```$', '', contenido)
    try:
        return json.loads(contenido)
    except ValueError:
        inicio, fin = contenido.find('{'), contenido.rfind('}')
        if inicio >= 0 and fin > inicio:
            return json.loads(contenido[inicio:fin + 1])
        raise


def _limpio(texto):
    return re.sub(r'\s+', ' ', str(texto or '')).strip()


def _huella(texto):
    return hashlib.sha1(texto.lower().encode('utf-8')).hexdigest()[:12]


def _convertir(crudo, permitidos):
    """Valida una pregunta de la IA y la pasa al formato interno de Búho."""
    if not isinstance(crudo, dict):
        return None
    tipo = str(crudo.get('tipo', '')).lower().replace(' ', '_')
    concepto = _limpio(crudo.get('concepto'))[:80]
    explicacion = _limpio(crudo.get('explicacion'))
    rng = random.Random()

    def base(tipo_interno, enunciado, modo):
        return {'tipo': tipo_interno, 'foco': concepto or enunciado[:80],
                'clave': f'ia|{_huella(enunciado)}', 'modo': modo, 'enunciado': enunciado,
                'ia': True}

    permitidos = set(permitidos)
    if tipo == 'opcion_multiple' and permitidos & {'definicion', 'concepto', 'completar_opc',
                                                   'afirmacion'}:
        pregunta = _limpio(crudo.get('pregunta'))
        opciones = [_limpio(o) for o in crudo.get('opciones') or []]
        try:
            correcta = int(crudo.get('correcta'))
        except (TypeError, ValueError):
            return None
        if (len(pregunta) < 8 or len(opciones) != 4 or not 0 <= correcta < 4
                or len({o.lower() for o in opciones}) != 4 or any(not o for o in opciones)):
            return None
        buena = opciones[correcta]
        rng.shuffle(opciones)                         # la IA suele poner la correcta primero
        tipo_interno = 'concepto' if 'concepto' in permitidos else \
            next(t for t in ('definicion', 'completar_opc', 'afirmacion') if t in permitidos)
        return {**base(tipo_interno, pregunta, 'opciones'), 'opciones': opciones,
                'correcta': opciones.index(buena),
                'explicacion': explicacion or f'La respuesta correcta es: {buena}'}

    if tipo == 'verdadero_falso' and 'vf' in permitidos:
        afirmacion = _limpio(crudo.get('afirmacion') or crudo.get('pregunta'))
        verdadera = crudo.get('verdadera')
        if isinstance(verdadera, str):
            verdadera = verdadera.strip().lower() in ('true', 'verdadero', 'si', 'sí', '1')
        if len(afirmacion) < 10 or not isinstance(verdadera, bool):
            return None
        return {**base('vf', f'¿Verdadero o falso?\n\n«{afirmacion}»', 'opciones'),
                'opciones': ['Verdadero', 'Falso'], 'correcta': 0 if verdadera else 1,
                'explicacion': explicacion or ('La afirmación es correcta.' if verdadera
                                               else 'La afirmación es falsa.')}

    if tipo == 'completar' and 'completar' in permitidos:
        frase = _limpio(crudo.get('frase'))
        respuesta = _limpio(crudo.get('respuesta')).strip(' .,;:')
        frase = re.sub(r'_{3,}', '_______', frase)
        if frase.count('_______') != 1 or not respuesta or len(respuesta.split()) > 3:
            return None
        return {**base('completar', f'Escribe lo que falta:\n\n«{frase}»', 'texto'),
                'respuesta': respuesta, 'pista': f'Pista: tiene {len(respuesta)} letras.',
                'explicacion': explicacion or frase.replace('_______', respuesta)}

    if tipo == 'abierta' and 'abierta' in permitidos:
        pregunta = _limpio(crudo.get('pregunta'))
        modelo = _limpio(crudo.get('respuesta_modelo') or crudo.get('respuesta'))
        if len(pregunta) < 8 or len(modelo.split()) < 4:
            return None
        return {**base('abierta', pregunta, 'abierta'), 'respuesta': modelo,
                'explicacion': modelo}

    if tipo == 'relacionar' and 'relacionar' in permitidos:
        pares = [(_limpio(p.get('concepto')), _limpio(p.get('descripcion')))
                 for p in crudo.get('pares') or [] if isinstance(p, dict)]
        pares = [(c, d) for c, d in pares if c and d]
        if len(pares) != 4 or len({c.lower() for c, _ in pares}) != 4:
            return None
        terminos = [c for c, _ in pares]
        definiciones = [d for _, d in pares]
        orden = list(range(4))
        rng.shuffle(orden)
        columna_b = [definiciones[i] for i in orden]
        correctas = [LETRAS[orden.index(i)] for i in range(4)]
        p = base('relacionar', 'Relaciona cada concepto con su descripción.', 'relacionar')
        p['clave'] = 'ia|' + _huella('|'.join(terminos))
        p['foco'] = concepto or terminos[0]
        return {**p, 'terminos': terminos, 'columna_b': columna_b, 'correctas': correctas,
                'explicacion': '\n'.join(f'{t} → {correctas[i]}' for i, t in enumerate(terminos))}
    return None


def material_de(documentos, limite=9000, rng=None):
    """Junta el texto de los documentos sin pasarse del límite. Si hay más texto,
    toma trozos al azar de cada documento (así cada examen cubre partes distintas)."""
    rng = rng or random.Random()
    textos = [(nombre, re.sub(r'[ \t]+', ' ', texto).strip()) for nombre, texto in documentos]
    textos = [(n, t) for n, t in textos if t]
    if not textos:
        return ''
    total = sum(len(t) for _n, t in textos)
    if total <= limite:
        return '\n\n'.join(f'## {n}\n{t}' for n, t in textos)
    partes = []
    for nombre, texto in textos:
        cuota = max(800, int(limite * len(texto) / total))
        if len(texto) <= cuota:
            partes.append(f'## {nombre}\n{texto}')
            continue
        bloques = [b for b in re.split(r'\n\s*\n', texto) if b.strip()] or [texto]
        rng.shuffle(bloques)
        elegido, largo = [], 0
        for b in bloques:
            if largo + len(b) > cuota:
                if not elegido:
                    elegido.append(b[:cuota])
                break
            elegido.append(b)
            largo += len(b)
        orden = {b: i for i, b in enumerate(texto.split('\n\n'))}
        elegido.sort(key=lambda b: orden.get(b, 0))
        partes.append(f'## {nombre} (fragmentos)\n' + '\n\n'.join(elegido))
    return '\n\n'.join(partes)[:limite + 1500]


def firma_documento(ruta):
    try:
        info = os.stat(ruta)
        return f'{os.path.basename(ruta)}|{info.st_size}|{int(info.st_mtime)}'
    except OSError:
        return os.path.basename(ruta)


# ── caché de tarjetas hechas con IA (una lista por documento) ──────
def cargar_cache(archivo):
    try:
        with open(archivo, encoding='utf-8') as f:
            datos = json.load(f)
        return datos if isinstance(datos, dict) else {}
    except (OSError, ValueError):
        return {}


def guardar_cache(archivo, datos):
    try:
        with open(archivo, 'w', encoding='utf-8') as f:
            json.dump(datos, f, ensure_ascii=False, indent=1)
    except OSError:
        pass
