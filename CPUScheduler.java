import java.util.*;

/**
 * CPU Process Scheduler - MCA Data Structures Practical
 * Console-only Java application demonstrating ArrayList, Queue,
 * PriorityQueue, Circular Queue (Round Robin), sorting and searching.
 */
public class CPUScheduler {
    private static final Scanner SC = new Scanner(System.in);
    private static final ArrayList<Process> processes = new ArrayList<>();
    private static final int MAX_PROCESSES = 100;

    static class Process {
        int id;
        String name;
        int arrivalTime;
        int burstTime;
        int priority;

        Process(int id, String name, int arrivalTime, int burstTime, int priority) {
            this.id = id;
            this.name = name;
            this.arrivalTime = arrivalTime;
            this.burstTime = burstTime;
            this.priority = priority;
        }
    }

    static class Result {
        Process process;
        int start, completion, waiting, turnaround;
        Result(Process p, int start, int completion) {
            this.process = p;
            this.start = start;
            this.completion = completion;
            this.turnaround = completion - p.arrivalTime;
            this.waiting = turnaround - p.burstTime;
        }
    }

    static class Segment {
        String label;
        int start, end;
        Segment(String label, int start, int end) {
            this.label = label; this.start = start; this.end = end;
        }
    }

    public static void main(String[] args) {
        loadSampleProcesses();
        while (true) {
            printMenu();
            int choice = readInt("Enter choice: ");
            switch (choice) {
                case 1 -> addProcess();
                case 2 -> displayProcesses();
                case 3 -> searchProcess();
                case 4 -> sortProcesses();
                case 5 -> runFCFS();
                case 6 -> runPriority();
                case 7 -> runRoundRobin();
                case 8 -> compareAlgorithms();
                case 9 -> loadSampleProcesses();
                case 0 -> { System.out.println("\nThank you for using CPU Process Scheduler.\n"); return; }
                default -> System.out.println("Invalid choice. Please select 0-9.");
            }
        }
    }

    private static void printMenu() {
        System.out.println("\n===============================================");
        System.out.println("             CPU PROCESS SCHEDULER");
        System.out.println("===============================================");
        System.out.println("1. Add Process");
        System.out.println("2. Display All Processes");
        System.out.println("3. Search Process by ID");
        System.out.println("4. Sort Processes by Arrival Time");
        System.out.println("5. Run FCFS Scheduling");
        System.out.println("6. Run Priority Scheduling (Non-preemptive)");
        System.out.println("7. Run Round Robin Scheduling");
        System.out.println("8. Compare All Scheduling Algorithms");
        System.out.println("9. Reset to Sample Processes");
        System.out.println("0. Exit");
        System.out.println("-----------------------------------------------");
    }

    private static void loadSampleProcesses() {
        processes.clear();
        processes.add(new Process(1, "Editor", 0, 5, 2));
        processes.add(new Process(2, "Browser", 1, 3, 1));
        processes.add(new Process(3, "Compiler", 2, 8, 4));
        processes.add(new Process(4, "Music", 3, 6, 3));
        processes.add(new Process(5, "Terminal", 4, 2, 1));
        System.out.println("Sample processes loaded successfully (5 processes).");
    }

    private static void addProcess() {
        if (processes.size() >= MAX_PROCESSES) {
            System.out.println("Process limit reached."); return;
        }
        int id = readInt("Enter unique process ID: ");
        if (findById(id) != null) { System.out.println("Process ID already exists."); return; }
        System.out.print("Enter process name: ");
        String name = SC.nextLine().trim();
        if (name.isEmpty()) name = "Process-" + id;
        int arrival = readNonNegative("Enter arrival time: ");
        int burst = readPositive("Enter burst time: ");
        int priority = readPositive("Enter priority (1 = highest): ");
        processes.add(new Process(id, name, arrival, burst, priority));
        System.out.println("Process added successfully.");
    }

    private static void displayProcesses() {
        if (processes.isEmpty()) { System.out.println("No processes available."); return; }
        printProcessTable(processes);
    }

    private static void printProcessTable(List<Process> list) {
        System.out.printf("%-6s %-14s %-10s %-10s %-10s%n", "PID", "NAME", "ARRIVAL", "BURST", "PRIORITY");
        System.out.println("----------------------------------------------------------");
        for (Process p : list)
            System.out.printf("%-6d %-14s %-10d %-10d %-10d%n", p.id, p.name, p.arrivalTime, p.burstTime, p.priority);
    }

    private static Process findById(int id) {
        for (Process p : processes) if (p.id == id) return p; // Linear search
        return null;
    }

    private static void searchProcess() {
        int id = readInt("Enter process ID to search: ");
        Process p = findById(id);
        if (p == null) System.out.println("Process not found.");
        else {
            System.out.println("Process found:");
            System.out.printf("PID: %d | Name: %s | Arrival: %d | Burst: %d | Priority: %d%n",
                    p.id, p.name, p.arrivalTime, p.burstTime, p.priority);
        }
    }

    private static void sortProcesses() {
        if (processes.isEmpty()) { System.out.println("No processes to sort."); return; }
        processes.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        System.out.println("Processes sorted by arrival time (then process ID).");
        displayProcesses();
    }

    // FCFS: ordinary FIFO Queue.
    private static List<Result> fcfs(List<Process> input, List<Segment> timeline) {
        ArrayList<Process> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        Queue<Process> readyQueue = new ArrayDeque<>();
        ArrayList<Result> results = new ArrayList<>();
        int index = 0, time = 0;
        while (results.size() < sorted.size()) {
            while (index < sorted.size() && sorted.get(index).arrivalTime <= time)
                readyQueue.offer(sorted.get(index++));
            if (readyQueue.isEmpty()) {
                int next = sorted.get(index).arrivalTime;
                timeline.add(new Segment("IDLE", time, next));
                time = next; continue;
            }
            Process p = readyQueue.poll();
            int start = time; time += p.burstTime;
            timeline.add(new Segment("P" + p.id, start, time));
            results.add(new Result(p, start, time));
        }
        return results;
    }

    // Non-preemptive priority: lower numeric value means higher priority.
    private static List<Result> priority(List<Process> input, List<Segment> timeline) {
        ArrayList<Process> pending = new ArrayList<>(input);
        ArrayList<Result> results = new ArrayList<>();
        int totalProcesses = pending.size();
        PriorityQueue<Process> ready = new PriorityQueue<>(
            Comparator.comparingInt((Process p) -> p.priority)
                      .thenComparingInt(p -> p.arrivalTime).thenComparingInt(p -> p.id));
        int time = 0;
        while (results.size() < totalProcesses) {
            for (Iterator<Process> it = pending.iterator(); it.hasNext();) {
                Process p = it.next();
                if (p.arrivalTime <= time) { ready.offer(p); it.remove(); }
            }
            if (ready.isEmpty()) {
                int next = pending.stream().mapToInt(p -> p.arrivalTime).min().orElse(time);
                timeline.add(new Segment("IDLE", time, next)); time = next; continue;
            }
            Process p = ready.poll();
            int start = time; time += p.burstTime;
            timeline.add(new Segment("P" + p.id, start, time));
            results.add(new Result(p, start, time));
        }
        return results;
    }

    // Round Robin uses a circular queue implemented with a fixed-size array.
    private static List<Result> roundRobin(List<Process> input, int quantum, List<Segment> timeline) {
        ArrayList<Process> sorted = new ArrayList<>(input);
        sorted.sort(Comparator.comparingInt((Process p) -> p.arrivalTime).thenComparingInt(p -> p.id));
        int n = sorted.size();
        int[] remaining = new int[n], completion = new int[n], firstStart = new int[n];
        Arrays.fill(firstStart, -1);
        for (int i = 0; i < n; i++) remaining[i] = sorted.get(i).burstTime;
        CircularQueue ready = new CircularQueue(Math.max(2, n + 1));
        ArrayList<Result> results = new ArrayList<>();
        int index = 0, time = 0, finished = 0;
        while (finished < n) {
            while (index < n && sorted.get(index).arrivalTime <= time) ready.offer(index++);
            if (ready.isEmpty()) {
                int next = sorted.get(index).arrivalTime;
                timeline.add(new Segment("IDLE", time, next)); time = next; continue;
            }
            int i = ready.poll();
            Process p = sorted.get(i);
            int run = Math.min(quantum, remaining[i]);
            int start = time;
            if (firstStart[i] == -1) firstStart[i] = start;
            time += run; remaining[i] -= run;
            timeline.add(new Segment("P" + p.id, start, time));
            while (index < n && sorted.get(index).arrivalTime <= time) ready.offer(index++);
            if (remaining[i] > 0) ready.offer(i);
            else { completion[i] = time; finished++; }
        }
        for (int i = 0; i < n; i++) {
            Result result = new Result(sorted.get(i), firstStart[i], completion[i]);
            results.add(result);
        }
        return results;
    }

    static class CircularQueue {
        private final int[] data;
        private int front = 0, rear = 0, size = 0;
        CircularQueue(int capacity) { data = new int[capacity]; }
        boolean isEmpty() { return size == 0; }
        void offer(int value) {
            if (size == data.length) throw new IllegalStateException("Circular queue overflow");
            data[rear] = value; rear = (rear + 1) % data.length; size++;
        }
        int poll() {
            if (isEmpty()) throw new NoSuchElementException("Circular queue is empty");
            int value = data[front]; front = (front + 1) % data.length; size--; return value;
        }
    }

    private static void runFCFS() {
        if (requireProcesses()) return;
        ArrayList<Segment> timeline = new ArrayList<>();
        showResults("FIRST COME FIRST SERVED (FCFS)", fcfs(processes, timeline), timeline);
    }
    private static void runPriority() {
        if (requireProcesses()) return;
        ArrayList<Segment> timeline = new ArrayList<>();
        showResults("NON-PREEMPTIVE PRIORITY SCHEDULING", priority(processes, timeline), timeline);
    }
    private static void runRoundRobin() {
        if (requireProcesses()) return;
        int quantum = readPositive("Enter time quantum: ");
        ArrayList<Segment> timeline = new ArrayList<>();
        showResults("ROUND ROBIN (Quantum = " + quantum + ")", roundRobin(processes, quantum, timeline), timeline);
    }
    private static void compareAlgorithms() {
        if (requireProcesses()) return;
        ArrayList<Segment> a = new ArrayList<>(), b = new ArrayList<>(), c = new ArrayList<>();
        List<Result> r1 = fcfs(processes, a), r2 = priority(processes, b);
        int q = 2;
        List<Result> r3 = roundRobin(processes, q, c);
        System.out.println("\nCOMPARISON (Round Robin quantum = 2)");
        System.out.printf("%-28s %-20s %-22s%n", "ALGORITHM", "AVG WAITING TIME", "AVG TURNAROUND TIME");
        System.out.println("-----------------------------------------------------------------------");
        printComparisonRow("FCFS", r1); printComparisonRow("Priority", r2); printComparisonRow("Round Robin", r3);
    }
    private static void printComparisonRow(String name, List<Result> r) {
        double aw = r.stream().mapToInt(x -> x.waiting).average().orElse(0);
        double at = r.stream().mapToInt(x -> x.turnaround).average().orElse(0);
        System.out.printf("%-28s %-20.2f %-22.2f%n", name, aw, at);
    }
    private static boolean requireProcesses() {
        if (processes.isEmpty()) { System.out.println("No processes available. Add or load processes first."); return true; }
        return false;
    }

    private static void showResults(String heading, List<Result> results, List<Segment> timeline) {
        System.out.println("\n========== " + heading + " ==========");
        System.out.printf("%-6s %-10s %-8s %-8s %-12s %-10s %-10s%n",
                "PID", "NAME", "START", "BURST", "COMPLETION", "WAITING", "TURNAROUND");
        System.out.println("------------------------------------------------------------------------");
        double totalWait = 0, totalTurn = 0;
        for (Result r : results) {
            System.out.printf("%-6d %-10s %-8d %-8d %-12d %-10d %-10d%n", r.process.id,
                    r.process.name, r.start, r.process.burstTime, r.completion, r.waiting, r.turnaround);
            totalWait += r.waiting; totalTurn += r.turnaround;
        }
        System.out.println("\nGANTT CHART:");
        for (Segment s : timeline) System.out.printf("| %-5s ", s.label);
        System.out.println("|");
        if (!timeline.isEmpty()) {
            System.out.print(timeline.get(0).start);
            for (Segment s : timeline) System.out.printf("       %d", s.end);
            System.out.println();
        }
        double avgWait = totalWait / results.size();
        double avgTurn = totalTurn / results.size();
        int totalTime = timeline.isEmpty() ? 0 : timeline.get(timeline.size() - 1).end - timeline.get(0).start;
        int busy = results.stream().mapToInt(r -> r.process.burstTime).sum();
        double utilization = totalTime == 0 ? 0 : (busy * 100.0 / totalTime);
        System.out.printf("\nAverage Waiting Time    : %.2f%n", avgWait);
        System.out.printf("Average Turnaround Time : %.2f%n", avgTurn);
        System.out.printf("CPU Utilization         : %.2f%%%n", utilization);
    }

    private static int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            try { int v = Integer.parseInt(SC.nextLine().trim()); return v; }
            catch (NumberFormatException e) { System.out.println("Please enter a valid integer."); }
        }
    }
    private static int readNonNegative(String prompt) {
        while (true) { int v = readInt(prompt); if (v >= 0) return v; System.out.println("Value must be zero or greater."); }
    }
    private static int readPositive(String prompt) {
        while (true) { int v = readInt(prompt); if (v > 0) return v; System.out.println("Value must be greater than zero."); }
    }
}
