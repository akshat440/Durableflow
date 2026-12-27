"""Compare FIFO, SJF and critical-path order on DAGs with identical workers.

Uses TRUE durations (an oracle), so it shows the best case for SJF and critical path.
"""
import heapq, json, random, statistics, sys
from graphlib import TopologicalSorter, CycleError

def makespan(nodes, workers, policy):
    by = {n["key"]: n for n in nodes}
    kids = {k: [] for k in by}
    left = {k: len(n["deps"]) for k, n in by.items()}
    for k, n in by.items():
        for d in n["deps"]:
            kids[d].append(k)
    rank = {}
    def up(k):  # this task plus the longest chain after it
        if k not in rank:
            rank[k] = by[k]["duration_s"] + max((up(c) for c in kids[k]), default=0)
        return rank[k]
    order = {"fifo": lambda k, seq: seq,
             "sjf": lambda k, seq: by[k]["duration_s"],
             "cp": lambda k, seq: -up(k)}[policy]
    ready, running, now, seq, done = [], [], 0, 0, 0
    def push(k):
        nonlocal seq
        seq += 1
        heapq.heappush(ready, (order(k, seq), seq, k))
    for k in by:
        if left[k] == 0:
            push(k)
    while ready or running:
        while ready and len(running) < workers:
            k = heapq.heappop(ready)[2]
            heapq.heappush(running, (now + by[k]["duration_s"], k))
        now, k = heapq.heappop(running)
        done += 1
        for c in kids[k]:
            left[c] -= 1
            if left[c] == 0:
                push(c)
    assert done == len(by), "graph has a cycle"
    return now

def synthetic(count=500, seed=1):
    r = random.Random(seed)
    for _ in range(count):
        yield {"nodes": [{"key": str(i), "duration_s": int(r.lognormvariate(2, 1.2)) + 1,
                          "deps": [str(d) for d in range(i) if r.random() < 0.08]}
                         for i in range(r.randint(10, 60))]}

def acyclic(d):
    try:
        TopologicalSorter({n["key"]: n["deps"] for n in d["nodes"]}).prepare()
        return True
    except CycleError:
        return False

def main():
    if len(sys.argv) > 1:
        with open(sys.argv[1]) as f:
            dags = [json.loads(line) for line in f]
        dags = [d for d in dags if len(d["nodes"]) >= 5]
        source = sys.argv[1]
    else:
        dags, source = list(synthetic()), "synthetic"
    total = len(dags)
    dags = [d for d in dags if acyclic(d)]
    print(f"skipped {total - len(dags)} DAGs with cycles")
    if not dags:
        sys.exit("no DAGs with 5 or more tasks")
    print(f"source: {source}, DAGs: {len(dags)}")
    for workers in (2, 4, 8):
        res = {p: [makespan(d["nodes"], workers, p) for d in dags] for p in ("fifo", "sjf", "cp")}
        for p, xs in res.items():
            p95 = sorted(xs)[int(0.95 * (len(xs) - 1))]
            gain = statistics.mean((b - x) / b if b else 0 for b, x in zip(res["fifo"], xs))
            print(f"workers={workers} {p:4} mean={statistics.mean(xs):8.1f} p95={p95:6} vs_fifo={gain:+.1%}")

if __name__ == "__main__":
    main()
