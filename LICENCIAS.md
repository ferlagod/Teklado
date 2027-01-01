# Datos y software de terceros

Qué incluye Teklado que no es propio, de dónde sale y con qué licencia. Revisado el 1 de enero de 2027.

Los diccionarios de `app/src/main/assets/dict/` son **obras derivadas**: combinan una lista de palabras con frecuencias y pares de palabras calculados a partir de Tatoeba y, en parte, de Wikipedia. Los genera [`tools/build_dicts.py`](tools/build_dicts.py).

## 1. Listas de palabras

| Idiomas | Origen | Licencia |
|---|---|---|
| Alemán, checo, croata, danés, esloveno, español, finés, francés, griego, inglés, italiano, letón, lituano, neerlandés, polaco, portugués, rumano, sueco y turco | [AOSP, LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/refs/heads/main/dictionaries/). © The Android Open Source Project | Apache 2.0 |
| Búlgaro, catalán, estonio, gallego y húngaro | [Leipzig Corpora Collection](https://wortschatz.uni-leipzig.de/en/download), Universidad de Leipzig, procesado por [HeliBoard](https://codeberg.org/Helium314/aosp-dictionaries) | CC BY 4.0 ¹ |
| Eslovaco | [FrequencyWords](https://github.com/hermitdave/FrequencyWords), de Hermit Dave, a partir de [OpenSubtitles 2018 (OPUS)](https://opus.nlpl.eu/), procesado por HeliBoard | CC BY-SA 4.0 ² |
| Irlandés | [Corpas Náisiúnta na Gaeilge](https://www.corpas.ie) (2024), DCU, a través de [aosp-gaeilge](https://codeberg.org/goibhniu/aosp-gaeilge) | CC BY 4.0 ¹ |
| Euskera | [AnySoftKeyboard LanguagePack](https://github.com/AnySoftKeyboard/LanguagePack). © Menny Even-Danan | Apache 2.0 |
| Luxemburgués | [OpenBoard](https://github.com/openboard-team/openboard), a través de HeliBoard | GPL 3.0, la del proyecto; la lista no declara una propia ³ |
| Maltés, occitano, frisón y sami | Extraídas de Wikipedia (apartado 2) | CC BY-SA 4.0 |

¹ Licencia declarada por HeliBoard; no se ha podido confirmar en la web de origen.
² HeliBoard indica CC BY 4.0, pero el autor original publica el contenido como CC BY-SA 4.0. Prevalece el origen.
³ Es la procedencia menos clara del proyecto.

## 2. Frecuencias y predicción de palabras

| Origen | Se usa en | Licencia |
|---|---|---|
| [Tatoeba](https://tatoeba.org), frases de sus colaboradores | Los 32 idiomas | CC BY 2.0 (una parte, CC0 1.0) |
| [Wikipedia](https://dumps.wikimedia.org), muestra de artículos de sus colaboradores | Búlgaro, catalán, croata, danés, eslovaco, esloveno, estonio, euskera, frisón, gallego, griego, irlandés, letón, luxemburgués, maltés, occitano, rumano, sami y sueco | CC BY-SA 4.0 |

`app/src/test/resources/heldout/` contiene frases literales de ambas fuentes. Solo se usan en las pruebas y no van en la app.

## 3. Otros datos

| Qué | Origen | Licencia |
|---|---|---|
| Modelo de escritura a mano (`assets/hand/model.bin`) y muestra para las pruebas (`uji_sample.txt`) | Entrenado con [UJI Pen Characters v2](https://archive.ics.uci.edu/dataset/177), Universitat Jaume I, a través de UCI | CC BY 4.0 |
| Lista de emojis | [Unicode, emoji-test.txt](https://unicode.org/Public/emoji/latest/) | Unicode License v3 |
| Palabras clave de emojis | [Unicode CLDR](https://github.com/unicode-org/cldr). © Unicode, Inc. | Unicode License v3 |
| Iconos (`res/drawable/ic_*.xml`, salvo el logo) | [Material Symbols](https://github.com/google/material-design-icons), Google | Apache 2.0 |

## 4. Bibliotecas incluidas en la app

| Biblioteca | Autor | Licencia |
|---|---|---|
| AndroidX y Jetpack Compose | The Android Open Source Project | Apache 2.0 |
| Kotlin, kotlinx.coroutines, kotlinx.serialization y anotaciones | JetBrains | Apache 2.0 |
| Guava (ListenableFuture) | Google | Apache 2.0 |
| JSpecify | The JSpecify Authors | Apache 2.0 |

JUnit 4 (EPL 1.0), AndroidX Test (Apache 2.0) y org.json (dominio público) solo se usan en las pruebas.

## 5. Contenido propio

El código de Teklado se publica con la [GPL 3.0 o posterior](LICENSE). El código, el logo, la lista de kaomojis, las reglas gramaticales, las distribuciones de teclas y los temas se han hecho para este proyecto. El dictado y la traducción son servicios de Android: Teklado los usa, pero no los incluye.

## Textos de las licencias

[Apache 2.0](https://www.apache.org/licenses/LICENSE-2.0) · [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) · [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) · [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/) · [GPL 3.0](https://www.gnu.org/licenses/gpl-3.0.html) · [Unicode v3](https://www.unicode.org/license.txt) · [EPL 1.0](https://www.eclipse.org/legal/epl-v10.html)
