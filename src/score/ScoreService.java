package score;

import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import common.Config;
import common.CoordinatorClient;
import common.Log;
import common.Message;
import common.Task;
import common.TaskSolver;


public class ScoreService {


    private final Map<String, TaskRecord> tasks = new ConcurrentHashMap<>();
    private Scoreboard scoreboard;
    private Registry registry;
    private CoordinatorClient client;


    private static class TaskRecord {
        final Task task;
        final Set<String> answeredBy = ConcurrentHashMap.newKeySet();

        TaskRecord(Task task) {
            this.task = task;
        }
    }

    public static void main(String[] args) {
        Log.init("SCORE");
        Scanner sc = new Scanner(System.in);
        String coordinatorAddress = Config.getArg(args, 0, sc, "Coordinator IP (or IP:port)", "localhost");
        String myIp = Config.getArg(args, 1, sc, "IP of this laptop (for RMI)", Config.getLocalIp());

        ScoreService service = new ScoreService();
        try {
            service.start(coordinatorAddress, myIp);
        } catch (Exception e) {
            Log.error("Could not start score service: " + e.getMessage());
            System.exit(1);
        }
        service.console(sc);
    }

    public void start(String coordinatorAddress, String myIp) throws Exception {

        System.setProperty("java.rmi.server.hostname", myIp);
        scoreboard = new Scoreboard("scoreboard.txt");
        registry = LocateRegistry.createRegistry(Config.RMI_REGISTRY_PORT);
        registry.rebind(Config.RMI_NAME, scoreboard);
        Log.info("RMI scoreboard ready at rmi://" + myIp + ":" + Config.RMI_REGISTRY_PORT + "/" + Config.RMI_NAME);

        client = new CoordinatorClient(coordinatorAddress, Config.ROLE_SCORE, "score-service", this::onMessage);
        client.start();
    }

    private void onMessage(Message msg) {
        switch (msg.getType()) {
            case Message.REGISTER_OK:
                Log.info("Registered at coordinator. Waiting for tasks and answers...");
                break;
            case Message.TASK:
                saveTask(msg);
                break;
            case Message.ANSWER:
                checkAnswer(msg);
                break;
            case Message.ERROR:
                Log.error("Coordinator: " + msg.get("text"));
                break;
            default:
                Log.info("Ignored message " + msg.getType());
        }
    }

    private void saveTask(Message msg) {
        Task task = Task.fromMessage(msg);
        tasks.put(task.getId(), new TaskRecord(task)); 
        Log.info("New task saved " + task);
    }


    private void checkAnswer(Message msg) {
        String taskId = msg.get("taskId");
        String player = msg.get("player");
        String answer = msg.get("answer");

        TaskRecord record = tasks.get(taskId);
        String status;
        String text;
        int points = 0;

        if (record == null) {
            status = "UNKNOWN_TASK";
            text = "Task " + taskId + " does not exist";
        } else if (!record.answeredBy.add(player)) {
            status = "DUPLICATE";
            text = "You already answered task " + taskId;
        } else {
            Task task = record.task;
            long seconds = task.getSecondsPassed();
            try {
                String expected = TaskSolver.solve(task.getType(), task.getContent());
                if (seconds > task.getTimeLimit() + Config.NETWORK_DELAY_TOLERANCE) {
                    status = "TIMEOUT";
                    text = "Too late! Answered after " + seconds + "s (limit " + task.getTimeLimit() + "s)";
                    scoreboard.addWrong(player);
                } else if (TaskSolver.isCorrect(task.getType(), task.getContent(), answer)) {
                    status = "CORRECT";
                    points = task.getPoints();
                    text = "Correct answer in " + seconds + "s";
                    scoreboard.addCorrect(player, points);
                } else {
                    status = "WRONG";
                    text = "Wrong answer '" + answer + "', the correct one was '" + expected + "'";
                    scoreboard.addWrong(player);
                }
            } catch (Exception e) {
                status = "ERROR";
                text = "Task " + taskId + " could not be checked: " + e.getMessage();
            }
        }

        int total = scoreboard.getPoints(player);
        Log.info("Answer of '" + player + "' for task " + taskId + ": \"" + answer + "\" -> " + status
                + " (+" + points + " pts, total " + total + ")");

        Message result = new Message(Message.RESULT)
                .put("taskId", taskId)
                .put("player", player)
                .put("status", status)
                .put("points", points)
                .put("total", total)
                .put("text", text);
        if (!client.send(result)) {
            Log.error("Could not send result to coordinator (not connected)");
        }
    }


    private void console(Scanner sc) {
        System.out.println("Commands: show (scoreboard), reset, exit");
        while (sc.hasNextLine()) {
            String command = sc.nextLine().trim().toLowerCase();
            if (command.equals("show")) {
                System.out.println(scoreboard.getScoreboard());
            } else if (command.equals("reset")) {
                scoreboard.reset();
            } else if (command.equals("exit")) {
                Log.info("Score service stopped");
                client.stop();
                System.exit(0);
            } else if (!command.isEmpty()) {
                System.out.println("Commands: show, reset, exit");
            }
        }
    }
}
