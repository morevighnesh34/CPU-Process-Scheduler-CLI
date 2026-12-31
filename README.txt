CPU PROCESS SCHEDULER (CONSOLE CLI) — MCA DATA STRUCTURES PRACTICAL

Requirements: Java JDK 17 or later (tested with JDK 23).

Compile:
    javac CPUScheduler.java

Run:
    java CPUScheduler
    java CPUScheduler --no-color   (optional plain-text mode for logs/redirection)
    java CPUScheduler --color      (force ANSI colors on)

The application starts with five sample processes (Editor, Browser, Compiler,
Music, Terminal). Use menu option 9 to restore them at any time.

Menu Options:
  PROCESS MANAGEMENT
   1. Add Process                  (validates unique PID, arrival, burst, priority)
   2. Display All Processes        (Unicode table + BST height & in-order PIDs)
   3. Update Process               (edit fields by PID, Enter keeps current value)
   4. Delete Process               (remove by PID with undo snapshot)
   5. Search (Linear vs BST)       (compares O(n) Linear vs O(log n)* BST comparisons)
   6. Sort (Merge vs Bubble)       (manual Merge Sort vs Bubble Sort on Arrival/Burst/Priority)
   7. Undo Last Action             (LIFO UndoStack restoring full process snapshots)
   8. Save / Load CSV              (exports/imports id,name,arrivalTime,burstTime,priority)
   9. Reset Sample Processes

  CPU SCHEDULING ALGORITHMS
  10. FCFS                         (FIFO ArrayDeque)
  11. SJF (Non-preemptive)         (Min-Heap PriorityQueue ordered by burst time)
  12. SRTF (Preemptive)            (Min-Heap PriorityQueue ordered by remaining time)
  13. Priority (Non-preemptive)    (Min-Heap PriorityQueue; lower number = higher priority)
  14. Priority (Preemptive)        (dynamic re-heapification per tick)
  15. Round Robin                  (custom array-based CircularQueue + chosen quantum)
  16. Compare All Algorithms       (side-by-side table, winners, and ASCII bar charts)

  UTILITIES
  17. Toggle Ready-Queue Trace     (prints live queue/heap/CircularQueue state each step)
  18. Toggle ANSI Colors
  19. Data Structures & Big-O Complexity Summary
   0. Exit

Metrics Computed:
  Turnaround Time = Completion Time - Arrival Time
  Waiting Time    = Turnaround Time - Burst Time
  Response Time   = First Start Time - Arrival Time
  CPU Utilization = Total CPU Busy Time / Total Elapsed Time * 100
  Throughput      = Completed Processes / Total Elapsed Time

Data Structures Implemented:
  - ArrayList<Process>    : Dynamic process storage
  - Queue (ArrayDeque)    : FCFS FIFO ready queue
  - PriorityQueue         : Min-heap for SJF, SRTF, Non-preemptive & Preemptive Priority
  - CircularQueue (custom): Fixed-capacity array ring buffer for Round Robin
  - ProcessBST (custom)   : Binary Search Tree keyed by PID (search comparison demo)
  - UndoStack (custom)    : Fixed-capacity LIFO snapshot stack for Undo
  - Manual Merge Sort     : O(n log n) comparator sort vs Bubble Sort baseline

Note: This is an educational console simulation, not a real OS kernel scheduler.
