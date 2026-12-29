CPU PROCESS SCHEDULER — MCA DATA STRUCTURES PRACTICAL

Requirements: Java JDK 17 or later (tested with JDK 21).

Compile:
    javac CPUScheduler.java

Run:
    java CPUScheduler

The application starts with five sample processes. Use menu option 9 to restore them.

Menu options:
1 Add Process
2 Display All Processes
3 Search Process by ID (linear search)
4 Sort Processes by arrival time
5 FCFS scheduling (FIFO Queue)
6 Non-preemptive Priority scheduling (PriorityQueue)
7 Round Robin scheduling (array-based circular queue)
8 Compare algorithms (Round Robin quantum = 2)
9 Reset sample processes
0 Exit

Priority convention: smaller numeric priority means higher priority.
Round Robin: choose a positive time quantum.

Metrics:
Turnaround Time = Completion Time - Arrival Time
Waiting Time = Turnaround Time - Burst Time
CPU Utilization = Total CPU Busy Time / Total Elapsed Time * 100

Implementation notes:
- ArrayList stores the process records and supports sorting.
- Queue (ArrayDeque) implements FCFS.
- PriorityQueue implements non-preemptive priority scheduling.
- CircularQueue is a custom array-based circular queue used by Round Robin.
- Linear search finds a process by its unique process ID.
- Sorting uses Java's comparator-based sort by arrival time and then process ID.

This is an educational simulation, not a real operating-system scheduler.
