package common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;


public class CoordinatorClient {

    private final String host;
    private final int port;
    private final String role;
    private final String name;
    private final MessageHandler handler;

    private Socket socket;
    private BufferedReader in;
    private PrintWriter out;
    private volatile boolean connected = false;
    private volatile boolean running = true;
    private boolean registeredOnce = false;

    public CoordinatorClient(String coordinatorAddress, String role, String name, MessageHandler handler) {
        this.host = Config.hostOf(coordinatorAddress);
        this.port = Config.portOf(coordinatorAddress);
        this.role = role;
        this.name = name;
        this.handler = handler;
    }

    public void start() {
        connect();

        Thread listener = new Thread(this::listen, "listener-thread");
        listener.setDaemon(true);
        listener.start();

        Thread heartbeat = new Thread(this::sendHeartbeats, "heartbeat-thread");
        heartbeat.setDaemon(true);
        heartbeat.start();
    }

    private synchronized boolean connect() {
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress(host, port), 3000);
    
            s.setSoTimeout(Config.HEARTBEAT_TIMEOUT);
            socket = s;
            in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            out = new PrintWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8), true);
            connected = true;
            Log.info("Connected to coordinator " + host + ":" + port + ", registering as " + role + " '" + name + "'");
            send(new Message(Message.REGISTER).put("role", role).put("name", name));
            return true;
        } catch (IOException e) {
            Log.error("Cannot connect to coordinator " + host + ":" + port + " (" + e.getMessage() + "). Retrying in 3s...");
            return false;
        }
    }


    private void listen() {
        while (running) {
            if (!connected) {
                sleep(3000);
                if (running) {
                    connect();
                }
                continue;
            }
            try {
                String line = in.readLine();
                if (line == null) {
                    throw new IOException("coordinator closed the connection");
                }
                Message msg = Message.fromJson(line);
                if (Message.HEARTBEAT.equals(msg.getType())) {
                    continue; 
                }
                if (Message.REGISTER_FAIL.equals(msg.getType())) {
                    if (registeredOnce) {
                  
                        Log.error("Registration refused: " + msg.get("text")
                                + ". The old connection is probably still open at the coordinator, retrying in 3s...");
                        disconnect();
                        continue;
                    }
                    Log.error("Registration refused: " + msg.get("text"));
                    stop();
                    System.exit(1);
                }
                if (Message.REGISTER_OK.equals(msg.getType())) {
                    registeredOnce = true;
                }
                handler.onMessage(msg);
            } catch (SocketTimeoutException e) {
                if (running) {
                    Log.error("No message from coordinator for " + (Config.HEARTBEAT_TIMEOUT / 1000)
                            + "s, it is probably down or unreachable");
                    disconnect();
                }
            } catch (IOException e) {
                if (running) {
                    Log.error("Lost connection to coordinator: " + e.getMessage());
                    disconnect();
                }
            } catch (IllegalArgumentException e) {
                Log.error("Invalid message received: " + e.getMessage());
            } catch (Exception e) {
                Log.error("Error while handling message: " + e);
            }
        }
    }

    private void sendHeartbeats() {
        while (running) {
            sleep(Config.HEARTBEAT_INTERVAL);
            if (connected) {
                send(new Message(Message.HEARTBEAT));
            }
        }
    }

    public synchronized boolean send(Message msg) {
        if (!connected || out == null) {
            return false;
        }
        out.println(msg.toJson());
        return !out.checkError();
    }

    public boolean isConnected() {
        return connected;
    }

    private synchronized void disconnect() {
        connected = false;
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }

    public void stop() {
        running = false;
        disconnect();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
