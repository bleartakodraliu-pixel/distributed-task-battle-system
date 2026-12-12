package solver;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.ArrayList;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

import common.Config;
import common.CoordinatorClient;
import common.Log;
import common.Message;
import common.ScoreboardRemote;
import common.Task;


// Solver Service me dritare (Swing). Perdor te njejtin protokoll si SolverService ne terminal.
// Swing lejon ndryshimin e dritares vetem nga nje thread (EDT), prandaj mesazhet qe vijne
// nga "listener-thread" kalojne ne dritare me SwingUtilities.invokeLater.
public class SolverGui {

    private static final Color GREEN = new Color(27, 128, 62);
    private static final Color RED = new Color(190, 35, 35);
    private static final Color ORANGE = new Color(190, 100, 0);
    private static final Color GRAY = new Color(90, 90, 90);

    private final String playerName;
    private final String scoreHost;
    private final CoordinatorClient client;

    // Lista perdoret vetem nga EDT, prandaj nuk ka nevoje per sinkronizim
    private final List<Task> pendingTasks = new ArrayList<>();
    private final TaskTableModel tableModel = new TaskTableModel();

    private final JFrame frame = new JFrame();
    private final JLabel connectionLabel = new JLabel("Connecting...");
    private final JLabel totalLabel = new JLabel("My points: -");
    private final JTable table = new JTable(tableModel);
    private final JLabel questionLabel = new JLabel(" ");
    private final JTextField answerField = new JTextField();
    private final JButton sendButton = new JButton("Send answer");
    private final JButton scoreboardButton = new JButton("Scoreboard (RMI)");
    private final JLabel resultLabel = new JLabel("No results yet", JLabel.CENTER);
    private final JTextArea history = new JTextArea(7, 60);

    public SolverGui(String coordinatorAddress, String playerName, String scoreHost) {
        this.playerName = playerName;
        this.scoreHost = scoreHost;
        this.client = new CoordinatorClient(coordinatorAddress, Config.ROLE_SOLVER, playerName,
                msg -> SwingUtilities.invokeLater(() -> onMessage(msg)));
    }

    public static void main(String[] args) {
        Log.init("SOLVER GUI");
        // Pa kete, thirrja e pare RMI mund te vonohet disa sekonda derisa Java gjen emrin e laptopit
        System.setProperty("java.rmi.server.hostname", Config.getLocalIp());
        SwingUtilities.invokeLater(() -> {
            String[] settings = args.length >= 2 ? args : askSettings(args.length == 1 ? args[0] : "localhost");
            if (settings == null) {
                System.exit(0);
            }
            String scoreHost = settings.length > 2 && !settings[2].isEmpty()
                    ? settings[2] : Config.hostOf(settings[0]);
            Log.init("SOLVER " + settings[1]);
            new SolverGui(settings[0], settings[1], scoreHost).start();
        });
    }

    private static String[] askSettings(String defaultAddress) {
        JTextField address = new JTextField(defaultAddress, 16);
        JTextField name = new JTextField("player1", 16);
        JTextField score = new JTextField(16);
        JPanel panel = new JPanel(new GridLayout(0, 1, 0, 4));
        panel.add(new JLabel("Coordinator IP (or IP:port)"));
        panel.add(address);
        panel.add(new JLabel("Your player name"));
        panel.add(name);
        panel.add(new JLabel("Score service IP (empty = same as coordinator)"));
        panel.add(score);
        while (true) {
            int choice = JOptionPane.showConfirmDialog(null, panel, "Connect to battle",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                return null;
            }
            if (!address.getText().isBlank() && !name.getText().isBlank()) {
                return new String[] {address.getText().trim(), name.getText().trim(), score.getText().trim()};
            }
        }
    }

    private void start() {
        buildWindow();
        new Timer(500, e -> refresh()).start();
        // connect() mund te prese deri 3 sekonda, prandaj nuk thirret nga EDT
        new Thread(client::start, "connect-thread").start();
    }


    private void onMessage(Message msg) {
        switch (msg.getType()) {
            case Message.REGISTER_OK:
                Log.info("Registered at coordinator as '" + playerName + "' (GUI)");
                addHistory("Registered at coordinator as '" + playerName + "'");
                break;
            case Message.TASK:
                receiveTask(msg);
                break;
            case Message.RESULT:
                showResult(msg);
                break;
            case Message.ERROR:
                Log.error("Coordinator: " + msg.get("text"));
                setResult("ERROR: " + msg.get("text"), RED);
                addHistory("ERROR: " + msg.get("text"));
                break;
            default:
                Log.info("Received " + msg.getType() + ": " + msg.get("text"));
                addHistory(msg.getType() + ": " + msg.get("text"));
        }
    }

    private void receiveTask(Message msg) {
        Task task;
        try {
            task = Task.fromMessage(msg);
        } catch (IllegalArgumentException e) {
            Log.error("Invalid task received: " + e.getMessage());
            return;
        }
        Log.info("NEW TASK " + task);
        for (int row = pendingTasks.size() - 1; row >= 0; row--) {
            if (pendingTasks.get(row).getId().equals(task.getId())) {
                removeTask(row);
            }
        }
        pendingTasks.add(task);
        int row = pendingTasks.size() - 1;
        tableModel.fireTableRowsInserted(row, row);
        if (table.getSelectedRow() == -1 && answerField.getText().isEmpty()) {
            selectRow(row);
        }
    }

    private void showResult(Message msg) {
        String status = msg.get("status");
        String taskId = msg.get("taskId");
        totalLabel.setText("My points: " + msg.get("total"));
        if ("CORRECT".equals(status)) {
            setResult(taskId + " CORRECT  +" + msg.get("points") + " points", GREEN);
        } else {
            setResult(taskId + " " + status, "WRONG".equals(status) ? RED : ORANGE);
        }
        String line = "Task " + taskId + " " + status + " (+" + msg.get("points") + "): " + msg.get("text")
                + ". Total: " + msg.get("total");
        Log.info(line);
        addHistory(line);
    }

    private void sendAnswer() {
        int row = table.getSelectedRow();
        if (row == -1) {
            setResult("Choose a task from the list first", GRAY);
            return;
        }
        String answer = answerField.getText();
        if (answer.isBlank()) {
            setResult("Write an answer first", GRAY);
            return;
        }
        Task task = pendingTasks.get(row);
        Message answerMsg = new Message(Message.ANSWER).put("taskId", task.getId()).put("answer", answer);
        // Nese s'ka lidhje, task-u mbetet ne liste qe te dergohet pasi te lidhet perseri
        if (!client.isConnected() || !client.send(answerMsg)) {
            Log.error("Not connected to coordinator, answer for " + task.getId() + " was not sent");
            setResult("Not connected, answer for " + task.getId() + " was not sent", RED);
            return;
        }
        Log.info("Sending answer for task " + task.getId() + ": \"" + answer + "\" (after "
                + task.getSecondsPassed() + "s)");
        setResult(task.getId() + " sent, waiting for result...", GRAY);
        answerField.setText("");
        removeTask(row);
        if (!pendingTasks.isEmpty()) {
            selectRow(0);
        }
    }

    // Thirret cdo 500 ms: koha e mbetur, task-et e skaduara dhe gjendja e lidhjes
    private void refresh() {
        for (int row = pendingTasks.size() - 1; row >= 0; row--) {
            Task task = pendingTasks.get(row);
            if (task.getSecondsLeft() == 0) {
                removeTask(row);
                Log.info("Time is up for task " + task.getId() + "! It was not answered.");
                addHistory("Time is up for task " + task.getId() + ", it was not answered");
            }
        }
        if (!pendingTasks.isEmpty()) {
            tableModel.fireTableRowsUpdated(0, pendingTasks.size() - 1);
        }
        boolean connected = client.isConnected();
        connectionLabel.setText(connected ? "Connected" : "Not connected, retrying...");
        connectionLabel.setForeground(connected ? GREEN : RED);
    }

    private void removeTask(int row) {
        // Nese skadon task-u i zgjedhur, nuk zgjidhet tjetri vete: pergjigjja do te shkonte te task-u i gabuar
        if (table.getSelectedRow() == row) {
            table.clearSelection();
        }
        pendingTasks.remove(row);
        tableModel.fireTableRowsDeleted(row, row);
    }

    private void showScoreboard() {
        scoreboardButton.setEnabled(false);
        // Thirrja RMI shkon ne rrjet, prandaj behet ne thread tjeter qe dritarja te mos ngrije
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                Registry registry = LocateRegistry.getRegistry(scoreHost, Config.RMI_REGISTRY_PORT);
                ScoreboardRemote scoreboard = (ScoreboardRemote) registry.lookup(Config.RMI_NAME);
                return scoreboard.getScoreboard().trim() + "\n\nMy points: " + scoreboard.getPoints(playerName);
            }

            @Override
            protected void done() {
                scoreboardButton.setEnabled(true);
                try {
                    JTextArea text = new JTextArea(get());
                    text.setEditable(false);
                    text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 15));
                    JOptionPane.showMessageDialog(frame, text, "Scoreboard via RMI from " + scoreHost,
                            JOptionPane.PLAIN_MESSAGE);
                } catch (Exception e) {
                    Log.error("Could not get scoreboard via RMI from " + scoreHost + ": " + e.getMessage());
                    setResult("Could not get scoreboard via RMI from " + scoreHost, RED);
                }
            }
        }.execute();
    }


    private void buildWindow() {
        JLabel title = new JLabel("SOLVER: " + playerName);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 20f));
        totalLabel.setFont(totalLabel.getFont().deriveFont(Font.BOLD, 16f));
        JPanel status = new JPanel(new GridLayout(2, 1));
        totalLabel.setHorizontalAlignment(JLabel.RIGHT);
        connectionLabel.setHorizontalAlignment(JLabel.RIGHT);
        status.add(totalLabel);
        status.add(connectionLabel);
        JPanel top = new JPanel(new BorderLayout());
        top.add(title, BorderLayout.WEST);
        top.add(status, BorderLayout.EAST);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(28);
        table.setFont(table.getFont().deriveFont(15f));
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);
        int[] widths = {50, 310, 220, 60, 90};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(TaskTableModel.TIME_COLUMN).setCellRenderer(new TimeRenderer());
        table.getSelectionModel().addListSelectionListener(e -> showSelectedTask());
        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Pending tasks"));
        tableScroll.setPreferredSize(new Dimension(760, 220));

        questionLabel.setFont(questionLabel.getFont().deriveFont(15f));
        answerField.setFont(answerField.getFont().deriveFont(16f));
        answerField.addActionListener(e -> sendAnswer());
        sendButton.addActionListener(e -> sendAnswer());
        scoreboardButton.addActionListener(e -> showScoreboard());
        JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
        buttons.add(sendButton);
        buttons.add(scoreboardButton);
        JPanel answerPanel = new JPanel(new BorderLayout(6, 6));
        answerPanel.setBorder(BorderFactory.createTitledBorder("Your answer"));
        answerPanel.add(questionLabel, BorderLayout.NORTH);
        answerPanel.add(answerField, BorderLayout.CENTER);
        answerPanel.add(buttons, BorderLayout.EAST);

        resultLabel.setOpaque(true);
        resultLabel.setForeground(Color.WHITE);
        resultLabel.setBackground(GRAY);
        resultLabel.setFont(resultLabel.getFont().deriveFont(Font.BOLD, 20f));
        resultLabel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        history.setEditable(false);
        history.setLineWrap(true);
        history.setWrapStyleWord(true);
        JScrollPane historyScroll = new JScrollPane(history);
        historyScroll.setBorder(BorderFactory.createTitledBorder("History"));

        JPanel bottom = new JPanel(new BorderLayout(6, 8));
        bottom.add(answerPanel, BorderLayout.NORTH);
        bottom.add(resultLabel, BorderLayout.CENTER);
        bottom.add(historyScroll, BorderLayout.SOUTH);

        JPanel content = new JPanel(new BorderLayout(6, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(top, BorderLayout.NORTH);
        content.add(tableScroll, BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);

        frame.setTitle("Distributed Task Battle System - Solver " + playerName);
        frame.setContentPane(content);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                Log.info("Solver stopped");
                frame.dispose();
                client.stop();
                System.exit(0);
            }
        });
        showSelectedTask();
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
        answerField.requestFocusInWindow();
    }

    private void selectRow(int row) {
        table.setRowSelectionInterval(row, row);
    }

    private void showSelectedTask() {
        int row = table.getSelectedRow();
        if (row == -1 || row >= pendingTasks.size()) {
            questionLabel.setText("Choose a task from the list");
        } else {
            Task task = pendingTasks.get(row);
            questionLabel.setText(task.getId() + " - " + task.getType().getDescription() + ":  " + task.getContent());
        }
    }

    private void setResult(String text, Color color) {
        resultLabel.setText(text);
        resultLabel.setBackground(color);
    }

    private void addHistory(String line) {
        history.append(line + "\n");
        history.setCaretPosition(history.getDocument().getLength());
    }


    private class TaskTableModel extends AbstractTableModel {

        private static final long serialVersionUID = 1L;
        static final int TIME_COLUMN = 4;
        private final String[] columns = {"ID", "Task", "Content", "Points", "Time left"};

        @Override
        public int getRowCount() {
            return pendingTasks.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Task task = pendingTasks.get(row);
            switch (column) {
                case 0:
                    return task.getId();
                case 1:
                    return task.getType().getDescription();
                case 2:
                    return task.getContent();
                case 3:
                    return task.getPoints();
                default:
                    return task.getSecondsLeft() + "s";
            }
        }
    }


    // Koha e mbetur behet e kuqe ne 10 sekondat e fundit
    private class TimeRenderer extends DefaultTableCellRenderer {

        private static final long serialVersionUID = 1L;

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, value, selected, focused, row, column);
            boolean hurry = pendingTasks.get(row).getSecondsLeft() <= 10;
            setFont(getFont().deriveFont(hurry ? Font.BOLD : Font.PLAIN));
            if (!selected) {
                setForeground(hurry ? RED : t.getForeground());
            }
            return this;
        }
    }
}
