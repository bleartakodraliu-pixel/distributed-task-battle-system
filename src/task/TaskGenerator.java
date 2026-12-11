package task;

import java.util.Random;

import common.Task;
import common.TaskType;


public class TaskGenerator {

    private static final String[] WORDS = {
            "socket", "thread", "server", "client", "network", "laptop",
            "message", "distributed", "java", "service", "gateway"
    };
    private static final String[] PALINDROMES = {
            "level", "radar", "kayak", "civic", "anna", "noon", "racecar", "rotor"
    };
    private static final String[] SENTENCES = {
            "Java sockets are used for network communication",
            "Each service runs as a separate application",
            "The coordinator routes messages between services",
            "Threads allow the server to handle many clients at the same time",
            "Distributed systems run on more than one computer",
            "RMI lets us call methods on another laptop"
    };
    private static final String[] OPERATORS = {"+", "-", "*"};

    private final Random random = new Random();
    private int counter = 0;

    public Task randomTask() {
        TaskType[] types = TaskType.values();
        TaskType type = types[random.nextInt(types.length)];
        return createTask(type, randomContent(type));
    }

    public Task createTask(TaskType type, String content) {
        return createTask(type, content, type.getDefaultPoints(), type.getDefaultTimeLimit());
    }


    public synchronized Task createTask(TaskType type, String content, int points, int timeLimit) {
        counter++;
        return new Task("T" + counter, type, content, points, timeLimit);
    }

    public String randomContent(TaskType type) {
        switch (type) {
            case REVERSE:
                return WORDS[random.nextInt(WORDS.length)];
            case PRIME:
                return String.valueOf(2 + random.nextInt(199));
            case SORT:
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < 5; i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(1 + random.nextInt(99));
                }
                return sb.toString();
            case WORD_COUNT:
                return SENTENCES[random.nextInt(SENTENCES.length)];
            case PALINDROME:
                return random.nextBoolean()
                        ? PALINDROMES[random.nextInt(PALINDROMES.length)]
                        : WORDS[random.nextInt(WORDS.length)];
            case MATH:
                return (1 + random.nextInt(20)) + " " + randomOperator() + " "
                        + (1 + random.nextInt(20)) + " " + randomOperator() + " "
                        + (1 + random.nextInt(10));
            default:
                return "";
        }
    }

    private String randomOperator() {
        return OPERATORS[random.nextInt(OPERATORS.length)];
    }
}
