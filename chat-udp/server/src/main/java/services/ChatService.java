package services;

import java.io.BufferedWriter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.Gson;

import daos.ChatGroupDaoDB;
import daos.ChatMessageDaoDB;
import model.ChatGroup;
import model.ChatMessage;

/**
 * ChatService
 * - Mantiene presencia (usuarios conectados) y empuja eventos en tiempo real.
 * - Orquesta persistencia de mensajes/llamadas y su fan-out.
 * - Expone utilidades para señalización (ring, call_port vía pushEvent desde el server).
 *
 * NOTA: Este servicio asume que ChatMessageDaoDB tiene:
 *   - void save(ChatMessage m)
 *   - List<ChatMessage> findByChat(String chatId, int limit)
 *   - ChatMessage lastVoice(String chatId)
 * Si aún no los tienes, añade esos métodos al DAO.
 */
public class ChatService {

    private final ChatMessageDaoDB messages = new ChatMessageDaoDB();
    private final ChatGroupDaoDB groups   = new ChatGroupDaoDB();

    // ============= Presencia y push de eventos (username -> writer) =============
    private final Map<String, BufferedWriter> online = new ConcurrentHashMap<>();
    private static final Gson GSON = new Gson();

    /** Registra un usuario en línea y notifica presence ok. */
    public void online(String user, BufferedWriter out) {
        if (user == null || out == null) return;
        online.put(user, out);
        sendJson(out, Map.of("event","presence","data", Map.of("status","ok")));
    }

    /** Marca usuario como offline. */
    public void offline(String user) {
        if (user != null) online.remove(user);
    }

    /** Envía un evento genérico (deliver, ring, call_port, etc.) a un usuario si está online. */
    public void pushEvent(String toUser, String event, Map<String, Object> data) {
        BufferedWriter w = online.get(toUser);
        if (w == null) return;
        sendJson(w, Map.of("event", event, "data", data));
    }

    /** Helper para serializar y escribir una línea JSON. */
    private void sendJson(BufferedWriter w, Map<String, Object> payload) {
        try {
            String json = GSON.toJson(payload);
            w.write(json);
            w.newLine();
            w.flush();
        } catch (Exception e) {
            // Si falla, probablemente el socket cerró.
            e.printStackTrace();
        }
    }

    // ===================== Utilidades de chatId =====================
    /** DM canónico: user:alice|bob (orden alfabético, determinista). */
    public static String dmId(String a, String b) {
        if (a == null || b == null) return "user:unknown";
        return "user:" + ((a.compareTo(b) <= 0) ? (a + "|" + b) : (b + "|" + a));
    }

    /** Empuja un ChatMessage a un usuario conectado (si lo está). */
    private void deliverTo(String username, ChatMessage m) {
        BufferedWriter w = online.get(username);
        if (w == null) return;
        sendJson(w, Map.of(
            "event","deliver",
            "data", Map.of(
                "id",       m.getId(),
                "chatId",   m.getChatId(),
                "type",     m.getType(),     // "text" | "voice_note" | "call_event"
                "from",     m.getFromUser(),
                "ts",       m.getTs(),
                "content",  m.getContent()
            )
        ));
    }

    // ========================= API de grupos =========================
    public ChatGroup createGroup(String name, String owner){
        Integer id = groups.idByName(name);
        if (id == null) {
            ChatGroup g = new ChatGroup(0, name);
            groups.save(g);
            id = g.getId();
        }
        groups.addMember(id, owner);
        return new ChatGroup(id, name);
    }

    public void addToGroup(String name, String username){
        Integer id = groups.idByName(name);
        if (id != null) groups.addMember(id, username);
    }

    public Set<String> members(String name){
        Integer id = groups.idByName(name);
        return id == null ? Set.of() : groups.members(id);
    }

    // ====================== Persistencia cruda ======================
    public ChatMessage logText(String chatId, String from, String text){
        ChatMessage m = new ChatMessage(chatId, "text", from, System.currentTimeMillis(), text);
        messages.save(m);
        return m;
    }

    public ChatMessage logVoice(String chatId, String from, String wavPath){
        ChatMessage m = new ChatMessage(chatId, "voice_note", from, System.currentTimeMillis(), wavPath);
        messages.save(m);
        return m;
    }

    public ChatMessage logCall(String chatId, String from, String status){
        ChatMessage m = new ChatMessage(chatId, "call_event", from, System.currentTimeMillis(), status);
        messages.save(m);
        return m;
    }

    // ================== Operaciones de alto nivel ==================
    /** Texto 1:1. Persiste y entrega a ambos extremos si están conectados. */
    public ChatMessage sendTextToUser(String from, String toUser, String text) {
        String chatId = dmId(from, toUser);
        ChatMessage m = logText(chatId, from, text);
        deliverTo(from, m);
        deliverTo(toUser, m);
        return m;
    }

    /** Texto a grupo. Persiste y entrega a todos los miembros conectados. */
    public ChatMessage sendTextToGroup(String from, String groupName, String text) {
        Integer gid = groups.idByName(groupName);
        if (gid == null) return null;
        String chatId = "group:" + groupName;
        ChatMessage m = logText(chatId, from, text);
        for (String u : groups.members(gid)) deliverTo(u, m);
        return m;
    }

    /**
     * Nota de voz. El chatId debe venir ya canónico:
     *  - DM: "user:alice|bob"
     *  - Grupo: "group:amigos"
     * Guarda y entrega a interesados conectados.
     */
    public ChatMessage saveVoiceNoteTo(String from, String chatId, String wavPath) {
        ChatMessage m = logVoice(chatId, from, wavPath);
        if (chatId.startsWith("group:")) {
            String groupName = chatId.substring(6);
            Integer gid = groups.idByName(groupName);
            if (gid != null) for (String u : groups.members(gid)) deliverTo(u, m);
        } else if (chatId.startsWith("user:")) {
            String[] parts = chatId.substring(5).split("\\|");
            for (String u : parts) deliverTo(u, m);
        }
        return m;
    }

    /** Evento de llamada (inicio/fin) para historizar y notificar. */
    public ChatMessage logAndFanoutCallEvent(String chatId, String from, String status) {
        ChatMessage m = logCall(chatId, from, status); // "CALL_STARTED" | "CALL_ENDED" | "MISSED" | "CALL_ANSWERED"
        if (chatId.startsWith("group:")) {
            String groupName = chatId.substring(6);
            Integer gid = groups.idByName(groupName);
            if (gid != null) for (String u : groups.members(gid)) deliverTo(u, m);
        } else if (chatId.startsWith("user:")) {
            String[] users = chatId.substring(5).split("\\|");
            for (String u : users) deliverTo(u, m);
        }
        return m;
    }

    // ================= Señalización de llamadas =================
    /** Envía 'ring' a 1 usuario. */
    public void ringUser(String toUser, String chatId, String from) {
        pushEvent(toUser, "ring", Map.of("chat", chatId, "from", from));
    }

    /** Envía 'ring' a todos menos 'from' en un grupo. */
    public void ringGroup(String groupName, String from, String chatId) {
        Integer gid = groups.idByName(groupName);
        if (gid == null) return;
        for (String u : groups.members(gid)) {
            if (!u.equals(from)) ringUser(u, chatId, from);
        }
    }

    // ============== Historial / última nota de voz ==============
    public List<ChatMessage> findByChat(String chatId, int limit) {
        return messages.findByChat(chatId, limit);
    }

    public ChatMessage lastVoice(String chatId){
        return messages.lastVoice(chatId);
    }
}