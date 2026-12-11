package common;


public class Task {

    private final String id;
    private final TaskType type;
    private final String content;
    private final int points;
    private final int timeLimit;  
    private final long createdAt;  

    public Task(String id, TaskType type, String content, int points, int timeLimit) {
        this.id = id;
        this.type = type;
        this.content = content;
        this.points = points;
        this.timeLimit = timeLimit;
        this.createdAt = System.currentTimeMillis();
    }

    public String getId() {
        return id;
    }

    public TaskType getType() {
        return type;
    }

    public String getContent() {
        return content;
    }

    public int getPoints() {
        return points;
    }

    public int getTimeLimit() {
        return timeLimit;
    }

    public long getSecondsPassed() {
        return (System.currentTimeMillis() - createdAt) / 1000;
    }

    public long getSecondsLeft() {
        return Math.max(0, timeLimit - getSecondsPassed());
    }


    public Message toMessage() {
        return new Message(Message.TASK)
                .put("id", id)
                .put("taskType", type.name())
                .put("content", content)
                .put("points", points)
                .put("timeLimit", timeLimit);
    }


    public static Task fromMessage(Message msg) {
        String id = msg.get("id");
        String content = msg.get("content");
        if (id == null || id.isEmpty()) {
            throw new IllegalArgumentException("task has no ID");
        }
        if (content == null) {
            throw new IllegalArgumentException("task " + id + " has no content");
        }

        TaskType type;
        try {
            type = TaskType.valueOf(msg.get("taskType"));
        } catch (Exception e) {
            throw new IllegalArgumentException("unknown task type: " + msg.get("taskType"));
        }

        int points = msg.getInt("points", -1);
        int timeLimit = msg.getInt("timeLimit", -1);
        if (points <= 0 || timeLimit <= 0) {
            throw new IllegalArgumentException("points and time limit must be positive numbers");
        }
        return new Task(id, type, content, points, timeLimit);
    }

    @Override
    public String toString() {
        return "[" + id + "] " + type + " - " + type.getDescription() + ": \"" + content + "\" ("
                + points + " pts, " + timeLimit + "s)";
    }
}
