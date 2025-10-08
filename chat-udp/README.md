# 🗨️ Proyecto Final — Chat TCP/UDP (Java)
**Universidad Icesi — Computación e Internet I**  
**Integrantes:**  
- Juan David Calderón  
- Juan Felipe Nieto  
---

## 📘 Descripción general

Este proyecto implementa un **chat distribuido en Java** que cumple con los requerimientos:

1. ✅ Crear grupos de chat  
2. 💬 Enviar mensajes de texto a usuarios o grupos  
3. 🎙️ Enviar notas de voz (grabación en PCM/WAV)  
4. 📞 Realizar llamadas de voz en tiempo real (UDP)  
5. 💾 Guardar historial local de mensajes (texto, audios y eventos)

El sistema combina **TCP** (mensajes y control) y **UDP** (audio en vivo) para lograr comunicación confiable y simultánea.

---

## 🧩 Protocolos utilizados

| Funcionalidad | Protocolo | Descripción |
|----------------|------------|--------------|
| Envío de texto | TCP | Comunicación confiable cliente-servidor |
| Notas de voz | TCP | Se envían los bytes PCM tras el comando `send_voice_note` |
| Llamadas de voz | UDP | Transmisión de audio en tiempo real entre clientes |
| Historial local | Memoria | Se guarda localmente por cada chat activo |

---

## 💡 Principales componentes

### 🖥️ Servidor (`TcpControlServer`)
- Escucha conexiones TCP y gestiona comandos JSON (`login`, `msg_user`, `msg_group`, `send_voice_note`, `call_start`, `answer_call`, `call_end`, `create_group`, `add_to_group`).
- Mantiene presencia y gestiona puentes UDP para llamadas.
- Usa `ChatService` para almacenar mensajes y reenviarlos a clientes conectados.

### 💬 Cliente (`ClientApp`)
- Interfaz de consola con menú interactivo.
- Permite enviar mensajes, notas de voz, iniciar y finalizar llamadas, crear grupos y ver historial local.
- Implementa envío TCP con `TcpClient` y audio UDP mediante `CapturerUdpSender` y `Player`.

### ⚙️ Servicio (`ChatService`)
- Maneja grupos, persistencia en memoria, y fan-out (envío a todos los usuarios conectados).
- Administra usuarios en línea y los eventos “deliver”, “ring” y “call_port”.

---

## 🚀 Ejecución del proyecto

### 🧠 Requisitos
- Java 21 o superior  
- Gradle 8 o superior  
- (Base de datos opcional, **no requerida**)

---

### 1️⃣ Compilar el proyecto
En la raíz del repositorio:
```bash
./gradlew clean build

2️⃣ Iniciar el servidor

./gradlew :server:run

3️⃣ Iniciar clientes (en dos terminales distintas)

Cliente 1:

./gradlew :client:run --args="alice"

Cliente 2:

./gradlew :client:run --args="bob"

