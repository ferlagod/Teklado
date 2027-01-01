# Lista de comprobación

Repásala antes de publicar una versión. Las casillas marcadas se comprobaron el 1 de enero de 2027 en un Pixel 8; las demás están pendientes.

## Automático

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease lintDebug
```

- [x] 44 pruebas sin fallos
- [x] Debug y release compilan
- [x] Lint sin errores
- [x] El manifiesto final solo pide vibración, micrófono y contactos. Nunca `INTERNET` ni `ACCESS_NETWORK_STATE`:
  `aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk`

## Privacidad

- [x] En incógnito no se guarda ninguna palabra en la base de datos
- [x] Un código copiado (`482913`) se ofrece en la barra y no entra en el historial
- [x] Con el historial desactivado no se guarda nada
- [x] La copia exportada no contiene el portapapeles
- [x] Un campo de contraseña activa el incógnito
- [ ] Con el móvil bloqueado no se ven portapapeles, atajos ni palabras aprendidas
- [ ] Al quitar el permiso de contactos dejan de sugerirse nombres

## Escritura

- [x] Pulsar, deslizar, autocorregir y deshacer la corrección
- [x] Borrar justo después de deslizar quita la palabra entera
- [x] Deslizar desde Mayúsculas o `?123` escribe un carácter y vuelve a las letras
- [ ] Mantener Mayúsculas con un dedo y escribir con otro
- [x] Deshacer y rehacer
- [x] Atajo con `{fecha}`, `{hora}` y `{portapapeles}`
- [x] Colemak, Dvorak y fila de programador (`Ctrl` + `A`)
- [ ] `Alt`, `Esc`, `Tab` e Inicio/Fin en una terminal
- [x] Escritura a mano: «hola» con trazos simulados
- [x] Escritura a mano con el dedo: una palabra, una persona
- [ ] Escritura a mano con el dedo: más palabras y personas
- [ ] Teclado físico
- [ ] Dictado, y aviso para descargar un idioma

## Barra y paneles

- [x] Fichas de copiar y pegar, y de URL
- [ ] Fichas en un campo de correo sin sugerencias del gestor de contraseñas
- [x] Aparecen las sugerencias del gestor de contraseñas
- [ ] Elegir una rellena el campo
- [x] Emoji sugerido y tono de piel recordado
- [x] Una imagen copiada aparece en el portapapeles
- [ ] Pegar una imagen en una app que la admita
- [x] Corrector ortográfico en otra app

## Pantallas

- [x] Girar con un panel abierto lo conserva con su tamaño
- [x] Horizontal, flotante, una mano, control de altura
- [x] Pantalla ancha simulada (`adb shell wm density 270`; restaurar con `wm density reset`): partido, símbolos y ajustes a dos paneles
- [ ] Plegable real: abrir, cerrar y medio plegado, con la bisagra libre de teclas
- [ ] Tableta real y lápiz óptico

## Accesibilidad e idioma

- [x] Todas las teclas tienen nombre en el árbol de accesibilidad
- [ ] Escribir una frase con TalkBack activado
- [x] Ajustes en inglés
- [ ] Revisión del inglés por una persona nativa

## Versión release

- [x] Firmada con la clave de pruebas, se instala, escribe, corrige y desliza
- [ ] Firmada con la clave definitiva
- [ ] Android 8 (API 26), el mínimo admitido
