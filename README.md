<p align="center"><img src="docs/img/logo.png" width="112" alt="Logo de Teklado: una tecla que sonríe"></p>
<h1 align="center">Teklado</h1>
<p align="center">Un teclado para Android con las funciones que esperas de Gboard, <b>sin permiso de Internet</b>.<br>32 lenguas de la Unión Europea · móviles, plegables y tabletas · Android 8 o posterior</p>

<p align="center">
<img src="docs/img/sugerencias.png" width="24%" alt="Sugerencias mientras se escribe">
<img src="docs/img/emojis.png" width="24%" alt="Selector de emojis">
<img src="docs/img/mano.png" width="24%" alt="Escritura a mano">
<img src="docs/img/flotante.png" width="24%" alt="Teclado flotante con el tema Aurora">
</p>

- [Privacidad](#privacidad) · [Funciones](#funciones) · [Idiomas](#idiomas) · [Capturas](#capturas) · [Instalar](#instalar) · [Compilar](#compilar) · [Cómo funciona](#cómo-funciona) · [Limitaciones](#limitaciones-conocidas) · [Datos](#datos-y-licencias) · [Licencia](#licencia)

## Privacidad

Un teclado ve todo lo que escribes. Teklado está hecho para que eso no salga del móvil:

- **No tiene permiso de Internet.** El manifiesto lo elimina expresamente, incluso si una biblioteca intentara añadirlo. Puedes comprobarlo en los permisos de la app.
- **Lo aprendido se queda en el dispositivo**, fuera de las copias de seguridad, y se borra con un botón.
- **Incógnito automático** en contraseñas y en las aplicaciones que lo piden, como las pestañas privadas del navegador. También se puede dejar siempre activo.
- **El texto copiado solo está en memoria** y caduca en una hora; en disco se guardan las imágenes, durante ese tiempo, y lo que fijes. Ignora lo que otras apps marcan como confidencial, y los códigos y lo que parece una contraseña no entran en el historial.
- **Con el móvil bloqueado** no se muestran el portapapeles, los atajos ni lo aprendido.
- **El dictado y la traducción los hace Android en el propio dispositivo.** Si no puede, Teklado lo dice; no recurre a la nube.

| Permiso | Para qué | ¿Opcional? |
|---|---|:-:|
| Vibración | Respuesta al pulsar | — |
| Micrófono | Dictado, solo mientras dictas | Sí |
| Contactos | Sugerir nombres. Se leen en memoria, sin copiarlos | Sí |

Todos los detalles, en la **[política de privacidad](https://ferlagod.github.io/Teklado/)**.

## Funciones

Estado: ✅ comprobado en un Pixel 8 · 🧪 hecho, pendiente de probar en un móvil · ⚠️ parcial

| Función | Estado | Notas |
|---|:-:|---|
| **Escritura** | | |
| Deslizar | ✅ | Probado en español; en el resto, con trazos simulados |
| Autocorrección y sugerencias | ✅ | Borrar justo después la deshace |
| Predicción de la siguiente palabra | ✅ | Aprende de ti, solo en el dispositivo |
| Escritura multilingüe | 🧪 | Hasta cuatro idiomas a la vez |
| Escritura a mano | ⚠️ | Letra de imprenta y alfabeto latino. Acierta 9 de cada 10 palabras habituales |
| Dictado | 🧪 | Con signos hablados en 14 idiomas |
| Colemak, Dvorak y fila de programador | ✅ | Esc, Tab, Ctrl, Alt y flechas |
| Zonas táctiles inteligentes | ✅ | Agranda las letras que pueden seguir |
| Código Morse | 🧪 | |
| **Edición** | | |
| Mover el cursor desde la barra espaciadora | ✅ | |
| Borrar palabras deslizando | ✅ | |
| Panel de edición | ✅ | Flechas, selección, copiar, cortar, pegar, deshacer y rehacer |
| Cambiar mayúsculas de lo seleccionado | ✅ | Con la tecla de mayúsculas |
| Punto con doble espacio y signos al mantener el punto | ✅ | |
| **Productividad** | | |
| Portapapeles con elementos fijados | ✅ | Pegar imágenes: 🧪 |
| Lo último copiado y los códigos, a un toque | ✅ | En la barra, durante un minuto |
| Gestor de contraseñas en la barra | ✅ | Android 11 o posterior. Rellenar el campo: 🧪 |
| Accesos rápidos en URL y correo | ✅ | `https://`, `.com`, `@gmail.com`… En correo: 🧪 |
| Copia local de ajustes, atajos y palabras | ✅ | En un archivo sin cifrar, sin el portapapeles |
| Atajos de texto («midir» → tu dirección) | ✅ | Con fecha, hora y portapapeles |
| Traductor | 🧪 | Requiere descargar el idioma en los ajustes de Android |
| Nombres de contactos | 🧪 | Desactivado de serie |
| Corrector ortográfico para otras apps | ✅ | Se elige en los ajustes de Android |
| Gramática | ⚠️ | Errores frecuentes, en español e inglés |
| **Expresión** | | |
| Emojis con búsqueda por palabras | ✅ | En 29 de los 32 idiomas, y siempre en inglés |
| Emoji sugerido al escribir y tono de piel recordado | ✅ | |
| Buscar emojis dibujando y kaomojis | 🧪 | |
| GIF, stickers y Emoji Kitchen | — | Necesitan Internet o servicios de Google |
| **Diseño** | | |
| Temas de color, degradados y colores del sistema | ✅ | Foto propia: 🧪 |
| Una mano, flotante y fila de números | ✅ | |
| Partido y de tableta en pantallas anchas | ✅ | Simulado cambiando la densidad del Pixel. Bisagra: 🧪 |
| Barra de herramientas reordenable | 🧪 | |
| Vibración, sonido y letra ampliada | 🧪 | |
| Lector de pantalla (TalkBack) | 🧪 | Cada tecla tiene nombre; falta probarlo con TalkBack |
| App en español e inglés | ✅ | |

## Idiomas

Las 24 lenguas oficiales de la UE, dos oficiales en un Estado miembro (luxemburgués y turco, este último en Chipre) y seis cooficiales en una región: catalán/valenciano, gallego, euskera, occitano aranés, frisón y sami septentrional. Cada una tiene su distribución (QWERTZ, AZERTY, griega, cirílica…), sus acentos y su diccionario.

<!-- idiomas -->
#### Oficiales de la Unión Europea (24)

| Idioma | Completado | Vocabulario | Corrige | Acierta la siguiente | Palabras | Emojis | A mano | Dictado | Traductor |
|---|--:|--:|--:|--:|--:|:-:|:-:|:-:|:-:|
| Español (`es`) | **98 %** | 98 % | 88 % | 25 % | 200.000 | ✅ | ✅ | ✅ | ✅ |
| English (`en`) | **98 %** | 100 % | 83 % | 26 % | 161.112 | ✅ | ✅ | ✅ | ✅ |
| Français (`fr`) | **97 %** | 99 % | 88 % | 25 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Italiano (`it`) | **97 %** | 98 % | 88 % | 24 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Português (`pt`) | **96 %** | 99 % | 82 % | 24 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Deutsch (`de`) | **95 %** | 98 % | 86 % | 22 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Svenska (`sv`) | **95 %** | 99 % | 81 % | 23 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Nederlands (`nl`) | **95 %** | 99 % | 80 % | 23 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Dansk (`da`) | **94 %** | 98 % | 76 % | 23 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Polski (`pl`) | **93 %** | 94 % | 86 % | 19 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Română (`ro`) | **87 %** | 99 % | 86 % | 24 % | 140.000 | ✅ | ✅ | — | — |
| Magyar (`hu`) | **86 %** | 97 % | 88 % | 20 % | 140.000 | ✅ | ✅ | — | — |
| Gaeilge (`ga`) | **84 %** | 99 % | 74 % | 21 % | 140.000 | ✅ | ✅ | — | — |
| Čeština (`cs`) | **84 %** | 95 % | 82 % | 19 % | 140.000 | ✅ | ✅ | — | — |
| Hrvatski (`hr`) | **84 %** | 97 % | 81 % | 18 % | 140.000 | ✅ | ✅ | — | — |
| Български (`bg`) | **83 %** | 97 % | 86 % | 24 % | 140.000 | ✅ | — | — | — |
| Latviešu (`lv`) | **83 %** | 95 % | 82 % | 17 % | 140.000 | ✅ | ✅ | — | — |
| Suomi (`fi`) | **83 %** | 92 % | 82 % | 18 % | 140.000 | ✅ | ✅ | — | — |
| Malti (`mt`) | **82 %** | 94 % | 80 % | 18 % | 57.054 | ✅ | ✅ | — | — |
| Lietuvių (`lt`) | **82 %** | 93 % | 84 % | 16 % | 140.000 | ✅ | ✅ | — | — |
| Slovenčina (`sk`) | **82 %** | 91 % | 82 % | 17 % | 140.000 | ✅ | ✅ | — | — |
| Eesti (`et`) | **82 %** | 92 % | 79 % | 17 % | 140.000 | ✅ | ✅ | — | — |
| Ελληνικά (`el`) | **82 %** | 93 % | 88 % | 23 % | 140.000 | ✅ | — | — | — |
| Slovenščina (`sl`) | **81 %** | 88 % | 80 % | 18 % | 59.969 | ✅ | ✅ | — | — |

#### Oficiales en un Estado miembro (2)

| Idioma | Completado | Vocabulario | Corrige | Acierta la siguiente | Palabras | Emojis | A mano | Dictado | Traductor |
|---|--:|--:|--:|--:|--:|:-:|:-:|:-:|:-:|
| Türkçe (`tr`) | **92 %** | 89 % | 83 % | 20 % | 140.000 | ✅ | ✅ | ✅ | ✅ |
| Lëtzebuergesch (`lb`) | **82 %** | 96 % | 79 % | 18 % | 68.997 | ✅ | ✅ | — | — |

#### Cooficiales en una región (6)

| Idioma | Completado | Vocabulario | Corrige | Acierta la siguiente | Palabras | Emojis | A mano | Dictado | Traductor |
|---|--:|--:|--:|--:|--:|:-:|:-:|:-:|:-:|
| Català / Valencià (`ca`) | **83 %** | 99 % | 74 % | 19 % | 140.000 | ✅ | ✅ | — | — |
| Galego (`gl`) | **81 %** | 98 % | 71 % | 16 % | 140.000 | ✅ | ✅ | — | — |
| Euskara (`eu`) | **81 %** | 94 % | 75 % | 16 % | 106.064 | ✅ | ✅ | — | — |
| Davvisámegiella (`se`) | **78 %** | 82 % | 84 % | 22 % | 20.659 | — | ✅ | — | — |
| Frysk (`fy`) | **78 %** | 97 % | 71 % | 18 % | 76.640 | — | ✅ | — | — |
| Occitan / Aranés (`oc`) | **77 %** | 93 % | 72 % | 17 % | 90.391 | — | ✅ | — | — |
<!-- /idiomas -->

<details>
<summary><b>Cómo se calcula el porcentaje</b></summary>

No es una opinión: `LanguageReport` mide cada idioma con frases que **no** se usaron para construir su diccionario. El total suma 100 puntos:

| Puntos | Criterio | Puntuación máxima |
|--:|---|---|
| 25 | **Vocabulario:** palabras de las frases que el diccionario conoce | 98 % |
| 20 | **Teclas:** letras que se pueden escribir pulsando o manteniendo pulsado | 100 % |
| 15 | **Corrige:** erratas simuladas que se arreglan solas al pulsar espacio | 88 % |
| 10 | **Siguiente palabra:** acierta entre tres propuestas | 25 % |
| 10 | **Deslizar:** la palabra sale entre las tres primeras, con trazos simulados | 98 % |
| 5 | **Dictado** sin conexión en el Pixel 8 | disponible |
| 4 | **Traductor** sin conexión en el Pixel 8 | disponible |
| 4 | **Emojis:** palabras clave en el idioma | 80 % |
| 4 | **Escritura a mano** | disponible |
| 3 | **Gramática** | analizador completo; las reglas actuales dan la mitad |

Léelo con cautela: las erratas y los trazos son simulados, las frases de prueba son pocas, y ningún hablante nativo ha revisado todavía cada idioma. El dictado y la traducción dependen de lo que ofrezca cada móvil. En portugués, el Pixel solo dicta la variante brasileña.

Para actualizar la tabla: `./gradlew testDebugUnitTest && python3 tools/language_table.py`
</details>

**No incluidas:** lenguas regionales reconocidas, pero sin datos con licencia clara o fuera del criterio de cooficialidad aplicado, como sardo, friulano, ladino, corso, bretón, sorabo, asturiano o aragonés. El occitano usa textos de todas sus variantes, no solo del aranés.

## Capturas

| Español | Alemán | Francés | Griego |
|:-:|:-:|:-:|:-:|
| ![Español](docs/img/inicio.png) | ![Alemán](docs/img/kb_de.png) | ![Francés](docs/img/kb_fr.png) | ![Griego](docs/img/kb_el.png) |
| **Búlgaro** | **Turco** | **Una mano** | **Herramientas** |
| ![Búlgaro](docs/img/kb_bg.png) | ![Turco](docs/img/kb_tr.png) | ![Una mano](docs/img/unamano.png) | ![Herramientas](docs/img/herramientas.png) |

| Emoji sugerido | Pegar lo copiado | Fila de programador |
|:-:|:-:|:-:|
| ![Emoji sugerido](docs/img/emoji_sugerido.png) | ![Ficha para pegar](docs/img/pegar.png) | ![Fila de programador](docs/img/programador.png) |

<p align="center"><img src="docs/img/dos_paneles.png" width="640" alt="Ajustes a dos paneles en pantalla ancha"></p>

| Pantalla ancha, partido | Idiomas | Temas |
|:-:|:-:|:-:|
| <img src="docs/img/plegable.png" width="300" alt="Teclado partido"> | <img src="docs/img/ajustes_langs.png" width="220" alt="Ajustes de idiomas"> | <img src="docs/img/ajustes_theme.png" width="220" alt="Ajustes de temas"> |

## Instalar

Aún no hay versión publicada; hay que [compilarla](#compilar). Después:

1. Abre **Teklado** y pulsa **Abrir ajustes de Android** para activarlo. El aviso que muestra Android es el mismo para cualquier teclado de terceros.
2. Vuelve a la app y pulsa **Elegir teclado**.
3. Añade idiomas en **Idiomas**. El globo terráqueo cambia entre ellos.

## Compilar

Necesitas el SDK de Android 37 y un **JDK 25 de Oracle**.

```bash
./gradlew installDebug          # compila e instala en el móvil conectado
./gradlew testDebugUnitTest     # 44 pruebas, con la medición de los 32 idiomas
./gradlew lintDebug             # análisis estático
./gradlew assembleRelease       # versión optimizada, sin firmar
```

Antes de publicar, repasa la [lista de comprobación](docs/CHECKLIST_QA.md).

> **¿Por qué ese JDK?** La extensión de Java de VS Code trae un Java 25 sin `jlink`, y Gradle lo elegía a veces, con el error «jlink executable does not exist». El proveedor está fijado en `gradle/gradle-daemon-jvm.properties`. Si usas otro JDK 25 completo, cambia `toolchainVendor`.

## Cómo funciona

```
app/src/main/java/com/ferlagod/teklado/
├── engine/     Motor sin dependencias de Android: diccionarios, sugerencias,
│               deslizamiento, escritura a mano, gramática e idiomas
├── keyboard/   Distribuciones, temas y la vista que dibuja las teclas
├── ime/        Servicio de teclado, paneles, dictado, traducción y corrector
├── data/       Ajustes y almacenamiento local
└── settings/   Pantallas de ajustes (Compose)
tools/          Generación de diccionarios, del modelo de escritura y de la tabla
```

- **Autocorrección:** recorre el diccionario tolerando teclas vecinas, letras cambiadas u omitidas, y pondera con la frecuencia, la palabra anterior y tu uso.
- **Deslizar:** compara la posición y la forma del trazo con el recorrido ideal de cada palabra.
- **Escritura a mano:** una red neuronal pequeña (unos 340 KB) entrenada para el proyecto. Lee letra a letra, guiándose por la altura de cada una en el renglón y por el diccionario. Con letra de 12 personas que no vio al entrenar, acierta a la primera el 93 % de las palabras españolas habituales y cerca del 80 % de las cifras. Las palabras se componen uniendo letras sueltas: no mide la escritura seguida.

**Añadir un idioma:** pon sus datos en la carpeta de datos, añádelo a `LANGS` en `tools/build_dicts.py` y a `Languages.kt`, y ejecuta `python3 tools/build_dicts.py <datos> . <código>`. La cabecera del script explica qué archivos espera.

## Limitaciones conocidas

- La escritura a mano no reconoce cursiva, griego ni cirílico, y falla más con nombres propios y palabras que no están en el diccionario.
- Los menús de la app están solo en español e inglés.
- En las lenguas que forman palabras largas (finés, estonio, húngaro, turco, euskera) el diccionario no puede contener todas las formas.
- El sami tiene el vocabulario más pequeño, porque hay pocos textos libres.
- No se ha probado en un plegable o una tableta reales, ni con TalkBack activado.
- La escritura con lápiz funciona en el panel del teclado, no directamente sobre los campos de texto.
- La app ocupa unos 50 MB, casi todo diccionarios.

## Datos y licencias

| Datos | Origen | Licencia |
|---|---|---|
| Listas de palabras, 19 idiomas | AOSP LatinIME | Apache 2.0 |
| Búlgaro, catalán, estonio, gallego y húngaro | Leipzig Corpora, a través de HeliBoard | CC BY 4.0 |
| Eslovaco | FrequencyWords / OpenSubtitles | CC BY-SA 4.0 |
| Irlandés | Corpas Náisiúnta na Gaeilge | CC BY 4.0 |
| Euskera | AnySoftKeyboard | Apache 2.0 |
| Luxemburgués | OpenBoard | GPL 3.0 |
| Maltés, occitano, frisón y sami; frecuencias en 19 idiomas | Wikipedia | CC BY-SA 4.0 |
| Frecuencias y predicción | Tatoeba | CC BY 2.0 |
| Escritura a mano | UJI Pen Characters v2 | CC BY 4.0 |
| Emojis | Unicode y CLDR | Unicode License v3 |
| Iconos | Material Symbols | Apache 2.0 |

Enlaces, autores, bibliotecas y dudas pendientes: **[LICENCIAS.md](LICENCIAS.md)**.

## Licencia

Copyright © 2027 ferlagod

Teklado es software libre: puedes redistribuirlo y modificarlo según la **Licencia Pública General de GNU, versión 3 o, si lo prefieres, cualquier versión posterior** ([LICENSE](LICENSE)). Se distribuye sin ninguna garantía.

La licencia cubre el código. Los datos de terceros conservan la suya, como detalla [LICENCIAS.md](LICENCIAS.md). El nombre «Teklado» y su logo identifican este proyecto: si publicas una versión modificada, usa otros.

Teklado es un proyecto independiente, sin relación con Google. Gboard y Android son marcas de Google LLC.
