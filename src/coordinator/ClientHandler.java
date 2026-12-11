package coordinator;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

import common.Log;
import common.Message;


public class ClientHandler implements Runnable {

    private final Socket socket;
    private final CoordinatorService coordinator;
    private final String ip;
    private PrintWriter out;

    private String role;
    private String name;
    private volatile long lastSeen = System.currentTimeMillis();

    public ClientHandler(Socket socket, CoordinatorService coordinator) {
        this.socket = socket;
        this.coordinator = coordinator;
        this.ip = socket.getInetAddress().getHostAddress();
    }

    @Override
    public void run() {
        String reason = "connection closed by client";
        try {
            socket.setSoTimeout(30000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true);

            String line;
            while ((line = in.readLine()) != null) {
                lastSeen = System.currentTimeMillis();

                Message msg;
                try {
                    msg = Message.fromJson(line);
                } catch (IllegalArgumentException e) {
                    Log.error("Invalid message from " + getDisplayName() + ": " + line);
                    sendError("Invalid message format: " + e.getMessage());
                    continue;
                }

                if (msg.getType().equals(Message.HEARTBEAT)) {
                    send(new Message(Message.HEARTBEAT));
                    continue;
                }

                if (name == null) {
                    if (msg.getType().equals(Message.REGISTER)) {
                        boolean ok = coordinator.register(this, msg.get("role"), msg.get("name"));
                        if (!ok) {
                            reason = "registration refused";
                            break;
                        }
                    } else {
                        sendError("You must send REGISTER first");
                    }
                    continue;
                }

                coordinator.route(this, msg);
            }
        } catch (SocketTimeoutException e) {
            reason = "no messages for 30 seconds";
        } catch (IOException e) {
            reason = "connection lost (" + e.getMessage() + ")";
        } finally {
            coordinator.unregister(this, reason);
            close();
        }
    }

    public synchronized void send(Message msg) {
        if (out != null) {
            out.println(msg.toJson());
        }
    }

    public void sendError(String text) {
        send(new Message(Message.ERROR).put("text", text));
    }

    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
        }
    }

    public void setIdentity(String role, String name) {
        this.role = role;
        this.name = name;
    }

    public String getRole() {
        return role;
    }

    public String getName() {
        return name;
    }

    public String getIp() {
        return ip;
    }

    public long getLastSeen() {
        return lastSeen;
    }

    private String getDisplayName() {
        return name != null ? "'" + name + "'" : ip;
    }
}
