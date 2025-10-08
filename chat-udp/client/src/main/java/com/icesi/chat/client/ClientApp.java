package com.icesi.chat.client;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;

import com.google.gson.Gson;
import com.icesi.chat.client.audio.CapturerUdpSender;
import com.icesi.chat.client.audio.Player;
import com.icesi.chat.client.audio.VoiceNoteRecorder;
import com.icesi.chat.client.models.Command;

/**
 * CLI con:
 * - Ring no-bloqueante (a=contestar, r=rechazar)
 * - Historial por chat canónico (DM user:a|b)
 * - Llamadas UDP sin colisión de puertos
 * - Notas de voz
 */
public class ClientApp {

    private final Scanner in = new Scanner(System.in);
    private final Gson gson = new Gson();

    private TcpClient tcp;
    private String user;
    private String currentChat = "group:amigos";

    // historial: chatIdReal -> líneas
    private final Map<String, List<String>> localHistory = new LinkedHashMap<>();

    // llamada
    private volatile Integer bridgePort = null;
    private final AtomicBoolean callActive = new AtomicBoolean(false);
    private Thread playerThread;
    private Thread captureThread;

    // ring pendiente (se muestra en menú)
    private static class IncomingCall {
        final String chatId;
        final String from;
        IncomingCall(String chatId, String from) { this.chatId = chatId; this.from = from; }
    }
    private volatile IncomingCall pendingCall = null;

    public static void main(String[] args) throws Exception {
        new ClientApp().run(args);
    }

    private void run(String[] args) throws Exception {
        sepBig(); banner(); sep();

        user = (args.length > 0 && !args[0].isBlank()) ? args[0].trim() : prompt("Usuario");
        tcp = new TcpClient("127.0.0.1", 6000);
        tcp.listen(this::onServerLine);

        Command login = new Command();
        login.type = "login";
        login.from = user;
        tcp.sendCommand(login);
        logSys("Conectado como " + user);
        sep();
        help();
        sep();

        while (true) {
            try {
                printMenu();
                String op = promptInline("> ").trim().toLowerCase();
                sep();
                switch (op) {
                    case "0", "q", "quit", "exit" -> { shutdown(); return; }
                    case "1" -> { header("Elegir chat"); selectChat(); pause(); }
                    case "2" -> { header("Enviar texto"); sendText(); pause(); }
                    case "3" -> { header("Nota de voz"); sendVoice(); pause(); }
                    case "4" -> { header("Iniciar llamada"); callStart(); pause(); }
                    case "5" -> { header("Terminar llamada"); callEnd(); pause(); }
                    case "6" -> { header("Crear grupo"); createGroup(); pause(); }
                    case "7" -> { header("Agregar miembro"); addToGroup(); pause(); }
                    case "8" -> { header("Historial local"); showLocalHistory(); pause(); }
                    // nuevas opciones visibles solo si hay ring:
                    case "a" -> { if (pendingCall != null) { header("Contestar llamada"); answerCall(); } else logWarn("No hay llamada entrante."); pause(); }
                    case "r" -> { if (pendingCall != null) { header("Rechazar llamada"); rejectCall(); } else logWarn("No hay llamada entrante."); pause(); }
                    case "h", "help" -> { header("Ayuda"); help(); pause(); }
                    default -> { logWarn("Opción desconocida. Usa 'h' para ver ayuda."); pause(); }
                }
            } catch (Exception ex) {
                logErr(ex.getMessage());
                pause();
            }
        }
    }

    // ===== Menú / Ayuda =====
    private void printMenu() {
        System.out.println("Usuario: " + user + " | Chat actual: " + currentChat + (callActive.get() ? " | 📞 Llamada ACTIVA" : ""));
        if (pendingCall != null) {
            System.out.println("🔔 Llamada entrante de " + pendingCall.from + " en " + pendingCall.chatId + "  →  [a] Contestar  |  [r] Rechazar");
        }
        sepBig();
        System.out.println("1) Elegir chat (user:xxx / group:xxx)");
        sepBig();
        System.out.println("2) Enviar mensaje de texto");
        sepBig();
        System.out.println("3) Enviar nota de voz (segundos)");
        sepBig();
        System.out.println("4) Iniciar llamada");
        sepBig();
        System.out.println("5) Terminar llamada");
        sepBig();
        System.out.println("6) Crear grupo");
        sepBig();
        System.out.println("7) Agregar miembro a grupo");
        sepBig();
        System.out.println("8) Mostrar historial local del chat");
        sepBig();
        System.out.println("h) Ayuda     0) Salir");
    }

    private void help() {
        System.out.println("""
                ───────────────────────── Ayuda ─────────────────────────
                - Usa 'user:nombre' o 'group:nombre' como chat actual.
                - Texto: TCP (persistente).
                - Nota de voz: bytes por TCP tras comando 'send_voice_note'.
                - Llamada: '4' llama; si llega ring, usa 'a' (contestar) o 'r' (rechazar).
                - UDP: socket efímero del cliente (sin colisión).
                - Historial local: se guarda por chat canónico (DM user:a|b).
                ─────────────────────────────────────────────────────────
                """);
    }

    // ===== Acciones =====
    private void selectChat() {
        String sel = prompt("Chat (user:xxx | group:xxx | solo nombre)");
        if (sel.isBlank()) { logWarn("Debes ingresar un nombre o prefijo."); return; }

        if (!sel.startsWith("user:") && !sel.startsWith("group:")) {
            if (sel.equalsIgnoreCase(user)) { logWarn("No puedes abrir chat contigo mismo."); return; }
            sel = sel.trim();
            System.out.print("¿Es un grupo (g) o usuario (u)? ");
            String tipo = in.nextLine().trim().toLowerCase();
            sel = tipo.startsWith("g") ? "group:" + sel : "user:" + sel;
        }
        currentChat = sel.trim();
        sepSmall(); logOk("Chat actual ➜ " + currentChat); sepSmall();
    }

    private void sendText() throws Exception {
        String text = prompt("Texto");
        if (text.isBlank()) return;
        Command c = new Command();
        if (currentChat.startsWith("group:")) {
            c.type = "msg_group"; c.to = currentChat.substring(6);
        } else {
            c.type = "msg_user";  c.to = currentChat.substring(5);
        }
        c.from = user; c.body = text;
        tcp.sendCommand(c);

        // histórico local (chat real)
        String real = realChatIdForHistory(currentChat);
        appendLocal(real, fmtUser(user) + " " + text);
        System.out.println(fmtMine(text));
    }

    private void sendVoice() throws Exception {
        int sec = Integer.parseInt(prompt("Segundos a grabar (ej. 3)"));
        byte[] pcm = new VoiceNoteRecorder().recordSeconds(sec);
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("chat", realChatIdForHistory(currentChat));
        meta.put("bytes", pcm.length);
        Command c = new Command();
        c.type = "send_voice_note"; c.from = user; c.extra = gson.toJson(meta);
        tcp.sendCommand(c);
        tcp.rawOut().write(pcm); tcp.rawOut().flush();

        String real = realChatIdForHistory(currentChat);
        appendLocal(real, fmtUser(user) + " 🎙 (" + pcm.length + " bytes)");
        System.out.println(fmtMine("🎙 (" + pcm.length + " bytes)"));
    }

    private void callStart() throws Exception {
        if (callActive.get()) { logWarn("Ya hay una llamada activa en UDP " + bridgePort); return; }
        Command c = new Command();
        c.type = "call_start"; c.from = user; c.to = currentChat;
        tcp.sendCommand(c);
        logSys("Llamada saliente: esperando 'ring/call_port'...");
    }

    private void callEnd() throws Exception {
        if (!callActive.get()) { logWarn("No hay llamada activa."); return; }
        Command c = new Command();
        c.type = "call_end"; c.from = user; c.to = currentChat;
        tcp.sendCommand(c);
        stopAudio();
        logSys("Llamada finalizada.");
    }

    private void createGroup() throws Exception {
        String name = prompt("Nombre del grupo");
        if (name.isBlank()) return;
        Command c = new Command();
        c.type = "create_group"; c.from = user; c.body = name;
        tcp.sendCommand(c);
        logOk("Solicitado crear grupo '" + name + "'");
    }

    private void addToGroup() throws Exception {
        String name = prompt("Grupo");
        String who  = prompt("Usuario a agregar");
        Command c = new Command();
        c.type = "add_to_group"; c.from = user; c.body = name; c.to = who;
        tcp.sendCommand(c);
        logOk("Solicitado agregar '" + who + "' a '" + name + "'");
    }

    private void showLocalHistory() {
        String real = realChatIdForHistory(currentChat);
        List<String> msgs = localHistory.getOrDefault(real, List.of());
        sepBig();
        System.out.println("──── Historial local: " + real + " ────");
        sepBig();
        if (msgs.isEmpty()) System.out.println("(sin mensajes locales)");
        else msgs.forEach(System.out::println);
    }

    // ===== Contestación/Rechazo de ring =====
    private void answerCall() throws Exception {
        IncomingCall inc = pendingCall;
        if (inc == null) { logWarn("No hay llamada entrante."); return; }
        // Enviar answer_call (body = chatId real)
        Command c = new Command();
        c.type = "answer_call"; c.from = user; c.body = inc.chatId;
        tcp.sendCommand(c);
        logOk("Contestando llamada en " + inc.chatId + "…");
        // fijamos currentChat a ese chat
        currentChat = displayFromReal(inc.chatId);
        pendingCall = null;
        pause();
    }

    private void rejectCall() throws Exception {
        IncomingCall inc = pendingCall;
        if (inc == null) { logWarn("No hay llamada entrante."); return; }
        // No tenemos 'reject' en el server → registramos fin
        Command c = new Command();
        c.type = "call_end"; c.from = user; c.to = inc.chatId.startsWith("group:") ? inc.chatId : displayFromReal(inc.chatId);
        tcp.sendCommand(c);
        logOk("Llamada rechazada.");
        pendingCall = null;
        pause();
    }

    // ===== Recepción servidor =====
    private void onServerLine(String line) {
        try {
            Map<?, ?> evt = gson.fromJson(line, Map.class);
            String event = (String) evt.get("event");
            Object raw = evt.get("data");
            Map<?, ?> data = (raw instanceof Map) ? (Map<?, ?>) raw : gson.fromJson(String.valueOf(raw), Map.class);

            if ("ring".equals(event)) {
                String chatId = (String) data.get("chat");
                String from   = (String) data.get("from");
                pendingCall = new IncomingCall(chatId, from);
                // Notificación visual y badge
                sepSmall();
                System.out.println("🔔 Llamada entrante de " + from + " en " + chatId + ". Usa [a]=contestar, [r]=rechazar.");
                sepSmall();
                return;
            }

            if ("call_port".equals(event)) {
                Double p = (Double) data.get("udpPort");
                bridgePort = (p != null) ? p.intValue() : null;
                if (bridgePort != null) startAudio(bridgePort);
                return;
            }

            if ("deliver".equals(event) || "ack".equals(event)) {
                String from = (String) data.get("from");
                String text = String.valueOf(data.get("content"));
                String type = (String) data.get("type"); // text | voice_note | call_event
                String chatId = data.containsKey("chatId") ? String.valueOf(data.get("chatId")) : null;

                if (chatId == null || "null".equalsIgnoreCase(chatId)) {
                    String to = (String) data.get("to");
                    chatId = (to != null && to.startsWith("group:")) ? to : "user:" + sortedPair(user, from);
                }

                String pretty;
                if ("call_event".equals(type)) {
                    pretty = from + ": " + text;
                } else if ("voice_note".equals(type)) {
                    pretty = from + ": 🎙 " + text;
                } else {
                    boolean mine = user.equals(from);
                    pretty = mine ? fmtMine(text) : fmtOther(from, text);
                }

                appendLocal(chatId, fmtUser(from) + " " + text);
                sepSmall();
                if (chatId.equals(realChatIdForHistory(currentChat))) {
                    System.out.println(pretty);
                } else {
                    System.out.println(notifyBadge(chatId, from, text));
                }
                sepSmall();
                return;
            }

        } catch (Exception ex) {
            sepSmall(); System.out.println("[SVR RAW] " + line); sepSmall();
        }
    }

    // ===== Audio (UDP) =====
    private void startAudio(int port) {
        synchronized (this) {
            if (callActive.get() && Objects.equals(bridgePort, port)) {
                logWarn("Ya existe una llamada activa en UDP " + port);
                return;
            }
            stopAudio();
            bridgePort = port;
            callActive.set(true);
            sepSmall(); System.out.println("[CALL] Conectando a UDP " + port + " ..."); sepSmall();

            final int p = port;
            playerThread = new Thread(() -> {
                try { new Player(p).loop(); } catch (Exception e) { logErr("Player UDP cerrado (" + e.getMessage() + ")"); }
            }, "udp-player-" + p);
            captureThread = new Thread(() -> {
                try { new CapturerUdpSender().streamTo(InetAddress.getByName("127.0.0.1"), p); }
                catch (Exception e) { logErr("Capturer UDP cerrado (" + e.getMessage() + ")"); }
            }, "udp-capture-" + p);

            playerThread.setDaemon(true);
            captureThread.setDaemon(true);
            playerThread.start();
            captureThread.start();

            logOk("Llamada activa en UDP " + p + " (menú 5 para colgar)");
        }
    }

    private void stopAudio() {
        synchronized (this) {
            if (!callActive.get()) return;
            callActive.set(false);
            int oldPort = (bridgePort != null) ? bridgePort : -1;
            bridgePort = null;
            try {
                if (playerThread != null && playerThread.isAlive()) playerThread.interrupt();
                if (captureThread != null && captureThread.isAlive()) captureThread.interrupt();
            } catch (Exception ignored) {}
            playerThread = null; captureThread = null;
            logSys("Cerrando sockets UDP (puerto " + oldPort + ")");
        }
    }

    // ===== Util =====
    private void pause() {
        System.out.println();
        System.out.println("Presiona ENTER para volver al menú...");
        in.nextLine();
        sepBig();
    }

    private String prompt(String label) {
        sepSmall(); System.out.print(label + ": ");
        String ans = in.nextLine().trim();
        sepSmall(); return ans;
    }

    private String promptInline(String label) {
        System.out.print(label);
        return in.nextLine().trim();
    }

    private void appendLocal(String chat, String line) {
        localHistory.computeIfAbsent(chat, k -> new ArrayList<>()).add(line);
    }

    private static String sortedPair(String a, String b) {
        return (a.compareTo(b) <= 0) ? (a + "|" + b) : (b + "|" + a);
    }

    private String realChatIdForHistory(String display) {
        if (display == null) return "unknown";
        if (display.startsWith("group:")) return display;
        if (display.startsWith("user:")) {
            String other = display.substring(5);
            if (other.contains("|")) return display; // ya real
            return "user:" + sortedPair(user, other);
        }
        return display;
    }

    private String displayFromReal(String real) {
        if (real.startsWith("group:")) return real;
        if (real.startsWith("user:")) {
            String users = real.substring(5); // a|b
            String[] ps = users.split("\\|");
            String other = ps[0].equals(user) ? ps[1] : ps[0];
            return "user:" + other;
        }
        return real;
    }

    private void shutdown() throws Exception {
        callEndSilently();
        sep(); System.out.println("Bye!"); sepBig();
    }

    private void callEndSilently() {
        try {
            if (callActive.get()) {
                Command c = new Command();
                c.type = "call_end"; c.from = user; c.to = currentChat;
                tcp.sendCommand(c);
            }
        } catch (Exception ignored) {}
    }

    // UI y logs
    private void banner() {
        System.out.println(
            "┌──────────────────────────────────────────────┐\n" +
            "│               ICESI Chat (CLI)               │\n" +
            "└──────────────────────────────────────────────┘"
        );
    }

    private void header(String title) { sep(); System.out.println(title.toUpperCase()); sep(); }
    private void logSys(String s)  { System.out.println("[SYS] " + s); }
    private void logOk(String s)   { System.out.println("[OK]  " + s); }
    private void logWarn(String s) { System.out.println("[WARN] " + s); }
    private void logErr(String s)  { System.out.println("[ERR] " + s); }

    private String fmtMine(String msg) { return "yo: " + msg; }
    private String fmtOther(String from, String msg){ return from + ": " + msg; }
    private String fmtUser(String u){ return "[" + u + "]"; }
    private String notifyBadge(String chat, String from, String text) {
        String shortTxt = text != null && text.length() > 30 ? text.substring(0, 30) + "…" : text;
        return "[NOTIF] " + chat + "  " + from + ": " + shortTxt;
    }

    private void sep()      { System.out.println("---------------------"); }
    private void sepSmall() { System.out.println("-----"); }
    private void sepBig()   { System.out.println("────────────────────────────────────────"); }
}