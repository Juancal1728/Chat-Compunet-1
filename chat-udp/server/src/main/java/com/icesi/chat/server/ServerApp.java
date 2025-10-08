package com.icesi.chat.server;

import services.ChatService;

public class ServerApp {
    public static void main(String[] args) throws Exception {
        int tcpPort = 6000;
        int udpBase = 7000;
        System.out.println("[BOOT] Starting chat server...");
        ChatService svc = new ChatService();
        TcpControlServer server = new TcpControlServer(tcpPort, udpBase, svc);
        server.start();
    }
}