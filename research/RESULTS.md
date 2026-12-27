Alibaba v2018 sample, 10715 DAGs: critical path vs FIFO +2.0/+0.6/+0.1% at 2/4/8 workers (oracle durations, jobs run alone)
Shared cluster (semi-synthetic: 43483 jobs, 50 workers, arrivals rescaled, oracle durations)
Mean job completion time vs FIFO at load 0.5/0.8/0.95: SJF 40/75/85% lower; critical path 2.4x/4.3x/10x higher
Estimate error (same semi-synthetic setup, random per-task error): shortest-task-first gain over FIFO
at load 0.5/0.8/0.95: exact 39.9/74.7/84.7%; up to 10x wrong 38.6/71.3/81.6%
Starvation (same setup, exact durations, load 0.95): shortest-task-first vs FIFO: all jobs 0.15x,
largest 5% 0.77x, max job time 1.03x. Aging gave no benefit; a=1 was worse (0.52 / 0.91 / 1.26).
