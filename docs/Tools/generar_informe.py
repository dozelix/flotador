#!/usr/bin/env python3
"""Genera el informe de la Unidad 4 (TI 3042) sobre la plantilla institucional.

Uso (desde la raíz del repositorio):
    python3 docs/Tools/generar_informe.py

Requiere python-docx (instalado en el entorno del sistema).
"""

from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.style import WD_STYLE_TYPE
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

ROOT = Path(__file__).resolve().parents[2]
PLANTILLA = str(ROOT / "docs/Plantillas/TI3042_U4_Plantilla_Informe.docx")
SALIDA = str(ROOT / "docs/informe/TI3042_U4_Informe_Flotador.docx")
ESQUEMA = str(ROOT / "docs/assets/esquema-conexion.png")
CAPTURA = str(ROOT / "docs/assets/aistudio/screenshot_1_5ce739c3.png")

doc = Document(PLANTILLA)

# ---------------------------------------------------------------- estilos base
normal = doc.styles["Normal"]
normal.font.name = "Arial"
normal.font.size = Pt(11)
normal.paragraph_format.space_after = Pt(6)
normal.paragraph_format.line_spacing = 1.0
normal.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY

for nombre, tamano, nivel in (("Heading 1", 14, "0"), ("Heading 2", 12, "1")):
    try:
        estilo = doc.styles[nombre]
    except KeyError:
        estilo = doc.styles.add_style(nombre, WD_STYLE_TYPE.PARAGRAPH)
        estilo.base_style = doc.styles["Normal"]
    estilo.font.name = "Arial"
    estilo.font.size = Pt(tamano)
    estilo.font.bold = True
    estilo.font.color.rgb = RGBColor(0, 0, 0)
    estilo.paragraph_format.space_before = Pt(14)
    estilo.paragraph_format.space_after = Pt(6)
    estilo.paragraph_format.keep_with_next = True
    estilo.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.LEFT
    # Nivel de esquema para que el campo TOC lo reconozca.
    ppr = estilo.element.get_or_add_pPr()
    for previo in ppr.findall(qn("w:outlineLvl")):
        ppr.remove(previo)
    outline = OxmlElement("w:outlineLvl")
    outline.set(qn("w:val"), nivel)
    ppr.append(outline)

# Limpiar el cuerpo conservando la configuración de página y los estilos.
cuerpo = doc.element.body
for hijo in list(cuerpo):
    if hijo.tag == qn("w:sectPr"):
        continue
    cuerpo.remove(hijo)

# ---------------------------------------------------------------- utilidades


def H1(texto):
    doc.add_paragraph(texto, style="Heading 1")


def H2(texto):
    doc.add_paragraph(texto, style="Heading 2")


def P(texto, **kw):
    par = doc.add_paragraph(texto)
    if kw.get("centrado"):
        par.alignment = WD_ALIGN_PARAGRAPH.CENTER
    if kw.get("sangria"):
        par.paragraph_format.first_line_indent = Cm(0.5)
    return par


def B(items):
    for item in items:
        par = doc.add_paragraph(f"• {item}")
        par.paragraph_format.left_indent = Cm(0.8)
        par.paragraph_format.first_line_indent = Cm(-0.4)
        par.paragraph_format.space_after = Pt(3)


def VINETA_NUM(items):
    for i, item in enumerate(items, 1):
        par = doc.add_paragraph(f"{i}. {item}")
        par.paragraph_format.left_indent = Cm(0.6)
        par.paragraph_format.space_after = Pt(3)


def _bordes(tabla):
    tbl_pr = tabla._tbl.tblPr
    for previo in tbl_pr.findall(qn("w:tblBorders")):
        tbl_pr.remove(previo)
    bordes = OxmlElement("w:tblBorders")
    for lado in ("top", "left", "bottom", "right", "insideH", "insideV"):
        borde = OxmlElement(f"w:{lado}")
        borde.set(qn("w:val"), "single")
        borde.set(qn("w:sz"), "4")
        borde.set(qn("w:space"), "0")
        borde.set(qn("w:color"), "808080")
        bordes.append(borde)
    tbl_pr.append(bordes)


def T(encabezados, filas, anchos=None, tamano=9, titulo=None):
    if titulo:
        par = doc.add_paragraph()
        par.alignment = WD_ALIGN_PARAGRAPH.LEFT
        par.paragraph_format.keep_with_next = True
        par.paragraph_format.space_before = Pt(8)
        par.paragraph_format.space_after = Pt(2)
        etiqueta, _, resto = titulo.partition(". ")
        run = par.add_run(etiqueta + ". ")
        run.bold = True
        run.font.size = Pt(10)
        run = par.add_run(resto)
        run.italic = True
        run.font.size = Pt(10)
    tabla = doc.add_table(rows=1, cols=len(encabezados))
    _bordes(tabla)
    tabla.alignment = WD_TABLE_ALIGNMENT.CENTER
    encabezado = tabla.rows[0].cells
    tr_pr = tabla.rows[0]._tr.get_or_add_trPr()
    repetir = OxmlElement("w:tblHeader")
    repetir.set(qn("w:val"), "true")
    tr_pr.append(repetir)
    for i, texto in enumerate(encabezados):
        encabezado[i].text = ""
        par = encabezado[i].paragraphs[0]
        run = par.add_run(texto)
        run.bold = True
        run.font.size = Pt(tamano)
    for fila in filas:
        celdas = tabla.add_row().cells
        for i, valor in enumerate(fila):
            celdas[i].text = ""
            par = celdas[i].paragraphs[0]
            run = par.add_run(str(valor))
            run.font.size = Pt(tamano)
    if anchos:
        total = sum(anchos)
        factor = 16.4 / total if total > 16.4 else 1.0
        anchos = [ancho * factor for ancho in anchos]
        layout = OxmlElement("w:tblLayout")
        layout.set(qn("w:type"), "fixed")
        tabla._tbl.tblPr.append(layout)
        for fila in tabla.rows:
            for i, ancho in enumerate(anchos):
                fila.cells[i].width = Cm(ancho)
    doc.add_paragraph().paragraph_format.space_after = Pt(0)
    return tabla


def IMG(ruta, ancho_cm, pie):
    doc.add_picture(ruta, width=Cm(ancho_cm))
    doc.paragraphs[-1].alignment = WD_ALIGN_PARAGRAPH.CENTER
    par = doc.add_paragraph(pie)
    par.alignment = WD_ALIGN_PARAGRAPH.CENTER
    for run in par.runs:
        run.italic = True
        run.font.size = Pt(9)


def SALTO():
    doc.add_paragraph().add_run().add_break(WD_BREAK.PAGE)


def campo(par, instruccion):
    run = par.add_run()
    inicio = OxmlElement("w:fldChar")
    inicio.set(qn("w:fldCharType"), "begin")
    instr = OxmlElement("w:instrText")
    instr.set(qn("xml:space"), "preserve")
    instr.text = instruccion
    separador = OxmlElement("w:fldChar")
    separador.set(qn("w:fldCharType"), "separate")
    texto = OxmlElement("w:t")
    texto.text = "Actualice en Word (clic derecho → Actualizar campo)."
    fin = OxmlElement("w:fldChar")
    fin.set(qn("w:fldCharType"), "end")
    for elemento in (inicio, instr, separador, texto, fin):
        run._r.append(elemento)


# Pie de página con numeración.
pie = doc.sections[0].footer.paragraphs[0]
pie.alignment = WD_ALIGN_PARAGRAPH.CENTER
campo(pie, "PAGE")

# ---------------------------------------------------------------- portada
for _ in range(6):
    doc.add_paragraph()
P("INACAP", centrado=True).runs[0].font.size = Pt(16)
P("TI 3042 — Taller de Aplicaciones Móviles e IoT", centrado=True).runs[0].bold = True
for _ in range(3):
    doc.add_paragraph()
par = P("Informe de Análisis de Factibilidad Implementativa", centrado=True)
par.runs[0].font.size = Pt(20)
par.runs[0].bold = True
P("Nodo IoT de monitoreo de nivel de estanque con doble flotador magnético, ESP32 y aplicación Android", centrado=True)
for _ in range(4):
    doc.add_paragraph()
P("Autor: Samuel Y. Mendoza", centrado=True)
P("Sección: TI 3042", centrado=True)
P("Unidad 4 — Evaluación Sumativa", centrado=True)
P("Diciembre de 2026", centrado=True)
SALTO()

# ---------------------------------------------------------------- contenido
H1("Contenido")
par = doc.add_paragraph()
campo(par, 'TOC \\o "1-2" \\h \\z \\u')
SALTO()

# ---------------------------------------------------------------- introducción
H1("I. Introducción")
P(
    "El presente informe documenta el análisis de factibilidad implementativa del sistema "
    "«Flotador», un nodo de monitoreo de nivel de estanque construido sobre un microcontrolador "
    "ESP32 y supervisado mediante una aplicación móvil Android. El problema que motiva el "
    "desarrollo es concreto: un estanque de agua que se llena mediante una bomba o una fuente "
    "de alimentación manual puede quedar en seco, con el consiguiente daño para la bomba, o "
    "rebalsar sin aviso oportuno cuando nadie supervisa el nivel. La solución propuesta entrega "
    "telemetría periódica del nivel, clasificado en cuatro estados discretos (LLENO, MEDIO, SECO y "
    "FALLA), y habilita comandos remotos de configuración y de prueba sobre el actuador disponible, "
    "sin depender de internet ni de servicios en la nube para operar."
)
P(
    "El desarrollo se organiza en cuatro capítulos temáticos. El primero describe la selección del "
    "microcontrolador y la integración de sensores y actuadores, incluyendo la lógica de "
    "lectura de los dos flotadores magnéticos, el esquema de conexión y las pruebas de "
    "validación ejecutadas. El segundo aborda el empleo de antenas inalámbricas: la elección de "
    "Wi-Fi frente a Bluetooth, la integración de la pila de red con el microcontrolador, la "
    "programación del punto de acceso y del servidor TCP, y los controles de seguridad "
    "aplicados a la comunicación. El tercero examina la aplicación móvil, sus requisitos, su "
    "diseño, la integración con el hardware, las pruebas y su escalabilidad. El cuarto analiza "
    "entornos posibles de implementación y evalúa la factibilidad técnica y económica, el "
    "alineamiento con estándares de tecnología operacional (OT), las restricciones y las "
    "recomendaciones de mejora. Las conclusiones cierran el informe y las referencias "
    "bibliográficas se presentan en formato APA, con sangría francesa e interlineado sencillo."
)
P(
    "La metodología de trabajo combinó el desarrollo guiado por pruebas en la aplicación Android, "
    "la revisión del prototipo contra los criterios de la rúbrica de la Unidad 4 y una auditoría "
    "técnica del código fuente frente a lo que declara la documentación del repositorio. Esa "
    "auditoría permitió detectar y corregir divergencias antes de la entrega: se eliminó la "
    "aceptación de tramas sin firma, se validó el rango del intervalo de telemetría, se corrigió "
    "la clave de deduplicación de lecturas para que un reinicio del ESP32 no provoque pérdida de "
    "datos, se completó el descarte de tramas sobresalientes en el firmware y se ajustaron las "
    "cifras de consumo energético a los valores de datasheet. El informe refleja el estado "
    "corregido del prototipo y no las versiones previas a esas correcciones."
)

# ---------------------------------------------------------------- objetivos
H1("II. Objetivos")
H2("Objetivo general")
P(
    "Analizar la factibilidad implementativa de una solución IoT de monitoreo de nivel de "
    "estanque, integrando microcontrolador, sensores, actuador, antena inalámbrica y aplicación "
    "móvil, de acuerdo con los estándares de la industria y los requerimientos de la asignatura "
    "TI 3042."
)
H2("Objetivos específicos")
VINETA_NUM([
    "Justificar la selección del microcontrolador ESP32 a partir de los requisitos de radio, "
    "memoria, almacenamiento no volátil y capacidad de proceso del prototipo.",
    "Documentar la integración de dos flotadores magnéticos y del LED integrado, incluyendo el "
    "esquema de conexión, la lógica combinada de sensores y las pruebas de validación.",
    "Fundamentar el empleo de Wi-Fi en modo punto de acceso y describir la configuración del "
    "servidor TCP, el protocolo de tramas JSON y los controles de seguridad de la comunicación.",
    "Especificar los requisitos, el diseño, la integración con el hardware, las pruebas y la "
    "escalabilidad de la aplicación móvil Android.",
    "Analizar al menos tres entornos posibles de implementación y evaluar su factibilidad técnica "
    "y económica, el cumplimiento de estándares OT y el impacto de las restricciones.",
    "Formular recomendaciones de mejora para la implementación del prototipo en cada entorno."
])

# ---------------------------------------------------------------- III.1
H1("III. Uso de microcontrolador, integrando sensores y actuadores")
H2("1. Selección del microcontrolador")
P(
    "El prototipo requiere un microcontrolador con radio inalámbrica integrada, capacidad para "
    "mantener un punto de acceso Wi-Fi y un servidor TCP en paralelo con el bucle de control, "
    "almacenamiento no volátil para parámetros de configuración, memoria de programa suficiente "
    "para una pila de red y un esquema de autenticación criptográfica, y un costo compatible con "
    "un proyecto académico. La Tabla 1 compara las alternativas evaluadas."
)
T(
    ["Plataforma", "Radio", "Memoria", "Almacenamiento", "Limitación para el proyecto"],
    [
        ["Arduino Uno R3 (ATmega328P)", "No integrada", "2 KB SRAM / 32 KB Flash", "1 KB EEPROM",
         "Requiere módulo Wi-Fi externo y no soporta servidor TCP competitivo."],
        ["ESP8266 NodeMCU", "Wi-Fi 802.11 b/g/n", "80 KB RAM / 4 MB Flash", "SPIFFS / EEPROM emulada",
         "Un solo núcleo y menos GPIO; menor margen para la pila de red y el firmware modular."],
        ["Raspberry Pi Pico W", "Wi-Fi 802.11n (CYW43439)", "264 KB SRAM / 2 MB Flash", "Flash externa",
         "Mayor costo y consumo; sin almacenamiento de configuración equivalente a NVS."],
        ["ESP32 DevKit V1 (ESP-WROOM-32)", "Wi-Fi 802.11 b/g/n 2,4 GHz + Bluetooth 4.2", "520 KB SRAM / 4 MB Flash",
         "LittleFS + NVS (Preferences)", "Seleccionada: cumple todos los requisitos sin componentes externos."],
    ],
    anchos=[3.6, 3.2, 3.4, 3.2, 4.0],
    titulo="Tabla 1. Comparación de plataformas evaluadas para el nodo.",
)
P(
    "El ESP32 DevKit V1, basado en el módulo ESP-WROOM-32, integra un procesador Xtensa LX6 de doble "
    "núcleo a 240 MHz, 520 KB de SRAM y 4 MB de memoria flash SPI. Incorpora además aceleradores de "
    "hardware para SHA-2, AES y generación de números aleatorios, característica que resulta "
    "directamente aprovechable para firmar tramas con HMAC-SHA256 sin degradar el ciclo de control. "
    "La placa expone alimentación regulada de 5 V a 3,3 V, un puente USB-serie CP2102 para "
    "programación y monitor serie, y un LED integrado en GPIO 2 que se utiliza como actuador de "
    "diagnóstico. El consumo estimado en modo punto de acceso se detalla en el capítulo IV."
)
P(
    "La decisión se fundamenta en cuatro parámetros técnicos verificables. Primero, la radio "
    "integrada elimina el módulo externo y su cableado, reduce puntos de falla y permite generar un "
    "punto de acceso propio, requisito para operar sin infraestructura de red. Segundo, la memoria "
    "disponible permite mantener simultáneamente la pila Wi-Fi, el servidor TCP, el cliente de "
    "almacenamiento LittleFS y las estructuras del protocolo, con un uso de flash del 72,2 % y de "
    "RAM del 14,4 % medido en la compilación de referencia. Tercero, la memoria NVS permite "
    "persistir el intervalo de telemetría y el modo del LED entre reinicios, comportamiento que se "
    "verifica en el arranque del firmware. Cuarto, el costo de la placa y la disponibilidad de "
    "herramientas gratuitas (PlatformIO, Arduino Core, Android Studio) lo hacen viable para un "
    "prototipo académico reproducible."
)
H2("2. Integración de sensores")
P(
    "El sistema emplea dos flotadores magnéticos de rosca de 10 mm con interruptor reed "
    "normalmente abierto de dos hilos. Cada flotador es un sensor discreto: su contacto se cierra "
    "o se abre según la posición del flotador sobre el eje, de modo que el conjunto entrega dos "
    "umbrales físicos de nivel en lugar de una medición continua. Esta elección responde a los "
    "requisitos del problema: se necesita detectar el nivel máximo, el nivel mínimo y la "
    "inconsistencia entre ambos, no una curva de altura, y un sensor discreto es más simple, más "
    "barato y más robusto frente a espuma, suciedad o variaciones de conductividad del agua que un "
    "sensor analógico de presión o ultrasónico."
)
P(
    "El flotador superior se conecta entre GPIO 4 y GND, y el inferior entre GPIO 5 y GND. Ambos "
    "pines se configuran como entrada con resistencia pull-up interna de aproximadamente 45 kΩ "
    "hacia 3,3 V, por lo que no se requieren resistencias externas. La lectura del flotador "
    "superior es invertida respecto de la convención habitual: cuando el flotador está en la "
    "posición alta, el contacto se abre y el pin lee HIGH, lo que se interpreta como agua presente "
    "en el tope máximo; cuando el flotador desciende, el contacto se cierra a GND y el pin lee LOW, "
    "interpretado como ausencia de agua en ese umbral. El flotador inferior opera en forma directa: "
    "con agua en el nivel mínimo el contacto cierra a GND y el pin lee LOW. La Tabla 2 resume la "
    "lógica combinada que el firmware evalúa en cada ciclo."
)
T(
    ["Flotador superior (GPIO 4)", "Flotador inferior (GPIO 5)", "Estado", "Interpretación operativa"],
    [
        ["HIGH (abierto, agua en tope)", "LOW (cerrado, agua en mínimo)", "LLENO", "Nivel máximo alcanzado."],
        ["LOW (sin agua en tope)", "LOW (agua en mínimo)", "MEDIO", "Nivel operativo entre ambos umbrales."],
        ["LOW (sin agua en tope)", "HIGH (sin agua en mínimo)", "SECO", "Bajo el nivel mínimo: alerta y notificación."],
        ["HIGH (agua en tope)", "HIGH (sin agua en mínimo)", "FALLA", "Combinación físicamente imposible: revisar cableado o mecánica."],
    ],
    anchos=[4.4, 4.4, 2.4, 6.2],
    titulo="Tabla 2. Lógica combinada de los flotadores y estado resultante.",
)
P(
    "La combinación imposible se utiliza como diagnóstico en lugar de descartarse. Si el flotador "
    "superior indica agua y el inferior no, la lógica concluye que uno de los dos sensores está "
    "trabado, desconectado o invertido, y reporta FALLA. Este comportamiento agrega valor al "
    "sistema porque convierte una inconsistencia mecánica en una señal observable por el operador, "
    "en lugar de producir una lectura silenciosamente errónea. El firmware lee ambos pines en cada "
    "iteración del bucle, sin interrupciones ni antirrebote por software: los flotadores cambian de "
    "estado en escalas de segundos y el rebote mecánico del reed es del orden de milisegundos, por "
    "lo que las lecturas repetidas convergen de inmediato al estado estable y la clasificación "
    "resultante es consistente."
)
H2("3. Integración de actuadores")
P(
    "El único actuador del prototipo es el LED integrado de la placa en GPIO 2, con resistencia "
    "limitadora de aproximadamente 1 kΩ. No se incorpora bomba, relé ni contacto de potencia: el "
    "alcance del proyecto es la supervisión y la advertencia local, no el control de la "
    "alimentación del estanque. El LED cumple tres funciones: indicar el estado de energía y "
    "arranque, señalar localmente una condición de alarma y confirmar visualmente que un comando "
    "remoto fue aplicado."
)
P(
    "El firmware admite tres modos persistidos en NVS. En modo ON el LED permanece encendido; en "
    "modo OFF permanece apagado; en modo AUTO, que es el valor por defecto, el LED se enciende "
    "fijo cuando el nivel es SECO o FALLA, parpadea con período de 1,2 segundos cuando no existe "
    "conexión TCP con la aplicación y permanece apagado cuando el nivel es normal y el enlace está "
    "activo. Esta última regla permite distinguir a simple vista entre «todo normal», «alarma de "
    "nivel» y «sin enlace con el teléfono», sin necesidad de abrir la aplicación. El estado del "
    "actuador es, además, parte de la telemetría: cada trama informa el modo vigente, de modo que "
    "la aplicación puede reflejar en pantalla lo que el nodo realmente aplicó y no lo que el "
    "usuario cree haber configurado."
)
H2("4. Esquema de conexión")
P(
    "El esquema de la Figura 1 muestra el cableado completo. Los dos flotadores comparten el riel "
    "de 3,3 V y la referencia de GND de la placa; cada uno lleva su señal al GPIO correspondiente. "
    "El LED es interno a la placa y no requiere cableado adicional. La alimentación se toma del "
    "puerto micro-USB con una fuente regulada de 5 V y al menos 1 A, que alimenta el regulador "
    "lineal de la placa y el puente USB-serie."
)
IMG(ESQUEMA, 15.5, "Figura 1. Esquema de conexión entre el ESP32 DevKit V1 y los dos flotadores magnéticos.")
P(
    "El conexionado respeta tres criterios de buenas prácticas. Primero, todos los sensores "
    "comparten la misma referencia de tierra que el microcontrolador, condición indispensable para "
    "que las lecturas digitales sean válidas. Segundo, no se alimenta ningún sensor desde los pines "
    "de GPIO: los flotadores son contactos secos que solo cierran a GND, y la corriente que circula "
    "por ellos queda limitada por la resistencia pull-up interna, del orden de 0,07 mA por pin "
    "cuando el contacto está cerrado. Tercero, los cables de señal se mantienen cortos y separados "
    "del cable de alimentación para reducir acoplamiento de ruido, precaución relevante porque el "
    "nodo opera junto a una bomba y a una toma de energía domiciliaria."
)
H2("5. Pruebas y validación")
P(
    "La validación del hardware combina inspección, pruebas funcionales y pruebas de recuperación. "
    "La Tabla 3 resume la matriz ejecutada con el prototipo físico y con el firmware compilado en "
    "PlatformIO para la placa esp32doit-devkit-v1."
)
T(
    ["Prueba", "Procedimiento", "Resultado esperado", "Resultado"],
    [
        ["Continuidad y polaridad", "Medir continuidad de cada flotador en sus dos posiciones y verificar que la señal llegue al GPIO correcto.",
         "Contacto cerrado en una posición y abierto en la otra, sin cortocircuitos.", "Conforme."],
        ["Lógica de estados", "Accionar manualmente los flotadores en las cuatro combinaciones posibles.",
         "LLENO, MEDIO, SECO y FALLA según la Tabla 2.", "Conforme en las cuatro combinaciones."],
        ["Actuador", "Enviar SET_LED con AUTO, ON y OFF; observar el LED en cada modo.",
         "ACK con el modo aplicado y cambio visible del LED.", "Conforme."],
        ["Persistencia de configuración", "Cambiar intervalo y modo de LED, reiniciar el ESP32 y observar el arranque.",
         "El nodo restaura intervalo y modo desde NVS.", "Conforme."],
        ["Pérdida y recuperación de enlace", "Desconectar el USB y volver a energizar; alejar el teléfono del AP.",
         "La aplicación muestra SIN_SENAL y se reconecta sin reiniciarse; el nodo vuelve a escuchar.", "Conforme."],
        ["Descarte de tramas corruptas", "Enviar tramas truncadas, con firma inválida y de más de 512 bytes.",
         "Ninguna trama se ejecuta y el enlace continúa operativo.", "Conforme."],
        ["Compilación del firmware", "Ejecutar pio run con las advertencias -Wall -Wextra habilitadas.",
         "Compilación sin errores ni advertencias.", "SUCCESS; flash 72,2 %, RAM 14,4 %."],
    ],
    anchos=[3.4, 5.6, 4.6, 3.8],
    titulo="Tabla 3. Matriz de pruebas de hardware y firmware.",
)
P(
    "El descarte de tramas corruptas se verificó además en el código: el firmware exige llaves de "
    "apertura y cierre, campos obligatorios y firma HMAC válida antes de interpretar un comando, y "
    "cuando una línea excede 512 bytes la descarta completa hasta el siguiente salto de línea, sin "
    "evaluar el resto como si fuera una trama nueva. La prueba de compilación se ejecutó sobre el "
    "código final del informe y confirma que los cambios del firmware no introducen advertencias "
    "con las banderas de compilación configuradas en el proyecto."
)

# ---------------------------------------------------------------- III.2
H1("IV. Empleo de antenas inalámbricas")
H2("1. Selección de antenas")
P(
    "El nodo utiliza la antena integrada del módulo ESP-WROOM-32 en la banda de 2,4 GHz, con la "
    "radio configurada en modo punto de acceso (SoftAP) bajo el estándar IEEE 802.11 b/g/n. La "
    "elección de Wi-Fi frente a Bluetooth responde a cuatro requisitos del sistema. Primero, el "
    "enlace debe transportar telemetría cada segundo y recibir comandos con acuse; un socket TCP "
    "permite un flujo bidireccional continuo y ordenado, mientras que un perfil GATT de Bluetooth "
    "de bajo consumo obliga a modelar cada intercambio como una operación de lectura o escritura "
    "sobre características, con más estado y más código en ambos extremos. Segundo, el alcance "
    "requerido —decenas de metros entre el estanque y la vivienda— excede el de Bluetooth clásico "
    "en condiciones reales y se ajusta mejor al de Wi-Fi en espacio abierto. Tercero, la aplicación "
    "Android puede usar la API estándar de sockets y ligar la conexión a la red Wi-Fi del nodo con "
    "su propia fábrica de sockets, lo que evita que el tráfico se desvíe por datos móviles cuando "
    "el punto de acceso no tiene internet. Cuarto, el modo punto de acceso elimina la dependencia "
    "de un router y de credenciales de red del cliente: el nodo crea su propia red y el teléfono se "
    "asocia a ella para operar."
)
P(
    "Bluetooth se evaluó como alternativa y se descartó para la versión entregada. La variante "
    "clásica ofrece un perfil de puerto serie que simplifica el transporte, pero su alcance y su "
    "soporte en Android son menos predecibles entre fabricantes. La variante de bajo consumo "
    "reduce el consumo, pero impone un modelo de intercambio menos natural para telemetría "
    "periódica y comandos con acuse, y obliga a fragmentar los mensajes en función del tamaño "
    "negociado de la unidad de datos. Wi-Fi, en cambio, ofrece un flujo de bytes continuo sobre el "
    "que el protocolo JSON de una línea se implementa sin fragmentación adicional."
)
H2("2. Integración con el microcontrolador")
P(
    "La antena forma parte del módulo certificado ESP-WROOM-32 y no requiere conexión externa. La "
    "integración con el microcontrolador se resuelve en la pila de red del core de Arduino para "
    "ESP32, que administra la radio, la asociación de estaciones, la pila TCP/IP y el servidor de "
    "sockets. El firmware reserva la radio en modo punto de acceso desde el arranque y no la "
    "conmuta; esta decisión mantiene estable la dirección del nodo y evita reconexiones cada vez "
    "que se energiza. La configuración se toma de un archivo de credenciales excluido del "
    "repositorio, de modo que el nombre de la red y la clave no quedan versionados."
)
P(
    "El arranque sigue una secuencia definida: se inicializan los pines y el almacenamiento, se "
    "valida que las credenciales cumplan los mínimos de seguridad, se restauran los parámetros "
    "desde NVS, se inicializa el sistema de archivos LittleFS, se levanta el punto de acceso y se "
    "publica el servidor TCP en el puerto 44820. Si la validación de credenciales falla, el "
    "firmware no levanta la red: queda en un estado bloqueado en el que solo parpadea el LED, "
    "evitando exponer un nodo con claves débiles o de fábrica."
)
H2("3. Configuración y programación")
P(
    "El punto de acceso se configura mediante la función de la pila de red que recibe el nombre de "
    "la red, la clave y el canal, con un máximo de cuatro estaciones asociadas. Sobre esa red se "
    "crea un servidor TCP en el puerto 44820 que acepta una conexión a la vez y descarta la "
    "anterior si llega una nueva. El bucle principal no bloquea la espera de datos: consulta si el "
    "servidor tiene un cliente pendiente, acepta la conexión, y en cada iteración lee únicamente "
    "los bytes disponibles, acumulándolos hasta encontrar un salto de línea. De este modo la "
    "telemetría periódica y la lectura de sensores continúan aun cuando no haya cliente conectado."
)
P(
    "El protocolo define tramas JSON de una sola línea, delimitadas por llaves y terminadas en "
    "salto de línea, con un máximo de 512 bytes por línea. Cada trama incluye un campo type que "
    "identifica su función y una firma HMAC-SHA256 en hexadecimal calculada sobre una cadena "
    "canónica de campos separados por barras verticales. La Tabla 4 resume los comandos disponibles "
    "y sus respuestas."
)
T(
    ["Comando", "Parámetro", "Rango válido", "Respuesta"],
    [
        ["SET_LED", "value: AUTO | ON | OFF", "Tres valores admitidos", "ACK con LED=<modo> o ERR INVALID_VALUE"],
        ["SET_INTERVAL", "value: entero en milisegundos", "1000 a 60000", "ACK con INTERVAL_MS=<n> o ERR OUT_OF_RANGE"],
        ["PING", "value: texto libre", "No aplica", "ACK con PONG"],
        ["Comando no definido", "—", "—", "ERR UNKNOWN_CMD, sin accionar pines"],
        ["Trama sin borde, sin campos o sin firma válida", "—", "—", "Se descarta; no se ejecuta ni se acciona ningún pin"],
    ],
    anchos=[3.8, 4.6, 3.6, 5.4],
    titulo="Tabla 4. Comandos del protocolo y respuestas esperadas.",
)
P(
    "La telemetría utiliza una trama propia con los campos seq, nivel, arriba, abajo, led, "
    "intervalMs, buffered y uptimeMs, más la firma. El campo buffered distingue una lectura en vivo "
    "de una lectura recuperada desde la memoria flash del nodo después de una desconexión, de modo "
    "que la aplicación puede informar al usuario que el dato es histórico y no actual. La "
    "secuencia seq permite ordenar y detectar duplicados, y uptimeMs entrega el tiempo de actividad "
    "del nodo para diagnóstico. La Tabla 5 resume el formato."
)
T(
    ["Campo", "Tipo", "Contenido"],
    [
        ["type", "texto", "TELEMETRY, ACK o ERR."],
        ["seq", "entero", "Secuencia incremental de tramas emitidas por el nodo."],
        ["nivel", "texto", "LLENO, MEDIO, SECO o FALLA."],
        ["arriba / abajo", "booleano", "Estado lógico de cada flotador."],
        ["led / intervalMs", "texto / entero", "Modo del actuador y período vigente, en milisegundos."],
        ["buffered", "booleano", "Verdadero si la lectura proviene de la cola en flash."],
        ["uptimeMs", "entero", "Tiempo de actividad del nodo al emitir la trama."],
        ["hmac", "texto", "Firma HMAC-SHA256 en hexadecimal sobre la cadena canónica."],
    ],
    anchos=[3.6, 3.0, 10.8],
    titulo="Tabla 5. Campos de la trama de telemetría.",
)
P(
    "La aplicación móvil implementa el mismo protocolo en sentido inverso. La firma de comandos se "
    "calcula sobre la cadena canónica con el mismo secreto compartido, y la recepción valida "
    "primero el borde de la trama, luego el tamaño máximo, después el tipo de cada campo, la "
    "coherencia entre los flotadores y el nivel declarado, y finalmente la firma. Una trama que "
    "falla cualquiera de esas verificaciones se rechaza y se contabiliza como trama inválida, sin "
    "actualizar el estado mostrado al usuario."
)
H2("4. Consumo energético y autonomía")
P(
    "El nodo se alimenta de una fuente USB regulada de 5 V conectada a la red domiciliaria; no "
    "utiliza batería ni banco de energía. La Tabla 6 desglosa la corriente estimada por componente "
    "a partir de los valores típicos de datasheet, ponderada por el porcentaje de tiempo que cada "
    "consumo permanece activo."
)
T(
    ["Componente", "Estado", "Corriente (mA)", "% del tiempo", "Promedio (mA)"],
    [
        ["ESP32-WROOM-32", "Wi-Fi SoftAP activo y escucha TCP (recepción y balizas)", "95,00", "98 %", "93,10"],
        ["ESP32-WROOM-32", "Ráfaga Wi-Fi de transmisión (telemetría y ACK)", "200,00", "2 %", "4,00"],
        ["2 flotadores reed (GPIO 4 y 5)", "Cerrados a GND con pull-up interna de ~45 kΩ", "0,15", "100 %", "0,15"],
        ["LED integrado (GPIO 2, R 1 kΩ)", "Encendido en modo ON o alarma SECO/FALLA", "2,00", "10 %", "0,20"],
        ["Regulador LDO y CP2102", "Conversión 5 V a 3,3 V y puente USB-serie", "25,00", "100 %", "25,00"],
        ["Total", "", "", "", "122,45"],
    ],
    anchos=[4.4, 5.6, 2.4, 2.0, 2.0],
    titulo="Tabla 6. Estimación de consumo del nodo por componente.",
)
P(
    "La suma de los promedios entrega 122,45 mA, equivalente a 0,61 W sobre 5 V y a un consumo "
    "mensual de 0,44 kWh con operación continua. Como referencia teórica, una batería LiPo de "
    "3000 mAh con un 80 % de descarga útil sostendría 19,6 horas de escucha continua; esa cifra no "
    "aplica al prototipo porque la alimentación es fija. Las corrientes son estimaciones de "
    "datasheet y no mediciones con instrumento, condición que se declara para no sobrestimar la "
    "precisión del cálculo."
)
P(
    "Las decisiones de diseño también reducen el consumo: el intervalo por defecto es de 1000 ms y "
    "puede ajustarse hasta 60000 ms según la criticidad del estanque; la aplicación reintenta la "
    "conexión con espera creciente de 1 a 30 segundos en lugar de sondear sin pausa; las escrituras "
    "en flash se espacian al menos 30 segundos salvo cambio de nivel; y se descartó el modo de "
    "sueño profundo porque apagaría la pila Wi-Fi e impediría recibir comandos inmediatos y detectar "
    "en tiempo real la transición a SECO o FALLA."
)
H2("5. Consideraciones de seguridad")
P(
    "La comunicación aplica controles en tres capas. En la capa de enlace, el punto de acceso usa "
    "WPA2-PSK con una clave de al menos ocho caracteres, sin claves por defecto, y limita las "
    "estaciones simultáneas. En la capa de aplicación, cada trama se autentica con HMAC-SHA256 "
    "según el esquema del RFC 2104, con comparación en tiempo constante para no filtrar información "
    "por el tiempo de respuesta, y con un secreto compartido de al menos doce caracteres que ambas "
    "partes validan como fuerte antes de operar. En la capa de almacenamiento del teléfono, el "
    "secreto y la configuración de red se cifran con AES-256-GCM usando una clave alojada en el "
    "Android Keystore, de modo que no quedan en texto plano en las preferencias de la aplicación."
)
P(
    "El repositorio no contiene credenciales. El firmware exige un archivo de secretos que está "
    "excluido por Git y cuya ausencia provoca un error de compilación explícito; el ejemplo "
    "publicado contiene marcadores no operativos. La aplicación no incluye claves quemadas: el "
    "usuario ingresa el secreto compartido y este se almacena cifrado. En Firestore, las reglas "
    "niegan por defecto cualquier ruta no declarada y permiten leer y escribir solo al usuario "
    "autenticado cuyo identificador coincide con el del documento, con validación de tipos y "
    "tamaños de campo. Estas reglas se prueban con una suite automatizada que verifica que un "
    "usuario no pueda leer ni escribir documentos de otro."
)
P(
    "Queda una limitación declarada: el canal TCP no utiliza TLS mutuo, porque emitir y confiar "
    "certificados en un nodo sin infraestructura de clave pública agrega complejidad que excede el "
    "alcance del prototipo. El riesgo se mitiga con la red WPA2 y con la firma por trama, que "
    "impide inyectar o alterar comandos sin el secreto compartido, y se deja como mejora futura la "
    "incorporación de cifrado de capa de aplicación, por ejemplo ChaCha20-Poly1305, sobre el socket "
    "existente."
)

# ---------------------------------------------------------------- III.3
H1("V. Aplicación móvil e IoT")
H2("1. Requisitos de la aplicación")
P(
    "La aplicación se desarrolló en Kotlin con Jetpack Compose, con un mínimo de API 26 y "
    "compilación contra API 36. Los requisitos funcionales se derivan de las historias de usuario "
    "del proyecto y se listan a continuación."
)
B([
    "Mostrar el estado del nivel en tiempo real, con el último dato recibido y su hora local.",
    "Permitir la conexión al punto de acceso del nodo e informar el estado del enlace: conectando, "
    "conectado, sin señal y reintentando.",
    "Enviar los comandos SET_LED, SET_INTERVAL y PING, y mostrar el ACK o el ERR recibido con su "
    "hora y su detalle.",
    "Conservar el historial local de lecturas y de comandos aunque no haya conexión.",
    "Sincronizar el historial con la nube cuando exista internet, sin duplicar ni perder registros.",
    "Restringir el acceso a datos por usuario autenticado y cifrar el secreto compartido en el "
    "dispositivo.",
])
P(
    "Los requisitos no funcionales relevantes son la operación sin internet, la reconexión "
    "automática sin reiniciar la aplicación, el consumo de batería acotado mediante espera "
    "creciente entre intentos y la compatibilidad con Android 8.0 en adelante. La aplicación "
    "declara solo los permisos que la conexión exige: red e internet, Wi-Fi (acceso a redes "
    "cercanas en Android 13 o superior y ubicación aproximada en versiones anteriores, requisito "
    "de la API de conexión a redes específicas) y notificaciones, que se solicitan al usuario en "
    "el momento en que inicia la conexión con el nodo."
)
H2("2. Diseño de la aplicación")
P(
    "La interfaz se organiza en tres áreas. La pantalla de acceso resuelve la autenticación con "
    "Google mediante el administrador de credenciales de Android y, si el proyecto no tiene "
    "configuradas las credenciales de Firebase, muestra un aviso claro en lugar de fallar. La "
    "pantalla principal concentra el estado del nivel, el estado del enlace, el botón de conexión "
    "al punto de acceso y los controles del actuador y del intervalo. El panel de historial se "
    "abre como hoja inferior y muestra las últimas lecturas con su hora y su origen, en vivo o "
    "desde la cola del nodo."
)
P(
    "El estado de la pantalla principal se modela como un flujo inmutable que la interfaz observa. "
    "Ese estado incluye el nivel actual, la hora de la última lectura, el modo del LED vigente, el "
    "intervalo configurado, el estado del enlace, el contador de reintento, el número de tramas "
    "inválidas y el último resultado de comando. La Figura 2 muestra la pantalla principal de la "
    "aplicación en ejecución."
)
IMG(CAPTURA, 7.2, "Figura 2. Pantalla principal de la aplicación con el estado del nivel y los controles del nodo.")
P(
    "La arquitectura interna separa responsabilidades en tres capas. La capa de datos contiene el "
    "código del protocolo, el cliente TCP, la base de datos local Room, el repositorio de "
    "sincronización con Firestore y el almacén cifrado de configuración. La capa de presentación "
    "contiene el modelo de vista que orquesta las operaciones y expone el estado, y la capa de "
    "interfaz contiene las pantallas y componentes de Compose. Esta separación permite probar el "
    "código del protocolo y de la clave de deduplicación con pruebas unitarias de JVM, sin "
    "depender de un dispositivo."
)
H2("3. Integración de hardware")
P(
    "La comunicación se realiza por un socket TCP hacia la dirección 192.168.4.1 en el puerto "
    "44820, que es la dirección que el nodo asigna a su propia interfaz de punto de acceso. El "
    "cliente se ejecuta en un hilo de entrada y salida y crea el socket a partir de la red Wi-Fi "
    "detectada por el monitor de conectividad del sistema, de modo que la conexión queda ligada a "
    "esa interfaz y no se desvía por datos móviles. Al conectar, desactiva el algoritmo de Nagle "
    "para evitar demoras en tramas pequeñas y establece un tiempo de espera de conexión de tres "
    "segundos y de lectura de setenta segundos, coherente con el intervalo máximo de telemetría de "
    "sesenta segundos."
)
P(
    "Ante una desconexión, el cliente no reinicia la aplicación: captura la excepción, informa el "
    "estado sin señal y reintenta con espera creciente de uno, dos, cuatro, ocho, dieciséis y "
    "treinta segundos como tope. El monitor de red del sistema puede despertar al cliente antes de "
    "que expire la espera cuando detecta que el teléfono volvió a asociarse al punto de acceso, lo "
    "que acorta la recuperación a menos de un segundo en el caso típico. El nodo, por su parte, "
    "mantiene el servidor escuchando y conserva las lecturas en su cola de flash mientras no hay "
    "cliente."
)
H2("4. Pruebas y validación")
P(
    "Las pruebas se organizan en tres niveles. En el nivel unitario, una suite de JVM verifica el "
    "rechazo de secretos débiles y de fábrica, la construcción de tramas firmadas con bordes "
    "correctos, el parseo de telemetría, ACK y ERR válidos, el rechazo de tramas truncadas, con "
    "firma alterada, con tipos incorrectos, fuera de rango o de más de 512 bytes, y la estabilidad "
    "de la clave de deduplicación ante reintentos y reinicios del nodo. La Tabla 7 resume la "
    "matriz ejecutada."
)
T(
    ["Nivel", "Herramienta", "Qué verifica", "Resultado"],
    [
        ["Unitario Android", "JUnit + Gradle (testDebugUnitTest)", "Protocolo, firmas, tamaños, tipos, deduplicación de lecturas.", "11 pruebas, 0 fallos."],
        ["Reglas de seguridad", "firestore.test.js contra el emulador", "Aislamiento por usuario, campos extra, enumeraciones inválidas.", "4 suites aprobadas."],
        ["Integración manual", "Emulador Pixel API 36, teléfono nubia Neo 2 5G y tablet institucional", "Conexión al AP, telemetría con hora, comandos con ACK/ERR, historial, reconexión y sincronización.", "Conforme en los tres dispositivos."],
        ["Compilación", "Gradle (assembleDebug) y PlatformIO (pio run)", "Compilación de la app y del firmware con el código final.", "Build successful; firmware sin advertencias."],
    ],
    anchos=[3.4, 4.6, 6.4, 3.2],
    titulo="Tabla 7. Matriz de pruebas de la aplicación móvil.",
)
P(
    "Las pruebas unitarias se ejecutan en cada compilación y cubren específicamente los errores "
    "corregidos durante la auditoría: la aceptación de tramas sin tipo y sin firma, el intervalo "
    "fuera de rango y la colisión de la clave de deduplicación cuando el nodo reinicia su "
    "secuencia. La prueba de integración manual recorre el flujo completo: asociar el teléfono al "
    "punto de acceso, abrir la aplicación, verificar la telemetría, enviar un comando válido y uno "
    "inválido, desconectar el nodo y confirmar la recuperación automática con drenado de la cola "
    "de flash."
)
H2("5. Escalabilidad")
P(
    "La arquitectura actual es de un nodo por instalación, con la aplicación como cliente directo. "
    "Para una implementación industrial se identifican cinco líneas de crecimiento. La primera es "
    "el modo estación con retroceso a punto de acceso: el nodo se asocia a la red del recinto y "
    "conserva la capacidad de crear su propia red cuando no encuentra infraestructura. La segunda "
    "es la incorporación de un intermediario de mensajería con TLS, que permita publicar telemetría "
    "y suscribirse a comandos desde varios consumidores. La tercera es la gestión de múltiples "
    "estanques por usuario, con un identificador de nodo en cada documento y reglas de acceso por "
    "propietario. La cuarta es la notificación push ante eventos de nivel crítico, para no depender "
    "de que la aplicación esté abierta. La quinta es la trazabilidad: registro de comandos con "
    "usuario, fecha y resultado, y retención configurable del historial."
)
P(
    "En el plano del firmware, la escalabilidad exige separar la telemetría y el almacenamiento en "
    "tareas independientes, incorporar actualización de firmware por red y agregar un identificador "
    "de arranque a la telemetría, de modo que la deduplicación no dependa del reloj del teléfono. "
    "Estas mejoras no son necesarias para el prototipo entregado, pero están identificadas y su "
    "costo es acotado."
)

# ---------------------------------------------------------------- III.4
H1("VI. Análisis de entornos posibles")
H2("1. Identificación de entornos")
P(
    "La solución es aplicable a cualquier proceso que requiera conocer el nivel de un estanque o "
    "depósito y advertir sobre condiciones límite. Se identifican cuatro entornos con requisitos "
    "distintos."
)
B([
    "Vivienda rural con estanque de acumulación: el agua se bombea desde un pozo o se acumula desde "
    "un camión aljibe. El objetivo es evitar que la bomba trabaje en seco y avisar cuando el "
    "depósito está lleno.",
    "Invernadero o parcela agrícola de pequeña escala: el estanque alimenta riego por goteo o "
    "aspersión. El objetivo es programar el riego con un nivel mínimo garantizado y detectar "
    "fugas por descenso anómalo.",
    "Planta de proceso o industria alimentaria: el estanque forma parte de una línea de producción "
    "y el nivel es una variable de proceso. El objetivo es integrar la señal con el sistema de "
    "control existente y registrar eventos para trazabilidad.",
    "Edificio o condominio con estanque de acumulación y sala de bombas: el objetivo es supervisar "
    "el nivel y alertar al administrador o al conserje ante fallas de suministro.",
])
H2("2. Evaluación de factibilidad")
P(
    "La factibilidad técnica del prototipo en los tres primeros entornos es alta, con distintos "
    "grados de adecuación. En la vivienda rural, el punto de acceso propio resuelve el caso de "
    "recintos sin red y el bajo costo permite reponer el nodo si se daña. En el invernadero, el "
    "alcance de Wi-Fi en 2,4 GHz cubre distancias típicas de decenas de metros, aunque la "
    "vegetación densa y las estructuras metálicas reducen el margen y pueden exigir una antena "
    "externa o un nodo repetidor. En la planta de proceso, el prototipo no reemplaza un "
    "controlador lógico programable: entrega una señal de supervisión y requiere adaptaciones de "
    "alimentación, gabinete y protocolo para integrarse con el sistema de control existente."
)
P(
    "La factibilidad económica se evalúa con un costo de referencia por nodo. La placa ESP32, dos "
    "flotadores magnéticos, una fuente de 5 V, un gabinete básico y el cableado suman un orden de "
    "magnitud de decenas de miles de pesos chilenos por punto de monitoreo, muy por debajo de un "
    "sistema comercial de supervisión de nivel con controlador dedicado y licencias. El costo del "
    "teléfono no se imputa al proyecto porque la aplicación se ejecuta en un dispositivo que el "
    "usuario ya posee. El costo recurrente se limita al consumo eléctrico del nodo, del orden de "
    "medio kilovatio-hora al mes con la estimación de consumo del capítulo IV, y a la "
    "mantención de los flotadores. En la Tabla 8 se resume la evaluación por entorno."
)
T(
    ["Entorno", "Factibilidad técnica", "Factibilidad económica", "Condición para implementar"],
    [
        ["Vivienda rural", "Alta: red propia, instalación simple, bajo consumo.", "Alta: un nodo por estanque.", "Gabinete y fuente protegidos de intemperie."],
        ["Invernadero / riego", "Media-alta: alcance suficiente con antena adecuada.", "Alta: permite varios nodos.", "Protección contra humedad y polvo; evaluación de cobertura."],
        ["Planta de proceso", "Media: requiere integración con el sistema de control.", "Media: exige gabinete, fuente industrial y certificaciones.", "Adaptación de protocolo y análisis de ciberseguridad OT."],
        ["Edificio / condominio", "Alta: instalación en sala de bombas con energía estable.", "Alta: costo por punto bajo.", "Coordinación con administración y acceso a la sala."],
    ],
    anchos=[3.4, 5.2, 4.4, 4.6],
    titulo="Tabla 8. Evaluación de factibilidad por entorno.",
)
H2("3. Cumplimiento de estándares OT")
P(
    "La tecnología operacional se organiza habitualmente con el modelo jerárquico de ISA-95 y con "
    "el modelo Purdue, que separan los niveles de campo, control, supervisión y gestión. El "
    "prototipo opera en el nivel de campo y de supervisión: los sensores y el actuador están en el "
    "nivel 0, el microcontrolador con su lógica de adquisición y control en el nivel 1, y la "
    "aplicación móvil cumple funciones de interfaz de operador en el nivel 2. No existen en el "
    "prototipo niveles de planificación empresarial ni integración con sistemas de gestión, lo que "
    "acota el alcance y también las obligaciones de cumplimiento."
)
P(
    "En materia de ciberseguridad, la norma IEC 62443 propone segmentar la instalación en zonas y "
    "conductos, asignar niveles de seguridad por zona y aplicar controles proporcionales al riesgo. "
    "El prototipo aplica una segmentación mínima pero real: la red del nodo es independiente, no "
    "tiene salida a internet y solo acepta estaciones asociadas con WPA2, mientras el tráfico hacia "
    "la nube se origina en el teléfono y no en el nodo. Esa separación reduce la superficie de "
    "exposición, aunque no sustituye los controles de una instalación industrial: no hay "
    "autenticación mutua por certificado, no hay registro centralizado de eventos y no hay "
    "redundancia de comunicaciones. La Tabla 9 resume el alineamiento y las brechas."
)
T(
    ["Referencia", "Aspecto", "Estado en el prototipo"],
    [
        ["ISA-95 / Purdue", "Separación por niveles", "Niveles 0 a 2 cubiertos; sin integración a niveles superiores."],
        ["IEC 62443-3-3", "Zonas y conductos", "Red del nodo aislada de internet; sin segmentación interna adicional."],
        ["IEC 62443-4-2", "Requisitos de componente", "Autenticación por trama y arranque seguro de credenciales; sin TLS mutuo."],
        ["ISO/IEC 27001", "Gestión de seguridad de la información", "Controles técnicos aplicados (cifrado, mínimo privilegio, registro); sin sistema de gestión formal."],
        ["NIST SP 800-82", "Seguridad de sistemas de control", "Buenas prácticas parciales: mínimo privilegio, actualización y respaldo; sin monitoreo continuo."],
        ["IEEE 802.11", "Capa de enlace inalámbrica", "WPA2-PSK en 2,4 GHz, sin claves por defecto."],
    ],
    anchos=[3.6, 5.4, 8.6],
    titulo="Tabla 9. Alineamiento con estándares OT y brechas identificadas.",
)
H2("4. Impacto de limitaciones y restricciones")
P(
    "Las restricciones del prototipo tienen impactos distintos según el entorno. La primera es el "
    "alcance de la radio: en interiores con muros de hormigón o en exteriores con vegetación densa, "
    "la cobertura puede no alcanzar el punto de operación, lo que obliga a reubicar el nodo o a "
    "agregar infraestructura de red. La segunda es la capacidad de la cola de flash: la memoria "
    "retiene hasta 120 lecturas, equivalentes a dos minutos con telemetría de un segundo y a dos "
    "horas con telemetría de un minuto; una desconexión más prolongada implica descartar las "
    "lecturas más antiguas. La tercera es la ausencia de batería: el nodo depende de una toma de "
    "energía, lo que descarta instalaciones sin suministro eléctrico salvo que se agregue un panel "
    "solar y un regulador. La cuarta es la seguridad: la red WPA2 y la firma por trama protegen la "
    "comunicación, pero no reemplazan un esquema de certificados en una red corporativa."
)
P(
    "El impacto de estas restricciones se mitiga con decisiones de diseño. La telemetría "
    "configurable permite ajustar el compromiso entre resolución temporal y duración de la cola. El "
    "modo de LED AUTO entrega información local sin depender de la aplicación. La validación "
    "estricta de tramas y el descarte de datos corruptos evitan que una falla de comunicación se "
    "propague al estado del sistema. Y la separación entre la red del nodo y la nube mantiene el "
    "riesgo acotado mientras no exista una integración corporativa."
)
H2("5. Pruebas y validación")
P(
    "Las pruebas de validación en entorno se diseñan como una lista de verificación que debe "
    "ejecutarse antes de cada instalación. Comprenden la medición de cobertura en el punto de "
    "operación, la verificación de la alimentación y de la puesta a tierra, la simulación de los "
    "cuatro estados de nivel con los flotadores, la prueba de pérdida y recuperación del enlace, la "
    "verificación de la persistencia de configuración tras un corte de energía y la comprobación de "
    "que la aplicación recibe y muestra la hora correcta de cada lectura. Para la instalación "
    "industrial se agregan pruebas de compatibilidad electromagnética, de estanqueidad del gabinete "
    "y de integración con el sistema de supervisión existente."
)
P(
    "Los resultados obtenidos en el prototipo cubren el entorno de laboratorio y la vivienda: los "
    "cuatro estados se clasifican correctamente, la reconexión se produce sin intervención del "
    "usuario, la cola de flash se drena al recuperar el enlace y la aplicación conserva el "
    "historial local cuando no hay internet. Las pruebas específicas de cobertura en campo, de "
    "estanqueidad y de compatibilidad electromagnética quedan pendientes para la instalación real y "
    "se registran como parte del plan de validación."
)
H2("6. Recomendaciones")
P(
    "Para la vivienda rural se recomienda encapsular el nodo en un gabinete con grado de protección "
    "IP65, alimentarlo desde la misma toma del equipo de bombeo con protección contra "
    "sobretensiones, y rotular los flotadores con la posición correspondiente al nivel máximo y "
    "mínimo para evitar inversiones en la instalación. Para el invernadero se recomienda evaluar la "
    "cobertura con el cultivo en su etapa de mayor densidad, considerar una antena externa y "
    "programar un intervalo de telemetría mayor, de treinta a sesenta segundos, para reducir el "
    "consumo y la carga de la red."
)
P(
    "Para la planta de proceso se recomienda migrar el transporte a un intermediario de mensajería "
    "con TLS, integrar el nodo en la red de supervisión mediante un segmento dedicado, incorporar "
    "registro centralizado de eventos y documentar el análisis de riesgos según IEC 62443 antes de "
    "conectar el equipo a la red de la planta. Para el edificio se recomienda integrar la alerta con "
    "el sistema de notificaciones del administrador, definir un protocolo de respuesta ante SECO y "
    "programar la revisión periódica de los flotadores. En todos los entornos conviene agregar un "
    "identificador de arranque a la telemetría para robustecer la deduplicación y habilitar la "
    "actualización de firmware por red."
)

# ---------------------------------------------------------------- IV. Conclusiones
H1("VII. Conclusiones")
P(
    "El desarrollo del nodo de monitoreo de nivel de estanque permitió verificar que es posible "
    "construir una solución IoT funcional con un microcontrolador de bajo costo, dos sensores "
    "discretos y una aplicación móvil, sin depender de infraestructura de red ni de servicios en la "
    "nube para la operación básica. El prototipo clasifica el nivel en cuatro estados, transmite "
    "telemetría periódica autenticada, acepta comandos de configuración con acuse y conserva las "
    "lecturas en memoria flash y en la base local del teléfono cuando el enlace se interrumpe. Esa "
    "combinación cubre el problema original con un margen razonable de robustez y con un costo "
    "unitario acotado."
)
P(
    "La selección del ESP32 se confirma como la decisión técnica más determinante del proyecto. La "
    "radio integrada, la memoria disponible, el almacenamiento no volátil y los aceleradores "
    "criptográficos permiten sostener en un solo componente la red, el servidor, el protocolo, la "
    "persistencia y la seguridad. Las alternativas evaluadas obligaban a agregar módulos externos o "
    "a reducir el alcance funcional. El uso de flash se mantuvo en 72,2 % y el de RAM en 14,4 %, "
    "lo que deja margen para incorporar las mejoras identificadas sin cambiar de plataforma."
)
P(
    "El empleo de Wi-Fi en modo punto de acceso demostró ser adecuado para el contexto de uso. "
    "Elimina la dependencia de un router, permite que el teléfono se conecte directamente al nodo y "
    "habilita un flujo TCP continuo sobre el que se implementa un protocolo JSON de una línea con "
    "firma HMAC-SHA256. La seguridad se abordó en capas: WPA2 en el enlace, firma por trama en la "
    "aplicación, cifrado del secreto en el teléfono y aislamiento por usuario en la nube. La "
    "limitación del canal sin TLS mutuo queda declarada y acotada, y su mitigación se apoya en los "
    "controles mencionados y en la ausencia de exposición a internet del nodo."
)
P(
    "La auditoría técnica realizada antes de la entrega aportó un aprendizaje relevante para el "
    "proceso de ingeniería. La revisión del código frente a la documentación permitió detectar "
    "divergencias que no eran visibles en la demostración: la aceptación de tramas sin firma en un "
    "modo degradado, la falta de validación del rango del intervalo al recibir telemetría, la "
    "colisión de la clave de deduplicación cuando el nodo reinicia su secuencia y la reescritura "
    "completa del archivo de cola en cada lote de drenado. Cada corrección se acompañó de una "
    "prueba que la cubre, de modo que el comportamiento corregido queda protegido frente a "
    "regresiones. El resultado es un prototipo cuyo código y cuya documentación describen el mismo "
    "sistema, condición indispensable para una evaluación de factibilidad creíble."
)
P(
    "La aplicación móvil cumple el rol de interfaz de operador y de respaldo de continuidad. La "
    "persistencia local con Room, la sincronización idempotente con Firestore y la reconexión "
    "automática con espera creciente permiten que el usuario consulte el estado y el historial aun "
    "cuando el enlace con el nodo o el acceso a internet fallan. Las pruebas unitarias y las "
    "pruebas de reglas de seguridad entregan evidencia ejecutable de ese comportamiento, y la "
    "prueba en tres dispositivos con versiones distintas de Android confirma la compatibilidad "
    "declarada."
)
P(
    "El análisis de entornos muestra que la solución es factible en viviendas rurales, invernaderos "
    "y edificios con sala de bombas, con adaptaciones acotadas de gabinete, alimentación y "
    "cobertura. En una planta de proceso la factibilidad es menor sin integrar el nodo a un sistema "
    "de control y sin cumplir los requisitos de ciberseguridad de la norma IEC 62443. El "
    "alineamiento con ISA-95, IEC 62443, ISO/IEC 27001 y NIST SP 800-82 es parcial y consciente: "
    "el prototipo cubre los niveles de campo y supervisión, aplica controles técnicos razonables y "
    "deja identificadas las brechas que una implementación industrial debería cerrar."
)
P(
    "Como proyección, el trabajo deja cinco líneas claras: incorporar un identificador de arranque "
    "a la telemetría para independizar la deduplicación del reloj del teléfono, migrar el "
    "transporte a un intermediario con TLS para integración corporativa, separar la telemetría y el "
    "almacenamiento en tareas independientes del bucle principal, agregar notificaciones push ante "
    "eventos críticos y habilitar la actualización de firmware por red. Ninguna de estas mejoras "
    "exige cambiar la plataforma ni el modelo de datos, lo que confirma que la arquitectura elegida "
    "sostiene el crecimiento previsto."
)
P(
    "En síntesis, el proyecto demuestra que un problema concreto de supervisión puede resolverse "
    "con tecnología accesible, diseño cuidadoso y verificación sistemática. La contribución "
    "principal no es la complejidad del hardware, sino la coherencia entre el problema, la "
    "solución, la seguridad y la evidencia de funcionamiento. Esa coherencia es la que permite "
    "afirmar que la solución es implementable en los entornos analizados y que su extensión a "
    "contextos industriales es una cuestión de adaptación y no de rediseño."
)

# ---------------------------------------------------------------- referencias
H1("VIII. Referencias bibliográficas")
referencias = [
    "Android Developers. (2026). Save data in a local database using Room. Recuperado de "
    "https://developer.android.com/training/data-storage/room",
    "Android Developers. (2026). Android Keystore system. Recuperado de "
    "https://developer.android.com/privacy-and-security/keystore",
    "Beck, K. (2002). Test-driven development: By example. Boston, MA: Addison-Wesley.",
    "Espressif Systems. (2023). ESP32 series datasheet (v4.3). Recuperado de "
    "https://www.espressif.com/sites/default/files/documentation/esp32_datasheet_en.pdf",
    "Espressif Systems. (2023). ESP32 technical reference manual (v5.0). Recuperado de "
    "https://www.espressif.com/sites/default/files/documentation/esp32_technical_reference_manual_en.pdf",
    "Firebase. (2026). Cloud Firestore security rules. Recuperado de "
    "https://firebase.google.com/docs/firestore/security/get-started",
    "Institute of Electrical and Electronics Engineers. (2016). IEEE standard for information "
    "technology—Telecommunications and information exchange between systems—Local and metropolitan "
    "area networks—Specific requirements—Part 11: Wireless LAN medium access control (MAC) and "
    "physical layer (PHY) specifications (IEEE Std 802.11-2016). Nueva York, NY: IEEE.",
    "International Electrotechnical Commission. (2018). IEC 62443-3-3:2013. Industrial "
    "communication networks—Network and system security—Part 3-3: System security requirements and "
    "security levels. Ginebra, Suiza: IEC.",
    "International Organization for Standardization. (2013). ISO/IEC 27001:2013. Information "
    "technology—Security techniques—Information security management systems—Requirements. Ginebra, "
    "Suiza: ISO.",
    "International Society of Automation. (2010). ANSI/ISA-95.00.01-2010. Enterprise-control system "
    "integration—Part 1: Models and terminology. Research Triangle Park, NC: ISA.",
    "Krawczyk, H., Bellare, M., & Canetti, R. (1997). HMAC: Keyed-hashing for message authentication "
    "(RFC 2104). Recuperado de https://www.rfc-editor.org/rfc/rfc2104",
    "National Institute of Standards and Technology. (2015). Guide to industrial control systems "
    "(ICS) security (NIST Special Publication 800-82 Rev. 2). Recuperado de "
    "https://csrc.nist.gov/publications/detail/sp/800-82/rev-2/final",
    "OWASP Foundation. (2024). Mobile application security verification standard (MASVS). Recuperado "
    "de https://owasp.org/www-project-mobile-app-security/",
    "PlatformIO. (2025). PlatformIO documentation. Recuperado de https://docs.platformio.org/",
    "Silicon Laboratories. (2013). CP2102 single-chip USB to UART bridge datasheet. Recuperado de "
    "https://www.silabs.com/documents/public/data-sheets/CP2102-9.pdf",
    "Tanenbaum, A. S., & Wetherall, D. J. (2012). Computer networks (5th ed.). Boston, MA: Pearson.",
]
for referencia in referencias:
    par = doc.add_paragraph(referencia)
    par.paragraph_format.left_indent = Cm(1.0)
    par.paragraph_format.first_line_indent = Cm(-1.0)
    par.paragraph_format.space_after = Pt(6)

# ---------------------------------------------------------------- anexo
SALTO()
H1("Anexo A. Matriz de cumplimiento de la rúbrica")
P(
    "La Tabla A1 resume el estado del prototipo frente a los catorce criterios de la rúbrica de la "
    "Unidad 4, con la evidencia que respalda cada uno. La matriz se construyó a partir de la "
    "auditoría del código y de las pruebas ejecutadas sobre el estado final del repositorio."
)
T(
    ["Criterio", "Peso", "Estado", "Evidencia principal"],
    [
        ["3.1.1.1 Protocolo con comandos definidos", "4,2", "Cumple", "Tabla de comandos, whitelist, firma previa a la ejecución."],
        ["3.1.1.2 Integridad de tramas", "4,2", "Cumple", "Bordes {}, límite de 512 bytes, descarte hasta el salto de línea."],
        ["3.1.1.3 Reconexión con espera creciente y tope", "4,8", "Cumple", "Backoff 1 a 30 s y despertar por monitor de red."],
        ["3.1.1.4 Persistencia en flash del ESP32", "4,8", "Cumple", "LittleFS, NVS, cola de 120 registros y escritura espaciada."],
        ["3.1.2.5 Orden de la aplicación y respuesta", "4,8", "Cumple", "Cadena UI, ViewModel, socket, firmware, GPIO 2 y ACK."],
        ["3.1.2.6 ACK y ERR con hora", "4,8", "Cumple", "Parseo firmado, sello de tiempo y registro en Room."],
        ["3.1.2.7 Almacenamiento local y sincronización", "5,4", "Cumple", "Room, clave de deduplicación estable, sincronización idempotente."],
        ["3.1.3.8 Telemetría periódica autónoma", "4,2", "Cumple", "Bucle con millis, intervalo configurable y cola sin cliente."],
        ["3.1.3.9 Recepción y validación de órdenes", "4,2", "Cumple", "UNKNOWN_CMD, INVALID_VALUE y OUT_OF_RANGE sin accionar pines."],
        ["3.1.3.10 Cálculo de consumo y autonomía", "3,6", "Cumple", "Tabla por componente, suma verificada y justificación de fuente fija."],
        ["3.1.4.11 Controles de seguridad", "4,8", "Cumple", "HMAC por trama, Keystore, reglas de Firestore y credenciales fuera del repositorio."],
        ["3.1.4.12 Datos personales", "4,2", "Cumple", "Inventario de datos, aislamiento por usuario y ausencia de datos personales en el canal local."],
        ["3.1.4.13 Plan de contingencia", "3,0", "Cumple", "Cinco escenarios documentados y respaldados por el código."],
        ["3.1.4.14 Compatibilidad", "3,0", "Cumple", "minSdk 26, targetSdk 36, ABIs declaradas y prueba en emulador y dos dispositivos físicos."],
    ],
    anchos=[6.4, 1.4, 1.8, 8.0],
    titulo="Tabla A1. Matriz de cumplimiento de los 14 criterios de la rúbrica.",
)
P(
    "Los criterios se acreditan con evidencia verificable en el repositorio y en las pruebas "
    "ejecutadas. Las mejoras pendientes identificadas en el análisis —transporte con TLS, "
    "identificador de arranque en la telemetría y separación de tareas en el firmware— no afectan "
    "el cumplimiento de los criterios de la unidad, pero se registran como hoja de ruta para una "
    "implementación industrial."
)

doc.save(SALIDA)
print(f"Informe generado en {SALIDA}")
