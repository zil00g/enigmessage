<div align="center">

<img src="capturas/icono.png" width="96" alt="">

# Enigmessage

[![Version](https://img.shields.io/github/v/release/zil00g/enigmessage?label=version)](https://github.com/zil00g/enigmessage/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/license-GPLv3-blue.svg)](LICENSE)
![Android](https://img.shields.io/badge/Android-8%2B-3DDC84?logo=android&logoColor=white)
![Debian](https://img.shields.io/badge/Debian-amd64-A81D33?logo=debian&logoColor=white)
![Windows](https://img.shields.io/badge/Windows-x64-0078D6)
![Tor](https://img.shields.io/badge/network-Tor-7D4698?logo=torproject&logoColor=white)

[Español](README.md)

</div>

Enigmessage is a person to person messenger with no servers. The two devices talk to each other directly over the Tor network. Every message is encrypted end to end on the device before it goes into the onion network, and it is only decrypted when it reaches the other person's device.

![Alice and Bob talking over Tor](capturas/conversacion.gif)

This app is the graphical evolution of a first version I made for the terminal. It has been a long road, with a lot of tests and many versions that never left my computer, until it became something you can use on a phone, on Debian and on Windows. For that time it was a personal project and in December 2026 I decided to publish it to share it.

It runs on Android, Debian and Windows, and the three of them talk to each other.

The app itself is available in 14 languages. The screenshots are in Spanish because that is my language.

## Contents

- [How it works](#how-it-works)
- [The encryption layers](#the-encryption-layers)
- [Trudy in the middle](#trudy-in-the-middle)
- [What it does not cover](#what-it-does-not-cover)
- [A tour of the app](#a-tour-of-the-app)
- [Install](#install)
- [Check the downloads](#check-the-downloads)
- [How it is built](#how-it-is-built)
- [Build from source](#build-from-source)
- [License](#license)

## How it works

There is no central server that keeps the messages or knows who talks to whom. Each device starts its own Tor and publishes its own `.onion` address. To talk to someone, Enigmessage connects straight to the contact's `.onion` address, always inside the Tor network.

To add a contact you show them a QR code or send them an invite link. The invite expires after 5 minutes and it can only be used once, so if someone sees it later it is useless to them. The safest way is to scan the code in person with the phone.

If the contact is offline, what you write is kept and delivered as soon as they come online. You can send messages, emojis, files and a Campanazo, a bell to get the other person's attention. There are no groups, no calls and no voice notes.

## The encryption layers

A message that Alice sends to Bob goes through several layers. Here they are in the order they are applied.

### Before entering Tor

Every time Alice and Bob connect they do a new handshake. Each side makes one time keys with two algorithms at once. X25519 is the classic one and ML-KEM-768 is post-quantum. The session keys come from mixing both secrets with everything said in the handshake. So to read the conversation you would have to break both algorithms. As long as one of them holds, the message is safe. The post-quantum part is there against recording the traffic today to decrypt it the day quantum computers exist.

Alice and Bob's identities travel inside that handshake already encrypted and signed with Ed25519. Someone watching the connection does not see who talks to whom. Bob also only says who he is if Alice brings a valid pass. That means she is one of his contacts or she has the token from his invite. If she does not, Bob drops the connection without saying anything.

After that each direction of the conversation goes through its own channel encrypted with XChaCha20-Poly1305. Every piece is authenticated and in order, so nothing can be changed, removed or reordered without it being noticed. When the connection closes the keys are wiped from memory. Even if someone gets the device tomorrow, they cannot decrypt what was recorded today.

### Inside Tor

What leaves Enigmessage is already encrypted, and Tor adds its own layers on top, one for each relay on the way. There are about six relays between Alice and Bob and none of them knows both ends. Each contact goes through its own circuit, so conversations cannot be linked to each other.

### Leaving Tor

The message never really leaves Tor. Going from one `.onion` to another there is no exit node to the internet. The Tor on Bob's device removes its layers and hands the message to Enigmessage, still encrypted with the handshake keys. Only Bob's app can open it.

### On disk

The data on each device is stored encrypted with a key derived from the password with Argon2id. That key is not stored anywhere. Each guess of the password costs 512 MB of memory on desktop and 256 MB on the phone. Files sent and received are also stored encrypted with XChaCha20-Poly1305 in numbered blocks, so they cannot be moved or cut without it being noticed.

| Where | What is used |
|---|---|
| Handshake | X25519 + ML-KEM-768, Ed25519 signatures, BLAKE2b, XSalsa20-Poly1305 boxes |
| Messages and files in transit | XChaCha20-Poly1305 |
| Transport | Tor onion service v3, one circuit per contact |
| Data on disk | Argon2id + encrypted database |
| Files on disk | XChaCha20-Poly1305 in 64 KB blocks |

## Trudy in the middle

In network security books Trudy is the intruder who tries to get between Alice and Bob. This is what she gets in each case.

If Trudy runs Alice's entry node she sees that Alice's IP uses Tor and when, but not where it goes or what it carries. If she runs a middle relay or the meeting point between the two, she only sees cells encrypted by Tor. There is no exit node to run, because the traffic never leaves the network.

Even if Trudy could remove every Tor layer, the Enigmessage handshake encryption would still be underneath. Without Alice or Bob's keys she cannot read anything.

If she tries to pass herself off as Bob, she does not have Bob's identity key. The signature does not match and Enigmessage drops the connection. To be fully sure, each contact has a safety number that Alice and Bob can compare in person or on the phone. If it matches, nobody got in the middle.

## What it does not cover

No program is impossible to break and this one does not promise that. This is what you should keep in mind.

The post-quantum part protects the secrecy of the conversations, but the Ed25519 signatures are not post-quantum. That would only matter if someone with a quantum computer tried to impersonate a contact live. It does not help to read what was already sent.

The Tor entry node sees that you use Tor and when. If that is a problem you need Tor bridges, and this version does not have them yet.

If someone gets the device unlocked with the session open, they can read what is on the screen. On Android screenshots are blocked, but on Linux and Windows there is no way to stop them.

When a device is unlinked, the new list reaches the contacts that are online at that moment. The others get it the next time they talk to the account, and until then they still accept the removed device. That comes with having no server.

On Windows the program is installed in the user's own folder, without asking for admin rights. That means another program already running as that user could change its files.

When you analyze a received file, its SHA-256 hash is checked over Tor with CIRCL, OTX and YARAify. The file never leaves the device and no API key is used, because a key is an account and it would tie you to everything you receive. A file being known to CIRCL does not mean it is harmless, only that it is a real catalogued program. That is why executables always ask for confirmation. Enigmessage never opens files. It only saves them where you tell it.

## A tour of the app

When you create the account you pick the name your contacts will see and a password. The password encrypts all the data on the device and it is not stored anywhere. If you forget it there is no way to get the data back.

<img src="capturas/cuenta.png" width="360" alt="Create the account">

Then Enigmessage starts Tor and connects. Meanwhile the two hooded figures spin.

<img src="capturas/arranque.gif" width="360" alt="Start and connect to Tor">

To add someone, one shows their code and the other scans it or pastes the link. The other side gets the request together with the safety number.

![Pairing Alice and Bob](capturas/emparejamiento.gif)

Files arrive as an offer. Before saving them you can check their hash over Tor to know if it is something known as malicious.

![Sending and checking a file](capturas/fichero.gif)

There are two looks, Classic and Standard, each one in light and dark.

<img src="capturas/temas.png" width="460" alt="Classic and Standard, light and dark"> <img src="capturas/idiomas.gif" width="260" alt="The 14 languages">

In the options you choose whether saved files are encrypted and what notifications show, and you can renew the Tor connection.

<img src="capturas/opciones.png" width="560" alt="Options">

The screenshots are from the Debian version, with two test accounts made just for this. There are no Android screenshots because the app blocks them on purpose.

## Install

Everything is on the [releases](https://github.com/zil00g/enigmessage/releases/latest) page.

| File | For |
|---|---|
| `Enigmessage-1.0.3-android.apk` | Phones with Android 8 or newer |
| `Enigmessage-1.0.3-debian-amd64.deb` | Debian 13 or newer, 64 bit |
| `Enigmessage-1.0.3-instalador-windows.exe` | 64 bit Windows, tested on Windows 10 |
| `Enigmessage-1.0.3-codigo-fuente.tar.gz` | The source code of this version |

### Android

Download the `.apk` on the phone and open it. Android will ask for permission to install apps from outside the store. Give it just for this install. Tor is already inside the app.

### Debian

From the download folder run:

```sh
sudo apt install ./Enigmessage-1.0.3-debian-amd64.deb
```

This also installs the Debian `tor` package, which is the one Enigmessage uses. To remove it use `sudo apt remove enigmessage`.

### Windows

Run the installer and follow the steps. Windows may warn that the program is not known, because the installer does not have a paid Microsoft signature. To go on click More info and then Run anyway. Tor is already inside the installer.

## Check the downloads

Every file is signed with my GPG key, and each release also has `SHA256SUMS`, signed the same way. The key fingerprint is:

```
3945 7779 30D5 1BF1 E3FF  7229 0AB7 30A9 56D3 359D
```

To check a file download it together with its `.asc` and run:

```sh
gpg --verify Enigmessage-1.0.3-debian-amd64.deb.asc Enigmessage-1.0.3-debian-amd64.deb
```

To check all the sums at once download `SHA256SUMS` and `SHA256SUMS.asc` and in the same folder run:

```sh
gpg --verify SHA256SUMS.asc SHA256SUMS
sha256sum -c SHA256SUMS --ignore-missing
```

The `.apk` is also signed with the Enigmessage Android certificate. Its SHA-256 fingerprint is this one and it must be the same in every version:

```
01:57:83:E0:0D:EA:35:78:37:F2:E5:9A:CF:F4:A7:41:70:8D:2D:8B:D4:90:A7:97:09:29:D7:C6:BF:63:A4:C4
```

## How it is built

It is written in Kotlin. The core with the encryption, the network and the database is the same for the three platforms. On top there is a Jetpack Compose interface on Android and Compose Multiplatform on Debian and Windows.

- Encryption: libsodium through Lazysodium, and BouncyCastle for ML-KEM-768
- Network: Tor, with tor-android on the phone, the `tor` package on Debian and the Tor Expert Bundle on Windows
- Database: SQLCipher on Android and encrypted SQLite in SQLCipher 4 format on desktop
- QR codes: ZXing

The code is not obfuscated. The full list of third party components and their licenses is in [THIRD-PARTY-NOTICES.txt](THIRD-PARTY-NOTICES.txt).

## Build from source

You need JDK 21 and the Android SDK. To run the core and desktop tests:

```sh
./gradlew :core:test :desktop:test
```

The `.deb` is built with:

```sh
./gradlew :desktop:distDeb
```

The `.apk` is built with `./gradlew :app:assembleRelease`. Without your own signing key the `.apk` comes out unsigned and Android will not install it, so you have to sign it with a key of your own. The Windows installer is put together from Linux with `tools/build-windows.sh`. It downloads the JDK and Tor and checks the sum and the signature of each one before using them.

## License

Enigmessage is free software under the [GPL version 3 or later](LICENSE). Copyright 2026 zil00g.
