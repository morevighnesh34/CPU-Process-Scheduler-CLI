import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * CPU Process Scheduler (Console CLI) — MCA Data Structures Practical
 *
 * Demonstrates core data structures and algorithms in a pure console Java app:
 * - ArrayList           : Dynamic process storage
 * - Queue (ArrayDeque)  : FCFS FIFO ready queue
 * - PriorityQueue       : Min-heap for SJF, SRTF, Non-preemptive & Preemptive Priority
 * - CircularQueue       : Custom fixed-capacity array ring buffer for Round Robin
 * - ProcessBST          : Custom Binary Search Tree (PID lookup vs Linear Search)
 * - UndoStack           : Custom LIFO snapshot stack for Undo support
 * - Merge Sort vs Bubble Sort comparison on Arrival / Burst / Priority
 */
public class CPUScheduler {
    private static final Scanner SC = new Scanner(System.in, StandardCharsets.UTF_8);
    private static final int MAX_PROCESSES = 100;
    private static final int MAX_UNDO_HISTORY = 50;
    private static final int MAX_GANTT_WIDTH = 94;
    private static final String DEFAULT_CSV = "processes.csv";

    private static final ArrayList<Process> processes = new ArrayList<>();
    private static final ProcessBST processBst = new ProcessBST();
    private static final UndoStack undoStack = new UndoStack(MAX_UNDO_HISTORY);

    private static boolean traceMode = false;
    private static boolean colorMode = System.console() != null;

    // ANSI color palette (used only when colorMode is true)
    private static final String RESET = "\u001B[0m";
    private static final String BOLD = "\u001B[1m";
    private static final String DIM = "\u001B[2m";
    private static final String RED = "\u001B[31m";
    private static final String GREEN = "\u001B[32m";
    private static final String YELLOW = "\u001B[33m";
    private static final String BLUE = "\u001B[34m";
    private static final String MAGENTA = "\u001B[35m";
    private static final String CYAN = "\u001B[36m";
    private static final String[] PROC_COLORS = {CYAN, GREEN, YELLOW, MAGENTA, BLUE};

    // ==================== DATA MODELS ====================

    static class Process {
        int id;
        String name;
        int arrivalTime;
        int burstTime;
        int priority; // smaller number = higher priority

        Process(int id, String name, int arrivalTime, int burstTime, int priority) {
            this.id = id;
            this.name = name;
            this.arrivalTime = arrivalTime;
            this.burstTime = burstTime;
            this.priority = priority;
        }

        Process(Process other) {
            this(other.id, other.name, other.arrivalTime, other.burstTime, other.priority);
        }
    }

    static class Result {
        final Process process;
        final int start;      // first CPU dispatch time
        final int completion;
        final int response;   // first start - arrival
        final int turnaround; // completion - arrival
        final int waiting;    // turnaround - burst

        Result(Process p, int start, int completion) {
            this.process = p;
            this.start = start;
            this.completion = completion;
            this.response = start - p.arrivalTime;
            this.turnaround = completion - p.arrivalTime;
            this.waiting = turnaround - p.burstTime;
        }
    }

    static class Segment {
        final String label;
        final int start;
        int end;

        Segment(String label, int start, int end) {
            this.label = label;
            this.start = start;
            this.end = end;
        }
    }

    static class SearchOutcome {
        final Process process;
        final int comparisons;

        SearchOutcome(Process process, int comparisons) {
            this.process = process;
            this.comparisons = comparisons;
        }
    }

    static class AlgoMetrics {
        final String name;
        final double avgWait;
        final double avgTurnaround;
        final double avgResponse;
        final double utilization;
        final double throughput;

        AlgoMetrics(String name, List<Result> results, List<Segment> timeline) {
            this.name = name;
            int n = results.size();
            this.avgWait = n == 0 ? 0 : results.stream().mapToInt(r -> r.waiting).average().orElse(0);
            this.avgTurnaround = n == 0 ? 0 : results.stream().mapToInt(r -> r.turnaround).average().orElse(0);
            this.avgResponse = n == 0 ? 0 : results.stream().mapToInt(r -> r.response).average().orElse(0);
            int totalTime = timeline.isEmpty() ? 0 : timeline.get(timeline.size() - 1).end - timeline.get(0).start;
            int busyTime = results.stream().mapToInt(r -> r.process.burstTime).sum();
            this.utilization = totalTime == 0 ? 0 : (busyTime * 100.0) / totalTime;
            this.throughput = totalTime == 0 ? 0 : ((double) n) / totalTime;
        }
    }

    // ==================== CUSTOM DATA STRUCTURES ====================

    /** Custom array-based Circular Queue (ring buffer) used by Round Robin. */
    static class CircularQueue {
        private final int[] data;
        private int front = 0;
        private int rear = 0;
        private int size = 0;

        CircularQueue(int capacity) {
            data = new int[capacity];
        }

        boolean isEmpty() {
            return size == 0;
        }

        void offer(int value) {
            if (size == data.length) {
                throw new IllegalStateException("Circular queue overflow");
            }
            data[rear] = value;
            rear = (rear + 1) % data.length;
            size++;
        }

        int poll() {
            if (isEmpty()) {
                throw new NoSuchElementException("Circular queue is empty");
            }
            int value = data[front];
            front = (front + 1) % data.length;
            size--;
            return value;
        }

        String snapshot(List<Process> sorted) {
            if (isEmpty()) return "[]";
            StringBuilder sb = new StringBuilder("[");
            for (int k = 0; k < size; k++) {
                if (k > 0) sb.append(", ");
                sb.append("P").append(sorted.get(data[(front + k) % data.length]).id);
            }
            return sb.append("]").toString();
        }
    }

    /** Custom Binary Search Tree keyed by unique Process ID (PID). */
    static class ProcessBST {
        static class Node {
            Process data;
            Node left, right;

            Node(Process data) {
                this.data = data;
            }
        }

        private Node root;

        void rebuild(List<Process> list) {
            root = null;
            for (Process p : list) {
                root = insert(root, p);
            }
        }

        private Node insert(Node node, Process p) {
            if (node == null) return new Node(p);
            if (p.id < node.data.id) node.left = insert(node.left, p);
            else if (p.id > node.data.id) node.right = insert(node.right, p);
            else node.data = p;
            return node;
        }

        SearchOutcome search(int id) {
            Node curr = root;
            int comparisons = 0;
            while (curr != null) {
                comparisons++;
                if (id == curr.data.id) return new SearchOutcome(curr.data, comparisons);
                curr = id < curr.data.id ? curr.left : curr.right;
            }
            return new SearchOutcome(null, comparisons);
        }

        int height() {
            return height(root);
        }

        private int height(Node node) {
            if (node == null) return 0;
            return 1 + Math.max(height(node.left), height(node.right));
        }

        String inOrderIds() {
            List<String> ids = new ArrayList<>();
            collectInOrder(root, ids);
            return ids.isEmpty() ? "[]" : ids.toString();
        }

        private void collectInOrder(Node node, List<String> out) {
            if (node == null) return;
            collectInOrder(node.left, out);
            out.add("P" + node.data.id);
            collectInOrder(node.right, out);
        }
    }

    /** Custom fixed-capacity LIFO Stack storing deep snapshots for Undo. */
    static class UndoStack {
        static class Entry {
            final String action;
            final List<Process> snapshot;

            Entry(String action, List<Process> snapshot) {
                this.action = action;
                this.snapshot = snapshot;
            }
        }

        private final Entry[] stack;
        private int top = -1;

        UndoStack(int capacity) {
            this.stack = new Entry[capacity];
        }

        boolean isEmpty() {
            return top == -1;
        }

        int size() {
            return top + 1;
        }

        void push(String action, List<Process> current) {
            List<Process> copy = new ArrayList<>(current.size());
            for (Process p : current) copy.add(new Process(p));
            if (top == stack.length - 1) {
                System.arraycopy(stack, 1, stack, 0, stack.length - 1);
                top--;
            }
            stack[++top] = new Entry(action, copy);
        }

        Entry pop() {
            if (isEmpty()) return null;
            Entry e = stack[top];
            stack[top--] = null;
            return e;
        }
    }

    // ==================== MAIN LOOP & MENU ====================

    public static void main(String[] args) {
        System.setOut(new PrintStream(System.out, true, StandardCharsets.UTF_8));
        for (String arg : args) {
            if ("--no-color".equalsIgnoreCase(arg)) colorMode = false;
            else if ("--color".equalsIgnoreCase(arg)) colorMode = true;
        }
        loadSampleProcesses(false);

        while (true) {
            printMenu();
            int choice = readInt("Enter choice (0-19): ");
            switch (choice) {
                case 1 -> addProcess();
                case 2 -> displayProcesses();
                case 3 -> updateProcess();
                case 4 -> deleteProcess();
                case 5 -> searchProcess();
                case 6 -> sortProcesses();
                case 7 -> undoLastAction();
                case 8 -> saveOrLoadCsv();
                case 9 -> loadSampleProcesses(true);
                case 10 -> runFCFS();
                case 11 -> runSJF();
                case 12 -> runSRTF();
                case 13 -> runPriorityNonPreemptive();
                case 14 -> runPriorityPreemptive();
                case 15 -> runRoundRobin();
                case 16 -> compareAlgorithms();
                case 17 -> toggleTraceMode();
                case 18 -> toggleColorMode();
                case 19 -> showComplexitySummary();
                case 0 -> {
                    System.out.println("\n" + c(GREEN, "Thank you for using CPU Process Scheduler.") + "\n");
                    return;
                }
                default -> System.out.println(c(RED, "Invalid choice. Please select 0-19."));
            }
        }
    }

    private static void printMenu() {
        String traceState = traceMode ? c(GREEN, "ON ") : c(DIM, "OFF");
        String colorState = colorMode ? c(GREEN, "ON ") : c(DIM, "OFF");

        System.out.println();
        System.out.println("┌─────────────────────────────────────────────────────────────┐");
        System.out.println("│" + padCenter("CPU PROCESS SCHEDULER  (CONSOLE CLI)", 61) + "│");
        System.out.println("│" + padCenter("Data Structures & OS Scheduling Practical", 61) + "│");
        System.out.println("├─────────────────────────────────────────────────────────────┤");
        System.out.println("│  " + c(BOLD, "PROCESS MANAGEMENT") + "  (Loaded: " + String.format("%-3d", processes.size()) + " | Undo stack: " + String.format("%-2d", undoStack.size()) + ")        │");
        System.out.println("│   1. Add Process               2. Display All Processes     │");
        System.out.println("│   3. Update Process            4. Delete Process            │");
        System.out.println("│   5. Search (Linear vs BST)    6. Sort (Merge vs Bubble)    │");
        System.out.println("│   7. Undo Last Action          8. Save / Load CSV           │");
        System.out.println("│   9. Reset Sample Processes                                 │");
        System.out.println("├─────────────────────────────────────────────────────────────┤");
        System.out.println("│  " + c(BOLD, "CPU SCHEDULING ALGORITHMS") + "                                  │");
        System.out.println("│  10. FCFS (FIFO Queue)        11. SJF (Non-preemptive)      │");
        System.out.println("│  12. SRTF (Preemptive)        13. Priority (Non-preemptive) │");
        System.out.println("│  14. Priority (Preemptive)    15. Round Robin (CircularQ)   │");
        System.out.println("│  16. Compare All Algorithms (Table + Winner + Bar Chart)    │");
        System.out.println("├─────────────────────────────────────────────────────────────┤");
        System.out.println("│  " + c(BOLD, "UTILITIES") + "                                                  │");
        System.out.println("│  17. Ready-Queue Trace: " + traceState + "   18. ANSI Colors: " + colorState + "          │");
        System.out.println("│  19. Data Structures & Big-O Complexity Summary             │");
        System.out.println("│   0. Exit                                                   │");
        System.out.println("└─────────────────────────────────────────────────────────────┘");
    }

    // ==================== PROCESS MANAGEMENT (CRUD + I/O) ====================

    private static void loadSampleProcesses(boolean recordUndo) {
        if (recordUndo) undoStack.push("Reset to sample processes", processes);
        processes.clear();
        processes.add(new Process(1, "Editor", 0, 5, 2));
        processes.add(new Process(2, "Browser", 1, 3, 1));
        processes.add(new Process(3, "Compiler", 2, 8, 4));
        processes.add(new Process(4, "Music", 3, 6, 3));
        processes.add(new Process(5, "Terminal", 4, 2, 1));
        processBst.rebuild(processes);
        System.out.println(c(GREEN, "Sample processes loaded (5 processes)."));
    }

    private static void addProcess() {
        if (processes.size() >= MAX_PROCESSES) {
            System.out.println(c(RED, "Process limit reached (" + MAX_PROCESSES + ")."));
            return;
        }
        int id = readInt("Enter unique process ID: ");
        if (id <= 0) {
            System.out.println(c(RED, "Process ID must be a positive integer."));
            return;
        }
        if (findByIdLinear(id).process != null) {
            System.out.println(c(RED, "Process ID P" + id + " already exists."));
            return;
        }
        System.out.print("Enter process name: ");
        String name = SC.nextLine().trim().replace(",", " ");
        if (name.isEmpty()) name = "Process-" + id;
        int arrival = readNonNegative("Enter arrival time: ");
        int burst = readPositive("Enter burst time: ");
        int priority = readPositive("Enter priority (1 = highest): ");

        undoStack.push("Add Process (P" + id + " - " + name + ")", processes);
        processes.add(new Process(id, name, arrival, burst, priority));
        processBst.rebuild(processes);
        System.out.println(c(GREEN, "Process P" + id + " (" + name + ") added successfully."));
    }

    private static void updateProcess() {
        if (requireProcesses()) return;
        int id = readInt("Enter process ID to update: ");
        Process p = findByIdLinear(id).process;
        if (p == null) {
            System.out.println(c(RED, "Process P" + id + " not found."));
            return;
        }

        System.out.println("Updating P" + p.id + " (" + p.name + ") — press Enter to keep current value:");
        undoStack.push("Update Process (P" + p.id + " - " + p.name + ")", processes);

        System.out.print("  Name [" + p.name + "]: ");
        String nameIn = SC.nextLine().trim().replace(",", " ");
        if (!nameIn.isEmpty()) p.name = nameIn;

        p.arrivalTime = readOptionalNonNegative("  Arrival [" + p.arrivalTime + "]: ", p.arrivalTime);
        p.burstTime = readOptionalPositive("  Burst [" + p.burstTime + "]: ", p.burstTime);
        p.priority = readOptionalPositive("  Priority [" + p.priority + "]: ", p.priority);

        processBst.rebuild(processes);
        System.out.println(c(GREEN, "Process P" + p.id + " updated."));
    }

    private static void deleteProcess() {
        if (requireProcesses()) return;
        int id = readInt("Enter process ID to delete: ");
        int idx = -1;
        for (int i = 0; i < processes.size(); i++) {
            if (processes.get(i).id == id) {
                idx = i;
                break;
            }
        }
        if (idx == -1) {
            System.out.println(c(RED, "Process P" + id + " not found."));
            return;
        }
        Process target = processes.get(idx);
        undoStack.push("Delete Process (P" + target.id + " - " + target.name + ")", processes);
        processes.remove(idx);
        processBst.rebuild(processes);
        System.out.println(c(GREEN, "Deleted P" + target.id + " (" + target.name + ")."));
    }

    private static void undoLastAction() {
        if (undoStack.isEmpty()) {
            System.out.println(c(YELLOW, "Nothing to undo — Undo stack is empty."));
            return;
        }
        UndoStack.Entry entry = undoStack.pop();
        processes.clear();
        processes.addAll(entry.snapshot);
        processBst.rebuild(processes);
        System.out.println(c(GREEN, "Undid: " + entry.action + ". Restored " + processes.size() + " processes."));
    }

    private static void displayProcesses() {
        if (requireProcesses()) return;
        printProcessTable(processes);
        System.out.println("  BST height: " + processBst.height() + " | In-order PIDs: " + processBst.inOrderIds());
    }

    private static void printProcessTable(List<Process> list) {
        System.out.println("┌────────┬────────────────┬──────────┬──────────┬──────────┐");
        System.out.println("│ PID    │ NAME           │ ARRIVAL  │ BURST    │ PRIORITY │");
        System.out.println("├────────┼────────────────┼──────────┼──────────┼──────────┤");
        for (Process p : list) {
            System.out.printf("│ %-6s │ %-14s │ %8d │ %8d │ %8d │%n",
                    "P" + p.id, truncate(p.name, 14), p.arrivalTime, p.burstTime, p.priority);
        }
        System.out.println("└────────┴────────────────┴──────────┴──────────┴──────────┘");
    }

    // ==================== SEARCH & SORT COMPARISONS ====================

    private static SearchOutcome findByIdLinear(int id) {
        int comparisons = 0;
        for (Process p : processes) {
            comparisons++;
            if (p.id == id) return new SearchOutcome(p, comparisons);
        }
        return new SearchOutcome(null, comparisons);
    }

    private static void searchProcess() {
        if (requireProcesses()) return;
        int id = readInt("Enter process ID to search: ");
        SearchOutcome linear = findByIdLinear(id);
        SearchOutcome bst = processBst.search(id);

        System.out.println("\n┌──────────────────────┬────────────┬─────────────┐");
        System.out.println("│ SEARCH ALGORITHM     │ COMPLEXITY │ COMPARISONS │");
        System.out.println("├──────────────────────┼────────────┼─────────────┤");
        System.out.printf("│ %-20s │ %-10s │ %11d │%n", "Linear Search", "O(n)", linear.comparisons);
        System.out.printf("│ %-20s │ %-10s │ %11d │%n", "BST Search (PID)", "O(log n)*", bst.comparisons);
        System.out.println("└──────────────────────┴────────────┴─────────────┘");
        System.out.println("  * O(log n) average; O(n) worst-case if keys arrive strictly sorted.");

        if (bst.process == null) {
            System.out.println(c(YELLOW, "Result: Process P" + id + " not found."));
        } else {
            Process p = bst.process;
            System.out.println(c(GREEN, "Found: ") + String.format(
                    "P%d | Name: %s | Arrival: %d | Burst: %d | Priority: %d",
                    p.id, p.name, p.arrivalTime, p.burstTime, p.priority));
        }
    }

    private static void sortProcesses() {
        if (requireProcesses()) return;
        System.out.println("\nSort by:  1. Arrival Time   2. Burst Time   3. Priority");
        int key = readInt("Select sort key (1-3): ");
        Comparator<Process> cmp;
        String keyLabel;
        switch (key) {
            case 1 -> {
                cmp = Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id);
                keyLabel = "Arrival Time";
            }
            case 2 -> {
                cmp = Comparator.comparingInt((Process p) -> p.burstTime).thenComparingInt(p -> p.id);
                keyLabel = "Burst Time";
            }
            case 3 -> {
                cmp = Comparator.comparingInt((Process p) -> p.priority).thenComparingInt(p -> p.id);
                keyLabel = "Priority";
            }
            default -> {
                System.out.println(c(RED, "Invalid sort key."));
                return;
            }
        }

        List<Process> mergeList = new ArrayList<>(processes);
        int[] mergeComps = {0};
        mergeSort(mergeList, 0, mergeList.size() - 1, cmp, mergeComps);

        List<Process> bubbleList = new ArrayList<>(processes);
        int bubbleComps = bubbleSort(bubbleList, cmp);

        undoStack.push("Sort processes by " + keyLabel, processes);
        processes.clear();
        processes.addAll(mergeList);
        processBst.rebuild(processes);

        System.out.println("\n┌──────────────────────┬────────────┬─────────────┐");
        System.out.println("│ SORT ALGORITHM       │ COMPLEXITY │ COMPARISONS │");
        System.out.println("├──────────────────────┼────────────┼─────────────┤");
        System.out.printf("│ %-20s │ %-10s │ %11d │%n", "Merge Sort (applied)", "O(n log n)", mergeComps[0]);
        System.out.printf("│ %-20s │ %-10s │ %11d │%n", "Bubble Sort", "O(n^2)", bubbleComps);
        System.out.println("└──────────────────────┴────────────┴─────────────┘");
        System.out.println(c(GREEN, "Processes sorted by " + keyLabel + " (tie-break: PID):"));
        printProcessTable(processes);
    }

    private static void mergeSort(List<Process> list, int left, int right, Comparator<Process> cmp, int[] comps) {
        if (left >= right) return;
        int mid = left + (right - left) / 2;
        mergeSort(list, left, mid, cmp, comps);
        mergeSort(list, mid + 1, right, cmp, comps);
        merge(list, left, mid, right, cmp, comps);
    }

    private static void merge(List<Process> list, int left, int mid, int right, Comparator<Process> cmp, int[] comps) {
        List<Process> temp = new ArrayList<>(right - left + 1);
        int i = left, j = mid + 1;
        while (i <= mid && j <= right) {
            comps[0]++;
            if (cmp.compare(list.get(i), list.get(j)) <= 0) temp.add(list.get(i++));
            else temp.add(list.get(j++));
        }
        while (i <= mid) temp.add(list.get(i++));
        while (j <= right) temp.add(list.get(j++));
        for (int k = 0; k < temp.size(); k++) list.set(left + k, temp.get(k));
    }

    private static int bubbleSort(List<Process> list, Comparator<Process> cmp) {
        int comps = 0;
        int n = list.size();
        for (int i = 0; i < n - 1; i++) {
            boolean swapped = false;
            for (int j = 0; j < n - 1 - i; j++) {
                comps++;
                if (cmp.compare(list.get(j), list.get(j + 1)) > 0) {
                    Collections.swap(list, j, j + 1);
                    swapped = true;
                }
            }
            if (!swapped) break;
        }
        return comps;
    }

    // ==================== CSV SAVE / LOAD ====================

    private static void saveOrLoadCsv() {
        System.out.println("\nCSV Storage:  1. Save processes   2. Load processes");
        int op = readInt("Select option (1-2): ");
        if (op != 1 && op != 2) {
            System.out.println(c(RED, "Invalid option."));
            return;
        }
        System.out.print("Enter filename [" + DEFAULT_CSV + "]: ");
        String fileIn = SC.nextLine().trim();
        Path path = Path.of(fileIn.isEmpty() ? DEFAULT_CSV : fileIn);

        if (op == 1) {
            if (requireProcesses()) return;
            try (BufferedWriter bw = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                bw.write("id,name,arrivalTime,burstTime,priority");
                bw.newLine();
                for (Process p : processes) {
                    bw.write(p.id + "," + p.name.replace(",", " ") + ","
                            + p.arrivalTime + "," + p.burstTime + "," + p.priority);
                    bw.newLine();
                }
                System.out.println(c(GREEN, "Saved " + processes.size() + " processes to " + path.toAbsolutePath()));
            } catch (IOException e) {
                System.out.println(c(RED, "Failed to save CSV: " + e.getMessage()));
            }
        } else {
            if (!Files.exists(path)) {
                System.out.println(c(RED, "File not found: " + path.toAbsolutePath()));
                return;
            }
            List<Process> loaded = new ArrayList<>();
            Set<Integer> seenIds = new HashSet<>();
            try (BufferedReader br = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                String line;
                int lineNo = 0;
                while ((line = br.readLine()) != null) {
                    lineNo++;
                    String trimmed = line.trim();
                    if (trimmed.isEmpty()) continue;
                    if (lineNo == 1 && trimmed.toLowerCase().startsWith("id,")) continue;
                    String[] parts = trimmed.split(",", 5);
                    if (parts.length != 5) {
                        System.out.println(c(YELLOW, "Skipping malformed line " + lineNo + ": " + trimmed));
                        continue;
                    }
                    int id = Integer.parseInt(parts[0].trim());
                    String name = parts[1].trim();
                    int arrival = Integer.parseInt(parts[2].trim());
                    int burst = Integer.parseInt(parts[3].trim());
                    int priority = Integer.parseInt(parts[4].trim());
                    if (id <= 0 || arrival < 0 || burst <= 0 || priority <= 0 || !seenIds.add(id)) {
                        System.out.println(c(YELLOW, "Skipping invalid/duplicate record at line " + lineNo));
                        continue;
                    }
                    if (loaded.size() >= MAX_PROCESSES) break;
                    loaded.add(new Process(id, name.isEmpty() ? "Process-" + id : name, arrival, burst, priority));
                }
            } catch (IOException | NumberFormatException e) {
                System.out.println(c(RED, "Failed to load CSV: " + e.getMessage()));
                return;
            }
            if (loaded.isEmpty()) {
                System.out.println(c(YELLOW, "No valid processes found in " + path));
                return;
            }
            undoStack.push("Load CSV (" + path.getFileName() + ")", processes);
            processes.clear();
            processes.addAll(loaded);
            processBst.rebuild(processes);
            System.out.println(c(GREEN, "Loaded " + processes.size() + " processes from " + path));
            printProcessTable(processes);
        }
    }

    // ==================== SCHEDULING ALGORITHMS ====================

    /** 1. FCFS: ordinary FIFO Queue (ArrayDeque). */
    private static List<Result> fcfs(List<Process> input, List<Segment> timeline, boolean trace) {
        List<Process> sorted = copyList(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        Queue<Process> readyQueue = new ArrayDeque<>();
        List<Result> results = new ArrayList<>();
        int index = 0, time = 0;

        if (trace) System.out.println("\n[TRACE] FCFS (FIFO ArrayDeque):");
        while (results.size() < sorted.size()) {
            while (index < sorted.size() && sorted.get(index).arrivalTime <= time) {
                readyQueue.offer(sorted.get(index++));
            }
            if (readyQueue.isEmpty()) {
                int next = sorted.get(index).arrivalTime;
                if (trace) System.out.printf("  t=%-3d Ready=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                continue;
            }
            if (trace) System.out.printf("  t=%-3d Ready=%s -> dispatch P%d%n", time, formatProcessQueue(readyQueue), readyQueue.peek().id);
            Process p = readyQueue.poll();
            int start = time;
            time += p.burstTime;
            appendSegment(timeline, "P" + p.id, start, time);
            results.add(new Result(p, start, time));
        }
        return results;
    }

    /** 2. SJF (Non-preemptive): Min-Heap PriorityQueue ordered by burst time. */
    private static List<Result> sjf(List<Process> input, List<Segment> timeline, boolean trace) {
        List<Process> pending = copyList(input);
        int total = pending.size();
        PriorityQueue<Process> ready = new PriorityQueue<>(
                Comparator.comparingInt((Process p) -> p.burstTime)
                        .thenComparingInt(p -> p.arrivalTime)
                        .thenComparingInt(p -> p.id));
        List<Result> results = new ArrayList<>();
        int time = 0;

        if (trace) System.out.println("\n[TRACE] SJF Non-preemptive (Min-Heap by Burst):");
        while (results.size() < total) {
            for (Iterator<Process> it = pending.iterator(); it.hasNext(); ) {
                Process p = it.next();
                if (p.arrivalTime <= time) {
                    ready.offer(p);
                    it.remove();
                }
            }
            if (ready.isEmpty()) {
                int next = pending.stream().mapToInt(p -> p.arrivalTime).min().orElse(time);
                if (trace) System.out.printf("  t=%-3d Ready=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                continue;
            }
            if (trace) System.out.printf("  t=%-3d Heap=%s -> dispatch P%d (burst=%d)%n",
                    time, formatProcessQueue(ready), ready.peek().id, ready.peek().burstTime);
            Process p = ready.poll();
            int start = time;
            time += p.burstTime;
            appendSegment(timeline, "P" + p.id, start, time);
            results.add(new Result(p, start, time));
        }
        return results;
    }

    /** 3. SRTF (Preemptive SJF): Min-Heap PriorityQueue ordered by remaining burst time. */
    private static List<Result> srtf(List<Process> input, List<Segment> timeline, boolean trace) {
        List<Process> sorted = copyList(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        int n = sorted.size();
        int[] rem = new int[n];
        int[] firstStart = new int[n];
        int[] completion = new int[n];
        Arrays.fill(firstStart, -1);
        for (int i = 0; i < n; i++) rem[i] = sorted.get(i).burstTime;

        PriorityQueue<Integer> ready = new PriorityQueue<>(
                Comparator.comparingInt((Integer i) -> rem[i])
                        .thenComparingInt(i -> sorted.get(i).arrivalTime)
                        .thenComparingInt(i -> sorted.get(i).id));

        int idx = 0, time = 0, finished = 0, lastPicked = -1;
        if (trace) System.out.println("\n[TRACE] SRTF Preemptive (Min-Heap by Remaining):");
        while (finished < n) {
            while (idx < n && sorted.get(idx).arrivalTime <= time) ready.offer(idx++);
            if (ready.isEmpty()) {
                int next = sorted.get(idx).arrivalTime;
                if (trace) System.out.printf("  t=%-3d Ready=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                lastPicked = -1;
                continue;
            }
            int i = ready.poll();
            if (trace && i != lastPicked) {
                System.out.printf("  t=%-3d Heap=%s -> run P%d (rem=%d)%n",
                        time, formatIndexHeap(ready, sorted, rem), sorted.get(i).id, rem[i]);
            }
            lastPicked = i;
            if (firstStart[i] == -1) firstStart[i] = time;
            rem[i]--;
            appendSegment(timeline, "P" + sorted.get(i).id, time, time + 1);
            time++;
            if (rem[i] > 0) ready.offer(i);
            else {
                completion[i] = time;
                finished++;
            }
        }
        List<Result> results = new ArrayList<>(n);
        for (int i = 0; i < n; i++) results.add(new Result(sorted.get(i), firstStart[i], completion[i]));
        return results;
    }

    /** 4. Non-preemptive Priority: smaller numeric value means higher priority. */
    private static List<Result> priorityNonPreemptive(List<Process> input, List<Segment> timeline, boolean trace) {
        List<Process> pending = copyList(input);
        int total = pending.size();
        PriorityQueue<Process> ready = new PriorityQueue<>(
                Comparator.comparingInt((Process p) -> p.priority)
                        .thenComparingInt(p -> p.arrivalTime)
                        .thenComparingInt(p -> p.id));
        List<Result> results = new ArrayList<>();
        int time = 0;

        if (trace) System.out.println("\n[TRACE] Priority Non-preemptive (Min-Heap):");
        while (results.size() < total) {
            for (Iterator<Process> it = pending.iterator(); it.hasNext(); ) {
                Process p = it.next();
                if (p.arrivalTime <= time) {
                    ready.offer(p);
                    it.remove();
                }
            }
            if (ready.isEmpty()) {
                int next = pending.stream().mapToInt(p -> p.arrivalTime).min().orElse(time);
                if (trace) System.out.printf("  t=%-3d Ready=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                continue;
            }
            if (trace) System.out.printf("  t=%-3d Heap=%s -> dispatch P%d (prio=%d)%n",
                    time, formatProcessQueue(ready), ready.peek().id, ready.peek().priority);
            Process p = ready.poll();
            int start = time;
            time += p.burstTime;
            appendSegment(timeline, "P" + p.id, start, time);
            results.add(new Result(p, start, time));
        }
        return results;
    }

    /** 5. Preemptive Priority: dynamic re-heapification every time tick. */
    private static List<Result> priorityPreemptive(List<Process> input, List<Segment> timeline, boolean trace) {
        List<Process> sorted = copyList(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        int n = sorted.size();
        int[] rem = new int[n];
        int[] firstStart = new int[n];
        int[] completion = new int[n];
        Arrays.fill(firstStart, -1);
        for (int i = 0; i < n; i++) rem[i] = sorted.get(i).burstTime;

        PriorityQueue<Integer> ready = new PriorityQueue<>(
                Comparator.comparingInt((Integer i) -> sorted.get(i).priority)
                        .thenComparingInt(i -> sorted.get(i).arrivalTime)
                        .thenComparingInt(i -> sorted.get(i).id));

        int idx = 0, time = 0, finished = 0, lastPicked = -1;
        if (trace) System.out.println("\n[TRACE] Priority Preemptive (Min-Heap):");
        while (finished < n) {
            while (idx < n && sorted.get(idx).arrivalTime <= time) ready.offer(idx++);
            if (ready.isEmpty()) {
                int next = sorted.get(idx).arrivalTime;
                if (trace) System.out.printf("  t=%-3d Ready=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                lastPicked = -1;
                continue;
            }
            int i = ready.poll();
            if (trace && i != lastPicked) {
                System.out.printf("  t=%-3d Heap=%s -> run P%d (prio=%d, rem=%d)%n",
                        time, formatIndexHeap(ready, sorted, rem), sorted.get(i).id, sorted.get(i).priority, rem[i]);
            }
            lastPicked = i;
            if (firstStart[i] == -1) firstStart[i] = time;
            rem[i]--;
            appendSegment(timeline, "P" + sorted.get(i).id, time, time + 1);
            time++;
            if (rem[i] > 0) ready.offer(i);
            else {
                completion[i] = time;
                finished++;
            }
        }
        List<Result> results = new ArrayList<>(n);
        for (int i = 0; i < n; i++) results.add(new Result(sorted.get(i), firstStart[i], completion[i]));
        return results;
    }

    /** 6. Round Robin: uses custom array-based CircularQueue. */
    private static List<Result> roundRobin(List<Process> input, int quantum, List<Segment> timeline, boolean trace) {
        List<Process> sorted = copyList(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        int n = sorted.size();
        int[] rem = new int[n];
        int[] completion = new int[n];
        int[] firstStart = new int[n];
        Arrays.fill(firstStart, -1);
        for (int i = 0; i < n; i++) rem[i] = sorted.get(i).burstTime;

        CircularQueue ready = new CircularQueue(Math.max(2, n + 1));
        int idx = 0, time = 0, finished = 0;

        if (trace) System.out.println("\n[TRACE] Round Robin (CircularQueue, Quantum=" + quantum + "):");
        while (finished < n) {
            while (idx < n && sorted.get(idx).arrivalTime <= time) ready.offer(idx++);
            if (ready.isEmpty()) {
                int next = sorted.get(idx).arrivalTime;
                if (trace) System.out.printf("  t=%-3d CircularQ=[] -> CPU IDLE until t=%d%n", time, next);
                appendSegment(timeline, "IDLE", time, next);
                time = next;
                continue;
            }
            if (trace) System.out.print("  t=" + String.format("%-3d", time) + " CircularQ=" + ready.snapshot(sorted));
            int i = ready.poll();
            Process p = sorted.get(i);
            int run = Math.min(quantum, rem[i]);
            int start = time;
            if (firstStart[i] == -1) firstStart[i] = start;
            time += run;
            rem[i] -= run;
            if (trace) System.out.printf(" -> run P%d for %d (rem=%d)%n", p.id, run, rem[i]);
            appendSegment(timeline, "P" + p.id, start, time);
            while (idx < n && sorted.get(idx).arrivalTime <= time) ready.offer(idx++);
            if (rem[i] > 0) ready.offer(i);
            else {
                completion[i] = time;
                finished++;
            }
        }
        List<Result> results = new ArrayList<>(n);
        for (int i = 0; i < n; i++) results.add(new Result(sorted.get(i), firstStart[i], completion[i]));
        return results;
    }

    // ==================== RUNNERS & COMPARISON ====================

    private static void runFCFS() {
        if (requireProcesses()) return;
        List<Segment> timeline = new ArrayList<>();
        showResults("FIRST COME FIRST SERVED (FCFS)", fcfs(processes, timeline, traceMode), timeline);
    }

    private static void runSJF() {
        if (requireProcesses()) return;
        List<Segment> timeline = new ArrayList<>();
        showResults("SHORTEST JOB FIRST (NON-PREEMPTIVE)", sjf(processes, timeline, traceMode), timeline);
    }

    private static void runSRTF() {
        if (requireProcesses()) return;
        List<Segment> timeline = new ArrayList<>();
        showResults("SHORTEST REMAINING TIME FIRST (SRTF)", srtf(processes, timeline, traceMode), timeline);
    }

    private static void runPriorityNonPreemptive() {
        if (requireProcesses()) return;
        List<Segment> timeline = new ArrayList<>();
        showResults("PRIORITY SCHEDULING (NON-PREEMPTIVE)", priorityNonPreemptive(processes, timeline, traceMode), timeline);
    }

    private static void runPriorityPreemptive() {
        if (requireProcesses()) return;
        List<Segment> timeline = new ArrayList<>();
        showResults("PRIORITY SCHEDULING (PREEMPTIVE)", priorityPreemptive(processes, timeline, traceMode), timeline);
    }

    private static void runRoundRobin() {
        if (requireProcesses()) return;
        int quantum = readPositive("Enter time quantum: ");
        List<Segment> timeline = new ArrayList<>();
        showResults("ROUND ROBIN (Quantum = " + quantum + ")", roundRobin(processes, quantum, timeline, traceMode), timeline);
    }

    private static void compareAlgorithms() {
        if (requireProcesses()) return;
        int quantum = readOptionalPositive("Enter Round Robin quantum [2]: ", 2);

        List<AlgoMetrics> metrics = new ArrayList<>();
        List<Segment> t1 = new ArrayList<>(), t2 = new ArrayList<>(), t3 = new ArrayList<>(),
                t4 = new ArrayList<>(), t5 = new ArrayList<>(), t6 = new ArrayList<>();

        metrics.add(new AlgoMetrics("FCFS", fcfs(processes, t1, false), t1));
        metrics.add(new AlgoMetrics("SJF (Non-preempt)", sjf(processes, t2, false), t2));
        metrics.add(new AlgoMetrics("SRTF (Preempt)", srtf(processes, t3, false), t3));
        metrics.add(new AlgoMetrics("Priority (Non-preempt)", priorityNonPreemptive(processes, t4, false), t4));
        metrics.add(new AlgoMetrics("Priority (Preempt)", priorityPreemptive(processes, t5, false), t5));
        metrics.add(new AlgoMetrics("Round Robin (q=" + quantum + ")", roundRobin(processes, quantum, t6, false), t6));

        AlgoMetrics bestWait = metrics.stream().min(Comparator.comparingDouble(m -> m.avgWait)).orElse(metrics.get(0));
        AlgoMetrics bestTat = metrics.stream().min(Comparator.comparingDouble(m -> m.avgTurnaround)).orElse(metrics.get(0));
        AlgoMetrics bestResp = metrics.stream().min(Comparator.comparingDouble(m -> m.avgResponse)).orElse(metrics.get(0));

        System.out.println("\n" + c(BOLD, "ALGORITHM COMPARISON (Round Robin quantum = " + quantum + ")"));
        System.out.println("┌────────────────────────┬──────────┬──────────┬──────────┬──────────┬────────────┐");
        System.out.println("│ ALGORITHM              │ AVG WAIT │ AVG TAT  │ AVG RESP │ CPU UTIL │ THROUGHPUT │");
        System.out.println("├────────────────────────┼──────────┼──────────┼──────────┼──────────┼────────────┤");
        for (AlgoMetrics m : metrics) {
            System.out.printf("│ %-22s │ %8.2f │ %8.2f │ %8.2f │ %7.2f%% │ %10.4f │%n",
                    m.name, m.avgWait, m.avgTurnaround, m.avgResponse, m.utilization, m.throughput);
        }
        System.out.println("└────────────────────────┴──────────┴──────────┴──────────┴──────────┴────────────┘");

        System.out.println("  " + c(GREEN, "Best Avg Waiting Time    : ") + bestWait.name + String.format(" (%.2f)", bestWait.avgWait));
        System.out.println("  " + c(GREEN, "Best Avg Turnaround Time : ") + bestTat.name + String.format(" (%.2f)", bestTat.avgTurnaround));
        System.out.println("  " + c(GREEN, "Best Avg Response Time   : ") + bestResp.name + String.format(" (%.2f)", bestResp.avgResponse));

        printBarChart("AVG WAITING TIME (lower is better)", metrics, m -> m.avgWait, CYAN);
        printBarChart("AVG TURNAROUND TIME (lower is better)", metrics, m -> m.avgTurnaround, GREEN);
    }

    private static void printBarChart(String title, List<AlgoMetrics> metrics,
                                      java.util.function.ToDoubleFunction<AlgoMetrics> extractor, String color) {
        double max = metrics.stream().mapToDouble(extractor).max().orElse(1.0);
        if (max <= 0) max = 1.0;
        int maxBar = 28;
        System.out.println("\n  " + c(BOLD, title));
        for (AlgoMetrics m : metrics) {
            double val = extractor.applyAsDouble(m);
            int filled = (int) Math.round((val / max) * maxBar);
            String bar = "█".repeat(Math.max(0, filled)) + "░".repeat(Math.max(0, maxBar - filled));
            System.out.printf("  %-22s │ %s │ %.2f%n", m.name, c(color, bar), val);
        }
    }

    // ==================== OUTPUT RENDERING ====================

    private static void showResults(String heading, List<Result> results, List<Segment> timeline) {
        System.out.println("\n" + c(BOLD, "══ " + heading + " ══"));
        System.out.println("┌────────┬──────────────┬───────┬───────┬──────┬──────┬──────┬────────┐");
        System.out.println("│ PID    │ NAME         │ START │ BURST │ DONE │ WAIT │ TAT  │ RESP   │");
        System.out.println("├────────┼──────────────┼───────┼───────┼──────┼──────┼──────┼────────┤");
        for (Result r : results) {
            System.out.printf("│ %-6s │ %-12s │ %5d │ %5d │ %4d │ %4d │ %4d │ %6d │%n",
                    "P" + r.process.id, truncate(r.process.name, 12),
                    r.start, r.process.burstTime, r.completion, r.waiting, r.turnaround, r.response);
        }
        System.out.println("└────────┴──────────────┴───────┴───────┴──────┴──────┴──────┴────────┘");

        System.out.println("\nGANTT CHART:");
        printGanttChart(timeline);

        AlgoMetrics m = new AlgoMetrics(heading, results, timeline);
        System.out.printf("%n  Average Waiting Time    : %.2f%n", m.avgWait);
        System.out.printf("  Average Turnaround Time : %.2f%n", m.avgTurnaround);
        System.out.printf("  Average Response Time   : %.2f%n", m.avgResponse);
        System.out.printf("  CPU Utilization         : %.2f%%%n", m.utilization);
        System.out.printf("  Throughput              : %.4f processes/unit time%n", m.throughput);
    }

    /** Multi-digit safe, box-drawn Gantt chart with automatic row wrapping. */
    private static void printGanttChart(List<Segment> timeline) {
        if (timeline.isEmpty()) {
            System.out.println("  (empty timeline)");
            return;
        }
        int startIdx = 0;
        while (startIdx < timeline.size()) {
            List<Segment> row = new ArrayList<>();
            List<Integer> widths = new ArrayList<>();
            int used = 1; // left border
            while (startIdx < timeline.size()) {
                Segment s = timeline.get(startIdx);
                int w = Math.max(Math.max(s.label.length() + 2, String.valueOf(s.end).length() + 2), 6);
                if (!row.isEmpty() && used + w + 1 > MAX_GANTT_WIDTH) break;
                row.add(s);
                widths.add(w);
                used += w + 1;
                startIdx++;
            }

            StringBuilder top = new StringBuilder("┌");
            StringBuilder mid = new StringBuilder("│");
            StringBuilder bot = new StringBuilder("└");
            for (int i = 0; i < row.size(); i++) {
                Segment s = row.get(i);
                int w = widths.get(i);
                top.append("─".repeat(w)).append(i == row.size() - 1 ? "┐" : "┬");
                bot.append("─".repeat(w)).append(i == row.size() - 1 ? "┘" : "┴");
                String padded = padCenter(s.label, w);
                mid.append(colorForLabel(s.label, padded)).append("│");
            }

            // Build exact timestamp line aligned to every vertical border
            StringBuilder times = new StringBuilder();
            String t0 = String.valueOf(row.get(0).start);
            times.append(t0);
            int curPos = t0.length();
            int borderPos = 0;
            for (int i = 0; i < row.size(); i++) {
                borderPos += widths.get(i) + 1;
                String ts = String.valueOf(row.get(i).end);
                int targetPos = Math.max(curPos + 1, borderPos - ts.length() / 2);
                times.append(" ".repeat(Math.max(0, targetPos - curPos))).append(ts);
                curPos = targetPos + ts.length();
            }

            System.out.println(top);
            System.out.println(mid);
            System.out.println(bot);
            System.out.println(times);
        }
    }

    // ==================== UTILITIES & COMPLEXITY ====================

    private static void toggleTraceMode() {
        traceMode = !traceMode;
        System.out.println("Ready-Queue Trace mode is now: " + (traceMode ? c(GREEN, "ON") : c(YELLOW, "OFF")));
    }

    private static void toggleColorMode() {
        colorMode = !colorMode;
        System.out.println("ANSI Colors are now: " + (colorMode ? c(GREEN, "ON") : c(YELLOW, "OFF")));
    }

    private static void showComplexitySummary() {
        System.out.println("\n" + c(BOLD, "DATA STRUCTURES & TIME/SPACE COMPLEXITY SUMMARY"));
        System.out.println("┌─────────────────────┬──────────────────────────────┬───────────────┬────────────┐");
        System.out.println("│ DATA STRUCTURE      │ USED FOR                     │ TIME          │ SPACE      │");
        System.out.println("├─────────────────────┼──────────────────────────────┼───────────────┼────────────┤");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "ArrayList", "Process storage & display", "O(1) append", "O(n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "Linear Search", "PID search baseline", "O(n)", "O(1)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "ProcessBST (Custom)", "PID lookup & in-order view", "O(log n) avg", "O(n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "Merge Sort (Manual)", "Sort by Arrival/Burst/Prio", "O(n log n)", "O(n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "Bubble Sort", "Sort comparison baseline", "O(n^2)", "O(1)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "UndoStack (Custom)", "LIFO Undo history snapshots", "O(n) snapshot", "O(k*n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "Queue (ArrayDeque)", "FCFS FIFO ready queue", "O(1) op", "O(n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "PriorityQueue (Heap)", "SJF, SRTF & Priority queues", "O(log n) op", "O(n)");
        System.out.printf("│ %-19s │ %-28s │ %-13s │ %-10s │%n", "CircularQueue", "Round Robin ring buffer", "O(1) op", "O(n)");
        System.out.println("└─────────────────────┴──────────────────────────────┴───────────────┴────────────┘");
    }

    // ==================== SMALL HELPERS ====================

    private static void appendSegment(List<Segment> timeline, String label, int start, int end) {
        if (end <= start) return;
        if (!timeline.isEmpty()) {
            Segment last = timeline.get(timeline.size() - 1);
            if (last.label.equals(label) && last.end == start) {
                last.end = end;
                return;
            }
        }
        timeline.add(new Segment(label, start, end));
    }

    private static List<Process> copyList(List<Process> input) {
        List<Process> copy = new ArrayList<>(input.size());
        for (Process p : input) copy.add(new Process(p));
        return copy;
    }

    private static String formatProcessQueue(Queue<Process> q) {
        if (q.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Process p : q) {
            if (!first) sb.append(", ");
            sb.append("P").append(p.id);
            first = false;
        }
        return sb.append("]").toString();
    }

    private static String formatIndexHeap(PriorityQueue<Integer> q, List<Process> sorted, int[] rem) {
        if (q.isEmpty()) return "[]";
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (int i : q) {
            if (!first) sb.append(", ");
            sb.append("P").append(sorted.get(i).id).append("(").append(rem[i]).append(")");
            first = false;
        }
        return sb.append("]").toString();
    }

    private static boolean requireProcesses() {
        if (processes.isEmpty()) {
            System.out.println(c(YELLOW, "No processes available. Add or load processes first."));
            return true;
        }
        return false;
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 2) + "..";
    }

    private static String padCenter(String s, int width) {
        if (s.length() >= width) return s.substring(0, width);
        int left = (width - s.length()) / 2;
        int right = width - s.length() - left;
        return " ".repeat(left) + s + " ".repeat(right);
    }

    private static String c(String ansi, String text) {
        return colorMode ? ansi + text + RESET : text;
    }

    private static String colorForLabel(String label, String padded) {
        if (!colorMode) return padded;
        if ("IDLE".equals(label)) return RED + padded + RESET;
        if (label.startsWith("P")) {
            try {
                int id = Integer.parseInt(label.substring(1));
                return PROC_COLORS[Math.abs(id - 1) % PROC_COLORS.length] + BOLD + padded + RESET;
            } catch (NumberFormatException ignored) {
                return padded;
            }
        }
        return padded;
    }

    private static int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            String line = SC.nextLine().replace("\uFEFF", "").trim();
            try {
                return Integer.parseInt(line);
            } catch (NumberFormatException e) {
                System.out.println(c(RED, "Please enter a valid integer."));
            }
        }
    }

    private static int readNonNegative(String prompt) {
        while (true) {
            int v = readInt(prompt);
            if (v >= 0) return v;
            System.out.println(c(RED, "Value must be zero or greater."));
        }
    }

    private static int readPositive(String prompt) {
        while (true) {
            int v = readInt(prompt);
            if (v > 0) return v;
            System.out.println(c(RED, "Value must be greater than zero."));
        }
    }

    private static int readOptionalNonNegative(String prompt, int fallback) {
        while (true) {
            System.out.print(prompt);
            String line = SC.nextLine().trim();
            if (line.isEmpty()) return fallback;
            try {
                int v = Integer.parseInt(line);
                if (v >= 0) return v;
                System.out.println(c(RED, "Value must be zero or greater."));
            } catch (NumberFormatException e) {
                System.out.println(c(RED, "Please enter a valid integer or press Enter."));
            }
        }
    }

    private static int readOptionalPositive(String prompt, int fallback) {
        while (true) {
            System.out.print(prompt);
            String line = SC.nextLine().trim();
            if (line.isEmpty()) return fallback;
            try {
                int v = Integer.parseInt(line);
                if (v > 0) return v;
                System.out.println(c(RED, "Value must be greater than zero."));
            } catch (NumberFormatException e) {
                System.out.println(c(RED, "Please enter a valid integer or press Enter."));
            }
        }
    }
}
