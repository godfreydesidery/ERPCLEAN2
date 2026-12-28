package com.erp.support;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** A tiny mail server on localhost, without TLS, so sending is tested over a real connection. */
public final class FakeSmtpServer implements AutoCloseable {

    /** What it does with a message. */
    public enum Behaviour {
        ACCEPT,
        REFUSE_RECIPIENT,
        /** Takes the whole message, then drops the connection without an answer. */
        VANISH_AFTER_DATA,
        /** Accepts the message, then drops the connection before the goodbye. */
        ACCEPT_THEN_DROP
    }

    private final ServerSocket socket;
    private final List<String> messages = new CopyOnWriteArrayList<>();
    private volatile Behaviour behaviour = Behaviour.ACCEPT;

    public FakeSmtpServer() {
        try {
            socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread.ofVirtual().start(() -> {
            while (!socket.isClosed()) {
                try {
                    Socket client = socket.accept();
                    Thread.ofVirtual().start(() -> serve(client));
                } catch (IOException closed) {
                    return;
                }
            }
        });
    }

    public int port() {
        return socket.getLocalPort();
    }

    public void behave(Behaviour next) {
        this.behaviour = next;
    }

    /** Every message whose text arrived in full. */
    public List<String> messages() {
        return List.copyOf(messages);
    }

    public void clear() {
        messages.clear();
        behaviour = Behaviour.ACCEPT;
    }

    private void serve(Socket client) {
        try (client; BufferedReader in = new BufferedReader(new InputStreamReader(
                client.getInputStream(), StandardCharsets.UTF_8))) {
            OutputStream out = client.getOutputStream();
            say(out, "220 fake");
            String line;
            while ((line = in.readLine()) != null) {
                String command = line.toUpperCase();
                if (command.startsWith("RCPT") && behaviour == Behaviour.REFUSE_RECIPIENT) {
                    say(out, "550 no such user");
                } else if (command.startsWith("DATA")) {
                    say(out, "354 go");
                    StringBuilder text = new StringBuilder();
                    while ((line = in.readLine()) != null && !line.equals(".")) {
                        text.append(line).append('\n');
                    }
                    messages.add(text.toString());
                    if (behaviour == Behaviour.VANISH_AFTER_DATA) {
                        return;
                    }
                    say(out, "250 accepted");
                    if (behaviour == Behaviour.ACCEPT_THEN_DROP) {
                        return;
                    }
                } else if (command.startsWith("QUIT")) {
                    say(out, "221 bye");
                    return;
                } else {
                    say(out, "250 ok");
                }
            }
        } catch (IOException ignored) {
            // the client went away
        }
    }

    private static void say(OutputStream out, String text) throws IOException {
        out.write((text + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // nothing to do
        }
    }
}
