package solver;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import common.Config;
import common.CoordinatorClient;
import common.Log;
import common.Message;
import common.ScoreboardRemote;
import common.Task;


public class SolverService {


    private final Map<String, Task> pendingTasks = new ConcurrentHashMap<>();

    private final ExecutorService workers = Executors.newCachedThreadPool();

    private final String playerName;
    private final String scoreHost;
    private final boolean autoMode;
    private CoordinatorClient client;

    public SolverService(String playerName, String scoreHost, boolean autoMode) {
        this.playerName = playerName;
        this.scoreHost = scoreHost;
        this.autoMode = autoMode;
    }

    public static void main(String[] args) {
        Log.init("SOLVER");
        Scanner sc = new Scanner(System.in);
        String coordinatorAddress = Config.getArg(args, 0, sc, "Coordinator IP (or IP:port)", "localhost");
        String name = Config.getArg(args, 1, sc, "Your player name", "player1");
        String scoreHost = Config.getArg(args, 2, sc, "Score service IP (for RMI)", Config.hostOf(coordinatorAddress));
        String mode = Config.getArg(args, 3, sc, "Auto-solve mode? (yes/no)", "no");

        Log.init("SOLVER " + name);
        boolean auto = mode.equalsIgnoreCase("yes") || mode.equalsIgnoreCase("auto");
        new SolverService(name, scoreHost, auto).start(coordinatorAddress, sc);
    }

    public void start(String coordinatorAddress, Scanner sc) {
        client = new CoordinatorClient(coordinatorAddress, Config.ROLE_SOLVER, playerName, this::onMessage);
        client.start();
        sleep(500);
        menu(sc);
    }

   
    private void onMessage(Message msg) {
        switch (msg.getType()) {
            case Message.REGISTER_OK:
                Log.info("Registered at coordinator as '" + playerName + "'" + (autoMode ? " (AUTO MODE)" : ""));
                break;
            case Message.TASK:
                receiveTask(msg);
                break;
            case Message.RESULT:
                showResult(msg);
                break;
            case Message.ERROR:
                Log.error("Coordinator: " + msg.get("text"));
                break;
            default:
                Log.info("Received " + msg.getType() + ": " + msg.get("text"));
        }
    }

    private void receiveTask(Message msg) {
        Task task = Task.fromMessage(msg);
        pendingTasks.put(task.getId(), task);
        Log.info("NEW TASK " + task);
        workers.submit(new TaskWorker(task, this, autoMode));
    }

    private void showResult(Message msg) {
        String status = msg.get("status");
        if ("CORRECT".equals(status)) {
            Log.info("Task " + msg.get("taskId") + " CORRECT! +" + msg.get("points") + " points. Your total: " + msg.get("total"));
        } else {
            Log.info("Task " + msg.get("taskId") + " " + status + ": " + msg.get("text") + ". Your total: " + msg.get("total"));
        }
    }

  
    public void submitAnswer(String taskId, String answer) {
   
        Task task = pendingTasks.remove(taskId);
        if (task == null) {
            Log.error("Task " + taskId + " is not pending anymore (expired or already answered)");
            return;
        }
        sendAnswer(taskId, answer, "after " + task.getSecondsPassed() + "s");
    }


    public void submitAnswer(Task task, String answer) {
        if (pendingTasks.remove(task.getId(), task)) {
            sendAnswer(task.getId(), answer, "after " + task.getSecondsPassed() + "s");
        }
    }

    private void sendAnswer(String taskId, String answer, String note) {
        Message answerMsg = new Message(Message.ANSWER).put("taskId", taskId).put("answer", answer);
        Log.info("Sending answer for task " + taskId + ": \"" + answer + "\" (" + note + ")");
        if (!client.send(answerMsg)) {
            Log.error("Not connected to coordinator, answer for " + taskId + " was not sent");
        }
    }


    public void expireTask(Task task) {
        if (pendingTasks.remove(task.getId(), task)) {
            Log.info("Time is up for task " + task.getId() + "! It was not answered.");
        }
    }

    public boolean isPending(Task task) {
        return pendingTasks.get(task.getId()) == task;
    }



    private void menu(Scanner sc) {
        while (true) {
            System.out.println();
            System.out.println("=========== SOLVER: " + playerName + " ===========");
            System.out.println("1. Show my pending tasks");
            System.out.println("2. Solve a task");
            System.out.println("3. Show scoreboard (RMI)");
            System.out.println("4. TEST: send answer without local checks (DUPLICATE / TIMEOUT / UNKNOWN_TASK)");
            System.out.println("0. Exit");
            System.out.print("Choose: ");
            if (!sc.hasNextLine()) {
                break;
            }
            String choice = sc.nextLine().trim();
            switch (choice) {
                case "1":
                    showPendingTasks();
                    break;
                case "2":
                    solveTask(sc);
                    break;
                case "3":
                    showScoreboard();
                    break;
                case "4":
                    sendAnswerWithoutChecks(sc);
                    break;
                case "0":
                    Log.info("Solver stopped");
                    client.stop();
                    workers.shutdownNow();
                    System.exit(0);
                    break;
                default:
                    System.out.println("Invalid option");
            }
        }
        client.stop();
        workers.shutdownNow();
    }

    private void showPendingTasks() {
        if (pendingTasks.isEmpty()) {
            System.out.println("No pending tasks. Wait for the task service to send some.");
            return;
        }
        System.out.println("------ Pending tasks (" + pendingTasks.size() + ") ------");
        for (Task task : pendingTasks.values()) {
            System.out.println("  " + task + " -> " + task.getSecondsLeft() + "s left");
        }
    }

    private void solveTask(Scanner sc) {
        if (pendingTasks.isEmpty()) {
            System.out.println("No pending tasks.");
            return;
        }
        showPendingTasks();
        System.out.print("Task ID (e.g. T1): ");
        String id = sc.nextLine().trim().toUpperCase();
        Task task = pendingTasks.get(id);
        if (task == null) {
            System.out.println("There is no pending task with ID " + id);
            return;
        }
        System.out.println(task.getType().getDescription() + ": " + task.getContent()
                + "   (" + task.getSecondsLeft() + "s left)");
        System.out.print("Your answer: ");
        String answer = sc.nextLine();
        submitAnswer(id, answer);
    }

   
    private void sendAnswerWithoutChecks(Scanner sc) {
        System.out.print("Task ID (any, e.g. T1): ");
        String id = sc.nextLine().trim().toUpperCase();
        if (id.isEmpty()) {
            System.out.println("Task ID is required");
            return;
        }
        System.out.print("Your answer: ");
        String answer = sc.nextLine();
        pendingTasks.remove(id); 
        sendAnswer(id, answer, "TEST, sent without local checks");
    }

    private void showScoreboard() {
        try {
            Registry registry = LocateRegistry.getRegistry(scoreHost, Config.RMI_REGISTRY_PORT);
            ScoreboardRemote scoreboard = (ScoreboardRemote) registry.lookup(Config.RMI_NAME);
            System.out.println(scoreboard.getScoreboard());
            System.out.println("My points: " + scoreboard.getPoints(playerName));
        } catch (Exception e) {
            Log.error("Could not get scoreboard via RMI from " + scoreHost + ": " + e.getMessage());
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
