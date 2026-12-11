package coordinator;

import java.io.IOException;
import java.net.BindException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;

import common.Config;
import common.Log;
import common.Message;
import common.Task;


public class CoordinatorService {

  
    private final Map<String, ClientHandler> services = new ConcurrentHashMap<>();
    private final int port;

    public CoordinatorService(int port) {
        this.port = port;
    }

    public static void main(String[] args) {
        Log.init("COORDINATOR");
        int port = Config.COORDINATOR_PORT;
        if (args.length > 0) {
            try {
                port = Integer.parseInt(args[0].trim());
            } catch (NumberFormatException e) {
                Log.error("Invalid port '" + args[0] + "', using " + port);
            }
        }
        new CoordinatorService(port).start();
    }

    public void start() {
        startHeartbeatMonitor();
        startConsole();

        try (ServerSocket serverSocket = new ServerSocket(port)) {
            Log.info("Coordinator started on " + Config.getLocalIp() + ":" + port);
            Log.info("Waiting for services to connect... (type 'list' or 'help')");

            while (true) {
                Socket socket = serverSocket.accept();
                Log.info("New connection from " + socket.getInetAddress().getHostAddress() + ":" + socket.getPort());


                ClientHandler handler = new ClientHandler(socket, this);
                Thread thread = new Thread(handler);
                thread.start();
            }
        } catch (BindException e) {
          
            Log.error("Port " + port + " is already in use by another program. On a Mac this is usually "
                    + "'AirPlay Receiver' (System Settings > General > AirDrop & Handoff).");
            Log.error("Or start on another port, e.g. 'java -cp out coordinator.CoordinatorService " + (port + 1)
                    + "', and give the other services the address IP:" + (port + 1));
        } catch (IOException e) {
            Log.error("Could not run server on port " + port + ": " + e.getMessage());
        }
    }



    public synchronized boolean register(ClientHandler handler, String role, String name) {
        String error = null;
        if (role == null || name == null || name.trim().isEmpty()) {
            error = "Role and name are required";
        } else if (!role.equals(Config.ROLE_TASK) && !role.equals(Config.ROLE_SOLVER) && !role.equals(Config.ROLE_SCORE)) {
            error = "Unknown role: " + role;
        } else if (services.containsKey(name)) {
            error = "Name '" + name + "' is already in use";
        } else if (role.equals(Config.ROLE_SCORE) && getScoreService() != null) {
            error = "A score service is already connected";
        }

        if (error != null) {
            Log.error("Registration refused for " + handler.getIp() + ": " + error);
            handler.send(new Message(Message.REGISTER_FAIL).put("text", error));
            return false;
        }

        handler.setIdentity(role, name);
        services.put(name, handler);
        Log.info("REGISTERED " + role + " '" + name + "' (" + handler.getIp() + "). Total services: " + services.size());
        handler.send(new Message(Message.REGISTER_OK).put("text", "Welcome " + name + "!"));

        if (role.equals(Config.ROLE_SOLVER)) {
            notifyTaskServices("Solver '" + name + "' joined the battle");
        }
        return true;
    }

    public void unregister(ClientHandler handler, String reason) {
        String name = handler.getName();
        if (name == null) {
         
            Log.info("Connection from " + handler.getIp() + " closed before registering - " + reason);
            return;
        }
      
        if (services.remove(name, handler)) {
            Log.info("DISCONNECTED " + handler.getRole() + " '" + name + "' - " + reason + ". Total services: " + services.size());
            if (handler.getRole().equals(Config.ROLE_SOLVER)) {
                notifyTaskServices("Solver '" + name + "' left the battle");
            }
        }
    }

  

    public void route(ClientHandler from, Message msg) {
        switch (msg.getType()) {
            case Message.TASK:
                routeTask(from, msg);
                break;
            case Message.ANSWER:
                routeAnswer(from, msg);
                break;
            case Message.RESULT:
                routeResult(from, msg);
                break;
            default:
                Log.error("Unknown message type '" + msg.getType() + "' from '" + from.getName() + "'");
                from.sendError("Unknown message type: " + msg.getType());
        }
    }


    private void routeTask(ClientHandler from, Message msg) {
        if (!from.getRole().equals(Config.ROLE_TASK)) {
            from.sendError("Only a TASK_SERVICE can send tasks");
            return;
        }

        Task task;
        try {
            task = Task.fromMessage(msg);
        } catch (IllegalArgumentException e) {
            Log.error("Invalid task from '" + from.getName() + "': " + e.getMessage());
            from.sendError("Invalid task: " + e.getMessage());
            return;
        }

        ClientHandler score = getScoreService();
        List<ClientHandler> solvers = getServicesByRole(Config.ROLE_SOLVER);
        if (score == null) {
            Log.error("Task " + task.getId() + " NOT sent: score service is not connected");
            from.sendError("Score service is not connected, task " + task.getId() + " was not sent");
            return;
        }
        if (solvers.isEmpty()) {
            Log.error("Task " + task.getId() + " NOT sent: no solver is connected");
            from.sendError("No solver is connected, task " + task.getId() + " was not sent");
            return;
        }

        score.send(msg);
        for (ClientHandler solver : solvers) {
            solver.send(msg);
        }
        Log.info("TASK " + task.getId() + " (" + task.getType() + ") from '" + from.getName() + "' -> solvers "
                + names(solvers) + " + score service");
        from.send(new Message(Message.INFO).put("text", "Task " + task.getId() + " was sent to "
                + solvers.size() + " solver(s): " + names(solvers)));
    }


    private void routeAnswer(ClientHandler from, Message msg) {
        if (!from.getRole().equals(Config.ROLE_SOLVER)) {
            from.sendError("Only a SOLVER can send answers");
            return;
        }
        if (msg.get("taskId") == null || msg.get("answer") == null) {
            from.sendError("An answer must contain taskId and answer");
            return;
        }

        ClientHandler score = getScoreService();
        if (score == null) {
            Log.error("Answer from '" + from.getName() + "' could not be checked: score service is not connected");
            from.sendError("Score service is not available, your answer for task " + msg.get("taskId") + " was not checked");
            return;
        }

        msg.put("player", from.getName()); 
        score.send(msg);
        Log.info("ANSWER for task " + msg.get("taskId") + " from '" + from.getName() + "' -> score service");
    }

   
    private void routeResult(ClientHandler from, Message msg) {
        if (!from.getRole().equals(Config.ROLE_SCORE)) {
            from.sendError("Only the SCORE_SERVICE can send results");
            return;
        }

        String player = msg.get("player");
        ClientHandler solver = player == null ? null : services.get(player);
        if (solver != null) {
            solver.send(msg);
        } else {
            Log.error("Solver '" + player + "' is not connected anymore, result could not be delivered");
        }
        for (ClientHandler taskService : getServicesByRole(Config.ROLE_TASK)) {
            taskService.send(msg);
        }
        Log.info("RESULT task " + msg.get("taskId") + " for '" + player + "': " + msg.get("status")
                + " (+" + msg.get("points") + " pts)");
    }



   
    private void startHeartbeatMonitor() {
        Thread monitor = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
                long now = System.currentTimeMillis();
                for (ClientHandler handler : services.values()) {
                    long silentFor = now - handler.getLastSeen();
                    if (silentFor > Config.HEARTBEAT_TIMEOUT) {
         
                        unregister(handler, "no heartbeat for " + (silentFor / 1000) + "s");
                        handler.close();
                    }
                }
            }
        }, "heartbeat-monitor");
        monitor.setDaemon(true);
        monitor.start();
    }



    private ClientHandler getScoreService() {
        List<ClientHandler> list = getServicesByRole(Config.ROLE_SCORE);
        return list.isEmpty() ? null : list.get(0);
    }

    private List<ClientHandler> getServicesByRole(String role) {
        List<ClientHandler> result = new ArrayList<>();
        for (ClientHandler handler : services.values()) {
            if (role.equals(handler.getRole())) {
                result.add(handler);
            }
        }
        return result;
    }

    private void notifyTaskServices(String text) {
        for (ClientHandler taskService : getServicesByRole(Config.ROLE_TASK)) {
            taskService.send(new Message(Message.INFO).put("text", text));
        }
    }

    private String names(List<ClientHandler> list) {
        List<String> names = new ArrayList<>();
        for (ClientHandler handler : list) {
            names.add(handler.getName());
        }
        return String.join(", ", names);
    }

    
    private void startConsole() {
        Thread console = new Thread(() -> {
            Scanner sc = new Scanner(System.in);
            while (sc.hasNextLine()) {
                String command = sc.nextLine().trim().toLowerCase();
                if (command.equals("list")) {
                    printServices();
                } else if (command.equals("help")) {
                    System.out.println("Commands: list (show connected services), exit");
                } else if (command.equals("exit")) {
                    Log.info("Coordinator stopped");
                    System.exit(0);
                } else if (!command.isEmpty()) {
                    System.out.println("Unknown command. Type 'help'.");
                }
            }
        }, "console");
        console.setDaemon(true);
        console.start();
    }

    private void printServices() {
        long now = System.currentTimeMillis();
        System.out.println("------ Connected services (" + services.size() + ") ------");
        for (ClientHandler h : services.values()) {
            System.out.printf("  %-14s %-15s %-16s last message %ds ago%n",
                    h.getRole(), h.getName(), h.getIp(), (now - h.getLastSeen()) / 1000);
        }
        System.out.println("------------------------------------------");
    }
}
