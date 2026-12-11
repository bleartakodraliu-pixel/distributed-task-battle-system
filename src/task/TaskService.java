package task;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Scanner;

import common.Config;
import common.CoordinatorClient;
import common.Log;
import common.Message;
import common.ScoreboardRemote;
import common.Task;
import common.TaskSolver;
import common.TaskType;


public class TaskService {

    private final TaskGenerator generator = new TaskGenerator();
    private CoordinatorClient client;
    private String scoreHost;

    public static void main(String[] args) {
        Log.init("TASK");
        Scanner sc = new Scanner(System.in);
        String coordinatorAddress = Config.getArg(args, 0, sc, "Coordinator IP (or IP:port)", "localhost");
        String scoreHost = Config.getArg(args, 1, sc, "Score service IP (for RMI)", Config.hostOf(coordinatorAddress));
        new TaskService().start(coordinatorAddress, scoreHost, sc);
    }

    public void start(String coordinatorAddress, String scoreHost, Scanner sc) {
        this.scoreHost = scoreHost;
        client = new CoordinatorClient(coordinatorAddress, Config.ROLE_TASK, "task-service", this::onMessage);
        client.start();
        sleep(500); 
        menu(sc);
    }


    private void onMessage(Message msg) {
        switch (msg.getType()) {
            case Message.REGISTER_OK:
                Log.info("Registered at coordinator: " + msg.get("text"));
                break;
            case Message.INFO:
                Log.info("Coordinator: " + msg.get("text"));
                break;
            case Message.ERROR:
                Log.error("Coordinator: " + msg.get("text"));
                break;
            case Message.RESULT:
                Log.info("RESULT task " + msg.get("taskId") + " | player " + msg.get("player") + " | "
                        + msg.get("status") + " | +" + msg.get("points") + " pts | total " + msg.get("total"));
                break;
            default:
                Log.info("Received " + msg.getType());
        }
    }

    private void menu(Scanner sc) {
        while (true) {
            System.out.println();
            System.out.println("=========== TASK SERVICE ===========");
            System.out.println("1. Send a random task");
            System.out.println("2. Create a task (choose type)");
            System.out.println("3. Battle round (send many tasks at once)");
            System.out.println("4. Show scoreboard (RMI)");
            System.out.println("5. Reset scoreboard (RMI)");
            System.out.println("0. Exit");
            System.out.print("Choose: ");
            if (!sc.hasNextLine()) {
                break;
            }
            String choice = sc.nextLine().trim();
            switch (choice) {
                case "1":
                    sendTask(generator.randomTask());
                    break;
                case "2":
                    createTask(sc);
                    break;
                case "3":
                    battleRound(sc);
                    break;
                case "4":
                    showScoreboard();
                    break;
                case "5":
                    resetScoreboard();
                    break;
                case "0":
                    Log.info("Task service stopped");
                    client.stop();
                    System.exit(0);
                    break;
                default:
                    System.out.println("Invalid option");
            }
        }
        client.stop();
    }

    private void createTask(Scanner sc) {
        TaskType[] types = TaskType.values();
        for (int i = 0; i < types.length; i++) {
            System.out.println("  " + (i + 1) + ". " + types[i] + " - " + types[i].getDescription());
        }
        int index = askInt(sc, "Type number", 1) - 1;
        if (index < 0 || index >= types.length) {
            System.out.println("Invalid type");
            return;
        }
        TaskType type = types[index];

        System.out.print("Content (Enter = random): ");
        String content = sc.nextLine().trim();
        if (content.isEmpty()) {
            content = generator.randomContent(type);
        }


        try {
            TaskSolver.solve(type, content);
        } catch (Exception e) {
            System.out.println("Invalid content for " + type + ". Example: " + generator.randomContent(type));
            return;
        }

        int points = askInt(sc, "Points", type.getDefaultPoints());
        int timeLimit = askInt(sc, "Time limit in seconds", type.getDefaultTimeLimit());
        sendTask(generator.createTask(type, content, points, timeLimit));
    }


    private void battleRound(Scanner sc) {
        int count = askInt(sc, "How many tasks", 5);
        Log.info("Starting battle round with " + count + " tasks");
        for (int i = 0; i < count; i++) {
            sendTask(generator.randomTask());
        }
    }

    private void sendTask(Task task) {
        Log.info("Sending task " + task);
        if (!client.send(task.toMessage())) {
            Log.error("Not connected to coordinator, task " + task.getId() + " was not sent");
        }
        sleep(300);
    }


    private ScoreboardRemote getScoreboard() throws Exception {
        Registry registry = LocateRegistry.getRegistry(scoreHost, Config.RMI_REGISTRY_PORT);
        return (ScoreboardRemote) registry.lookup(Config.RMI_NAME);
    }

    private void showScoreboard() {
        try {
            System.out.println(getScoreboard().getScoreboard());
        } catch (Exception e) {
            Log.error("Could not get scoreboard via RMI from " + scoreHost + ": " + e.getMessage());
        }
    }

    private void resetScoreboard() {
        try {
            getScoreboard().reset();
            Log.info("Scoreboard reset via RMI");
        } catch (Exception e) {
            Log.error("Could not reset scoreboard via RMI: " + e.getMessage());
        }
    }



    private int askInt(Scanner sc, String question, int defaultValue) {
        System.out.print(question + " [" + defaultValue + "]: ");
        String line = sc.hasNextLine() ? sc.nextLine().trim() : "";
        if (line.isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(line);
        } catch (NumberFormatException e) {
            System.out.println("Not a number, using " + defaultValue);
            return defaultValue;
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
