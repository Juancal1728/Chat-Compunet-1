package com.icesi.chat.client.models;

public class Command {
    public String type;   // login | create_group | add_to_group | msg_user | msg_group | send_voice_note | call_start | call_end
    public String from;
    public String to;
    public String body;
    public String extra;  // JSON string con metadatos (bytes, chat, etc.)
    public Integer n; // para history (cantidad)

}