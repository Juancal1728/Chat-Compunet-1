package com.icesi.chat.server;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

import com.google.gson.Gson;

import model.ChatMessage;
import services.ChatService;

/**
 * Control TCP del chat (JSON por línea).
 * Incluye:
 *  - RING / ANSWER para llamadas
 *  - HISTORY: últimos N mensajes del chat
 *  - LAST_VOICE: última nota de voz del chat en Base64
 */
public class TcpControlServer {

    private final int port;
    private final int udpBase;
    private final ChatService chat;

    private static int acc = 0;
    private static final Semaphore semaphore = new Semaphore(1);

    private final Gson gson = new Gson();
    private final Map<String, PrintWriter> online = new HashMap<>();
    private int nextUdp = 0;

    public TcpControlServer(int port, int udpBase, ChatService chat) {
        this.port = port;
        this.udpBase = udpBase;
        this.chat = chat;
    }

    public void start() throws Exception {
        Executor ex = Executors.newFixedThreadPool(50);
        InetAddress address = Inet4Address.getByName("0.0.0.0");
        final ServerSocket socket = new ServerSocket(port, 200, address);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { socket.close(); } catch (Exception ignored) {}
        }));

        System.out.println("[CTRL] TCP server on " + address.getHostAddress() + ":" + port);

        while (true) {
            Socket sc = socket.accept();
            ex.execute(() -> {
                try { responder(sc); }
                catch (Exception e) { e.printStackTrace(); }
            });
        }
    }

    private void responder(Socket sc) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(sc.getInputStream(), "UTF-8"));
        PrintWriter writer = new PrintWriter(new OutputStreamWriter(sc.getOutputStream(), "UTF-8"), true);

        String currentUser = null;

        String line;
        while ((line = reader.readLine()) != null) {
            Map<?,?> cmd = gson.fromJson(line, Map.class);
            String type = (String) cmd.get("type");

            if ("login".equals(type)) {
                currentUser = (String) cmd.get("from");
                online.put(currentUser, writer);

                semaphore.acquire();
                acc++;
                System.out.println("Cliente #: " + acc + " logged as " + currentUser);
                semaphore.release();

                writer.println(evt("presence", "{\"status\":\"ok\"}"));
                continue;
            }

            if ("create_group".equals(type)) {
                String from = (String) cmd.get("from");
                String group = (String) cmd.get("body");
                chat.createGroup(group, from);
                broadcast(evt("presence", "{\"group\":\""+escape(group)+"\"}"));
                continue;
            }

            if ("add_to_group".equals(type)) {
                String group = (String) cmd.get("body");
                String user = (String) cmd.get("to");
                chat.addToGroup(group, user);
                broadcast(evt("presence", "{\"group\":\""+escape(group)+"\"}"));
                continue;
            }

            if ("msg_user".equals(type)) {
                String from = (String) cmd.get("from");
                String to = (String) cmd.get("to");
                String msg = (String) cmd.get("body");

                String chatId = "user:" + sortedPair(from, to);
                ChatMessage stored = chat.logText(chatId, from, msg);
                send(to, evt("deliver", gson.toJson(toWire(stored))));
                writer.println(evt("ack", gson.toJson(toWire(stored))));
                continue;
            }

            if ("msg_group".equals(type)) {
                String from = (String) cmd.get("from");
                String group = (String) cmd.get("to");
                String msg = (String) cmd.get("body");

                String chatId = "group:" + group;
                ChatMessage stored = chat.logText(chatId, from, msg);
                for (String u : chat.members(group)) if (!u.equals(from)) send(u, evt("deliver", gson.toJson(toWire(stored))));
                writer.println(evt("ack", gson.toJson(toWire(stored))));
                continue;
            }

            if ("send_voice_note".equals(type)) {
                String extra = (String) cmd.get("extra");
                Map<?,?> meta = gson.fromJson(extra, Map.class);
                String chatName = (String) meta.get("chat");
                long bytes = ((Number) meta.get("bytes")).longValue();

                // Normaliza DM "user:bob" -> "user:alice|bob"
                if (chatName != null && chatName.startsWith("user:") && !chatName.contains("|") && currentUser != null) {
                    String other = chatName.substring(5);
                    chatName = "user:" + sortedPair(currentUser, other);
                }

                File audioDir = new File("server_data/audio");
                if (!audioDir.exists()) audioDir.mkdirs();
                String path = new File(audioDir, "vn_" + System.currentTimeMillis() + ".wav").getAbsolutePath();

                try (OutputStream fos = new FileOutputStream(path)) {
                    long remain = bytes;
                    byte[] buf = new byte[4096];
                    InputStream bin = sc.getInputStream();
                    while (remain > 0) {
                        int r = bin.read(buf, 0, (int)Math.min(buf.length, remain));
                        if (r < 0) break;
                        fos.write(buf, 0, r);
                        remain -= r;
                    }
                }

                ChatMessage stored = chat.logVoice(chatName, currentUser, path);
                if (chatName.startsWith("group:")) {
                    String g = chatName.substring(6);
                    for (String u : chat.members(g)) if (!u.equals(currentUser)) send(u, evt("deliver", gson.toJson(toWire(stored))));
                } else {
                    String[] users = chatName.substring(5).split("\\|");
                    for (String u : users) if (!u.equals(currentUser)) send(u, evt("deliver", gson.toJson(toWire(stored))));
                }
                writer.println(evt("ack", gson.toJson(toWire(stored))));
                continue;
            }

            // ------------- Llamada: RING / ANSWER / END -------------
            if ("call_start".equals(type)) {
                String from = (String) cmd.get("from");
                String target = (String) cmd.get("to"); // "user:bob" o "group:amigos"
                String chatId = target.startsWith("group:")
                        ? target
                        : "user:" + sortedPair(from, target.substring(5));

                notifyRing(chatId, from);
                ChatMessage stored = chat.logCall(chatId, from, "CALL_STARTED");
                notifyPeers(chatId, from, stored);
                writer.println(evt("ack", "{\"ok\":true}"));
                continue;
            }

            if ("answer_call".equals(type)) {
                String from = (String) cmd.get("from");
                String chatId = (String) cmd.get("body"); // chatId real

                int udpPort = udpBase + (nextUdp++);
                VoiceCallBridge.get(chatId).ensure(udpPort);

                Map<String,Object> data = new HashMap<>();
                data.put("chat", chatId);
                data.put("udpPort", udpPort);

                // Pares reciben el puerto y se unen
                broadcastCallPort(chatId, gson.toJson(data));

                ChatMessage stored = chat.logCall(chatId, from, "CALL_ANSWERED");
                notifyPeers(chatId, from, stored);
                continue;
            }

            if ("call_end".equals(type)) {
                String from = (String) cmd.get("from");
                String target = (String) cmd.get("to");
                String chatId = target.startsWith("group:")
                        ? target
                        : "user:" + sortedPair(from, target.substring(5));

                VoiceCallBridge.stop(chatId);
                ChatMessage stored = chat.logCall(chatId, from, "CALL_ENDED");
                notifyPeers(chatId, from, stored);
                continue;
            }

            // ---------------- HISTORY ----------------
            if ("history".equals(type)) {
                String chatId = (String) cmd.get("body"); // "group:x" o "user:a|b"
                Number n = cmd.containsKey("n") ? (Number) cmd.get("n") : Integer.valueOf(50);
                var list = chat.findByChat(chatId, n.intValue());
                String itemsJson = gson.toJson(list.stream().map(TcpControlServer::toWire).toArray());
                String data = "{\"chat\":\""+escape(chatId)+"\",\"items\":"+ itemsJson +"}";
                writer.println(evt("history", data));
                continue;
            }

            // --------------- LAST_VOICE ----------------
            if ("last_voice".equals(type)) {
                String chatId = (String) cmd.get("body");
                ChatMessage m = chat.lastVoice(chatId);
                if (m == null) {
                    writer.println(evt("last_voice_b64", "{\"chatId\":\""+escape(chatId)+"\",\"found\":false}"));
                } else {
                    try {
                        byte[] bytes = Files.readAllBytes(new File(m.getContent()).toPath());
                        String b64 = Base64.getEncoder().encodeToString(bytes);
                        Map<String,Object> dto = new LinkedHashMap<>();
                        dto.put("chatId", m.getChatId());
                        dto.put("from", m.getFromUser());
                        dto.put("ts", m.getTs());
                        dto.put("found", true);
                        dto.put("b64", b64);
                        writer.println(evt("last_voice_b64", gson.toJson(dto)));
                    } catch (Exception ex) {
                        writer.println(evt("last_voice_b64", "{\"chatId\":\""+escape(chatId)+"\",\"found\":false}"));
                    }
                }
                continue;
            }

            writer.println(evt("error", "{\"msg\":\"unknown_command\"}"));
        }

        if (currentUser != null) online.remove(currentUser);
        reader.close();
        writer.close();
        sc.close();
    }

    private void notifyRing(String chatId, String from) {
        if (chatId.startsWith("group:")) {
            String g = chatId.substring(6);
            for (String u : chat.members(g)) if (!u.equals(from)) {
                send(u, evt("ring", "{\"chat\":\""+escape(chatId)+"\",\"from\":\""+escape(from)+"\"}"));
            }
        } else {
            String[] users = chatId.substring(5).split("\\|");
            for (String u : users) if (!u.equals(from)) {
                send(u, evt("ring", "{\"chat\":\""+escape(chatId)+"\",\"from\":\""+escape(from)+"\"}"));
            }
        }
    }

    private void broadcastCallPort(String chatId, String jsonData) {
        if (chatId.startsWith("group:")) {
            String g = chatId.substring(6);
            for (String u : chat.members(g)) send(u, evt("call_port", jsonData));
        } else {
            String[] users = chatId.substring(5).split("\\|");
            for (String u : users) send(u, evt("call_port", jsonData));
        }
    }

    private void notifyPeers(String chatId, String from, ChatMessage stored) {
        if (chatId.startsWith("group:")) {
            String g = chatId.substring(6);
            for (String u : chat.members(g)) if (!u.equals(from)) send(u, evt("deliver", gson.toJson(toWire(stored))));
        } else {
            String[] users = chatId.substring(5).split("\\|");
            for (String u : users) if (!u.equals(from)) send(u, evt("deliver", gson.toJson(toWire(stored))));
        }
    }

    private void send(String user, String payload) {
        PrintWriter out = online.get(user);
        if (out != null) out.println(payload);
    }

    private void broadcast(String payload) {
        for (PrintWriter out : online.values()) out.println(payload);
    }

    private static String evt(String e, String data) {
        return "{\"event\":\"" + e + "\",\"data\":" + data + "}";
    }

    private static String escape(String s){ return s.replace("\"","\\\""); }

    private static String sortedPair(String a, String b) {
        return (a.compareTo(b) <= 0) ? a + "|" + b : b + "|" + a;
    }

    private static Map<String, Object> toWire(ChatMessage m) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", m.getId());
        map.put("chatId", m.getChatId());
        map.put("type", m.getType());
        map.put("from", m.getFromUser());
        map.put("ts", m.getTs());
        map.put("content", m.getContent());
        return map;
    }
}