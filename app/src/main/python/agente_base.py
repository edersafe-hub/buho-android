from datetime import datetime
import random 
import re


def elegir(*opciones):
    return random.choice(opciones)


def tiene(texto, *palabras):
    for p in palabras:
        if re.search(r'\b' + re.escape(p) + r'\b', texto):
            return True
    return False


def sacar_nombre(texto):
    texto = texto.lower()
    m = re.search(
        r'(?:me llamo|mi nombre es|me dicen|yo soy|soy)\s+([a-záéíóúñ]+)',
        texto)
    if m:
        return m.group(1).title()
    ignorar = [
        'hola', 'buenas', 'buenos', 'tardes', 'dias', 'días', 'noches',
        'qué', 'que', 'onda', 'mucho', 'gusto', 'es', 'el', 'la']
    palabras = [p for p in re.findall(r'[a-záéíóúñ]+', texto)
                if p not in ignorar]
    if palabras:
        return palabras[-1].title()
    return 'amigo'


def calcular(texto):
    texto = texto.replace(' mas ', '+').replace(' más ', '+')
    texto = texto.replace(' menos ', '-').replace(' por ', '*')
    texto = texto.replace(' entre ', '/')
    texto = re.sub(r'(?<=\d)\s*x\s*(?=\d)', '*', texto)
    m = re.search(r'(-?\d+\.?\d*)\s*([+\-*/])\s*(-?\d+\.?\d*)', texto)
    if not m:
        return None
    a = float(m.group(1))
    op = m.group(2)
    b = float(m.group(3))
    if op == '+':
        r = a + b
    elif op == '-':
        r = a - b
    elif op == '*':
        r = a * b
    else:
        if b == 0:
            return 'no se puede dividir entre cero'
        r = a / b
    if r == int(r):
        return str(int(r))
    return str(round(r, 2))


print('=== AGENTE INTELIGENTE ===')
respuesta = input('Agente: Hola, ¿cómo te llamas?\nTú: ')
nombre = sacar_nombre(respuesta)

saludo = 'Hola'
for s in ('buenos días', 'buenas tardes', 'buenas noches'):
    if s in respuesta.lower():
        saludo = s.capitalize()

print(f'Agente: {saludo}, {nombre}. '
      + elegir('Mucho gusto.', 'Un placer.', 'Encantado de conocerte.'))

while True:
    texto = input('Tú: ').lower().strip()

    if tiene(texto, 'salir', 'adiós', 'adios', 'chao', 'bye'):
        print('Agente:', elegir('Hasta luego', 'Nos vemos', 'Cuídate mucho')
              + f', {nombre}.')
        break

    elif tiene(texto, 'hora'):
        h = datetime.now().strftime('%H:%M')
        print('Agente:', elegir(f'Son las {h}.', f'Ahorita son las {h}.'))

    elif tiene(texto, 'fecha') or 'qué día' in texto or 'que dia' in texto:
        print('Agente: Hoy es', datetime.now().strftime('%d/%m/%Y'))

    elif (tiene(texto, 'calcula', 'cuánto es', 'cuanto es', 'suma',
                'resta', 'multiplica', 'divide')
          or re.search(r'\d\s*[+\-*/x]\s*\d', texto)):
        resultado = calcular(texto)
        if not resultado:
            op = input('Agente: Claro, ¿qué operación? (ejemplo: 5 + 3)\nTú: ')
            resultado = calcular(op)
        if resultado:
            print(f'Agente: Da {resultado}.')
        else:
            print('Agente: Mmm, no pude entender esa operación.')

    elif tiene(texto, 'tu nombre', 'cómo te llamas', 'como te llamas',
               'quién eres', 'quien eres'):
        print('Agente: Soy un agente inteligente hecho en Python.')

    elif tiene(texto, 'mi nombre', 'cómo me llamo', 'como me llamo'):
        print(f'Agente: Te llamas {nombre}.')

    elif tiene(texto, 'hola', 'buenas', 'buenos días', 'saludo',
               'salúdame', 'saludame', 'qué onda', 'que onda'):
        print('Agente:', elegir(f'¡Hola {nombre}!',
                                f'¡Qué onda, {nombre}!',
                                f'¡Buenas, {nombre}!'))

    elif tiene(texto, 'cómo estás', 'como estas', 'cómo andas',
               'como andas'):
        print('Agente:', elegir('Muy bien, gracias. ¿Y tú?',
                                'Todo tranquilo por aquí. ¿Y tú cómo vas?'))

    elif tiene(texto, 'bien', 'excelente', 'genial', 'contento'):
        print('Agente:', elegir('¡Qué bueno! Me da gusto.',
                                'Me alegra escuchar eso.'))

    elif tiene(texto, 'mal', 'cansado', 'triste', 'estresado'):
        print('Agente:', elegir('Ánimo, ya pasará. ¿Quieres platicar?',
                                'Lamento escucharlo. Aquí estoy.'))

    elif tiene(texto, 'gracias'):
        print('Agente:', elegir('¡De nada!', 'Para eso estoy.',
                                f'Con gusto, {nombre}.'))

    elif tiene(texto, 'chiste'):
        print('Agente: ¿Qué le dice un bit a otro? Nos vemos en el bus.')

    elif tiene(texto, 'ia') or 'inteligencia artificial' in texto:
        print('Agente: La Inteligencia Artificial permite que las '
              'máquinas aprendan y tomen decisiones.')

    else:
        print('Agente:', elegir('Mmm, no estoy seguro de entender. '
                                '¿Me lo dices de otra forma?',
                                'Eso no me lo sé todavía. '
                                '¿Puedes explicarme mejor?'))