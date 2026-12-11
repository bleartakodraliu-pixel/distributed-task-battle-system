package solver;

import java.util.Random;

import common.Log;
import common.Task;
import common.TaskSolver;


public class TaskWorker implements Runnable {

    private static final Random random = new Random();

    private final Task task;
    private final SolverService solver;
    private final boolean autoMode;

    public TaskWorker(Task task, SolverService solver, boolean autoMode) {
        this.task = task;
        this.solver = solver;
        this.autoMode = autoMode;
    }

    @Override
    public void run() {
        Log.info("Thread '" + Thread.currentThread().getName() + "' is handling task " + task.getId());
        try {
            if (autoMode) {
                solveAutomatically();
            } else {
                waitForTimeLimit();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void solveAutomatically() throws InterruptedException {
        Thread.sleep(1000 + random.nextInt(4000));

        String answer = TaskSolver.solve(task.getType(), task.getContent());
        if (random.nextInt(4) == 0) {
            answer = answer + "0"; 
        }
        solver.submitAnswer(task, answer);
    }

    private void waitForTimeLimit() throws InterruptedException {
        long limitMs = task.getTimeLimit() * 1000L;
        if (limitMs > 10000) {
            Thread.sleep(limitMs - 10000);
            if (solver.isPending(task)) {
                Log.info("Task " + task.getId() + ": only 10 seconds left!");
            }
            Thread.sleep(10000);
        } else {
            Thread.sleep(limitMs);
        }
        solver.expireTask(task);
    }
}
