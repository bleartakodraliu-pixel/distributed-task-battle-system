package score;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import common.Config;
import common.Log;
import common.ScoreboardRemote;


public class Scoreboard extends UnicastRemoteObject implements ScoreboardRemote {

    private static final long serialVersionUID = 1L;

    private final Map<String, PlayerScore> players = new HashMap<>();
    private final String fileName;

    public Scoreboard(String fileName) throws RemoteException {
        super(Config.RMI_OBJECT_PORT);
        this.fileName = fileName;
        loadFromFile();
    }

 
    public synchronized void addCorrect(String player, int points) {
        PlayerScore p = getOrCreate(player);
        p.points += points;
        p.correct++;
        saveToFile();
    }

    public synchronized void addWrong(String player) {
        getOrCreate(player).wrong++;
        saveToFile();
    }

    @Override
    public synchronized int getPoints(String player) {
        PlayerScore p = players.get(player);
        return p == null ? 0 : p.points;
    }

    @Override
    public synchronized String getScoreboard() {
        List<PlayerScore> list = new ArrayList<>(players.values());
        list.sort((a, b) -> b.points - a.points);

        StringBuilder sb = new StringBuilder();
        sb.append("\n================ SCOREBOARD ================\n");
        sb.append(String.format("%-4s %-15s %7s %8s %6s%n", "#", "Player", "Points", "Correct", "Wrong"));
        sb.append("--------------------------------------------\n");
        if (list.isEmpty()) {
            sb.append("  (no players yet)\n");
        }
        int rank = 1;
        for (PlayerScore p : list) {
            sb.append(String.format("%-4d %-15s %7d %8d %6d%n", rank++, p.name, p.points, p.correct, p.wrong));
        }
        sb.append("============================================\n");
        return sb.toString();
    }

    @Override
    public synchronized void reset() {
        players.clear();
        saveToFile();
        Log.info("Scoreboard was reset");
    }

    private PlayerScore getOrCreate(String player) {
        PlayerScore p = players.get(player);
        if (p == null) {
            p = new PlayerScore(player);
            players.put(player, p);
        }
        return p;
    }


    private void saveToFile() {
        try (PrintWriter writer = new PrintWriter(new FileWriter(fileName))) {
            for (PlayerScore p : players.values()) {
                writer.println(p.name + ";" + p.points + ";" + p.correct + ";" + p.wrong);
            }
        } catch (IOException e) {
            Log.error("Could not save scoreboard to " + fileName + ": " + e.getMessage());
        }
    }

    private void loadFromFile() {
        File file = new File(fileName);
        if (!file.exists()) {
            Log.info("No saved scoreboard found, starting with an empty one");
            return;
        }
        try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(";");
                if (parts.length != 4) {
                    continue;
                }
                PlayerScore p = new PlayerScore(parts[0]);
                p.points = Integer.parseInt(parts[1]);
                p.correct = Integer.parseInt(parts[2]);
                p.wrong = Integer.parseInt(parts[3]);
                players.put(p.name, p);
            }
            Log.info("Loaded scoreboard from " + fileName + " (" + players.size() + " players)");
        } catch (IOException | NumberFormatException e) {
            Log.error("Could not read " + fileName + ": " + e.getMessage());
        }
    }
}
