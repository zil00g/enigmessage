<div align="center">

<img src="capturas/icono.png" width="96" alt="">

# Enigmessage

[![Versión](https://img.shields.io/github/v/release/zil00g/enigmessage?label=versi%C3%B3n)](https://github.com/zil00g/enigmessage/releases/latest)
[![Licencia: GPL v3](https://img.shields.io/badge/licencia-GPLv3-blue.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white)
![Debian](https://img.shields.io/badge/Debian-amd64-A81D33?logo=debian&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-x64-0078D6)
![Tor](https://img.shields.io/badge/red-Tor-7D4698?logo=torproject&logoColor=white)

[English](README.en.md)

</div>

Enigmessage es un sistema de mensajería de persona a persona, sin servidores, en el que los dos equipos se conectan directamente a través de la red Tor. Cada mensaje se cifra de extremo a extremo en el propio dispositivo antes de entrar en la red cebolla, y solo se descifra cuando llega al dispositivo del contacto.

![Alice y Bob hablando por Tor](capturas/conversacion.gif)

Esta aplicación es la evolución gráfica de una primera versión que hice para la terminal. Ha sido un recorrido largo, con muchas pruebas y muchas versiones que nunca salieron de mi equipo, hasta llegar a algo que se puede usar en el móvil, en Debian y en Windows. Durante ese tiempo fue un proyecto personal y en diciembre de 2026 decidí publicarlo para compartirlo.

Funciona en Android, Debian y Windows, y los tres hablan entre ellos.

## Índice

- [Cómo funciona](#cómo-funciona)
- [Las capas de cifrado](#las-capas-de-cifrado)
- [Trudy en medio](#trudy-en-medio)
- [Hasta dónde llega](#hasta-dónde-llega)
- [Recorrido por la aplicación](#recorrido-por-la-aplicación)
- [Instalación](#instalación)
- [Comprobar las descargas](#comprobar-las-descargas)
- [Cómo está hecho](#cómo-está-hecho)
- [Compilar desde el código](#compilar-desde-el-código)
- [Licencia](#licencia)

## Cómo funciona

No hay un servidor central que guarde los mensajes ni que sepa quién habla con quién. Cada dispositivo arranca su propio Tor y publica una dirección `.onion` que es suya. Para hablar con alguien, Enigmessage conecta directamente con la dirección `.onion` del contacto, siempre dentro de la red Tor.

Para añadir un contacto se le enseña un código QR o se le pasa un enlace de invitación. La invitación caduca a los 5 minutos y solo se puede usar una vez, así que si alguien la ve más tarde ya no le sirve. Lo más seguro es escanear el código en persona con el móvil.

Cuando el contacto está desconectado, lo que se escribe se queda guardado y se entrega en cuanto se conecte. Se pueden mandar mensajes, emojis, archivos y un Campanazo para llamar la atención del otro. No hay grupos, ni llamadas, ni notas de voz.

## Las capas de cifrado

Un mensaje que Alice manda a Bob pasa por varias capas. A continuación se explica cada una en el orden en que se aplican.

### Antes de entrar en Tor

Cada vez que Alice y Bob se conectan hacen un saludo nuevo. Para ello cada uno genera unas claves de un solo uso con dos algoritmos a la vez, X25519, que es el clásico, y ML-KEM-768, que es post-cuántico. Las claves de la sesión salen de mezclar los dos secretos con todo lo que se ha hablado en el saludo. Con esto se obtiene que para leer la conversación habría que romper los dos algoritmos, y mientras aguante uno de ellos el mensaje sigue protegido. Esa parte post-cuántica está pensada contra el ataque de grabar hoy el tráfico para descifrarlo el día que haya ordenadores cuánticos.

Las identidades de Alice y Bob viajan dentro de ese saludo ya cifradas y firmadas con Ed25519, así que quien mire la conexión no ve quién habla con quién. Además, Bob solo dice quién es si Alice trae un pase que vale, es decir, si es un contacto suyo o trae la ficha de su invitación. Si no lo trae, Bob corta la conexión sin haber dicho nada.

Seguidamente, cada sentido de la conversación va por su propio canal cifrado con XChaCha20-Poly1305. Cada trozo lleva su autenticación y va en orden, por lo que no se puede cambiar, quitar ni reordenar nada sin que se note. Al cerrar la conexión las claves se borran de la memoria, y aunque mañana alguien se haga con el equipo no podrá descifrar lo que se grabó hoy.

### Dentro de Tor

Lo que sale de Enigmessage ya va cifrado, y encima Tor le pone sus propias capas, una por cada repetidor del camino. Entre Alice y Bob hay unos seis repetidores y ninguno conoce a la vez el origen y el destino. Cada contacto va por su propio circuito, para que no se puedan relacionar unas conversaciones con otras.

### Al salir de Tor

En realidad el mensaje nunca sale de Tor. Al ir de un `.onion` a otro no hay nodo de salida a internet. El Tor del equipo de Bob quita sus capas y le entrega a Enigmessage el mensaje, que sigue cifrado con las claves del saludo. Solo la aplicación de Bob lo puede abrir.

### En el disco

Los datos de cada dispositivo se guardan cifrados con una clave que sale de la contraseña mediante Argon2id. Esa clave no se guarda en ningún sitio, y cada intento de adivinar la contraseña cuesta 512 MB de memoria en el escritorio y 256 MB en el móvil. Los archivos que se mandan y se reciben también se guardan cifrados con XChaCha20-Poly1305, en bloques numerados, de forma que no se pueden mover ni recortar sin que se note.

| Dónde | Qué se usa |
|---|---|
| Saludo | X25519 + ML-KEM-768, firmas Ed25519, BLAKE2b, cajas XSalsa20-Poly1305 |
| Mensajes y archivos en tránsito | XChaCha20-Poly1305 |
| Transporte | Servicio onion v3 de Tor, un circuito por contacto |
| Datos en el disco | Argon2id + base de datos cifrada |
| Archivos en el disco | XChaCha20-Poly1305 en bloques de 64 KB |

## Trudy en medio

En los libros de seguridad de redes Trudy es la intrusa que intenta meterse entre Alice y Bob. Se explica a continuación qué consigue en cada caso.

Si Trudy controla el nodo de entrada de Alice ve que su IP usa Tor y en qué momento, pero no a dónde va ni lo que lleva. Si controla un repetidor intermedio o el punto de encuentro entre los dos, solo ve celdas cifradas por Tor. Nodo de salida no hay ninguno que controlar, porque el tráfico no sale de la red.

Aunque Trudy consiguiera quitar todas las capas de Tor, debajo seguiría el cifrado del saludo de Enigmessage, y sin las claves de Alice o de Bob no puede leer nada.

Si lo que intenta es hacerse pasar por Bob, le falta la clave de identidad de Bob. La firma no cuadra y Enigmessage corta la conexión. Para estar seguros del todo, cada contacto tiene un número de seguridad que Alice y Bob pueden comparar en persona o por teléfono. Si coincide, nadie se ha metido en medio.

## Hasta dónde llega

Ningún programa es imposible de romper y aquí no se promete eso. Se explica a continuación lo que hay que tener en cuenta.

La parte post-cuántica protege el secreto de las conversaciones, pero las firmas Ed25519 no son post-cuánticas. Eso solo importaría si alguien con un ordenador cuántico intentara suplantar a un contacto en directo, no para leer lo que ya se ha mandado.

El nodo de entrada de Tor ve que se usa Tor y cuándo. Si eso es un problema hay que usar puentes de Tor, que esta versión todavía no trae.

Si alguien se hace con el dispositivo desbloqueado y con la sesión abierta, puede leer lo que se ve en pantalla. En Android las capturas de pantalla están bloqueadas, pero en Linux y en Windows no hay forma de impedirlas.

Cuando se desvincula un dispositivo, la lista nueva llega a los contactos que estén conectados en ese momento. Los demás la reciben cuando vuelven a hablar con la cuenta, y hasta entonces todavía aceptan el dispositivo quitado. Es lo que tiene un sistema sin servidor.

En Windows el programa se instala en la carpeta del propio usuario, sin pedir permisos de administrador. Eso quiere decir que otro programa que ya corra con ese usuario podría cambiar sus ficheros.

Al analizar un archivo recibido se consulta su huella SHA-256 por Tor en CIRCL, OTX y YARAify. El archivo nunca sale del equipo y no se usa ninguna clave de API, porque una clave es una cuenta y ataría al usuario con todo lo que recibe. Que un archivo sea conocido en CIRCL no quiere decir que sea inofensivo, solo que es un programa que existe y está catalogado. Por eso los ejecutables piden confirmación siempre. Enigmessage nunca abre los archivos, solo los guarda donde se le diga.

## Recorrido por la aplicación

Al crear la cuenta se elige el nombre que verán los contactos y una contraseña. La contraseña cifra todos los datos del equipo y no se guarda en ningún sitio, si se olvida no hay forma de recuperarlos.

<img src="capturas/cuenta.png" width="360" alt="Crear la cuenta">

Seguidamente Enigmessage arranca Tor y se conecta. Mientras tanto los dos encapuchados dan vueltas.

<img src="capturas/arranque.gif" width="360" alt="Arranque y conexión a Tor">

Para añadir a alguien, uno enseña su código y el otro lo escanea o pega el enlace. Al otro lado le llega la solicitud junto con el número de seguridad.

![Emparejar a Alice y Bob](capturas/emparejamiento.gif)

Los archivos llegan como una oferta. Antes de guardarlos se puede consultar su huella por Tor para saber si es algo conocido como malicioso.

![Mandar y analizar un archivo](capturas/fichero.gif)

Hay dos aspectos, Clásico y Estándar, cada uno en claro y en oscuro, y la aplicación está en 14 idiomas.

<img src="capturas/temas.png" width="460" alt="Aspecto Clásico y Estándar, claro y oscuro"> <img src="capturas/idiomas.gif" width="260" alt="Los 14 idiomas">

En las opciones se elige si se cifran los archivos guardados, qué enseñan las notificaciones y se puede renovar la conexión a Tor.

<img src="capturas/opciones.png" width="560" alt="Opciones">

Las capturas son de la versión de Debian, con dos cuentas de prueba creadas solo para esto. En Android no hay capturas porque la aplicación las bloquea a propósito.

## Instalación

Todo se descarga desde la página de [versiones](https://github.com/zil00g/enigmessage/releases/latest).

| Archivo | Para |
|---|---|
| `Enigmessage-1.0.2-android.apk` | Móviles con Android 8 o superior |
| `Enigmessage-1.0.2-debian-amd64.deb` | Debian 13 o superior de 64 bits |
| `Enigmessage-1.0.2-instalador-windows.exe` | Windows de 64 bits, probado en Windows 10 |
| `Enigmessage-1.0.2-codigo-fuente.tar.gz` | El código de esta versión |

### Android

Se descarga el `.apk` en el móvil y se abre. Android pedirá permiso para instalar aplicaciones de fuera de la tienda, hay que darlo solo para esa instalación. Tor ya va dentro de la aplicación.

### Debian

Desde la carpeta de descarga se ejecuta:

```sh
sudo apt install ./Enigmessage-1.0.2-debian-amd64.deb
```

Con esto también se instala el paquete `tor` de Debian, que es el que usa Enigmessage. Para desinstalarlo se usa `sudo apt remove enigmessage`.

### Windows

Se ejecuta el instalador y se siguen los pasos. Windows puede avisar de que el programa no es conocido, porque el instalador no lleva una firma de pago de Microsoft. Para seguir se pulsa en Más información y luego en Ejecutar de todas formas. Tor ya va dentro del instalador.

## Comprobar las descargas

Cada archivo va firmado con mi clave GPG y en la página de cada versión está también `SHA256SUMS`, firmado igual. La huella de la clave es:

```
3945 7779 30D5 1BF1 E3FF  7229 0AB7 30A9 56D3 359D
```

Para comprobar un archivo se baja junto con su `.asc` y se ejecuta:

```sh
gpg --verify Enigmessage-1.0.2-debian-amd64.deb.asc Enigmessage-1.0.2-debian-amd64.deb
```

Para comprobar todas las sumas de una vez se bajan `SHA256SUMS` y `SHA256SUMS.asc` y en la misma carpeta se ejecuta:

```sh
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

El `.apk` va firmado además con el certificado de Android de Enigmessage. Su huella SHA-256 es esta y tiene que coincidir en todas las versiones:

```
01:57:83:E0:0D:EA:35:78:37:F2:E5:9A:CF:F4:A7:41:70:8D:2D:8B:D4:90:A7:97:09:29:D7:C6:BF:63:A4:C4
```

## Cómo está hecho

Está escrito en Kotlin. El núcleo con el cifrado, la red y la base de datos es el mismo para las tres plataformas, y encima va una interfaz con Jetpack Compose en Android y con Compose Multiplatform en Debian y Windows.

- Cifrado: libsodium mediante Lazysodium, y BouncyCastle para ML-KEM-768
- Red: Tor, con tor-android en el móvil, el paquete `tor` en Debian y el Tor Expert Bundle en Windows
- Base de datos: SQLCipher en Android y SQLite cifrado en formato SQLCipher 4 en el escritorio
- Códigos QR: ZXing

El código no está ofuscado. La lista completa de componentes de terceros y sus licencias está en [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt).

## Compilar desde el código

Hace falta el JDK 21 y el SDK de Android. Para pasar las pruebas del núcleo y del escritorio se ejecuta:

```sh
./gradlew :core:test :desktop:test
```

El `.deb` se compila con:

```sh
./gradlew :desktop:distDeb
```

El `.apk` se compila con `./gradlew :app:assembleRelease`. Sin una clave de firma propia el `.apk` sale sin firmar y Android no lo instala, por lo que hay que firmarlo con una clave propia. El instalador de Windows se monta desde Linux con `tools/build-windows.sh`, que descarga el JDK y Tor y comprueba la suma y la firma de cada uno antes de usarlos.

## Licencia

Enigmessage es software libre bajo la [GPL versión 3 o posterior](LICENSE). Copyright 2026 zil00g.
