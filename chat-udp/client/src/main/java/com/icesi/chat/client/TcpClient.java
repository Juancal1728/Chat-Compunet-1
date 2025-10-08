package com.icesi.chat.client;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.function.Consumer;

import com.google.gson.Gson;
import com.icesi.chat.client.models.Command;

public class TcpClient implements Closeable {
    private final Socket s;
    private final PrintWriter out;
    private final BufferedReader in;

    public TcpClient(String host, int port) throws Exception {
        this.s = new Socket(host, port);
        this.out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"), true);
        this.in  = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
    }

    public void sendCommand(Command cmd) {
        String json = new Gson().toJson(cmd);
        out.println(json);
    }

    public void listen(Consumer<String> rawHandler){
        new Thread(() -> {
            try {
                String line;
                while ((line = in.readLine()) != null) rawHandler.accept(line);
            } catch (Exception ignored) {}
        }, "tcp-listener").start();
    }

    public OutputStream rawOut() {
        try { return s.getOutputStream(); } catch (IOException e) { throw new RuntimeException(e); }
    }

    @Override public void close() throws IOException { s.close(); }
}