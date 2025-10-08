package model;

public class ChatMessage {
    private long id;
    private String chatId;    // "user:alice|bob" o "group:amigos"
    private String type;      // text | voice_note | call_event
    private String fromUser;
    private long ts;
    private String content;   // texto o ruta del .wav o estado de llamada

    public ChatMessage() {}

    public ChatMessage(String chatId, String type, String fromUser, long ts, String content) {
        this.chatId = chatId;
        this.type = type;
        this.fromUser = fromUser;
        this.ts = ts;
        this.content = content;
    }

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getChatId() { return chatId; }
    public void setChatId(String chatId) { this.chatId = chatId; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getFromUser() { return fromUser; }
    public void setFromUser(String fromUser) { this.fromUser = fromUser; }

    public long getTs() { return ts; }
    public void setTs(long ts) { this.ts = ts; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    @Override
    public String toString() {
        return "ChatMessage{id=" + id + ", chatId='" + chatId + "', type='" + type +
                "', from='" + fromUser + "', ts=" + ts + ", content='" + content + "'}";
    }
}