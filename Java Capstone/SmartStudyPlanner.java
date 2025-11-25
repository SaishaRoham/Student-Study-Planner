import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Smart Study Planner with Pomodoro & Progress Visualizer
 * Single-file Swing + AWT desktop application.
 *
 * Save as SmartStudyPlanner.java
 */
public class SmartStudyPlanner extends JFrame implements ActionListener {

    // File to persist tasks
    private static final String DATA_FILE = "study_tasks.csv";

    // GUI components
    private DefaultTableModel taskModel;
    private JTable taskTable;
    private JButton addTaskBtn, deleteTaskBtn, saveBtn, loadBtn;
    private JTextField subjectField, taskField, plannedField;
    private JComboBox<String> priorityCombo;

    // Timer controls
    private JLabel timerLabel;
    private JButton startBtn, pauseBtn, stopBtn;
    private JSpinner workSpinner, breakSpinner; // minutes
    private javax.swing.Timer swingTimer; // javax.swing.Timer explicitly
    private int timerSecondsRemaining;
    private boolean onBreak = false;
    private boolean timerRunning = false;

    // Visualization panel
    private ChartPanel chartPanel;

    // internal state: current selected task (row index)
    private int currentTaskRow = -1;
    private final int tickSeconds = 1; // timer tick = 1 second

    public SmartStudyPlanner() {
        setTitle("Smart Study Planner (Pomodoro + Visualizer)");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1000, 650);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(10, 10));

        initComponents();
        loadFromFileOrSample();
        setVisible(true);
    }

    private void initComponents() {
        // Top panel - add task
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        top.setBorder(new EmptyBorder(6, 6, 6, 6));
        top.add(new JLabel("Subject:"));
        subjectField = new JTextField(12);
        top.add(subjectField);
        top.add(new JLabel("Task:"));
        taskField = new JTextField(14);
        top.add(taskField);
        top.add(new JLabel("Planned (min):"));
        plannedField = new JTextField(4);
        top.add(plannedField);
        top.add(new JLabel("Priority:"));
        priorityCombo = new JComboBox<>(new String[]{"High", "Medium", "Low"});
        top.add(priorityCombo);

        addTaskBtn = new JButton("Add Task");
        addTaskBtn.addActionListener(this);
        top.add(addTaskBtn);

        deleteTaskBtn = new JButton("Delete Selected");
        deleteTaskBtn.addActionListener(this);
        top.add(deleteTaskBtn);

        saveBtn = new JButton("Save");
        saveBtn.addActionListener(this);
        top.add(saveBtn);

        loadBtn = new JButton("Load");
        loadBtn.addActionListener(this);
        top.add(loadBtn);

        add(top, BorderLayout.NORTH);

        // Center - task table and chart side-by-side
        JPanel center = new JPanel(new GridLayout(1, 2, 10, 10));

        // Task table
        String[] cols = {"Subject", "Task", "Planned (min)", "Actual (min)", "Priority"};
        taskModel = new DefaultTableModel(cols, 0) {
            @Override
            public boolean isCellEditable(int r, int c) {
                return c != 3; // actual column (index 3) is updated by timer or manual additions
            }
        };
        taskTable = new JTable(taskModel);
        taskTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JScrollPane tableScroll = new JScrollPane(taskTable);
        tableScroll.setBorder(BorderFactory.createTitledBorder("Tasks"));
        center.add(tableScroll);

        // Chart panel (custom painting)
        chartPanel = new ChartPanel();
        chartPanel.setBorder(BorderFactory.createTitledBorder("Time Spent by Subject (minutes)"));
        center.add(chartPanel);

        add(center, BorderLayout.CENTER);

        // Bottom - Pomodoro controls and status
        JPanel bottom = new JPanel(new BorderLayout(8, 8));
        bottom.setBorder(new EmptyBorder(6, 6, 6, 6));

        // Timer controls left
        JPanel leftControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        leftControls.add(new JLabel("Work (min):"));
        workSpinner = new JSpinner(new SpinnerNumberModel(25, 1, 120, 1));
        leftControls.add(workSpinner);
        leftControls.add(new JLabel("Break (min):"));
        breakSpinner = new JSpinner(new SpinnerNumberModel(5, 1, 60, 1));
        leftControls.add(breakSpinner);

        startBtn = new JButton("Start");
        startBtn.addActionListener(this);
        leftControls.add(startBtn);
        pauseBtn = new JButton("Pause");
        pauseBtn.addActionListener(this);
        pauseBtn.setEnabled(false);
        leftControls.add(pauseBtn);
        stopBtn = new JButton("Stop");
        stopBtn.addActionListener(this);
        stopBtn.setEnabled(false);
        leftControls.add(stopBtn);

        bottom.add(leftControls, BorderLayout.WEST);

        // Timer label center
        timerLabel = new JLabel("Timer: 00:00 (Idle)", SwingConstants.CENTER);
        timerLabel.setFont(new Font(Font.MONOSPACED, Font.BOLD, 20));
        bottom.add(timerLabel, BorderLayout.CENTER);

        // Right - quick info
        JPanel rightInfo = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        rightInfo.add(new JLabel("Select a task and press Start to begin Pomodoro."));
        bottom.add(rightInfo, BorderLayout.EAST);

        add(bottom, BorderLayout.SOUTH);

        // Timer setup: tick every second (explicitly javax.swing.Timer)
        swingTimer = new javax.swing.Timer(1000, e -> onTimerTick());

        // Table selection listener: update current task row
        taskTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                currentTaskRow = taskTable.getSelectedRow();
            }
        });

        // Right-click popup for quick add minutes
        JPopupMenu popup = new JPopupMenu();
        JMenuItem addFive = new JMenuItem("Add +5 min actual");
        addFive.addActionListener(ev -> addActualMinutesToSelected(5));
        popup.add(addFive);
        JMenuItem addTen = new JMenuItem("Add +10 min actual");
        addTen.addActionListener(ev -> addActualMinutesToSelected(10));
        popup.add(addTen);
        taskTable.setComponentPopupMenu(popup);
    }

    // Add actual minutes to selected row (useful for manual logging)
    private void addActualMinutesToSelected(int minutes) {
        int r = taskTable.getSelectedRow();
        if (r < 0) {
            JOptionPane.showMessageDialog(this, "Select a task first.");
            return;
        }
        int actual = parseIntSafe(taskModel.getValueAt(r, 3));
        actual += minutes;
        taskModel.setValueAt(actual, r, 3);
        chartPanel.repaint();
    }

    private int parseIntSafe(Object o) {
        if (o == null) return 0;
        try {
            return Integer.parseInt(o.toString());
        } catch (Exception ex) {
            return 0;
        }
    }

    // Button actions
    @Override
    public void actionPerformed(ActionEvent e) {
        Object src = e.getSource();
        if (src == addTaskBtn) {
            addTask();
        } else if (src == deleteTaskBtn) {
            deleteSelectedTask();
        } else if (src == saveBtn) {
            saveToFile();
        } else if (src == loadBtn) {
            loadFromFile();
        } else if (src == startBtn) {
            startTimerForSelection();
        } else if (src == pauseBtn) {
            togglePause();
        } else if (src == stopBtn) {
            stopTimer();
        }
    }

    // Add task from fields
    private void addTask() {
        String subj = subjectField.getText().trim();
        String task = taskField.getText().trim();
        String plannedStr = plannedField.getText().trim();
        String prio = (String) priorityCombo.getSelectedItem();
        if (subj.isEmpty() || task.isEmpty() || plannedStr.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Please fill Subject, Task and Planned minutes.");
            return;
        }
        int planned;
        try {
            planned = Integer.parseInt(plannedStr);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Planned minutes must be a number.");
            return;
        }
        taskModel.addRow(new Object[]{subj, task, planned, 0, prio});
        subjectField.setText("");
        taskField.setText("");
        plannedField.setText("");
        chartPanel.repaint();
    }

    private void deleteSelectedTask() {
        int r = taskTable.getSelectedRow();
        if (r < 0) {
            JOptionPane.showMessageDialog(this, "Select a task to delete.");
            return;
        }
        taskModel.removeRow(r);
        chartPanel.repaint();
    }

    // Start timer for selected task
    private void startTimerForSelection() {
        int r = taskTable.getSelectedRow();
        if (r < 0) {
            JOptionPane.showMessageDialog(this, "Select a task to start the Pomodoro timer.");
            return;
        }
        currentTaskRow = r;
        int workMin = (Integer) workSpinner.getValue();
        onBreak = false;
        timerSecondsRemaining = workMin * 60;
        startTimerState();
    }

    private void startTimerState() {
        if (swingTimer.isRunning()) swingTimer.stop();
        swingTimer.start();
        timerRunning = true;
        startBtn.setEnabled(false);
        pauseBtn.setEnabled(true);
        stopBtn.setEnabled(true);
        updateTimerLabel();
    }

    private void togglePause() {
        if (!timerRunning) return;
        if (swingTimer.isRunning()) {
            swingTimer.stop();
            pauseBtn.setText("Resume");
        } else {
            swingTimer.start();
            pauseBtn.setText("Pause");
        }
    }

    private void stopTimer() {
        if (swingTimer.isRunning()) swingTimer.stop();
        timerRunning = false;
        timerSecondsRemaining = 0;
        onBreak = false;
        startBtn.setEnabled(true);
        pauseBtn.setEnabled(false);
        pauseBtn.setText("Pause");
        stopBtn.setEnabled(false);
        timerLabel.setText("Timer: 00:00 (Stopped)");
    }

    // Each tick (1 sec)
    private void onTimerTick() {
        if (timerSecondsRemaining > 0) {
            timerSecondsRemaining -= tickSeconds;
            updateTimerLabel();
        } else {
            // End of period (work or break)
            swingTimer.stop();
            if (!onBreak && currentTaskRow >= 0 && currentTaskRow < taskModel.getRowCount()) {
                int workMin = (Integer) workSpinner.getValue();
                addActualMinutesToRow(currentTaskRow, workMin);
                JOptionPane.showMessageDialog(this, "Work session completed! Time added to the task's actual minutes.");
            } else if (onBreak) {
                JOptionPane.showMessageDialog(this, "Break finished. Ready for next session.");
            }

            // Toggle state and prepare next period
            onBreak = !onBreak;
            if (onBreak) {
                int breakMin = (Integer) breakSpinner.getValue();
                timerSecondsRemaining = breakMin * 60;
                timerLabel.setText("Break: " + formatSeconds(timerSecondsRemaining));
            } else {
                int workMin = (Integer) workSpinner.getValue();
                timerSecondsRemaining = workMin * 60;
                timerLabel.setText("Work: " + formatSeconds(timerSecondsRemaining));
            }

            chartPanel.repaint();
            // auto-restart next period
            swingTimer.start();
        }
    }

    private void addActualMinutesToRow(int row, int minutes) {
        if (row < 0 || row >= taskModel.getRowCount()) return;
        int cur = parseIntSafe(taskModel.getValueAt(row, 3));
        cur += minutes;
        taskModel.setValueAt(cur, row, 3);
        chartPanel.repaint();
    }

    private void updateTimerLabel() {
        String prefix = onBreak ? "Break: " : "Work: ";
        timerLabel.setText("Timer: " + prefix + formatSeconds(timerSecondsRemaining));
    }

    private String formatSeconds(int sec) {
        int m = sec / 60;
        int s = sec % 60;
        return String.format("%02d:%02d", m, s);
    }

    // Data persistence: save table to CSV
    private void saveToFile() {
        try (BufferedWriter bw = Files.newBufferedWriter(Paths.get(DATA_FILE), StandardCharsets.UTF_8)) {
            bw.write("subject,task,planned,actual,priority");
            bw.newLine();
            for (int i = 0; i < taskModel.getRowCount(); i++) {
                String subj = escapeCsv((String) taskModel.getValueAt(i, 0));
                String task = escapeCsv((String) taskModel.getValueAt(i, 1));
                String planned = String.valueOf(parseIntSafe(taskModel.getValueAt(i, 2)));
                String actual = String.valueOf(parseIntSafe(taskModel.getValueAt(i, 3)));
                String prio = escapeCsv((String) taskModel.getValueAt(i, 4));
                bw.write(String.join(",", subj, task, planned, actual, prio));
                bw.newLine();
            }
            JOptionPane.showMessageDialog(this, "Saved tasks to " + DATA_FILE);
        } catch (IOException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "Failed to save: " + ex.getMessage());
        }
    }

    private void loadFromFile() {
        taskModel.setRowCount(0);
        Path p = Paths.get(DATA_FILE);
        if (!Files.exists(p)) {
            JOptionPane.showMessageDialog(this, "No saved tasks found. Loading sample tasks.");
            loadSample();
            return;
        }
        try (BufferedReader br = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            String line;
            boolean first = true;
            while ((line = br.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                if (first && line.toLowerCase().startsWith("subject,")) {
                    first = false;
                    continue;
                }
                first = false;
                String[] parts = parseCsvLine(line);
                if (parts.length < 5) continue;
                String subj = parts[0];
                String task = parts[1];
                int planned = parseIntSafe(parts[2]);
                int actual = parseIntSafe(parts[3]);
                String prio = parts[4];
                taskModel.addRow(new Object[]{subj, task, planned, actual, prio});
            }
            chartPanel.repaint();
            JOptionPane.showMessageDialog(this, "Loaded tasks from " + DATA_FILE);
        } catch (IOException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this, "Failed to load: " + ex.getMessage());
        }
    }

    private void loadFromFileOrSample() {
        if (Files.exists(Paths.get(DATA_FILE))) loadFromFile();
        else {
            loadSample();
            saveToFile();
        }
    }

    private void loadSample() {
        taskModel.setRowCount(0);
        taskModel.addRow(new Object[]{"Math", "Integrals practice", 60, 0, "High"});
        taskModel.addRow(new Object[]{"DSA", "Array problems", 45, 0, "Medium"});
        taskModel.addRow(new Object[]{"AI", "ML assignment", 90, 0, "High"});
        taskModel.addRow(new Object[]{"Chemistry", "Organic reactions", 40, 10, "Low"});
        chartPanel.repaint();
    }

    // CSV utilities (basic)
    private String escapeCsv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            s = s.replace("\"", "\"\"");
            return "\"" + s + "\"";
        }
        return s;
    }

    private String[] parseCsvLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else inQuotes = false;
                } else cur.append(ch);
            } else {
                if (ch == '"') inQuotes = true;
                else if (ch == ',') {
                    out.add(cur.toString());
                    cur.setLength(0);
                } else cur.append(ch);
            }
        }
        out.add(cur.toString());
        return out.toArray(new String[0]);
    }

    // ChartPanel uses AWT paint to draw a simple bar chart of minutes per subject
    class ChartPanel extends JPanel {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            // aggregate minutes by subject
            Map<String, Integer> bySubject = new LinkedHashMap<>();
            for (int i = 0; i < taskModel.getRowCount(); i++) {
                String subj = (String) taskModel.getValueAt(i, 0);
                int actual = parseIntSafe(taskModel.getValueAt(i, 3));
                bySubject.put(subj, bySubject.getOrDefault(subj, 0) + actual);
            }
            if (bySubject.isEmpty()) {
                g.drawString("No data to display.", 20, 20);
                return;
            }
            // draw bars
            int w = getWidth(), h = getHeight();
            int padding = 40;
            int maxBarHeight = Math.max(40, h - 2 * padding);
            int n = bySubject.size();
            int barWidth = Math.max(30, (w - 2 * padding) / Math.max(1, n * 2));
            int i = 0;
            int maxVal = Collections.max(bySubject.values());
            if (maxVal == 0) maxVal = 1;
            for (Map.Entry<String, Integer> e : bySubject.entrySet()) {
                int x = padding + i * 2 * barWidth;
                int val = e.getValue();
                int barH = (int) ((val / (double) maxVal) * maxBarHeight);
                int y = h - padding - barH;
                g.setColor(Color.getHSBColor((i * 0.12f) % 1.0f, 0.6f, 0.8f));
                g.fillRect(x, y, barWidth, barH);
                g.setColor(Color.BLACK);
                g.drawRect(x, y, barWidth, barH);
                g.drawString(e.getKey(), x, h - padding + 15);
                g.drawString(String.valueOf(val), x, Math.max(12, y - 5));
                i++;
            }
        }
    }

    // Main
    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) { }
        SwingUtilities.invokeLater(SmartStudyPlanner::new);
    }
}
